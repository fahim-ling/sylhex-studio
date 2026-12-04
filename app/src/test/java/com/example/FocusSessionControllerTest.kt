package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.model.SessionType
import com.example.data.repository.CustomTrack
import com.example.data.repository.FocusRepository
import com.example.data.repository.PrayerFocusPolicy
import com.example.data.repository.TaskRepository
import com.example.data.repository.TimerSnapshot
import com.example.data.repository.UserPreferencesRepository
import com.example.engine.FocusSessionController
import com.example.engine.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric integration tests for [FocusSessionController] and [UserPreferencesRepository]:
 * - Verifies wall-clock timestamp Pomodoro persistence across pauses and simulated process death
 *   without counting paused intervals toward elapsed focus time.
 * - Verifies expired timer reconciliation across process death logs completed FocusSession rows.
 * - Verifies Focus-first Prayer policies (`NOTIFY_ONLY` keeps Focus active; `PAUSE_FOCUS` pauses it).
 * - Verifies the strict 30-track maximum cap for local audio tracks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusSessionControllerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var focusRepo: FocusRepository
    private lateinit var taskRepo: TaskRepository
    private val scopes = mutableListOf<CoroutineScope>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        focusRepo = FocusRepository(db.focusSessionDao())
        taskRepo = TaskRepository(db.taskDao(), db.projectDao(), db.projectBookmarkDao())

        // Reset shared singleton DataStore state cleanly between tests
        prefsRepo.saveTimerSnapshot(TimerSnapshot())
        prefsRepo.setPrayerModuleEnabled(false)
        prefsRepo.setPrayerFocusPolicy(PrayerFocusPolicy.NOTIFY_ONLY)
        prefsRepo.customTracks.first().forEach { prefsRepo.removeCustomTrack(it.uri) }
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        db.close()
    }

    private fun newController(clock: () -> Long): Pair<CoroutineScope, FocusSessionController> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scopes.add(scope)
        val controller = FocusSessionController(
            context = context,
            focusRepository = focusRepo,
            taskRepository = taskRepo,
            prefsRepo = prefsRepo,
            scope = scope,
            clockMs = clock
        )
        return scope to controller
    }

    private suspend fun killProcess(scope: CoroutineScope) {
        // What: Cancels and joins all coroutines (including tickerJob) belonging to the old controller.
        // Why: Simulates true Android process death so a killed controller cannot race with the restored one.
        scope.cancel()
        scope.coroutineContext[kotlinx.coroutines.Job]?.join()
    }

    private suspend fun awaitStatus(controller: FocusSessionController, expected: TimerStatus) {
        withTimeout(5_000L) {
            controller.timerState.first { it.status == expected }
        }
    }

    @Test
    fun pomodoroTimer_survivesPauseAndProcessDeathWithFakeClock() = runBlocking {
        // What: Runs 10m of a 25m session, pauses for 30m, resumes, kills controller, advances 5m.
        // Why: Proves DataStore wall-clock timestamps restore 10m remaining (paused 30m excluded).
        var fakeNow = 1_700_000_000_000L
        val (scope1, controller1) = newController { fakeNow }
        controller1.restoreFromDataStore(allowForegroundService = false)

        controller1.startSession(sessionType = SessionType.WORK, durationSec = 25 * 60, intention = "Deep coding")
        awaitStatus(controller1, TimerStatus.RUNNING)

        // Advance 10 minutes while running -> 15 minutes (900s) remaining
        fakeNow += 10 * 60_000L
        controller1.pauseSession()
        awaitStatus(controller1, TimerStatus.PAUSED)
        assertEquals(900, controller1.timerState.value.remainingSec)

        // Wait 30 minutes while paused -> paused duration must NOT shrink remaining time
        fakeNow += 30 * 60_000L
        controller1.resumeSession()
        awaitStatus(controller1, TimerStatus.RUNNING)

        // Simulate process death by terminating controller1's scope before creating controller2
        killProcess(scope1)
        fakeNow += 5 * 60_000L
        val (scope2, controller2) = newController { fakeNow }
        controller2.restoreFromDataStore(allowForegroundService = false)

        assertEquals(TimerStatus.RUNNING, controller2.timerState.value.status)
        assertEquals(600, controller2.timerState.value.remainingSec)
        assertEquals("Deep coding", controller2.timerState.value.intention)

        // Simulate second process death and advance past completion (10m + 1s more) -> logs 1 session in Room
        killProcess(scope2)
        fakeNow += 10 * 60_000L + 1_000L
        val (_, controller3) = newController { fakeNow }
        controller3.restoreFromDataStore(allowForegroundService = false)

        val logged = focusRepo.getAllSessionsSync()
        assertEquals(1, logged.size)
        assertTrue(logged[0].isCompleted)
        assertEquals(1500, logged[0].elapsedDurationSec)
        assertEquals("25/5", logged[0].presetType)
        assertEquals(TimerStatus.IDLE, controller3.timerState.value.status)
        assertEquals(SessionType.SHORT_BREAK, controller3.timerState.value.sessionType)
    }

    @Test
    fun prayerFocusPolicy_notifyOnlyKeepsFocusRunning_pauseFocusPausesActiveSession() = runBlocking {
        // What: Exercises handlePrayerAlarm under NOTIFY_ONLY (default) vs PAUSE_FOCUS.
        // Why: Guarantees Focus takes strict priority unless user explicitly enables pausing.
        var fakeNow = 1_700_000_000_000L
        val (_, controller) = newController { fakeNow }
        controller.restoreFromDataStore(allowForegroundService = false)

        prefsRepo.setPrayerModuleEnabled(true)
        prefsRepo.setPrayerFocusPolicy(PrayerFocusPolicy.NOTIFY_ONLY)

        controller.startSession(sessionType = SessionType.WORK, durationSec = 25 * 60, intention = "Focus priority")
        awaitStatus(controller, TimerStatus.RUNNING)

        controller.handlePrayerAlarm("Asr", "15:12")
        assertEquals("NOTIFY_ONLY must never pause an active Focus session", TimerStatus.RUNNING, controller.timerState.value.status)

        // Opt in to PAUSE_FOCUS policy
        prefsRepo.setPrayerFocusPolicy(PrayerFocusPolicy.PAUSE_FOCUS)
        fakeNow += 60_000L
        controller.handlePrayerAlarm("Maghrib", "17:45")
        assertEquals("PAUSE_FOCUS should pause safely when enabled", TimerStatus.PAUSED, controller.timerState.value.status)
        assertEquals(24 * 60, controller.timerState.value.remainingSec)
    }

    @Test
    fun localTracksRepository_enforcesStrict30TrackMaximumCap() = runBlocking {
        // What: Attempts to add 31 distinct local audio tracks via UserPreferencesRepository.
        // Why: Enforces the v2.0 30-track maximum cap on user-selected local audio files.
        for (i in 1..30) {
            val added = prefsRepo.addCustomTrack(
                CustomTrack(uri = "content://media/audio/$i", title = "Track $i.mp3")
            )
            assertTrue("Track $i within cap should succeed", added)
        }
        val extraAdded = prefsRepo.addCustomTrack(
            CustomTrack(uri = "content://media/audio/31", title = "Track 31.mp3")
        )
        assertFalse("Track 31 must be rejected at 30-track limit", extraAdded)
        assertEquals(UserPreferencesRepository.MAX_LOCAL_TRACKS, prefsRepo.customTracks.first().size)
    }
}
