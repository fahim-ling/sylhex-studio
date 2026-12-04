package com.example.engine

import com.example.data.model.FocusSession
import com.example.data.model.Priority
import com.example.data.model.Project
import com.example.data.model.SessionType
import com.example.data.model.Task
import java.util.Calendar

/**
 * Time-of-day productivity bucket used by SYLHEX AI's deterministic pattern engine.
 */
enum class TimeWindow(val label: String, val rangeText: String) {
    MORNING("Morning", "05:00 – 12:00"),
    AFTERNOON("Afternoon", "12:00 – 17:00"),
    EVENING("Evening", "17:00 – 21:00"),
    NIGHT("Night", "21:00 – 05:00")
}

data class TimeWindowStat(
    val window: TimeWindow,
    val sessionCount: Int,
    val completedCount: Int,
    val totalMinutes: Int,
    val completionRatePercent: Int
)

/**
 * Complete deterministic coaching report produced 100% on-device with zero network calls.
 * Enforces an honest sparse-data guard whenever fewer than [MIN_SAMPLE_SIZE] WORK sessions exist.
 */
data class SylhexAiReport(
    val sampleSize: Int,
    val hasEnoughData: Boolean,
    val sessionsNeeded: Int,
    val bestTimeWindow: TimeWindowStat?,
    val preset25Stats: PresetPerformance?,
    val preset50Stats: PresetPerformance?,
    val avgInterruptionMinuteOffset: Int?,
    val interruptedSampleSize: Int,
    val topProjectName: String?,
    val topProjectMinutes: Int,
    val topProjectSessions: Int,
    val suggestedPresetLabel: String,
    val suggestedWorkMinutes: Int,
    val suggestedShortBreakMinutes: Int,
    val suggestedLongBreakMinutes: Int,
    val suggestedRounds: Int,
    val suggestedPresetRationale: String,
    val suggestedIntention: String,
    val suggestedTaskId: Long?,
    val suggestedProjectId: Long?
)

/**
 * SYLHEX AI — Zero-Cloud On-Device Deterministic Focus Coach.
 *
 * Why this design exists:
 * - Zero network calls, zero third-party SDKs, zero cloud LLM telemetry.
 * - Strictly isolated from medication, habit, meditation, and prayer logs.
 * - Enforces an honest sparse-data guard (`n < 5`) instead of fabricating focus insights.
 *
 * Live UI behavior:
 * - Launched from the top-right Sparkle icon on the Focus header bar.
 * - Computes best time-of-day window, preset comparison (`25/5` vs `50/10`), average
 *   interruption minute offset, top project, and 1-tap preset/intention actions.
 */
object AiCoachService {

    const val MIN_SAMPLE_SIZE = 5

