package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.UserPreferencesRepository
import com.example.engine.AmbientPreset
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

/**
 * Listening Studio screen backed by the unified [com.example.engine.AudioPlaybackController].
 * Persists up to 30 local audio tracks in DataStore with SAF persistable URI permissions and
 * routes both procedural soundscapes and local files through MediaSession & AudioFocus.
 */
@Composable
fun ListeningScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playbackState by viewModel.playbackState.collectAsState()
    val customTracks by viewModel.customTracks.collectAsState()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { picked ->
            // Persist read permission so saved tracks continue playing across app restarts.
            try {
                context.contentResolver.takePersistableUriPermission(
                    picked,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}

            val displayName = resolveDisplayName(context, picked)
                ?: picked.lastPathSegment?.substringAfterLast('/')
                ?: "Local Track ${customTracks.size + 1}"

            scope.launch {
                val added = viewModel.importLocalTrack(picked.toString(), displayName)
                if (added) {
                    viewModel.audioPlaybackController.playLocalTrack(picked.toString(), displayName)
                } else {
                    Toast.makeText(
                        context,
                        "Maximum of ${UserPreferencesRepository.MAX_LOCAL_TRACKS} local tracks reached.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepNavyBackground),
        contentAlignment = Alignment.TopCenter
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "LISTENING STUDIO & FOCUS SOUNDS",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = AccentBlue
        )

        // Current Active Player Card
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_now_playing"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(16.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (playbackState.isPlaying) AccentGreen else TextMutedDark)
                        )
                        Text(
                            text = if (playbackState.isPlaying) "NOW PLAYING" else "IDLE / PAUSED",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                            color = if (playbackState.isPlaying) AccentGreen else TextMutedDark
                        )
                    }

                    if (playbackState.isPlaying) {
                        IconButton(onClick = { viewModel.audioPlaybackController.stopAll() }) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop All", tint = AccentRose)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = playbackState.currentTrackTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimaryDark
                )

                Spacer(modifier = Modifier.height(14.dp))

                IconButton(
                    onClick = { viewModel.audioPlaybackController.togglePlayPause() },
                    modifier = Modifier
                        .size(56.dp)
                        .background(AccentBlue, shape = CircleShape)
                        .testTag("btn_toggle_play_sound")
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Toggle Play",
                        tint = DeepNavyBackground,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null, tint = TextMutedDark, modifier = Modifier.size(18.dp))
                    Slider(
                        value = playbackState.volume,
                        onValueChange = { viewModel.audioPlaybackController.setVolume(it) },
                        modifier = Modifier.weight(1f).testTag("slider_volume"),
                        colors = SliderDefaults.colors(
                            thumbColor = AccentBlue,
                            activeTrackColor = AccentBlue,
                            inactiveTrackColor = SurfaceBorder
                        )
                    )
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = TextMutedDark, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Procedural Ambient Soundscape Presets
        Text(
            text = "PROCEDURAL AMBIENT SOUNDSCAPES (OFFLINE)",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = AccentTeal
        )

        val presets = listOf(
            AmbientPreset.BROWN_NOISE,
            AmbientPreset.PINK_NOISE,
            AmbientPreset.WHITE_NOISE,
            AmbientPreset.ALPHA_DRONE,
            AmbientPreset.RAIN_SOUND
        )

        presets.forEach { preset ->
            val isActive = playbackState.activePreset == preset && playbackState.isPlaying
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.audioPlaybackController.playPreset(preset) }
                    .testTag("preset_${preset.name.lowercase()}"),
                colors = CardDefaults.cardColors(containerColor = if (isActive) AccentBlue.copy(alpha = 0.15f) else SurfaceCard),
                shape = RoundedCornerShape(12.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(if (isActive) AccentBlue else SurfaceBorder)
                )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preset.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isActive) AccentBlue else TextPrimaryDark
                        )
                        Text(
                            text = preset.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondaryDark
                        )
                    }
                    // What: Interactive 48dp Play/Pause icon button synced with AudioPlaybackController.
                    // Why: Ensures both card taps (immediate play) and direct button taps respond with ripple feedback.
                    // Live UI behavior: Tapping any soundscape card or Play icon highlights it and starts AudioTrack immediately.
                    IconButton(
                        onClick = {
                            if (isActive) {
                                viewModel.audioPlaybackController.pause()
                            } else {
                                viewModel.audioPlaybackController.playPreset(preset)
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isActive) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isActive) "Pause ${preset.title}" else "Play ${preset.title}",
                            tint = if (isActive) AccentBlue else TextMutedDark
                        )
                    }
                }
            }
        }

        // Local User Tracks Section (30-track maximum enforced)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MY LOCAL TRACKS (${customTracks.size}/${UserPreferencesRepository.MAX_LOCAL_TRACKS})",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = AccentAmber
            )
            Button(
                onClick = {
                    if (customTracks.size >= UserPreferencesRepository.MAX_LOCAL_TRACKS) {
                        Toast.makeText(
                            context,
                            "Track limit reached (${UserPreferencesRepository.MAX_LOCAL_TRACKS}). Remove a track first.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        filePicker.launch(arrayOf("audio/*"))
                    }
                },
                enabled = customTracks.size < UserPreferencesRepository.MAX_LOCAL_TRACKS,
                colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_import_audio")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeepNavyBackground)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Import Audio", style = MaterialTheme.typography.labelSmall, color = DeepNavyBackground)
            }
        }

        if (customTracks.isEmpty()) {
            Text(
                text = "Import up to 30 personal focus tracks from your device without uploading to any cloud.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMutedDark
            )
        } else {
            customTracks.forEach { track ->
                val isPlayingThis = playbackState.isPlaying && playbackState.currentTrackUri == track.uri
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.audioPlaybackController.playLocalTrack(track.uri, track.title) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isPlayingThis) AccentAmber.copy(alpha = 0.14f) else SurfaceCard
                    ),
                    shape = RoundedCornerShape(10.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(if (isPlayingThis) AccentAmber else SurfaceBorder)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isPlayingThis) Icons.Default.GraphicEq else Icons.Default.PlayArrow,
                                contentDescription = "Play ${track.title}",
                                tint = AccentAmber
                            )
                            Text(
                                text = track.title,
                                color = TextPrimaryDark,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = { viewModel.removeLocalTrack(track.uri) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Remove ${track.title}",
                                tint = TextMutedDark,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

private fun resolveDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()
}
