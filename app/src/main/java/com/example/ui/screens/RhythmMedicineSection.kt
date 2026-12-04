package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.DoseAction
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import com.example.service.AlarmScheduler
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val GRACE_WINDOW_MS = 60L * 60L * 1000L // 60 minutes deterministic grace window

/**
 * Deterministic evaluation of a single scheduled medication dose slot for today.
 */
sealed class TodayDoseStatus {
    data class Logged(val action: DoseAction) : TodayDoseStatus()
    object MissedPastGrace : TodayDoseStatus()
    object DueOrUpcoming : TodayDoseStatus()
}

data class MedicineSlotEvaluation(
    val timeStr: String,
    val status: TodayDoseStatus
)

/**
 * Medication Tracker tab displaying Active and Paused schedules, start/end date windows,
 * deterministic Taken / Skipped / Missed-dose states, and honest adherence counts.
 */
@Composable
fun MedicationTabContent(viewModel: MainViewModel) {
    val allMedicines by viewModel.allMedicines.collectAsState()
    val allLogs by viewModel.allMedicineLogs.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingMedicine by remember { mutableStateOf<Medicine?>(null) }

    val nowMs = remember { System.currentTimeMillis() }
    val todayPrefix = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(nowMs)) }
    val dateFmt = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    val todayEvaluations = remember(allMedicines, allLogs, todayPrefix) {
        allMedicines.associate { med ->
            med.id to evaluateTodaySlots(med, allLogs, todayPrefix, nowMs)
        }
    }

    val takenCount = todayEvaluations.values.flatten().count {
        it.status is TodayDoseStatus.Logged && it.status.action == DoseAction.TAKEN
    }
    val skippedCount = todayEvaluations.values.flatten().count {
        it.status is TodayDoseStatus.Logged && it.status.action == DoseAction.SKIPPED
    }
    val missedCount = todayEvaluations.values.flatten().count {
        it.status is TodayDoseStatus.MissedPastGrace ||
            (it.status is TodayDoseStatus.Logged && it.status.action == DoseAction.MISSED)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DAILY MEDICATION & REMINDERS",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = AccentAmber
            )
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("btn_add_medicine")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeepNavyBackground)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Medicine", style = MaterialTheme.typography.labelSmall, color = DeepNavyBackground)
            }
        }

        // Honest Today Summary Card (never claims unlogged doses prove adherence)
        if (allMedicines.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(12.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    AdherenceStat("Taken", takenCount, AccentGreen)
                    AdherenceStat("Skipped", skippedCount, TextSecondaryDark)
                    AdherenceStat("Missed", missedCount, if (missedCount > 0) AccentRose else TextMutedDark)
                }
            }
        }

        if (allMedicines.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No medications logged.\nKeep your personal medication schedule private & local.",
                    color = TextMutedDark,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(allMedicines, key = { it.id }) { med ->
                    val slots = todayEvaluations[med.id].orEmpty()
                    val isWithinDateWindow = nowMs >= AlarmScheduler.startOfDayMs(med.startDate) &&
                        (med.endDate == null || nowMs <= AlarmScheduler.endOfDayMs(med.endDate))

                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("medicine_card_${med.id}"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (med.isActive) SurfaceCard else SurfaceNavy
                        ),
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = med.name,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (med.isActive) TextPrimaryDark else TextMutedDark
                                        )
                                        Surface(
                                            color = if (med.isActive) AccentGreen.copy(alpha = 0.2f) else TextMutedDark.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = if (med.isActive) "ACTIVE" else "PAUSED",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (med.isActive) AccentGreen else TextMutedDark,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${med.dosageInstructions} • ${med.reminderTimes}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondaryDark
                                    )
                                    val windowText = if (med.endDate != null) {
                                        "Window: ${dateFmt.format(Date(med.startDate))} – ${dateFmt.format(Date(med.endDate))}"
                                    } else {
                                        "Started: ${dateFmt.format(Date(med.startDate))} (Ongoing)"
                                    }
                                    Text(
                                        text = windowText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMutedDark
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = med.isActive,
                                        onCheckedChange = { viewModel.toggleMedicineActive(med) },
                                        modifier = Modifier.testTag("switch_medicine_active_${med.id}")
                                    )
                                    IconButton(
                                        onClick = { editingMedicine = med },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit ${med.name}", tint = TextSecondaryDark, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteMedicine(med) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${med.name}", tint = TextMutedDark, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            if (med.remainingSupply != null) {
                                val isLow = med.refillThreshold != null && med.remainingSupply <= med.refillThreshold
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Supply remaining: ${med.remainingSupply} ${if (isLow) "(Refill Alert!)" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isLow) AccentRose else TextMutedDark
                                )
                            }

                            if (med.isActive && isWithinDateWindow && slots.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    slots.forEach { slot ->
                                        DoseSlotRow(
                                            medicine = med,
                                            slot = slot,
                                            onLog = { action -> viewModel.logDose(med, action, slot.timeStr) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        MedicineEditorDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, dose, notes, times, start, end, active, supply, thresh ->
                viewModel.saveMedicine(
                    name = name,
                    dosage = dose,
                    notes = notes,
                    reminderTimes = times,
                    startDate = start,
                    endDate = end,
                    isActive = active,
                    supply = supply,
                    refillThreshold = thresh
                )
                showAddDialog = false
            }
        )
    }

    editingMedicine?.let { med ->
        MedicineEditorDialog(
            existing = med,
            onDismiss = { editingMedicine = null },
            onConfirm = { name, dose, notes, times, start, end, active, supply, thresh ->
                viewModel.saveMedicine(
                    existingId = med.id,
                    name = name,
                    dosage = dose,
                    notes = notes,
                    reminderTimes = times,
                    daysOfWeek = med.daysOfWeek,
                    startDate = start,
                    endDate = end,
                    isActive = active,
                    supply = supply,
                    refillThreshold = thresh
                )
                editingMedicine = null
            }
        )
    }
}

@Composable
private fun DoseSlotRow(
    medicine: Medicine,
    slot: MedicineSlotEvaluation,
    onLog: (DoseAction) -> Unit
) {
    Surface(
        color = DeepNavyBackground,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Slot ${slot.timeStr}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = TextPrimaryDark
                )
                when (val s = slot.status) {
                    is TodayDoseStatus.Logged -> {
                        val color = when (s.action) {
                            DoseAction.TAKEN -> AccentGreen
                            DoseAction.SKIPPED -> TextSecondaryDark
                            DoseAction.MISSED -> AccentRose
                        }
                        Text(
                            text = "Logged: ${s.action.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = color
                        )
                    }
                    TodayDoseStatus.MissedPastGrace -> {
                        Text(
                            text = "Missed (unlogged past 60m grace window)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentRose
                        )
                    }
                    TodayDoseStatus.DueOrUpcoming -> {
                        Text(
                            text = "Scheduled today",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentAmber
                        )
                    }
                }
            }

            if (slot.status !is TodayDoseStatus.Logged) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onLog(DoseAction.TAKEN) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_dose_taken_${medicine.id}")
                    ) {
                        Text(
                            text = if (slot.status == TodayDoseStatus.MissedPastGrace) "Take Late" else "Take",
                            style = MaterialTheme.typography.labelSmall,
                            color = DeepNavyBackground
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onLog(
                                if (slot.status == TodayDoseStatus.MissedPastGrace) DoseAction.MISSED else DoseAction.SKIPPED
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (slot.status == TodayDoseStatus.MissedPastGrace) "Mark Missed" else "Skip",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondaryDark
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdherenceStat(label: String, count: Int, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "$count",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = color
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
    }
}

fun evaluateTodaySlots(
    medicine: Medicine,
    allLogs: List<MedicineLog>,
    todayPrefix: String,
    nowMs: Long
): List<MedicineSlotEvaluation> {
    if (!medicine.isActive) return emptyList()
    if (nowMs < AlarmScheduler.startOfDayMs(medicine.startDate)) return emptyList()
    if (medicine.endDate != null && nowMs > AlarmScheduler.endOfDayMs(medicine.endDate)) return emptyList()

    val times = medicine.reminderTimes.split(",")
        .map { it.trim() }
        .filter { it.matches(Regex("\\d{1,2}:\\d{2}")) }
        .ifEmpty { listOf("08:00") }

    val todayLogs = allLogs.filter { it.medicineId == medicine.id && it.scheduledTime.startsWith(todayPrefix) }

    return times.map { timeStr ->
        val padded = timeStr.padStart(5, '0')
        val matchedLog = todayLogs.firstOrNull {
            it.scheduledTime == "$todayPrefix $timeStr" || it.scheduledTime == "$todayPrefix $padded"
        }
        val status = if (matchedLog != null) {
            TodayDoseStatus.Logged(matchedLog.action)
        } else {
            val scheduledMs = parseTodaySlotMs(timeStr, nowMs)
            if (scheduledMs != null && nowMs > scheduledMs + GRACE_WINDOW_MS) {
                TodayDoseStatus.MissedPastGrace
            } else {
                TodayDoseStatus.DueOrUpcoming
            }
        }
        MedicineSlotEvaluation(timeStr = timeStr, status = status)
    }
}

private fun parseTodaySlotMs(hhMm: String, nowMs: Long): Long? {
    val parts = hhMm.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
    return Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, h)
        set(Calendar.MINUTE, m)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