    fun analyzePatterns(
        allSessions: List<FocusSession>,
        activeTasks: List<Task>,
        activeProjects: List<Project>
    ): SylhexAiReport {
        val workSessions = allSessions.filter { it.sessionType == SessionType.WORK }
        val sampleSize = workSessions.size
        val hasEnoughData = sampleSize >= MIN_SAMPLE_SIZE
        val sessionsNeeded = (MIN_SAMPLE_SIZE - sampleSize).coerceAtLeast(0)

        // Suggested starter/next intention from active tasks or active project nextStep
        val priorityTask = activeTasks
            .sortedWith(
                compareByDescending<Task> {
                    when (it.priority) {
                        Priority.URGENT -> 4
                        Priority.HIGH -> 3
                        Priority.MEDIUM -> 2
                        Priority.LOW -> 1
                    }
                }.thenBy { it.dueDate ?: Long.MAX_VALUE }
            )
            .firstOrNull()

        val projectWithNextStep = activeProjects.firstOrNull { it.nextStep.isNotBlank() }
        val suggestedIntention = when {
            priorityTask != null -> priorityTask.title
            projectWithNextStep != null -> projectWithNextStep.nextStep
            activeProjects.isNotEmpty() -> "Advance ${activeProjects.first().name}"
            else -> "Complete one distraction-free block"
        }

        if (!hasEnoughData) {
            return SylhexAiReport(
                sampleSize = sampleSize,
                hasEnoughData = false,
                sessionsNeeded = sessionsNeeded,
                bestTimeWindow = null,
                preset25Stats = null,
                preset50Stats = null,
                avgInterruptionMinuteOffset = null,
                interruptedSampleSize = 0,
                topProjectName = null,
                topProjectMinutes = 0,
                topProjectSessions = 0,
                suggestedPresetLabel = "25/5 Standard",
                suggestedWorkMinutes = 25,
                suggestedShortBreakMinutes = 5,
                suggestedLongBreakMinutes = 15,
                suggestedRounds = 4,
                suggestedPresetRationale = "Starter cadence while building baseline history (complete $sessionsNeeded more session${if (sessionsNeeded == 1) "" else "s"} for deterministic coaching).",
                suggestedIntention = suggestedIntention,
                suggestedTaskId = priorityTask?.id,
                suggestedProjectId = priorityTask?.projectId ?: projectWithNextStep?.id ?: activeProjects.firstOrNull()?.id
            )
        }

        // 1. Best time-of-day window with explicit sample size
        val cal = Calendar.getInstance()
        val windowStats = workSessions.groupBy { session ->
            cal.timeInMillis = session.startTime
            when (cal.get(Calendar.HOUR_OF_DAY)) {
                in 5..11 -> TimeWindow.MORNING
                in 12..16 -> TimeWindow.AFTERNOON
                in 17..20 -> TimeWindow.EVENING
                else -> TimeWindow.NIGHT
            }
        }.map { (window, list) ->
            val comp = list.count { it.isCompleted }
            val total = comp + list.count { it.isInterrupted }
            val rate = if (total > 0) ((comp.toFloat() / total) * 100f).toInt() else 0
            TimeWindowStat(
                window = window,
                sessionCount = list.size,
                completedCount = comp,
                totalMinutes = list.sumOf { it.elapsedDurationSec } / 60,
                completionRatePercent = rate
            )
        }
        val bestWindow = windowStats.maxWithOrNull(
            compareBy<TimeWindowStat> { it.completionRatePercent }
                .thenBy { it.completedCount }
                .thenBy { it.totalMinutes }
        )

        // 2. Preset comparison: 25/5 vs 50/10
        val p25List = workSessions.filter { InsightsCalculator.normalizePresetLabel(it) == "25/5" }
        val p50List = workSessions.filter { InsightsCalculator.normalizePresetLabel(it) == "50/10" }
        val preset25Stats = buildPresetStat("25/5", p25List)
        val preset50Stats = buildPresetStat("50/10", p50List)

        // 3. Average interruption minute offset (when interruptions actually exist)
        val interruptedOffsets = workSessions
            .filter { it.isInterrupted }
            .map { it.interruptionMinuteOffset ?: (it.elapsedDurationSec / 60) }
        val avgInterruptionMin = if (interruptedOffsets.isNotEmpty()) {
            interruptedOffsets.sum() / interruptedOffsets.size
        } else {
            null
        }

        // 4. Top focus project
        val projectMap = activeProjects.associateBy { it.id }
        val topProjEntry = workSessions
            .filter { it.projectId != null && projectMap.containsKey(it.projectId) }
            .groupBy { it.projectId!! }
            .maxByOrNull { (_, list) -> list.sumOf { it.elapsedDurationSec } }
        val topProjectName = topProjEntry?.key?.let { projectMap[it]?.name }
        val topProjectMinutes = topProjEntry?.value?.sumOf { it.elapsedDurationSec }?.div(60) ?: 0
        val topProjectSessions = topProjEntry?.value?.size ?: 0

        // 5. Deterministic Preset Recommendation
        val prefer50 = when {
            preset50Stats != null && preset25Stats != null &&
                preset50Stats.totalSessions >= 2 &&
                preset50Stats.completionRatePercent >= preset25Stats.completionRatePercent -> true
            preset25Stats != null && preset25Stats.totalSessions >= 3 &&
                preset25Stats.completionRatePercent >= 85 &&
                (avgInterruptionMin == null || avgInterruptionMin >= 22) -> true
            else -> false
        }

        val suggestion = if (prefer50) {
            PresetSuggestion(
                label = "50/10 Deep",
                workMin = 50,
                shortMin = 10,
                longMin = 20,
                rounds = 3,
                rationale = if (preset50Stats != null) {
                    "Your 50/10 completion rate is ${preset50Stats.completionRatePercent}% (n = ${preset50Stats.totalSessions}), supporting longer deep-work blocks."
                } else {
                    "High completion consistency (${preset25Stats?.completionRatePercent ?: 0}%) suggests you are ready to step up to 50/10 deep blocks."
                }
            )
        } else {
            PresetSuggestion(
                label = "25/5 Standard",
                workMin = 25,
                shortMin = 5,
                longMin = 15,
                rounds = 4,
                rationale = if (avgInterruptionMin != null && avgInterruptionMin < 25) {
                    "Interruptions average around minute $avgInterruptionMin (n = ${interruptedOffsets.size}); crisp 25/5 sprints protect completion momentum."
                } else {
                    "25/5 sprints sustain high completion reliability across your recorded history (n = $sampleSize)."
                }
            )
        }

        return SylhexAiReport(
            sampleSize = sampleSize,
            hasEnoughData = true,
            sessionsNeeded = 0,
            bestTimeWindow = bestWindow,
            preset25Stats = preset25Stats,
            preset50Stats = preset50Stats,
            avgInterruptionMinuteOffset = avgInterruptionMin,
            interruptedSampleSize = interruptedOffsets.size,
            topProjectName = topProjectName,
            topProjectMinutes = topProjectMinutes,
            topProjectSessions = topProjectSessions,
            suggestedPresetLabel = suggestion.label,
            suggestedWorkMinutes = suggestion.workMin,
            suggestedShortBreakMinutes = suggestion.shortMin,
            suggestedLongBreakMinutes = suggestion.longMin,
            suggestedRounds = suggestion.rounds,
            suggestedPresetRationale = suggestion.rationale,
            suggestedIntention = suggestedIntention,
            suggestedTaskId = priorityTask?.id,
            suggestedProjectId = priorityTask?.projectId ?: projectWithNextStep?.id ?: topProjEntry?.key
        )
    }

