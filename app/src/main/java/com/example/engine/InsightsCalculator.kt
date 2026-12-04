package com.example.engine

import com.example.data.model.DoseAction
import com.example.data.model.FocusSession
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.MeditationLog
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import com.example.data.model.Project
import com.example.data.model.SessionType
import com.example.data.model.Task
import java.util.Calendar

/**
 * Date range selector for the Insights analytics dashboard.
 */
enum class InsightTimeframe(val label: String) {
    TODAY("Today"),
    WEEK("Week"),
    MONTH("Month"),
    ALL_TIME("All Time")
}

/**
 * Focus preset effectiveness summary computed strictly from persisted WORK sessions.
 */
data class PresetPerformance(
    val presetType: String,
    val totalSessions: Int,
    val completedCount: Int,
    val interruptedCount: Int,
    val totalMinutes: Int,
    val completionRatePercent: Int
)

/**
 * Per-project focus aggregation shown in Insights.
 */
data class ProjectFocusBreakdown(
    val projectId: Long,
    val projectName: String,
    val colorHex: String,
    val sessionCount: Int,
    val completedCount: Int,
    val totalMinutes: Int
)

/**
 * Per-task focus aggregation shown in Insights.
 */
data class TaskFocusBreakdown(
    val taskId: Long,
    val taskTitle: String,
    val sessionCount: Int,
    val completedCount: Int,
    val totalMinutes: Int
)

/**
 * Single medication log row joined with its medicine name for Insights history display.
 */
data class MedicineLogSummary(
    val id: Long,
    val medicineName: String,
    val scheduledTime: String,
    val action: DoseAction,
    val timestamp: Long,
    val notes: String
)

/**
 * Project-specific workspace analytics computed for [com.example.ui.screens.ProjectDetailScreen].
 */
data class ProjectWorkspaceAnalytics(
    val totalFocusMinutes: Int,
    val totalSessions: Int,
    val completedSessions: Int,
    val interruptedSessions: Int,
    val completionRatePercent: Int,
    val deepWorkSessions: Int,
    val deepWorkMinutes: Int,
    val completedTasks: Int,
    val totalTasks: Int,
    val recentSessions: List<FocusSession>
)

/**
 * Complete deterministic analytics snapshot computed locally from persisted Room entities.
 * Never fabricates metrics; displays exact counts and rates derived from stored rows.
 */
data class InsightsReport(
    val timeframe: InsightTimeframe,
    val totalFocusSec: Int,
    val plannedFocusSec: Int,
    val actualVsPlannedPercent: Int,
    val completedCount: Int,
    val interruptedCount: Int,
    val completionRatePercent: Int,
    val deepWorkThresholdMinutes: Int,
    val deepWorkSessionCount: Int,
    val deepWorkMinutes: Int,
    val deepWorkSharePercent: Int,
    val presetBreakdowns: List<PresetPerformance>,
    val bestPreset: PresetPerformance?,
    val projectBreakdowns: List<ProjectFocusBreakdown>,
    val taskBreakdowns: List<TaskFocusBreakdown>,
    val dailyMinutesLast7Days: List<Pair<String, Int>>,
    val completedTasksInRange: Int,
    val activeTasksCount: Int,
    val overdueTasksCount: Int,
    val totalTasksCount: Int,
    val totalHabitsCount: Int,
    val habitCompletedLogsCount: Int,
    val habitSlipLogsCount: Int,
    val meditationCount: Int,
    val meditationMinutes: Int,
    val recentMeditations: List<MeditationLog>,
    val medTakenCount: Int,
    val medSkippedCount: Int,
    val medMissedCount: Int,
    val recentMedicineLogs: List<MedicineLogSummary>
)

/**
 * Pure, deterministic on-device calculator backing both the Insights dashboard and
 * Project Workspace analytics. Zero network calls, zero fabricated placeholders.
 */
object InsightsCalculator {

    fun computeCutoffMs(timeframe: InsightTimeframe, nowMs: Long = System.currentTimeMillis()): Long {
        if (timeframe == InsightTimeframe.ALL_TIME) return 0L
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return when (timeframe) {
            InsightTimeframe.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            InsightTimeframe.WEEK -> {
                cal.add(Calendar.DAY_OF_YEAR, -7)
                cal.timeInMillis
            }
            InsightTimeframe.MONTH -> {
                cal.add(Calendar.DAY_OF_YEAR, -30)
                cal.timeInMillis
            }
            InsightTimeframe.ALL_TIME -> 0L
        }
    }

