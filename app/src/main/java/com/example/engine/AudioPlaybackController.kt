package com.example.engine

import android.app.ForegroundServiceStartNotAllowedException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState as AndroidPlaybackState
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.repository.CustomTrack
import com.example.data.repository.UserPreferencesRepository
import com.example.service.AudioPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.sin

/**
 * Built-in procedural soundscapes synthesized offline in real time via [AudioTrack].
 */
enum class AmbientPreset(val title: String, val subtitle: String) {
    NONE("Silent", "No soundscape playing"),
    BROWN_NOISE("Brown Noise", "Deep warm waterfall rumble for deep focus"),
    PINK_NOISE("Pink Noise", "Balanced steady rainfall texture"),
    WHITE_NOISE("White Noise", "Crisp noise mask for busy offices"),
    ALPHA_DRONE("Alpha 10Hz Focus", "432Hz harmonic drone for calm concentration"),
    RAIN_SOUND("Gentle Stream", "Soft organic flowing frequency mix")
}

/**
 * Reactive playback state observed by Listening Studio, Mini-Player, and Notification Service.
 */
data class PlaybackState(
    val isPlaying: Boolean = false,
    val activePreset: AmbientPreset = AmbientPreset.NONE,
    val currentTrackTitle: String = "No track selected",
    val currentTrackUri: String? = null,
    val volume: Float = 0.7f,
    val isDucked: Boolean = false
)

/**
 * Unified Listening Studio audio engine routing BOTH procedural [AudioTrack] soundscapes and
 * user-selected local [MediaPlayer] tracks through one audio-focus, becoming-noisy, and [MediaSession] pipeline.
 *
 * Why this exists:
 * - Synthesizes offline ambient soundscapes without external assets or network calls.
 * - Uses `ContextCompat.registerReceiver` with `RECEIVER_NOT_EXPORTED` for Android 14/15 compatibility.
 * - Never blocks playback when audio focus is delayed or when OEMs restrict MediaSession/FGS.
 *
 * Live UI behavior:
 * - Tapping any soundscape card or imported local track immediately starts audible playback,
 *   updates the active player card, and supports live volume, headphone-unplug auto-pause, and Focus coupling.
 */
