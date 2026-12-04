package com.example.engine

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.model.FocusSession
import com.example.data.model.SessionType
import com.example.data.repository.FocusRepository
import com.example.data.repository.PrayerFocusPolicy
import com.example.data.repository.TaskRepository
import com.example.data.repository.TimerSnapshot
import com.example.data.repository.UserPreferencesRepository
import com.example.service.FocusTimerService
import com.example.service.NotificationHelper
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Lifecycle state of the application-scoped Pomodoro state machine.
 */
enum class TimerStatus { IDLE, RUNNING, PAUSED, FINISHED }

/**
 * Immutable UI and service state emitted by [FocusSessionController].
 * Read identically by MainActivity, FocusTimerService, Quick Settings Tile, and Widget.
 */
data class TimerState(
    val status: TimerStatus = TimerStatus.IDLE,
    val sessionType: SessionType = SessionType.WORK,
    val totalDurationSec: Int = 25 * 60,
    val remainingSec: Int = 25 * 60,
    val intention: String = "",
    val taskId: Long? = null,
    val projectId: Long? = null,
    val currentRound: Int = 1,
    val totalRoundsBeforeLongBreak: Int = 4,
    val autoTransition: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val workDurationMin: Int = 25,
    val shortBreakMin: Int = 5,
    val longBreakMin: Int = 15,
    val presetType: String = "25/5"
)

/**
 * Application-scoped single source of truth for the Pomodoro Focus timer.
 * Backed by Jetpack DataStore (surviving process death and reboots), Room (recording completed
 * and interrupted [FocusSession] rows), and [FocusTimerService] (ongoing notification).
 *
 * Uses wall-clock target timestamps and tracks accumulated pause duration so paused time
 * is strictly excluded from elapsed focus duration across pauses and process restarts.
 */
