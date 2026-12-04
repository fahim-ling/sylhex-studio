package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.AsrMethod
import com.example.engine.CalculationMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/**
 * Policy governing how optional Prayer reminders interact with an active Focus session.
 * NOTIFY_ONLY is the strict default so Focus sessions are never silently interrupted.
 */
enum class PrayerFocusPolicy { NOTIFY_ONLY, PAUSE_FOCUS }

/**
 * Persisted metadata for a user-selected local audio track (capped at 30 tracks).
 */
data class CustomTrack(
    val uri: String,
    val title: String
)

/**
 * Snapshot of all persisted Pomodoro timer state and user preferences stored in DataStore.
 */
data class TimerSnapshot(
    val status: String = "IDLE",
    val sessionType: String = "WORK",
    val sessionStartTimeMs: Long = 0L,
    val targetEndMs: Long = 0L,
    val pausedAtMs: Long = 0L,
    val accumulatedPausedMs: Long = 0L,
    val pausedRemainingSec: Int = 25 * 60,
    val totalDurationSec: Int = 25 * 60,
    val intention: String = "",
    val taskId: Long? = null,
    val projectId: Long? = null,
    val currentRound: Int = 1,
    val presetType: String = "25/5",
    val workDurationMin: Int = 25,
    val shortBreakMin: Int = 5,
    val longBreakMin: Int = 15,
    val roundsBeforeLongBreak: Int = 4,
    val autoTransition: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true
)

private val Context.sylhexDataStore: DataStore<Preferences> by preferencesDataStore(name = "sylhex_preferences")

/**
 * Single DataStore-backed repository for all v2.0 application preferences, optional modules,
 * Focus Shield DND state, audio coupling, local track list (max 30), and timer persistence.
 */
class UserPreferencesRepository(private val context: Context) {

    companion object {
        const val MAX_LOCAL_TRACKS = 30
        const val NO_SAVED_FILTER = -1

        // v2.0 Feature & Policy Keys
        val KEY_PRAYER_MODULE_ENABLED = booleanPreferencesKey("prayer_module_enabled")
        val KEY_PRAYER_FOCUS_POLICY = stringPreferencesKey("prayer_focus_policy")
        val KEY_DEEP_WORK_THRESHOLD_MIN = intPreferencesKey("deep_work_threshold_minutes")
        val KEY_FOCUS_SHIELD_ENABLED = booleanPreferencesKey("focus_shield_enabled")
        val KEY_PREVIOUS_INTERRUPTION_FILTER = intPreferencesKey("previous_interruption_filter")
        val KEY_COUPLED_SOUND_ID = stringPreferencesKey("coupled_sound_id")
        val KEY_AUTO_PLAY_COUPLED_SOUND = booleanPreferencesKey("auto_play_coupled_sound")

        // Prayer Configuration Keys
        val KEY_PRAYER_CITY = stringPreferencesKey("prayer_city")
        val KEY_PRAYER_METHOD = stringPreferencesKey("prayer_method")
        val KEY_PRAYER_ASR_METHOD = stringPreferencesKey("prayer_asr_method")

        // Listening Studio Local Tracks (JSON array, max 30)
        val KEY_CUSTOM_TRACKS_JSON = stringPreferencesKey("custom_tracks_json")
        val KEY_AUDIO_VOLUME = stringPreferencesKey("audio_volume")

        // Timer State Machine Persistence Keys
        val KEY_TIMER_STATUS = stringPreferencesKey("timer_status")
        val KEY_TIMER_SESSION_TYPE = stringPreferencesKey("timer_session_type")
        val KEY_TIMER_START_MS = longPreferencesKey("timer_start_ms")
        val KEY_TIMER_TARGET_END_MS = longPreferencesKey("timer_target_end_ms")
        val KEY_TIMER_PAUSED_AT_MS = longPreferencesKey("timer_paused_at_ms")
        val KEY_TIMER_ACCUMULATED_PAUSED_MS = longPreferencesKey("timer_accumulated_paused_ms")
        val KEY_TIMER_PAUSED_REMAINING_SEC = intPreferencesKey("timer_paused_remaining_sec")
        val KEY_TIMER_TOTAL_DURATION_SEC = intPreferencesKey("timer_total_duration_sec")
        val KEY_TIMER_INTENTION = stringPreferencesKey("timer_intention")
        val KEY_TIMER_TASK_ID = longPreferencesKey("timer_task_id")
        val KEY_TIMER_PROJECT_ID = longPreferencesKey("timer_project_id")
        val KEY_TIMER_CURRENT_ROUND = intPreferencesKey("timer_current_round")
        val KEY_TIMER_PRESET_TYPE = stringPreferencesKey("timer_preset_type")
        val KEY_TIMER_WORK_MIN = intPreferencesKey("timer_work_min")
        val KEY_TIMER_SHORT_BREAK_MIN = intPreferencesKey("timer_short_break_min")
        val KEY_TIMER_LONG_BREAK_MIN = intPreferencesKey("timer_long_break_min")
        val KEY_TIMER_ROUNDS_BEFORE_LONG = intPreferencesKey("timer_rounds_before_long")
        val KEY_TIMER_AUTO_TRANSITION = booleanPreferencesKey("timer_auto_transition")
        val KEY_TIMER_SOUND_ENABLED = booleanPreferencesKey("timer_sound_enabled")
        val KEY_TIMER_VIBRATION_ENABLED = booleanPreferencesKey("timer_vibration_enabled")
    }