class AudioPlaybackController(
    private val context: Context,
    private val prefsRepo: UserPreferencesRepository,
    private val scope: CoroutineScope
) {
    companion object {
        const val MAX_LOCAL_TRACKS = UserPreferencesRepository.MAX_LOCAL_TRACKS
        const val DEFAULT_VOLUME = 0.7f
        const val COUPLED_PRESET_PREFIX = "preset:"
        const val COUPLED_TRACK_PREFIX = "track:"

        fun presetSoundId(preset: AmbientPreset): String = "$COUPLED_PRESET_PREFIX${preset.name}"
        fun trackSoundId(uri: String): String = "$COUPLED_TRACK_PREFIX$uri"

        fun resolveCoupledLabel(soundId: String?, tracks: List<CustomTrack>): String {
            if (soundId.isNullOrBlank()) return "No Focus Sound"
            return when {
                soundId.startsWith(COUPLED_PRESET_PREFIX) -> {
                    val presetName = soundId.removePrefix(COUPLED_PRESET_PREFIX)
                    runCatching { AmbientPreset.valueOf(presetName).title }.getOrDefault("Soundscape")
                }
                soundId.startsWith(COUPLED_TRACK_PREFIX) -> {
                    val uri = soundId.removePrefix(COUPLED_TRACK_PREFIX)
                    tracks.firstOrNull { it.uri == uri }?.title ?: "Local Track"
                }
                else -> "Focus Sound"
            }
        }
    }

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val audioManager: AudioManager? =
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()

    @Volatile
    private var audioTrack: AudioTrack? = null
    private var synthJob: Job? = null
    private var fadeJob: Job? = null
    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    private var pausedByTransientFocusLoss = false
    private var isNoisyReceiverRegistered = false
    private var focusRequest: AudioFocusRequest? = null

    // What: Lazily guarded MediaSession for lock-screen & notification transport controls.
    // Why: Prevents startup crashes on restricted/headless contexts where MediaSession creation may throw.
    // Live UI behavior: Exposes Play/Pause/Stop media controls when supported without risking launch crashes.
    val mediaSession: MediaSession? = runCatching {
        MediaSession(context, "SYLHEX_LISTENING_STUDIO").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    resumeOrStartDefault()
                }

                override fun onPause() {
                    pause()
                }

                override fun onStop() {
                    stopAll()
                }
            })
            isActive = true
        }
    }.getOrNull()

    val mediaSessionToken: MediaSession.Token?
        get() = runCatching { mediaSession?.sessionToken }.getOrNull()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                // Immediately pause both procedural soundscapes and local audio tracks on headphone disconnect.
                pause()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_playbackState.value.isPlaying) {
                    pausedByTransientFocusLoss = true
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                setDucking(true)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                setDucking(false)
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    resumeOrStartDefault()
                }
            }
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val savedVol = prefsRepo.savedAudioVolume.first().let {
                    if (it <= 0.01f) DEFAULT_VOLUME else it
                }
                _playbackState.value = _playbackState.value.copy(volume = savedVol)
            }
        }
    }

    /**
     * Updates the selected soundscape state immediately and starts real-time PCM synthesis on Dispatchers.IO.
     * Does not abort if audio focus is delayed or MediaSession is unavailable.
     */
    fun playPreset(preset: AmbientPreset) {
        fadeJob?.cancel()
        stopPlaybackEnginesOnly()
        if (preset == AmbientPreset.NONE) {
            stopAll()
            return
        }

        // Request audio focus as best-effort; never block playback if delayed or restricted.
        requestAudioFocus()
        pausedByTransientFocusLoss = false
        registerBecomingNoisyReceiver()

        val currentVol = _playbackState.value.volume.let { if (it <= 0.01f) DEFAULT_VOLUME else it }
        _playbackState.value = _playbackState.value.copy(
            isPlaying = true,
            activePreset = preset,
            currentTrackTitle = preset.title,
            currentTrackUri = null,
            volume = currentVol,
            isDucked = false
        )
        updateMediaSession(isPlaying = true, title = preset.title)
        safeStartMediaService()

        synthJob = scope.launch(Dispatchers.IO) {
            // What: Configures 44.1kHz mono 16-bit streaming AudioTrack and synthesizes audible PCM frames.
            // Why: Guarantees verified STATE_INITIALIZED playback, even buffer sizing, and audible 0.35 peak amplitude.
            // Live UI behavior: Produces immediate, click-free soundscape audio controllable via the volume slider.
            val sampleRate = 44100
            val rawMinBuffer = runCatching {
                AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }.getOrDefault(4096).coerceAtLeast(4096)
            val bufferSizeBytes = maxOf(rawMinBuffer * 2, 8192).let { if (it % 2 == 0) it else it + 1 }

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSizeBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()

            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track?.release() }
                _playbackState.value = _playbackState.value.copy(isPlaying = false)
                updateMediaSession(isPlaying = false, title = preset.title)
                return@launch
            }

            audioTrack = track
            val initialVol = _playbackState.value.volume.let { if (it <= 0.01f) DEFAULT_VOLUME else it }
            runCatching {
                track.setVolume(initialVol)
                track.play()
            }.onFailure {
                runCatching { track.release() }
                audioTrack = null
                _playbackState.value = _playbackState.value.copy(isPlaying = false)
                updateMediaSession(isPlaying = false, title = preset.title)
                return@launch
            }

            val buffer = ShortArray(bufferSizeBytes / 2)
            val random = Random()
            var brownLastOutput = 0.0
            var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0; var b4 = 0.0; var b5 = 0.0; var b6 = 0.0
            var phase432 = 0.0
            var phaseBinaural = 0.0

            try {
                while (isActive) {
                    for (i in buffer.indices) {
                        val white = (random.nextDouble() * 2.0 - 1.0)
                        val rawSample: Double = when (preset) {
                            AmbientPreset.WHITE_NOISE -> white * 0.35
                            AmbientPreset.BROWN_NOISE -> {
                                brownLastOutput = (brownLastOutput + (0.025 * white)) / 1.025
                                (brownLastOutput * 2.1).coerceIn(-0.45, 0.45)
                            }
                            AmbientPreset.PINK_NOISE -> {
                                b0 = 0.99886 * b0 + white * 0.0555179
                                b1 = 0.99332 * b1 + white * 0.0750759
                                b2 = 0.96900 * b2 + white * 0.1538520
                                b3 = 0.86650 * b3 + white * 0.3104856
                                b4 = 0.55000 * b4 + white * 0.5329522
                                b5 = -0.7616 * b5 - white * 0.0168980
                                val pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
                                b6 = white * 0.115926
                                (pink * 0.14).coerceIn(-0.45, 0.45)
                            }
                            AmbientPreset.ALPHA_DRONE -> {
                                phase432 += (2.0 * Math.PI * 216.0) / sampleRate
                                phaseBinaural += (2.0 * Math.PI * 226.0) / sampleRate
                                if (phase432 > 2.0 * Math.PI) phase432 -= 2.0 * Math.PI
                                if (phaseBinaural > 2.0 * Math.PI) phaseBinaural -= 2.0 * Math.PI
                                (sin(phase432) * 0.6 + sin(phaseBinaural) * 0.4) * 0.35
                            }
                            AmbientPreset.RAIN_SOUND -> {
                                b0 = 0.995 * b0 + white * 0.06
                                b1 = 0.985 * b1 + white * 0.08
                                (((b0 + b1) * 0.45) + (white * 0.08)).coerceIn(-0.45, 0.45)
                            }
                            AmbientPreset.NONE -> 0.0
                        }

                        val clamped = rawSample.coerceIn(-1.0, 1.0)
                        buffer[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
                    }
                    val written = track.write(buffer, 0, buffer.size)
                    if (written < 0) break
                }
            } catch (_: Exception) {
            } finally {
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.stop()
                    }
                }
                runCatching { track.release() }
                if (audioTrack === track) {
                    audioTrack = null
                }
            }
        }
    }

    /**
     * Starts a user-imported local audio track using persistable SAF URI read permissions.
     * Proceeds even if audio focus is delayed so user taps always initiate playback reliably.
     */
    fun playLocalTrack(uriString: String, title: String) {
        fadeJob?.cancel()
        stopPlaybackEnginesOnly()
        requestAudioFocus()

        val vol = _playbackState.value.volume.let { if (it <= 0.01f) DEFAULT_VOLUME else it }
        try {
            val uri = Uri.parse(uriString)
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setOnErrorListener { _, _, _ ->
                    pause()
                    true
                }
                setDataSource(context, uri)
                isLooping = true
                setVolume(vol, vol)
                prepare()
                start()
            }
            mediaPlayer = player
            pausedByTransientFocusLoss = false
            registerBecomingNoisyReceiver()

            _playbackState.value = _playbackState.value.copy(
                isPlaying = true,
                activePreset = AmbientPreset.NONE,
                currentTrackTitle = title,
                currentTrackUri = uriString,
                volume = vol,
                isDucked = false
            )
            updateMediaSession(isPlaying = true, title = title)
            safeStartMediaService()
        } catch (_: Exception) {
            stopAll()
        }
    }

    fun togglePlayPause() {
        if (_playbackState.value.isPlaying) {
            pause()
        } else {
            resumeOrStartDefault()
        }
    }

    fun resumeOrStartDefault() {
        val state = _playbackState.value
        if (state.activePreset != AmbientPreset.NONE) {
            playPreset(state.activePreset)
        } else if (state.currentTrackUri != null) {
            val existingPlayer = mediaPlayer
            if (existingPlayer != null) {
                requestAudioFocus()
                registerBecomingNoisyReceiver()
                try {
                    val baseVol = state.volume.let { if (it <= 0.01f) DEFAULT_VOLUME else it }
                    val effectiveVol = if (state.isDucked) baseVol * 0.25f else baseVol
                    existingPlayer.setVolume(effectiveVol, effectiveVol)
                    existingPlayer.start()
                    _playbackState.value = state.copy(isPlaying = true, volume = baseVol)
                    updateMediaSession(isPlaying = true, title = state.currentTrackTitle)
                    safeStartMediaService()
                } catch (_: Exception) {
                    playLocalTrack(state.currentTrackUri, state.currentTrackTitle)
                }
            } else {
                playLocalTrack(state.currentTrackUri, state.currentTrackTitle)
            }
        } else {
            playPreset(AmbientPreset.BROWN_NOISE)
        }
    }

    fun pause() {
        synthJob?.cancel()
        synthJob = null
        val trackToRelease = audioTrack
        audioTrack = null
        runCatching {
            if (trackToRelease?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                trackToRelease.stop()
            }
        }
        runCatching { trackToRelease?.release() }

        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        }

        unregisterBecomingNoisyReceiver()
        _playbackState.value = _playbackState.value.copy(isPlaying = false, isDucked = false)
        updateMediaSession(isPlaying = false, title = _playbackState.value.currentTrackTitle)
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        _playbackState.value = _playbackState.value.copy(volume = clamped)
        val effective = if (_playbackState.value.isDucked) clamped * 0.25f else clamped
        runCatching { audioTrack?.setVolume(effective) }
        runCatching { mediaPlayer?.setVolume(effective, effective) }
        scope.launch(Dispatchers.IO) {
            runCatching { prefsRepo.setSavedAudioVolume(clamped) }
        }
    }

    /**
     * Starts the user's coupled Focus sound (preset or local track) after ensuring the saved
     * DataStore volume is restored so playback never resumes muted after a previous fade-out.
     */
    fun playCoupledSound(soundId: String, tracks: List<CustomTrack>) {
        scope.launch(Dispatchers.Main.immediate) {
            fadeJob?.cancel()
            val savedVol = runCatching { prefsRepo.savedAudioVolume.first() }.getOrDefault(DEFAULT_VOLUME)
                .let { if (it <= 0.01f) DEFAULT_VOLUME else it }
            _playbackState.value = _playbackState.value.copy(volume = savedVol, isDucked = false)
            when {
                soundId.startsWith(COUPLED_PRESET_PREFIX) -> {
                    val presetName = soundId.removePrefix(COUPLED_PRESET_PREFIX)
                    val preset = runCatching { AmbientPreset.valueOf(presetName) }.getOrDefault(AmbientPreset.NONE)
                    if (preset != AmbientPreset.NONE) {
                        playPreset(preset)
                    }
                }
                soundId.startsWith(COUPLED_TRACK_PREFIX) -> {
                    val uri = soundId.removePrefix(COUPLED_TRACK_PREFIX)
                    val title = tracks.firstOrNull { it.uri == uri }?.title ?: "Focus Track"
                    playLocalTrack(uri, title)
                }
            }
        }
    }

    /**
     * Gently fades out active Focus-coupled audio when Focus pauses or completes, then pauses
     * and restores the user's saved volume level in memory, AudioTrack & MediaPlayer so future plays are never muted.
     */
    fun fadeOutAndPause() {
        if (!_playbackState.value.isPlaying) return
        fadeJob?.cancel()
        fadeJob = scope.launch(Dispatchers.Main.immediate) {
            val savedVol = runCatching { prefsRepo.savedAudioVolume.first() }.getOrDefault(DEFAULT_VOLUME)
                .let { if (it <= 0.01f) DEFAULT_VOLUME else it }
            val startVol = _playbackState.value.volume.takeIf { it > 0.01f } ?: savedVol
            val steps = 5
            for (step in (steps - 1) downTo 1) {
                if (!_playbackState.value.isPlaying) break
                val ramped = startVol * (step.toFloat() / steps.toFloat())
                _playbackState.value = _playbackState.value.copy(volume = ramped)
                runCatching { audioTrack?.setVolume(ramped) }
                runCatching { mediaPlayer?.setVolume(ramped, ramped) }
                delay(65L)
            }
            pause()
            // Restore the user's saved volume immediately after pausing so playback is never stuck muted.
            _playbackState.value = _playbackState.value.copy(volume = savedVol, isDucked = false)
            runCatching { mediaPlayer?.setVolume(savedVol, savedVol) }
        }
    }

    /**
     * Stops playback completely, abandons audio focus, and detaches MediaSession/foreground service.
     */
    fun stopAll() {
        fadeJob?.cancel()
        pausedByTransientFocusLoss = false
        stopPlaybackEnginesOnly()
        unregisterBecomingNoisyReceiver()
        abandonAudioFocus()
        _playbackState.value = _playbackState.value.copy(isPlaying = false, isDucked = false)
        updateMediaSession(isPlaying = false, title = _playbackState.value.currentTrackTitle, stopped = true)
        runCatching { AudioPlaybackService.stopService(context) }
    }

    /**
     * Adds a user-selected local track while enforcing the strict 30-track maximum cap.
     */
    suspend fun importLocalTrack(uriString: String, title: String): Boolean {
        return prefsRepo.addCustomTrack(CustomTrack(uri = uriString, title = title))
    }

    private fun stopPlaybackEnginesOnly() {
        synthJob?.cancel()
        synthJob = null
        val trackToRelease = audioTrack
        audioTrack = null
        runCatching {
            if (trackToRelease?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                trackToRelease.stop()
            }
        }
        runCatching { trackToRelease?.release() }

        val playerToRelease = mediaPlayer
        mediaPlayer = null
        runCatching { playerToRelease?.stop() }
        runCatching { playerToRelease?.release() }
    }

    private fun setDucking(duck: Boolean) {
        val state = _playbackState.value
        _playbackState.value = state.copy(isDucked = duck)
        val effective = if (duck) state.volume * 0.25f else state.volume
        runCatching { audioTrack?.setVolume(effective) }
        runCatching { mediaPlayer?.setVolume(effective, effective) }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return runCatching {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusListener)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
            result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusListener)
            }
        }
    }

    private fun registerBecomingNoisyReceiver() {
        if (isNoisyReceiverRegistered) return
        // What: Registers ACTION_AUDIO_BECOMING_NOISY receiver via ContextCompat with RECEIVER_NOT_EXPORTED.
        // Why: Android 14+ (API 34+) throws SecurityException if registerReceiver omits an export flag.
        // Live UI behavior: Unplugging wired/Bluetooth headphones safely pauses both ambient & local audio.
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(
                context.applicationContext,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isNoisyReceiverRegistered = true
        }
    }

    private fun unregisterBecomingNoisyReceiver() {
        if (!isNoisyReceiverRegistered) return
        runCatching {
            context.applicationContext.unregisterReceiver(becomingNoisyReceiver)
        }
        isNoisyReceiverRegistered = false
    }

    private fun updateMediaSession(isPlaying: Boolean, title: String, stopped: Boolean = false) {
        val session = mediaSession ?: return
        runCatching {
            val stateCode = when {
                stopped -> AndroidPlaybackState.STATE_STOPPED
                isPlaying -> AndroidPlaybackState.STATE_PLAYING
                else -> AndroidPlaybackState.STATE_PAUSED
            }
            val actions = AndroidPlaybackState.ACTION_PLAY or
                AndroidPlaybackState.ACTION_PAUSE or
                AndroidPlaybackState.ACTION_PLAY_PAUSE or
                AndroidPlaybackState.ACTION_STOP

            session.setPlaybackState(
                AndroidPlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, AndroidPlaybackState.PLAYBACK_POSITION_UNKNOWN, if (isPlaying) 1f else 0f)
                    .build()
            )
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "SYLHEX Listening Studio")
                    .build()
            )
        }
    }

    private fun safeStartMediaService() {
        try {
            AudioPlaybackService.startService(context)
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                // Continue audio playback in-app without crashing if launched from background.
            }
        }
    }
}