class FocusSessionController(
    private val context: Context,
    private val focusRepository: FocusRepository,
    private val taskRepository: TaskRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val audioPlaybackController: AudioPlaybackController? = null,
    private val focusShieldManager: FocusShieldManager? = null,
    private val onSurfaceSyncRequested: () -> Unit = {}
) {
    private val _timerState = MutableStateFlow(TimerState())
    val timerState: StateFlow<TimerState> = _timerState.asStateFlow()

    private val stateMutex = Mutex()
    private var snapshot: TimerSnapshot = TimerSnapshot()
    private var tickerJob: Job? = null
    private var lastSyncedStatus: TimerStatus? = null
    private var lastSyncedMinute: Int = -1

    init {
        scope.launch(Dispatchers.Default) {
            // What: Restores persisted DataStore timer snapshot on controller startup.
            // Why: Guarded with runCatching so startup I/O or system restrictions never crash launch.
            // Live UI behavior: Recovers active/paused timers cleanly or defaults to idle Focus ready state.
            runCatching { restoreFromDataStore(allowForegroundService = false) }
        }
    }

    fun getWorkDurationSec(): Int = snapshot.workDurationMin * 60
    fun getShortBreakSec(): Int = snapshot.shortBreakMin * 60
    fun getLongBreakSec(): Int = snapshot.longBreakMin * 60
    fun getRoundsBeforeLongBreak(): Int = snapshot.roundsBeforeLongBreak

    /**
     * Reconciles persisted timer timestamps from DataStore after app launch, reboot, or time change.
     * Never launches a foreground service when [allowForegroundService] is false (Android 15 boot rule).
     */
    suspend fun restoreFromDataStore(allowForegroundService: Boolean = false) {
        stateMutex.withLock {
            snapshot = prefsRepo.getTimerSnapshot()
            reconcileLocked(allowForegroundService = allowForegroundService)
        }
    }

    fun updateSettings(
        workMin: Int,
        shortBreakMin: Int,
        longBreakMin: Int,
        rounds: Int,
        autoTransition: Boolean,
        sound: Boolean,
        vibration: Boolean
    ) {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                val preset = derivePresetType(workMin, shortBreakMin)
                snapshot = snapshot.copy(
                    workDurationMin = workMin,
                    shortBreakMin = shortBreakMin,
                    longBreakMin = longBreakMin,
                    roundsBeforeLongBreak = rounds,
                    autoTransition = autoTransition,
                    soundEnabled = sound,
                    vibrationEnabled = vibration,
                    presetType = preset
                )
                val status = parseStatus(snapshot.status)
                if (status == TimerStatus.IDLE) {
                    val sessionType = parseSessionType(snapshot.sessionType)
                    val total = durationForType(sessionType, snapshot)
                    snapshot = snapshot.copy(
                        totalDurationSec = total,
                        pausedRemainingSec = total
                    )
                }
                prefsRepo.saveTimerSnapshot(snapshot)
                emitStateFromSnapshotLocked()
            }
        }
    }

    fun startSession(
        sessionType: SessionType = SessionType.WORK,
        durationSec: Int = getWorkDurationSec(),
        intention: String = _timerState.value.intention,
        taskId: Long? = _timerState.value.taskId,
        projectId: Long? = _timerState.value.projectId
    ) {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                startSessionLocked(
                    sessionType = sessionType,
                    durationSec = durationSec,
                    intention = intention,
                    taskId = taskId,
                    projectId = projectId,
                    allowForegroundService = true
                )
            }
        }
    }

    fun pauseSession() {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                if (parseStatus(snapshot.status) != TimerStatus.RUNNING) return@withLock
                val now = clockMs()
                val remaining = computeRemainingSec(snapshot, now)
                tickerJob?.cancel()
                snapshot = snapshot.copy(
                    status = TimerStatus.PAUSED.name,
                    pausedAtMs = now,
                    pausedRemainingSec = remaining
                )
                prefsRepo.saveTimerSnapshot(snapshot)
                emitStateFromSnapshotLocked()
            }
            deactivateFocusGuards()
        }
    }

    fun resumeSession() {
        scope.launch(Dispatchers.Default) {
            var resumedWork = false
            stateMutex.withLock {
                if (parseStatus(snapshot.status) != TimerStatus.PAUSED) return@withLock
                val now = clockMs()
                val pauseDelta = if (snapshot.pausedAtMs > 0L) (now - snapshot.pausedAtMs).coerceAtLeast(0L) else 0L
                val remaining = snapshot.pausedRemainingSec.coerceAtLeast(1)
                snapshot = snapshot.copy(
                    status = TimerStatus.RUNNING.name,
                    targetEndMs = now + (remaining * 1000L),
                    pausedAtMs = 0L,
                    accumulatedPausedMs = snapshot.accumulatedPausedMs + pauseDelta
                )
                prefsRepo.saveTimerSnapshot(snapshot)
                emitStateFromSnapshotLocked()
                startTickerLocked()
                safeStartForegroundService()
                resumedWork = parseSessionType(snapshot.sessionType) == SessionType.WORK
            }
            if (resumedWork) {
                activateFocusGuards()
            }
        }
    }

    fun finishEarly() {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                if (parseStatus(snapshot.status) == TimerStatus.IDLE) return@withLock
                completeSessionLocked(interrupted = false, allowForegroundService = true)
            }
        }
    }

    fun cancelSession(reason: String = "User cancelled") {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                val status = parseStatus(snapshot.status)
                if (status == TimerStatus.IDLE) return@withLock
                val now = clockMs()
                val remaining = computeRemainingSec(snapshot, now)
                val elapsed = (snapshot.totalDurationSec - remaining).coerceIn(0, snapshot.totalDurationSec)
                val sessionType = parseSessionType(snapshot.sessionType)
                val startTime = if (snapshot.sessionStartTimeMs > 0L) snapshot.sessionStartTimeMs else now

                // Persist interrupted WORK sessions longer than 30 seconds for Insights & SYLHEX AI.
                if (elapsed > 30 && sessionType == SessionType.WORK) {
                    focusRepository.recordSession(
                        FocusSession(
                            taskId = snapshot.taskId,
                            projectId = snapshot.projectId,
                            sessionType = sessionType,
                            targetDurationSec = snapshot.totalDurationSec,
                            elapsedDurationSec = elapsed,
                            intention = snapshot.intention,
                            isCompleted = false,
                            isInterrupted = true,
                            interruptionReason = reason,
                            presetType = snapshot.presetType,
                            interruptionMinuteOffset = elapsed / 60,
                            startTime = startTime,
                            endTime = now
                        )
                    )
                }
                resetToIdleLocked(nextSessionType = SessionType.WORK, nextRound = snapshot.currentRound)
            }
        }
    }

    fun skipBreak() {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                resetToIdleLocked(nextSessionType = SessionType.WORK, nextRound = snapshot.currentRound)
            }
        }
    }

    fun setIntentionOnly(intention: String) {
        scope.launch(Dispatchers.Default) {
            stateMutex.withLock {
                snapshot = snapshot.copy(intention = intention)
                prefsRepo.saveTimerSnapshot(snapshot)
                emitStateFromSnapshotLocked()
            }
        }
    }

    /**
     * Enforces Focus-First priority when an optional Prayer alarm fires:
     * under NOTIFY_ONLY (default), active Focus keeps running undisturbed;
     * under PAUSE_FOCUS (explicit user opt-in), active Focus pauses safely.
     */
    suspend fun handlePrayerAlarm(prayerName: String, prayerTime: String) {
        val enabled = prefsRepo.prayerModuleEnabled.first()
        if (!enabled) return
        val policy = prefsRepo.prayerFocusPolicy.first()
        val isRunning = _timerState.value.status == TimerStatus.RUNNING
        var pausedForPrayer = false
        if (isRunning && policy == PrayerFocusPolicy.PAUSE_FOCUS) {
            stateMutex.withLock {
                if (parseStatus(snapshot.status) == TimerStatus.RUNNING) {
                    val now = clockMs()
                    val remaining = computeRemainingSec(snapshot, now)
                    tickerJob?.cancel()
                    snapshot = snapshot.copy(
                        status = TimerStatus.PAUSED.name,
                        pausedAtMs = now,
                        pausedRemainingSec = remaining
                    )
                    prefsRepo.saveTimerSnapshot(snapshot)
                    emitStateFromSnapshotLocked()
                    pausedForPrayer = true
                }
            }
        }
        if (pausedForPrayer) {
            deactivateFocusGuards()
        }
        NotificationHelper.postPrayerNotification(
            context = context,
            prayerName = prayerName,
            prayerTime = prayerTime,
            pausedFocus = pausedForPrayer
        )
    }

    private suspend fun reconcileLocked(allowForegroundService: Boolean) {
        val status = parseStatus(snapshot.status)
        val now = clockMs()
        when (status) {
            TimerStatus.RUNNING -> {
                val remaining = computeRemainingSec(snapshot, now)
                if (remaining <= 0) {
                    // Session elapsed while process was dead or device was off; record deterministically.
                    completeSessionLocked(interrupted = false, allowForegroundService = allowForegroundService)
                } else {
                    emitStateFromSnapshotLocked(overrideRemaining = remaining)
                    startTickerLocked()
                    if (allowForegroundService) {
                        safeStartForegroundService()
                    } else {
                        // On background boot/time-change, post a safe standard notification rather than FGS.
                        NotificationHelper.postSessionRecoveredNotification(
                            context = context,
                            remainingSec = remaining,
                            intention = snapshot.intention
                        )
                    }
                }
            }
            TimerStatus.PAUSED -> {
                focusShieldManager?.restorePreviousFilterIfSaved()
                emitStateFromSnapshotLocked(overrideRemaining = snapshot.pausedRemainingSec)
            }
            TimerStatus.IDLE, TimerStatus.FINISHED -> {
                focusShieldManager?.restorePreviousFilterIfSaved()
                val type = parseSessionType(snapshot.sessionType)
                val total = durationForType(type, snapshot)
                snapshot = snapshot.copy(
                    status = TimerStatus.IDLE.name,
                    totalDurationSec = total,
                    pausedRemainingSec = total
                )
                emitStateFromSnapshotLocked()
            }
        }
    }

    private suspend fun startSessionLocked(
        sessionType: SessionType,
        durationSec: Int,
        intention: String,
        taskId: Long?,
        projectId: Long?,
        allowForegroundService: Boolean
    ) {
        val now = clockMs()
        val preset = if (sessionType == SessionType.WORK) {
            derivePresetType(durationSec / 60, snapshot.shortBreakMin)
        } else {
            snapshot.presetType
        }
        snapshot = snapshot.copy(
            status = TimerStatus.RUNNING.name,
            sessionType = sessionType.name,
            sessionStartTimeMs = now,
            targetEndMs = now + (durationSec * 1000L),
            pausedAtMs = 0L,
            accumulatedPausedMs = 0L,
            pausedRemainingSec = durationSec,
            totalDurationSec = durationSec,
            intention = intention,
            taskId = taskId,
            projectId = projectId,
            presetType = preset
        )
        prefsRepo.saveTimerSnapshot(snapshot)
        emitStateFromSnapshotLocked(overrideRemaining = durationSec)
        startTickerLocked()
        if (allowForegroundService) {
            safeStartForegroundService()
        }
        if (sessionType == SessionType.WORK) {
            activateFocusGuards()
        } else {
            deactivateFocusGuards()
        }
    }

    private suspend fun completeSessionLocked(interrupted: Boolean, allowForegroundService: Boolean) {
        tickerJob?.cancel()
        val now = clockMs()
        val sessionType = parseSessionType(snapshot.sessionType)
        val remaining = computeRemainingSec(snapshot, now)
        val elapsed = if (interrupted || remaining > 0) {
            (snapshot.totalDurationSec - remaining).coerceIn(0, snapshot.totalDurationSec)
        } else {
            snapshot.totalDurationSec
        }
        val startTime = if (snapshot.sessionStartTimeMs > 0L) snapshot.sessionStartTimeMs else now

        if (sessionType == SessionType.WORK) {
            focusRepository.recordSession(
                FocusSession(
                    taskId = snapshot.taskId,
                    projectId = snapshot.projectId,
                    sessionType = sessionType,
                    targetDurationSec = snapshot.totalDurationSec,
                    elapsedDurationSec = elapsed,
                    intention = snapshot.intention,
                    isCompleted = !interrupted,
                    isInterrupted = interrupted,
                    interruptionReason = if (interrupted) "Interrupted" else null,
                    presetType = snapshot.presetType,
                    interruptionMinuteOffset = if (interrupted) elapsed / 60 else null,
                    startTime = startTime,
                    endTime = now
                )
            )
            snapshot.taskId?.let { taskId ->
                taskRepository.incrementTaskPomodoro(taskId)
            }
        }

        if (allowForegroundService) {
            playCompletionFeedback()
        }

        val currentRound = snapshot.currentRound
        val maxRounds = snapshot.roundsBeforeLongBreak
        val nextType: SessionType
        val nextRound: Int
        if (sessionType == SessionType.WORK) {
            if (currentRound >= maxRounds) {
                nextType = SessionType.LONG_BREAK
                nextRound = 1
            } else {
                nextType = SessionType.SHORT_BREAK
                nextRound = currentRound + 1
            }
        } else {
            nextType = SessionType.WORK
            nextRound = currentRound
        }

        val nextDuration = durationForType(nextType, snapshot)
        if (snapshot.autoTransition && allowForegroundService) {
            snapshot = snapshot.copy(currentRound = nextRound)
            startSessionLocked(
                sessionType = nextType,
                durationSec = nextDuration,
                intention = "",
                taskId = snapshot.taskId,
                projectId = snapshot.projectId,
                allowForegroundService = true
            )
        } else {
            resetToIdleLocked(nextSessionType = nextType, nextRound = nextRound)
        }
    }

    private suspend fun resetToIdleLocked(nextSessionType: SessionType, nextRound: Int) {
        tickerJob?.cancel()
        val wasWork = parseSessionType(snapshot.sessionType) == SessionType.WORK &&
            parseStatus(snapshot.status) != TimerStatus.IDLE
        val defaultSec = durationForType(nextSessionType, snapshot)
        snapshot = snapshot.copy(
            status = TimerStatus.IDLE.name,
            sessionType = nextSessionType.name,
            sessionStartTimeMs = 0L,
            targetEndMs = 0L,
            pausedAtMs = 0L,
            accumulatedPausedMs = 0L,
            pausedRemainingSec = defaultSec,
            totalDurationSec = defaultSec,
            currentRound = nextRound,
            intention = ""
        )
        prefsRepo.saveTimerSnapshot(snapshot)
        emitStateFromSnapshotLocked(overrideRemaining = defaultSec)
        if (wasWork) {
            deactivateFocusGuards()
        } else {
            focusShieldManager?.restorePreviousFilterIfSaved()
        }
    }

    private fun startTickerLocked() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val shouldComplete = stateMutex.withLock {
                    if (parseStatus(snapshot.status) != TimerStatus.RUNNING) {
                        return@launch
                    }
                    val remaining = computeRemainingSec(snapshot, clockMs())
                    if (remaining <= 0) {
                        emitStateFromSnapshotLocked(overrideRemaining = 0)
                        completeSessionLocked(interrupted = false, allowForegroundService = true)
                        true
                    } else {
                        emitStateFromSnapshotLocked(overrideRemaining = remaining)
                        false
                    }
                }
                if (shouldComplete) break
                delay(1000L)
            }
        }
    }

    private fun emitStateFromSnapshotLocked(overrideRemaining: Int? = null) {
        val status = parseStatus(snapshot.status)
        val sessionType = parseSessionType(snapshot.sessionType)
        val remaining = overrideRemaining ?: when (status) {
            TimerStatus.PAUSED -> snapshot.pausedRemainingSec
            TimerStatus.RUNNING -> computeRemainingSec(snapshot, clockMs())
            else -> snapshot.totalDurationSec
        }
        _timerState.value = TimerState(
            status = status,
            sessionType = sessionType,
            totalDurationSec = snapshot.totalDurationSec,
            remainingSec = remaining,
            intention = snapshot.intention,
            taskId = snapshot.taskId,
            projectId = snapshot.projectId,
            currentRound = snapshot.currentRound,
            totalRoundsBeforeLongBreak = snapshot.roundsBeforeLongBreak,
            autoTransition = snapshot.autoTransition,
            soundEnabled = snapshot.soundEnabled,
            vibrationEnabled = snapshot.vibrationEnabled,
            workDurationMin = snapshot.workDurationMin,
            shortBreakMin = snapshot.shortBreakMin,
            longBreakMin = snapshot.longBreakMin,
            presetType = snapshot.presetType
        )
        val minuteBucket = remaining / 60
        if (lastSyncedStatus != status || lastSyncedMinute != minuteBucket) {
            lastSyncedStatus = status
            lastSyncedMinute = minuteBucket
            onSurfaceSyncRequested()
        }
    }

    private suspend fun activateFocusGuards() {
        focusShieldManager?.engageIfEnabled()
        val autoPlay = prefsRepo.autoPlayCoupledSound.first()
        val soundId = prefsRepo.coupledSoundId.first()
        if (autoPlay && !soundId.isNullOrBlank()) {
            val tracks = prefsRepo.customTracks.first()
            audioPlaybackController?.playCoupledSound(soundId, tracks)
        }
    }

    private suspend fun deactivateFocusGuards() {
        focusShieldManager?.restorePreviousFilterIfSaved()
        if (prefsRepo.autoPlayCoupledSound.first()) {
            audioPlaybackController?.fadeOutAndPause()
        }
    }

    private fun computeRemainingSec(snap: TimerSnapshot, nowMs: Long): Int {
        val status = parseStatus(snap.status)
        if (status == TimerStatus.PAUSED) return snap.pausedRemainingSec.coerceAtLeast(0)
        if (status != TimerStatus.RUNNING) return snap.totalDurationSec.coerceAtLeast(0)
        val diffMs = (snap.targetEndMs - nowMs).coerceAtLeast(0L)
        return (diffMs / 1000L).toInt()
    }

    private fun durationForType(type: SessionType, snap: TimerSnapshot): Int = when (type) {
        SessionType.WORK -> snap.workDurationMin * 60
        SessionType.SHORT_BREAK -> snap.shortBreakMin * 60
        SessionType.LONG_BREAK -> snap.longBreakMin * 60
    }

    private fun derivePresetType(workMin: Int, shortBreakMin: Int): String = when {
        workMin == 25 && shortBreakMin == 5 -> "25/5"
        workMin == 50 && shortBreakMin == 10 -> "50/10"
        else -> "CUSTOM"
    }

    private fun parseStatus(raw: String): TimerStatus =
        runCatching { TimerStatus.valueOf(raw) }.getOrDefault(TimerStatus.IDLE)

    private fun parseSessionType(raw: String): SessionType =
        runCatching { SessionType.valueOf(raw) }.getOrDefault(SessionType.WORK)

    private fun safeStartForegroundService() {
        try {
            FocusTimerService.startService(context)
        } catch (e: Exception) {
            // Android 12-15 may deny FGS start from backgrounded contexts; fall back gracefully.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                NotificationHelper.postSessionRecoveredNotification(
                    context = context,
                    remainingSec = _timerState.value.remainingSec,
                    intention = _timerState.value.intention
                )
            }
        }
    }

    private fun playCompletionFeedback() {
        if (snapshot.soundEnabled) {
            try {
                val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
                toneGen.startTone(ToneGenerator.TONE_PROP_PROMPT, 600)
            } catch (_: Exception) {}
        }
        if (snapshot.vibrationEnabled) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vibratorManager?.defaultVibrator?.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 300), -1)
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    @Suppress("DEPRECATION")
                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    vibrator?.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 300), -1)
                    )
                } else {
                    // API 24-25 fallback: VibrationEffect was introduced in Android 8.0 (API 26).
                    @Suppress("DEPRECATION")
                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(longArrayOf(0, 200, 100, 300), -1)
                }
            } catch (_: Exception) {}
        }
    }
}