    fun buildReport(
        timeframe: InsightTimeframe,
        allSessions: List<FocusSession>,
        allTasks: List<Task>,
        allProjects: List<Project>,
        allHabits: List<Habit>,
        allHabitLogs: List<HabitLog>,
        allMeditations: List<MeditationLog>,
        allMedicines: List<Medicine>,
        allMedicineLogs: List<MedicineLog>,
        deepWorkThresholdMinutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): InsightsReport {
        val cutoffMs = computeCutoffMs(timeframe, nowMs)
        val todayStartMs = computeCutoffMs(InsightTimeframe.TODAY, nowMs)

        // Filter WORK sessions within timeframe
        val workSessions = allSessions.filter {
            it.sessionType == SessionType.WORK && it.startTime >= cutoffMs
        }

        val totalFocusSec = workSessions.sumOf { it.elapsedDurationSec }
        val plannedFocusSec = workSessions.sumOf { it.targetDurationSec }
        val actualVsPlannedPercent = if (plannedFocusSec > 0) {
            ((totalFocusSec.toFloat() / plannedFocusSec.toFloat()) * 100f).toInt()
        } else {
            0
        }

        val completedCount = workSessions.count { it.isCompleted }
        val interruptedCount = workSessions.count { it.isInterrupted }
        val totalOutcomeCount = completedCount + interruptedCount
        val completionRatePercent = if (totalOutcomeCount > 0) {
            ((completedCount.toFloat() / totalOutcomeCount.toFloat()) * 100f).toInt()
        } else {
            0
        }

        // Deep Work metrics based on configurable threshold
        val thresholdSec = deepWorkThresholdMinutes.coerceAtLeast(1) * 60
        val deepWorkSessions = workSessions.filter { it.elapsedDurationSec >= thresholdSec }
        val deepWorkMinutes = deepWorkSessions.sumOf { it.elapsedDurationSec } / 60
        val deepWorkSharePercent = if (totalFocusSec > 0) {
            ((deepWorkSessions.sumOf { it.elapsedDurationSec }.toFloat() / totalFocusSec.toFloat()) * 100f).toInt()
        } else {
            0
        }

        // Preset comparison (25/5 vs 50/10 vs CUSTOM)
        val presetBreakdowns = workSessions
            .groupBy { normalizePresetLabel(it) }
            .map { (preset, list) ->
                val comp = list.count { it.isCompleted }
                val inter = list.count { it.isInterrupted }
                val total = comp + inter
                PresetPerformance(
                    presetType = preset,
                    totalSessions = list.size,
                    completedCount = comp,
                    interruptedCount = inter,
                    totalMinutes = list.sumOf { it.elapsedDurationSec } / 60,
                    completionRatePercent = if (total > 0) ((comp.toFloat() / total) * 100f).toInt() else 0
                )
            }
            .sortedByDescending { it.totalSessions }

        val bestPreset = presetBreakdowns
            .filter { it.totalSessions > 0 }
            .maxWithOrNull(compareBy<PresetPerformance> { it.completionRatePercent }.thenBy { it.totalMinutes })

        // Project Breakdown
        val projectMap = allProjects.associateBy { it.id }
        val projectBreakdowns = workSessions
            .filter { it.projectId != null }
            .groupBy { it.projectId!! }
            .mapNotNull { (projectId, list) ->
                val proj = projectMap[projectId] ?: return@mapNotNull null
                ProjectFocusBreakdown(
                    projectId = projectId,
                    projectName = proj.name,
                    colorHex = proj.colorHex,
                    sessionCount = list.size,
                    completedCount = list.count { it.isCompleted },
                    totalMinutes = list.sumOf { it.elapsedDurationSec } / 60
                )
            }
            .sortedByDescending { it.totalMinutes }

        // Task Breakdown
        val taskMap = allTasks.associateBy { it.id }
        val taskBreakdowns = workSessions
            .filter { it.taskId != null }
            .groupBy { it.taskId!! }
            .mapNotNull { (taskId, list) ->
                val task = taskMap[taskId] ?: return@mapNotNull null
                TaskFocusBreakdown(
                    taskId = taskId,
                    taskTitle = task.title,
                    sessionCount = list.size,
                    completedCount = list.count { it.isCompleted },
                    totalMinutes = list.sumOf { it.elapsedDurationSec } / 60
                )
            }
            .sortedByDescending { it.totalMinutes }

        // 7-Day Daily Minutes Chart (always shows trailing 7 days for visual trend continuity)
        val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val dailyMinutes = (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, -offset)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            val end = start + (24 * 60 * 60 * 1000L)
            val label = dayNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
            val mins = allSessions
                .filter { it.sessionType == SessionType.WORK && it.startTime in start until end }
                .sumOf { it.elapsedDurationSec } / 60
            label to mins
        }

        // Task Completion & Overdue Trends
        val completedTasksInRange = allTasks.count {
            it.isCompleted && (cutoffMs == 0L || (it.completedAt ?: it.createdAt) >= cutoffMs)
        }
        val activeTasksCount = allTasks.count { !it.isCompleted }
        val overdueTasksCount = allTasks.count {
            !it.isCompleted && it.dueDate != null && it.dueDate < todayStartMs
        }

