package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DoseAction
import com.example.engine.InsightTimeframe
import com.example.engine.InsightsCalculator
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deterministic Analytics & Insights dashboard computed strictly from persisted Room records.
 *
 * Why this design exists:
 * - Zero fabricated metrics or synthetic averages: every count, duration, completion ratio,
 *   deep-work share, and medication status derives directly from Room queries.
 *
 * Live UI behavior:
 * - Supports Daily, Weekly, Monthly, and All-Time filters across Focus, Presets, Projects,
 *   Tasks, Habits/Meditation, and Medication reminder log history.
 * - Adapts to a balanced two-column analytics grid on Medium and Expanded screen sizes.
 */
@Composable
fun InsightsScreen(
    viewModel: MainViewModel,
    widthClass: SylhexWidthClass = SylhexWidthClass.COMPACT,
    modifier: Modifier = Modifier
) {
    val allSessions by viewModel.allSessions.collectAsState()
    val allTasks by viewModel.allTasks.collectAsState()
    val allProjects by viewModel.allProjects.collectAsState()
    val allHabits by viewModel.allHabits.collectAsState()
    val allHabitLogs by viewModel.allHabitLogs.collectAsState()
    val allMeditations by viewModel.allMeditationLogs.collectAsState()
    val allMedicines by viewModel.allMedicines.collectAsState()
    val allMedicineLogs by viewModel.allMedicineLogs.collectAsState()
    val deepWorkThreshold by viewModel.deepWorkThresholdMinutes.collectAsState()

    var timeframe by remember { mutableStateOf(InsightTimeframe.WEEK) }

    val report = remember(
        timeframe,
        allSessions,
        allTasks,
        allProjects,
        allHabits,
        allHabitLogs,
        allMeditations,
        allMedicines,
        allMedicineLogs,
        deepWorkThreshold
    ) {
        InsightsCalculator.buildReport(
            timeframe = timeframe,
            allSessions = allSessions,
            allTasks = allTasks,
            allProjects = allProjects,
            allHabits = allHabits,
            allHabitLogs = allHabitLogs,
            allMeditations = allMeditations,
            allMedicines = allMedicines,
            allMedicineLogs = allMedicineLogs,
            deepWorkThresholdMinutes = deepWorkThreshold
        )
    }

    val totalFocusHours = report.totalFocusSec / 3600
    val totalFocusMins = (report.totalFocusSec % 3600) / 60
    val plannedMins = report.plannedFocusSec / 60
    val actualMins = report.totalFocusSec / 60

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepNavyBackground)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "PRODUCTIVITY & FOCUS ANALYTICS",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = AccentBlue
        )

        // Daily / Weekly / Monthly / All-Time Filter Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InsightTimeframe.values().forEach { tf ->
                val isSel = timeframe == tf
                FilterChip(
                    selected = isSel,
                    onClick = { timeframe = tf },
                    label = { Text(tf.label) },
                    modifier = Modifier.testTag("chip_timeframe_${tf.name.lowercase()}"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentBlue,
                        selectedLabelColor = DeepNavyBackground,
                        containerColor = SurfaceCard,
                        labelColor = TextSecondaryDark
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        borderColor = SurfaceBorder,
                        selectedBorderColor = AccentBlue,
                        enabled = true,
                        selected = isSel
                    )
                )
            }
        }

        // Hero Metric Cards: Total Focus + Completed vs Interrupted
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f).testTag("card_total_focus_time"),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("ACTUAL FOCUS", style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (totalFocusHours > 0) "${totalFocusHours}h ${totalFocusMins}m" else "${totalFocusMins}m",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = AccentBlue
                    )
                    Text(
                        text = "Planned: ${plannedMins}m (${report.actualVsPlannedPercent}%)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = TextSecondaryDark
                    )
                }
            }

            Card(
                modifier = Modifier.weight(1f).testTag("card_completion_ratio"),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("COMPLETION RATIO", style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${report.completedCount} / ${report.completedCount + report.interruptedCount}",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = AccentGreen
                    )
                    Text(
                        text = "${report.completionRatePercent}% • ${report.interruptedCount} interrupted",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (report.interruptedCount > 0) AccentRose else TextSecondaryDark
                    )
                }
            }
        }

        // Group detailed analytics cards into reusable blocks for single vs two-column layouts.
        val deepWorkCard: @Composable () -> Unit = {
        // Configurable Deep-Work Trend Card
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_deep_work_trend"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(18.dp))
                        Text(
                            text = "DEEP-WORK TREND (>= ${report.deepWorkThresholdMinutes}m)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                            color = AccentTeal
                        )
                    }
                    Text(
                        text = "${report.deepWorkSharePercent}% of focus",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = AccentTeal
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Deep-work sessions: ${report.deepWorkSessionCount}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = TextPrimaryDark
                    )
                    Text(
                        text = "${report.deepWorkMinutes}m deep / ${actualMins}m total",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = AccentBlue
                    )
                }
            }
        }
        }

        val chartCard: @Composable () -> Unit = {
        // 7-Day Focus Distribution Chart
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_daily_chart"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(16.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "7-DAY FOCUS ACTIVITY (MINUTES)",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = AccentTeal
                )
                Spacer(modifier = Modifier.height(16.dp))

                val maxMins = (report.dailyMinutesLast7Days.maxOfOrNull { it.second } ?: 60).coerceAtLeast(30)

                Row(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    report.dailyMinutesLast7Days.forEach { (day, mins) ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (mins > 0) "$mins" else "",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = AccentBlue,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val heightFraction = (mins.toFloat() / maxMins.toFloat()).coerceIn(0.05f, 1f)
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .fillMaxHeight(heightFraction)
                                    .background(
                                        color = if (mins > 0) AccentBlue else SurfaceBorder,
                                        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = day,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMutedDark,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
        }

        val presetCard: @Composable () -> Unit = {
        // Preset Effectiveness & Best-Performing Duration
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_preset_performance"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "SESSION DURATION & PRESET PERFORMANCE",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = AccentAmber
                )
                if (report.presetBreakdowns.isEmpty()) {
                    Text("No recorded focus sessions in this timeframe yet.", style = MaterialTheme.typography.bodySmall, color = TextMutedDark)
                } else {
                    report.presetBreakdowns.forEach { p ->
                        val isBest = report.bestPreset?.presetType == p.presetType
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isBest) {
                                    Icon(Icons.Default.Star, contentDescription = "Best preset", tint = AccentAmber, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = "${p.presetType} (${p.totalSessions} sessions)",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (isBest) FontWeight.Bold else FontWeight.Normal,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (isBest) AccentAmber else TextPrimaryDark
                                )
                            }
                            Text(
                                text = "${p.completionRatePercent}% • ${p.totalMinutes}m",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = AccentGreen
                            )
                        }
                    }
                }
            }
        }
        }

        val projectCard: @Composable () -> Unit = {
        // Focus Time by Project
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_project_breakdown"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "SESSIONS & FOCUS BY PROJECT",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = AccentBlue
                )
                if (report.projectBreakdowns.isEmpty()) {
                    Text("Link a Focus session to a Project to track project focus totals.", style = MaterialTheme.typography.bodySmall, color = TextMutedDark)
                } else {
                    report.projectBreakdowns.forEach { proj ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proj.projectName, style = MaterialTheme.typography.bodyMedium, color = TextPrimaryDark)
                                Text(
                                    text = "${proj.sessionCount} session(s) • ${proj.completedCount} completed",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = TextMutedDark
                                )
                            }
                            Text(
                                text = "${proj.totalMinutes}m",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = AccentBlue
                            )
                        }
                    }
                }
            }
        }
        }

        val taskCard: @Composable () -> Unit = {
        // Focus Time by Task
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_task_breakdown"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "SESSIONS & FOCUS BY TASK",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = AccentTeal
                )
                if (report.taskBreakdowns.isEmpty()) {
                    Text("Start Focus from a Task card to attribute focus time per task.", style = MaterialTheme.typography.bodySmall, color = TextMutedDark)
                } else {
                    report.taskBreakdowns.take(6).forEach { tb ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tb.taskTitle, style = MaterialTheme.typography.bodySmall, color = TextPrimaryDark, maxLines = 1)
                                Text(
                                    text = "${tb.sessionCount} session(s) • ${tb.completedCount} completed",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = TextMutedDark
                                )
                            }
                            Text(
                                text = "${tb.totalMinutes}m",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = AccentTeal
                            )
                        }
                    }
                }
            }
        }
        }

        val taskTrendsCard: @Composable () -> Unit = {
        // Task Completion & Overdue Trends
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_task_trends"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                    Text(
                        text = "TASK COMPLETION & OVERDUE TRENDS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = AccentGreen
                    )
                }
                MetricRow("Completed in Selected Period", "${report.completedTasksInRange}", AccentGreen)
                MetricRow("Active Open Tasks", "${report.activeTasksCount} / ${report.totalTasksCount}", AccentBlue)
                MetricRow(
                    "Currently Overdue",
                    "${report.overdueTasksCount}",
                    if (report.overdueTasksCount > 0) AccentRose else TextMutedDark
                )
            }
        }
        }

        val habitMeditationCard: @Composable () -> Unit = {
        // Habit & Meditation History
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_rhythm_history"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                    Text(
                        text = "HABIT & MEDITATION HISTORY",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = AccentAmber
                    )
                }
                MetricRow("Tracked Habits", "${report.totalHabitsCount}", TextPrimaryDark)
                MetricRow("Habit Check-Ins / Slip Resets", "${report.habitCompletedLogsCount} check-ins • ${report.habitSlipLogsCount} resets", AccentAmber)
                MetricRow("Meditation Sessions", "${report.meditationCount} sessions (${report.meditationMinutes}m)", AccentTeal)
                if (report.recentMeditations.isNotEmpty()) {
                    HorizontalDivider(color = SurfaceBorder)
                    report.recentMeditations.take(3).forEach { med ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.SelfImprovement, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(14.dp))
                                Text(
                                    text = med.reflection.ifBlank { "Mindfulness session" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondaryDark,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = "${med.durationMinutes}m",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = AccentTeal
                            )
                        }
                    }
                }
            }
        }
        }

        val medicationHistoryCard: @Composable () -> Unit = {
        // Medication Reminder Log History (honest explicit logs only)
        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_medicine_history"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Medication, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(16.dp))
                    Text(
                        text = "MEDICATION REMINDER LOG HISTORY",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = AccentBlue
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Taken: ${report.medTakenCount}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = AccentGreen
                    )
                    Text(
                        "Skipped: ${report.medSkippedCount}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = AccentAmber
                    )
                    Text(
                        "Missed: ${report.medMissedCount}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = if (report.medMissedCount > 0) AccentRose else TextMutedDark
                    )
                }
                if (report.recentMedicineLogs.isEmpty()) {
                    Text(
                        text = "No dose logs recorded in this timeframe. Only explicitly logged Taken, Skipped, or Missed events appear here.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMutedDark
                    )
                } else {
                    HorizontalDivider(color = SurfaceBorder)
                    val sdf = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                    report.recentMedicineLogs.forEach { log ->
                        val color = when (log.action) {
                            DoseAction.TAKEN -> AccentGreen
                            DoseAction.SKIPPED -> AccentAmber
                            DoseAction.MISSED -> AccentRose
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(log.medicineName, style = MaterialTheme.typography.bodySmall, color = TextPrimaryDark)
                                Text(
                                    text = "${log.scheduledTime} • ${sdf.format(Date(log.timestamp))}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = TextMutedDark
                                )
                            }
                            Text(
                                text = log.action.name,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = color
                            )
                        }
                    }
                }
            }
        }
        } // end medicationHistoryCard

        if (widthClass == SylhexWidthClass.COMPACT) {
            deepWorkCard()
            chartCard()
            presetCard()
            projectCard()
            taskCard()
            taskTrendsCard()
            habitMeditationCard()
            medicationHistoryCard()
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    deepWorkCard()
                    chartCard()
                    presetCard()
                    taskTrendsCard()
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    projectCard()
                    taskCard()
                    habitMeditationCard()
                    medicationHistoryCard()
                }
            }
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor
        )
    }
}