    private val dataStore = context.applicationContext.sylhexDataStore

    // Optional Prayer Module (default false: hidden from Home shortcuts and alarms cancelled)
    val prayerModuleEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_PRAYER_MODULE_ENABLED] ?: false
    }

    // Focus-first default: NOTIFY_ONLY never pauses or cancels an active Focus session
    val prayerFocusPolicy: Flow<PrayerFocusPolicy> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_PRAYER_FOCUS_POLICY] ?: PrayerFocusPolicy.NOTIFY_ONLY.name
        runCatching { PrayerFocusPolicy.valueOf(raw) }.getOrDefault(PrayerFocusPolicy.NOTIFY_ONLY)
    }

    val deepWorkThresholdMinutes: Flow<Int> = dataStore.data.map { prefs ->
        (prefs[KEY_DEEP_WORK_THRESHOLD_MIN] ?: 25).coerceIn(5, 180)
    }

    val focusShieldEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_FOCUS_SHIELD_ENABLED] ?: false
    }

    val previousInterruptionFilter: Flow<Int> = dataStore.data.map { prefs ->
        prefs[KEY_PREVIOUS_INTERRUPTION_FILTER] ?: NO_SAVED_FILTER
    }

    val coupledSoundId: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_COUPLED_SOUND_ID]?.takeIf { it.isNotBlank() }
    }

    val autoPlayCoupledSound: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_AUTO_PLAY_COUPLED_SOUND] ?: false
    }

    val prayerCity: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_PRAYER_CITY] ?: "Cairo"
    }

    val prayerMethod: Flow<CalculationMethod> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_PRAYER_METHOD] ?: CalculationMethod.MWL.name
        runCatching { CalculationMethod.valueOf(raw) }.getOrDefault(CalculationMethod.MWL)
    }

    val asrMethod: Flow<AsrMethod> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_PRAYER_ASR_METHOD] ?: AsrMethod.STANDARD.name
        runCatching { AsrMethod.valueOf(raw) }.getOrDefault(AsrMethod.STANDARD)
    }

    val customTracks: Flow<List<CustomTrack>> = dataStore.data.map { prefs ->
        parseTracksJson(prefs[KEY_CUSTOM_TRACKS_JSON] ?: "[]")
    }

    val savedAudioVolume: Flow<Float> = dataStore.data.map { prefs ->
        prefs[KEY_AUDIO_VOLUME]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.7f
    }

    suspend fun setPrayerModuleEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_PRAYER_MODULE_ENABLED] = enabled }
    }

    suspend fun setPrayerFocusPolicy(policy: PrayerFocusPolicy) {
        dataStore.edit { it[KEY_PRAYER_FOCUS_POLICY] = policy.name }
    }

    suspend fun setDeepWorkThresholdMinutes(minutes: Int) {
        dataStore.edit { it[KEY_DEEP_WORK_THRESHOLD_MIN] = minutes.coerceIn(5, 180) }
    }

    suspend fun setFocusShieldEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_FOCUS_SHIELD_ENABLED] = enabled }
    }

    suspend fun setPreviousInterruptionFilter(filter: Int) {
        dataStore.edit { it[KEY_PREVIOUS_INTERRUPTION_FILTER] = filter }
    }

    suspend fun setCoupledSound(soundId: String?, autoPlay: Boolean) {
        dataStore.edit { prefs ->
            if (soundId.isNullOrBlank()) {
                prefs.remove(KEY_COUPLED_SOUND_ID)
            } else {
                prefs[KEY_COUPLED_SOUND_ID] = soundId
            }
            prefs[KEY_AUTO_PLAY_COUPLED_SOUND] = autoPlay
        }
    }

    suspend fun setPrayerSettings(city: String, method: CalculationMethod, asr: AsrMethod) {
        dataStore.edit { prefs ->
            prefs[KEY_PRAYER_CITY] = city
            prefs[KEY_PRAYER_METHOD] = method.name
            prefs[KEY_PRAYER_ASR_METHOD] = asr.name
        }
    }

    suspend fun setSavedAudioVolume(volume: Float) {
        dataStore.edit { it[KEY_AUDIO_VOLUME] = volume.coerceIn(0f, 1f).toString() }
    }

    /**
     * Adds a user-selected local audio track while strictly enforcing the 30-track maximum cap.
     * Returns true if added (or already present), false if the 30-track cap was reached.
     */
    suspend fun addCustomTrack(track: CustomTrack): Boolean {
        var added = false
        dataStore.edit { prefs ->
            val current = parseTracksJson(prefs[KEY_CUSTOM_TRACKS_JSON] ?: "[]").toMutableList()
            if (current.any { it.uri == track.uri }) {
                added = true
            } else if (current.size < MAX_LOCAL_TRACKS) {
                current.add(track)
                prefs[KEY_CUSTOM_TRACKS_JSON] = serializeTracksJson(current)
                added = true
            }
        }
        return added
    }

    suspend fun removeCustomTrack(uri: String) {
        dataStore.edit { prefs ->
            val current = parseTracksJson(prefs[KEY_CUSTOM_TRACKS_JSON] ?: "[]")
                .filterNot { it.uri == uri }
            prefs[KEY_CUSTOM_TRACKS_JSON] = serializeTracksJson(current)
        }
    }

    suspend fun getTimerSnapshot(): TimerSnapshot {
        val prefs = dataStore.data.first()
        val taskIdRaw = prefs[KEY_TIMER_TASK_ID] ?: -1L
        val projectIdRaw = prefs[KEY_TIMER_PROJECT_ID] ?: -1L
        return TimerSnapshot(
            status = prefs[KEY_TIMER_STATUS] ?: "IDLE",
            sessionType = prefs[KEY_TIMER_SESSION_TYPE] ?: "WORK",
            sessionStartTimeMs = prefs[KEY_TIMER_START_MS] ?: 0L,
            targetEndMs = prefs[KEY_TIMER_TARGET_END_MS] ?: 0L,
            pausedAtMs = prefs[KEY_TIMER_PAUSED_AT_MS] ?: 0L,
            accumulatedPausedMs = prefs[KEY_TIMER_ACCUMULATED_PAUSED_MS] ?: 0L,
            pausedRemainingSec = prefs[KEY_TIMER_PAUSED_REMAINING_SEC] ?: (25 * 60),
            totalDurationSec = prefs[KEY_TIMER_TOTAL_DURATION_SEC] ?: (25 * 60),
            intention = prefs[KEY_TIMER_INTENTION] ?: "",
            taskId = if (taskIdRaw > 0L) taskIdRaw else null,
            projectId = if (projectIdRaw > 0L) projectIdRaw else null,
            currentRound = prefs[KEY_TIMER_CURRENT_ROUND] ?: 1,
            presetType = prefs[KEY_TIMER_PRESET_TYPE] ?: "25/5",
            workDurationMin = prefs[KEY_TIMER_WORK_MIN] ?: 25,
            shortBreakMin = prefs[KEY_TIMER_SHORT_BREAK_MIN] ?: 5,
            longBreakMin = prefs[KEY_TIMER_LONG_BREAK_MIN] ?: 15,
            roundsBeforeLongBreak = prefs[KEY_TIMER_ROUNDS_BEFORE_LONG] ?: 4,
            autoTransition = prefs[KEY_TIMER_AUTO_TRANSITION] ?: false,
            soundEnabled = prefs[KEY_TIMER_SOUND_ENABLED] ?: true,
            vibrationEnabled = prefs[KEY_TIMER_VIBRATION_ENABLED] ?: true
        )
    }

    suspend fun saveTimerSnapshot(snapshot: TimerSnapshot) {
        dataStore.edit { prefs ->
            prefs[KEY_TIMER_STATUS] = snapshot.status
            prefs[KEY_TIMER_SESSION_TYPE] = snapshot.sessionType
            prefs[KEY_TIMER_START_MS] = snapshot.sessionStartTimeMs
            prefs[KEY_TIMER_TARGET_END_MS] = snapshot.targetEndMs
            prefs[KEY_TIMER_PAUSED_AT_MS] = snapshot.pausedAtMs
            prefs[KEY_TIMER_ACCUMULATED_PAUSED_MS] = snapshot.accumulatedPausedMs
            prefs[KEY_TIMER_PAUSED_REMAINING_SEC] = snapshot.pausedRemainingSec
            prefs[KEY_TIMER_TOTAL_DURATION_SEC] = snapshot.totalDurationSec
            prefs[KEY_TIMER_INTENTION] = snapshot.intention
            prefs[KEY_TIMER_TASK_ID] = snapshot.taskId ?: -1L
            prefs[KEY_TIMER_PROJECT_ID] = snapshot.projectId ?: -1L
            prefs[KEY_TIMER_CURRENT_ROUND] = snapshot.currentRound
            prefs[KEY_TIMER_PRESET_TYPE] = snapshot.presetType
            prefs[KEY_TIMER_WORK_MIN] = snapshot.workDurationMin
            prefs[KEY_TIMER_SHORT_BREAK_MIN] = snapshot.shortBreakMin
            prefs[KEY_TIMER_LONG_BREAK_MIN] = snapshot.longBreakMin
            prefs[KEY_TIMER_ROUNDS_BEFORE_LONG] = snapshot.roundsBeforeLongBreak
            prefs[KEY_TIMER_AUTO_TRANSITION] = snapshot.autoTransition
            prefs[KEY_TIMER_SOUND_ENABLED] = snapshot.soundEnabled
            prefs[KEY_TIMER_VIBRATION_ENABLED] = snapshot.vibrationEnabled
        }
    }

    private fun parseTracksJson(raw: String): List<CustomTrack> {
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<CustomTrack>()
            for (i in 0 until minOf(arr.length(), MAX_LOCAL_TRACKS)) {
                val obj = arr.getJSONObject(i)
                val uri = obj.optString("uri")
                val title = obj.optString("title")
                if (uri.isNotBlank() && title.isNotBlank()) {
                    result.add(CustomTrack(uri = uri, title = title))
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun serializeTracksJson(tracks: List<CustomTrack>): String {
        val arr = JSONArray()
        tracks.take(MAX_LOCAL_TRACKS).forEach { track ->
            arr.put(
                JSONObject().apply {
                    put("uri", track.uri)
                    put("title", track.title)
                }
            )
        }
        return arr.toString()
    }
}