        // Habit & Meditation History
        val habitCompletedLogsCount = allHabitLogs.count { it.isCompleted }
        val habitSlipLogsCount = allHabitLogs.count { !it.isCompleted }
        val filteredMeditations = allMeditations.filter { it.timestamp >= cutoffMs }

        // Medication Reminder Log History (explicit Taken / Skipped / Missed counts only)
        val medMap = allMedicines.associateBy { it.id }
        val filteredMedLogs = allMedicineLogs
            .filter { it.timestamp >= cutoffMs }
            .sortedByDescending { it.timestamp }
        val recentMedSummaries = filteredMedLogs.take(8).map { log ->
            MedicineLogSummary(
                id = log.id,
                medicineName = medMap[log.medicineId]?.name ?: "Medication #${log.medicineId}",
                scheduledTime = log.scheduledTime,
                action = log.action,
                timestamp = log.timestamp,
                notes = log.notes
            )
        }

        return InsightsReport(
            timeframe = timeframe,
            totalFocusSec = totalFocusSec,
            plannedFocusSec = plannedFocusSec,
            actualVsPlannedPercent = actualVsPlannedPercent,
            completedCount = completedCount,
            interruptedCount = interruptedCount,
            completionRatePercent = completionRatePercent,
            deepWorkThresholdMinutes = deepWorkThresholdMinutes,
            deepWorkSessionCount = deepWorkSessions.size,
            deepWorkMinutes = deepWorkMinutes,
            deepWorkSharePercent = deepWorkSharePercent,
            presetBreakdowns = presetBreakdowns,
            bestPreset = bestPreset,
            projectBreakdowns = projectBreakdowns,
            taskBreakdowns = taskBreakdowns,
            dailyMinutesLast7Days = dailyMinutes,
            completedTasksInRange = completedTasksInRange,
            activeTasksCount = activeTasksCount,
            overdueTasksCount = overdueTasksCount,
            totalTasksCount = allTasks.size,
            totalHabitsCount = allHabits.size,
            habitCompletedLogsCount = habitCompletedLogsCount,
            habitSlipLogsCount = habitSlipLogsCount,
            meditationCount = filteredMeditations.size,
            meditationMinutes = filteredMeditations.sumOf { it.durationMinutes },
            recentMeditations = filteredMeditations.sortedByDescending { it.timestamp }.take(5),
            medTakenCount = filteredMedLogs.count { it.action == DoseAction.TAKEN },
            medSkippedCount = filteredMedLogs.count { it.action == DoseAction.SKIPPED },
            medMissedCount = filteredMedLogs.count { it.action == DoseAction.MISSED },
            recentMedicineLogs = recentMedSummaries
        )
    }

    fun buildProjectAnalytics(
        projectId: Long,
        allSessions: List<FocusSession>,
        allTasks: List<Task>,
        deepWorkThresholdMinutes: Int
    ): ProjectWorkspaceAnalytics {
        val projectTasks = allTasks.filter { it.projectId == projectId }
        val workSessions = allSessions
            .filter { it.projectId == projectId && it.sessionType == SessionType.WORK }
            .sortedByDescending { it.startTime }

        val completed = workSessions.count { it.isCompleted }
        val interrupted = workSessions.count { it.isInterrupted }
        val totalOutcomes = completed + interrupted
        val rate = if (totalOutcomes > 0) ((completed.toFloat() / totalOutcomes.toFloat()) * 100f).toInt() else 0
        val thresholdSec = deepWorkThresholdMinutes.coerceAtLeast(1) * 60
        val deepSessions = workSessions.filter { it.elapsedDurationSec >= thresholdSec }

        return ProjectWorkspaceAnalytics(
            totalFocusMinutes = workSessions.sumOf { it.elapsedDurationSec } / 60,
            totalSessions = workSessions.size,
            completedSessions = completed,
            interruptedSessions = interrupted,
            completionRatePercent = rate,
            deepWorkSessions = deepSessions.size,
            deepWorkMinutes = deepSessions.sumOf { it.elapsedDurationSec } / 60,
            completedTasks = projectTasks.count { it.isCompleted },
            totalTasks = projectTasks.size,
            recentSessions = workSessions.take(15)
        )
    }

    fun normalizePresetLabel(session: FocusSession): String {
        val raw = session.presetType.trim()
        if (raw == "25/5" || raw == "50/10") return raw
        return when (session.targetDurationSec) {
            25 * 60 -> "25/5"
            50 * 60 -> "50/10"
            else -> if (raw.isNotBlank() && raw != "CUSTOM") raw else "${session.targetDurationSec / 60}m"
        }
    }
}
