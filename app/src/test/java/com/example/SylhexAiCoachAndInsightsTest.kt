package com.example

import com.example.data.model.DoseAction
import com.example.data.model.FocusSession
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.MeditationLog
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import com.example.data.model.Priority
import com.example.data.model.Project
import com.example.data.model.ProjectBookmark
import com.example.data.model.ProjectLinkType
import com.example.data.model.RecurrenceRule
import com.example.data.model.SessionType
import com.example.data.model.Task
import com.example.engine.AiCoachService
import com.example.engine.InsightTimeframe
import com.example.engine.InsightsCalculator
import com.example.engine.StrategistExporter
import com.example.engine.TimeWindow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Unit and Robolectric tests for deterministic v2.0 engines:
 * - [AiCoachService] honest sparse-data guard (`n < 5`), time-window analysis, and preset/interruption math.
 * - [InsightsCalculator] timeframe filtering, planned vs actual, configurable deep-work threshold, and breakdowns.
 * - [StrategistExporter] JSON/Markdown output & strict health/prayer exclusion scope.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SylhexAiCoachAndInsightsTest {

    private fun sessionAtHour(
        hour: Int,
        presetType: String,
        targetSec: Int,
        elapsedSec: Int,
        isCompleted: Boolean,
        projectId: Long? = null,
        taskId: Long? = null,
        interruptionMinuteOffset: Int? = null
    ): FocusSession {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, hour, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        return FocusSession(
            taskId = taskId,
            projectId = projectId,
            sessionType = SessionType.WORK,
            targetDurationSec = targetSec,
            elapsedDurationSec = elapsedSec,
            intention = "Focus block",
            isCompleted = isCompleted,
            isInterrupted = !isCompleted,
            presetType = presetType,
            interruptionMinuteOffset = interruptionMinuteOffset,
            startTime = start,
            endTime = start + elapsedSec * 1000L
        )
    }

    @Test
    fun aiCoach_enforcesHonestSparseDataGuardUnderFiveSessions() {
        // What: Evaluates AiCoachService when n = 3 WORK sessions exist (< MIN_SAMPLE_SIZE = 5).
        // Why: Zero fabricated patterns allowed; user must see exact remaining session count needed.
        val sessions = listOf(
            sessionAtHour(9, "25/5", 1500, 1500, isCompleted = true),
            sessionAtHour(10, "25/5", 1500, 1500, isCompleted = true),
            sessionAtHour(14, "50/10", 3000, 900, isCompleted = false, interruptionMinuteOffset = 15)
        )
        val report = AiCoachService.analyzePatterns(sessions, emptyList(), emptyList())

        assertFalse(report.hasEnoughData)
        assertEquals(3, report.sampleSize)
        assertEquals(2, report.sessionsNeeded)
        assertNull(report.bestTimeWindow)
        assertNull(report.preset25Stats)
        assertNull(report.avgInterruptionMinuteOffset)
    }

    @Test
    fun aiCoach_deterministicallyIdentifiesBestWindowPresetAndTopProject() {
        // What: Supplies 6 WORK sessions across Morning/Afternoon and 25/5 vs 50/10 presets.
        // Why: Verifies exact arithmetic on sample size, completion rate, average interruption minute, and project totals.
        val projectA = Project(id = 1L, name = "Compiler Upgrade", nextStep = "Finish parser")
        val projectB = Project(id = 2L, name = "Docs")
        val urgentTask = Task(id = 10L, projectId = 1L, title = "Write IR tests", priority = Priority.URGENT)

        val sessions = listOf(
            // 3 completed 50/10 morning sessions on Compiler Upgrade
            sessionAtHour(8, "50/10", 3000, 3000, isCompleted = true, projectId = 1L, taskId = 10L),
            sessionAtHour(9, "50/10", 3000, 3000, isCompleted = true, projectId = 1L, taskId = 10L),
            sessionAtHour(10, "50/10", 3000, 3000, isCompleted = true, projectId = 1L),
            // 3 afternoon 25/5 sessions: 1 completed, 2 interrupted at minute 10 and 14
            sessionAtHour(13, "25/5", 1500, 1500, isCompleted = true, projectId = 2L),
            sessionAtHour(14, "25/5", 1500, 600, isCompleted = false, projectId = 2L, interruptionMinuteOffset = 10),
            sessionAtHour(15, "25/5", 1500, 840, isCompleted = false, projectId = 2L, interruptionMinuteOffset = 14)
        )

        val report = AiCoachService.analyzePatterns(sessions, listOf(urgentTask), listOf(projectA, projectB))

        assertTrue(report.hasEnoughData)
        assertEquals(6, report.sampleSize)
        assertEquals(TimeWindow.MORNING, report.bestTimeWindow?.window)
        assertEquals(100, report.bestTimeWindow?.completionRatePercent)
        assertEquals(3, report.bestTimeWindow?.sessionCount)
        assertEquals(100, report.preset50Stats?.completionRatePercent)
        assertEquals(33, report.preset25Stats?.completionRatePercent)
        assertEquals(12, report.avgInterruptionMinuteOffset)
        assertEquals(2, report.interruptedSampleSize)
        assertEquals("Compiler Upgrade", report.topProjectName)
        assertEquals(150, report.topProjectMinutes)
        assertEquals("50/10 Deep", report.suggestedPresetLabel)
        assertEquals("Write IR tests", report.suggestedIntention)
    }

    @Test
    fun insightsCalculator_computesDeepWorkThresholdAndAllBreakdowns() {
        // What: Tests configurable deepWorkThresholdMinutes (35m vs 20m) and all InsightTimeframe aggregations.
        // Why: Proves Insights metrics come strictly from persisted entities with accurate ratios.
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val p1 = Project(id = 1L, name = "SYLHEX Core")
        val t1 = Task(id = 10L, projectId = 1L, title = "Room Migration", dueDate = nowMs - 86_400_000L, isCompleted = false)
        val t2 = Task(id = 11L, projectId = 1L, title = "Write Migration Tests", isCompleted = true, completedAt = nowMs - 3_600_000L)

        val s1 = FocusSession(
            id = 1L, taskId = 10L, projectId = 1L, sessionType = SessionType.WORK,
            targetDurationSec = 1500, elapsedDurationSec = 1500, isCompleted = true, isInterrupted = false,
            presetType = "25/5", startTime = nowMs - 7_200_000L, endTime = nowMs - 5_700_000L
        )
        val s2 = FocusSession(
            id = 2L, taskId = 11L, projectId = 1L, sessionType = SessionType.WORK,
            targetDurationSec = 3000, elapsedDurationSec = 2400, isCompleted = false, isInterrupted = true,
            presetType = "50/10", interruptionMinuteOffset = 40,
            startTime = nowMs - 3_600_000L, endTime = nowMs - 1_200_000L
        )

        val meds = listOf(Medicine(id = 1L, name = "Omega-3", dosageInstructions = "1 cap"))
        val medLogs = listOf(
            MedicineLog(id = 1L, medicineId = 1L, scheduledTime = "2026-11-10 08:00", action = DoseAction.TAKEN, timestamp = nowMs - 10_000_000L),
            MedicineLog(id = 2L, medicineId = 1L, scheduledTime = "2026-11-10 12:00", action = DoseAction.MISSED, timestamp = nowMs - 5_000_000L)
        )

        val report35 = InsightsCalculator.buildReport(
            timeframe = InsightTimeframe.TODAY,
            allSessions = listOf(s1, s2),
            allTasks = listOf(t1, t2),
            allProjects = listOf(p1),
            allHabits = listOf(Habit(id = 1L, title = "Read")),
            allHabitLogs = listOf(HabitLog(id = 1L, habitId = 1L, dateStr = "2026-11-10", isCompleted = true)),
            allMeditations = listOf(MeditationLog(id = 1L, durationMinutes = 10, timestamp = nowMs - 1_000_000L)),
            allMedicines = meds,
            allMedicineLogs = medLogs,
            deepWorkThresholdMinutes = 35,
            nowMs = nowMs
        )

        assertEquals(3900, report35.totalFocusSec)
        assertEquals(4500, report35.plannedFocusSec)
        assertEquals(86, report35.actualVsPlannedPercent)
        assertEquals(1, report35.completedCount)
        assertEquals(1, report35.interruptedCount)
        assertEquals(50, report35.completionRatePercent)
        assertEquals(1, report35.deepWorkSessionCount) // only 40m >= 35m
        assertEquals(40, report35.deepWorkMinutes)
        assertEquals(1, report35.overdueTasksCount)
        assertEquals(1, report35.completedTasksInRange)
        assertEquals(1, report35.medTakenCount)
        assertEquals(1, report35.medMissedCount)
        assertEquals(1, report35.projectBreakdowns.size)
        assertEquals(65, report35.projectBreakdowns[0].totalMinutes)

        // Lower threshold to 20m -> both 25m and 40m sessions count as deep work
        val report20 = InsightsCalculator.buildReport(
            timeframe = InsightTimeframe.TODAY,
            allSessions = listOf(s1, s2),
            allTasks = listOf(t1, t2),
            allProjects = listOf(p1),
            allHabits = emptyList(),
            allHabitLogs = emptyList(),
            allMeditations = emptyList(),
            allMedicines = emptyList(),
            allMedicineLogs = emptyList(),
            deepWorkThresholdMinutes = 20,
            nowMs = nowMs
        )
        assertEquals(2, report20.deepWorkSessionCount)
        assertEquals(100, report20.deepWorkSharePercent)
    }

    @Test
    fun strategistExporter_outputsCleanSchemaAndStrictlyExcludesHealthPrayerData() {
        // What: Generates JSON and Markdown Strategist exports with tasks, bookmarks, referenceUrls, and sessions.
        // Why: Verifies schema structure and privacy boundary (zero medication/habit/meditation/prayer entities exported).
        val project = Project(
            id = 42L,
            name = "Privacy Audit",
            description = "Ship v2.0",
            notes = "Keep all personal health records isolated.",
            nextStep = "Verify export bundle"
        )
        val tasks = listOf(
            Task(id = 1L, projectId = 42L, title = "Write Unit Tests", priority = Priority.HIGH, recurrenceType = RecurrenceRule.DAILY)
        )
        val bookmarks = listOf(
            ProjectBookmark(id = 1L, projectId = 42L, title = "Kotlin Docs", url = "https://kotlinlang.org", linkType = ProjectLinkType.REFERENCE),
            ProjectBookmark(id = 2L, projectId = 42L, title = "Design Board", url = "https://example.org/board", linkType = ProjectLinkType.BOOKMARK)
        )
        val sessions = listOf(
            sessionAtHour(9, "25/5", 1500, 1500, isCompleted = true, projectId = 42L, taskId = 1L)
        )

        val json = StrategistExporter.buildJsonBundle(project, tasks, bookmarks, sessions, nowMs = 1_700_000_000_000L)
        val md = StrategistExporter.buildMarkdownBrief(project, tasks, bookmarks, sessions, nowMs = 1_700_000_000_000L)

        assertTrue(json.contains("\"schemaVersion\": 1"))
        assertTrue(json.contains("\"project\""))
        assertTrue(json.contains("\"bookmarks\""))
        assertTrue(json.contains("\"referenceUrls\""))
        assertTrue(json.contains("\"focusSessions\""))
        assertFalse(json.contains("\"medicines\""))
        assertFalse(json.contains("\"medicineLogs\""))
        assertFalse(json.contains("\"habits\""))
        assertFalse(json.contains("\"meditations\""))

        assertTrue(md.contains("# SYLHEX Strategist Brief: Privacy Audit"))
        assertTrue(md.contains("[Kotlin Docs](https://kotlinlang.org)"))
        assertTrue(md.contains("[Design Board](https://example.org/board)"))
    }
}