    private data class PresetSuggestion(
        val label: String,
        val workMin: Int,
        val shortMin: Int,
        val longMin: Int,
        val rounds: Int,
        val rationale: String
    )

    /**
     * Pure deterministic offline coach for quick tactical Q&A prompts using only non-medical
     * task/project/focus stats. Zero network calls.
     */
    fun consultDeterministicCoach(
        prompt: String,
        report: SylhexAiReport,
        activeTasks: List<Task>
    ): String {
        val p = prompt.lowercase()
        val topTask = activeTasks.firstOrNull()
        return when {
            p.contains("break") || p.contains("task") -> buildString {
                appendLine("On-Device Task Strategy:")
                if (topTask != null) {
                    appendLine("1. Anchor on '${topTask.title}' (${topTask.estimatedPomodoros} est. rounds).")
                } else {
                    appendLine("1. Add one concrete 25-minute deliverable to your Tasks tab.")
                }
                appendLine("2. Commit to the first 5-minute physical step using '${report.suggestedPresetLabel}'.")
                append("3. Park distracting ideas in Project Notes so your active round stays unbroken.")
            }
            p.contains("distract") || p.contains("interrupt") || p.contains("focus") -> buildString {
                appendLine("On-Device Focus Reset:")
                if (report.avgInterruptionMinuteOffset != null) {
                    appendLine("• Historical breaks tend to happen around minute ${report.avgInterruptionMinuteOffset} (n = ${report.interruptedSampleSize}).")
                }
                appendLine("• Enable Focus Shield (Auto DND) in Settings and pair Brown or Pink Noise before starting.")
                append("• Keep active rounds at ${report.suggestedWorkMinutes} minutes to stay inside your completion sweet spot.")
            }
            p.contains("inertia") || p.contains("start") || p.contains("procrastinat") -> buildString {
                appendLine("Overcoming Start Friction:")
                appendLine("• Suggested next intention: \"${report.suggestedIntention}\".")
                if (report.bestTimeWindow != null) {
                    appendLine("• Your strongest window so far is ${report.bestTimeWindow.window.label} (${report.bestTimeWindow.completionRatePercent}% completion, n = ${report.bestTimeWindow.sessionCount}).")
                }
                append("• Tap 'Use Suggested Intention' below to lock it in and start immediately.")
            }
            else -> buildString {
                appendLine("SYLHEX Deterministic Coach (n = ${report.sampleSize} sessions):")
                if (!report.hasEnoughData) {
                    appendLine("• Complete ${report.sessionsNeeded} more focus session(s) to unlock full time-window and preset comparisons.")
                } else {
                    report.bestTimeWindow?.let {
                        appendLine("• Peak window: ${it.window.label} (${it.completionRatePercent}% completion, n = ${it.sessionCount}).")
                    }
                    report.topProjectName?.let {
                        appendLine("• Top project: $it (${report.topProjectMinutes}m across ${report.topProjectSessions} sessions).")
                    }
                }
                append("• Recommended cadence: ${report.suggestedPresetLabel} — \"${report.suggestedIntention}\".")
            }
        }
    }

    private fun buildPresetStat(label: String, list: List<FocusSession>): PresetPerformance? {
        if (list.isEmpty()) return null
        val comp = list.count { it.isCompleted }
        val inter = list.count { it.isInterrupted }
        val total = comp + inter
        return PresetPerformance(
            presetType = label,
            totalSessions = list.size,
            completedCount = comp,
            interruptedCount = inter,
            totalMinutes = list.sumOf { it.elapsedDurationSec } / 60,
            completionRatePercent = if (total > 0) ((comp.toFloat() / total) * 100f).toInt() else 0
        )
    }
}
