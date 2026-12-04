package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.HabitType
import com.example.data.model.Medicine
import com.example.engine.PrayerTimeCalculator
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Dialogs for RhythmScreen: Habit creation, Check-in, Compassionate Slip/Reset,
 * Habit History viewer, Prayer Location Picker, and Medication Add/Edit with Start/End dates.
 */
@Composable
fun AddHabitDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, type: HabitType, notes: String, triggerNotes: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(HabitType.BUILD) }
    var triggers by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Track New Habit / Recovery") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Habit or Goal Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_habit_title")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == HabitType.BUILD,
                        onClick = { type = HabitType.BUILD },
                        label = { Text("Build Good Habit") }
                    )
                    FilterChip(
                        selected = type == HabitType.QUIT_RECOVERY,
                        onClick = { type = HabitType.QUIT_RECOVERY },
                        label = { Text("Quit / Recovery") }
                    )
                }
                OutlinedTextField(
                    value = triggers,
                    onValueChange = { triggers = it },
                    label = { Text("Known Triggers / Reflection") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onConfirm(title, type, "", triggers) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                modifier = Modifier.testTag("btn_confirm_add_habit")
            ) {
                Text("Create Habit", color = DeepNavyBackground)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = SurfaceNavy
    )
}

@Composable
fun HabitCheckInDialog(
    habit: Habit,
    isSlipReset: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (notes: String, craving: Int) -> Unit
) {
    var notes by remember { mutableStateOf("") }
    var craving by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isSlipReset) "Reflect & Reset: ${habit.title}"
                else "Daily Check-in: ${habit.title}"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isSlipReset) {
                        "Your past history and best streak (${habit.bestStreak} days) stay safely preserved. Log what happened so you can move forward gently."
                    } else {
                        "Great job showing up today. Any reflection notes?"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryDark
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    placeholder = { Text(if (isSlipReset) "What triggered this moment?" else "Optional daily note...") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (habit.habitType == HabitType.QUIT_RECOVERY || isSlipReset) {
                    Text("Craving / Stress intensity (0 = none, 5 = high):", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0..5).forEach { i ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (craving == i) AccentAmber else SurfaceCard)
                                    .clickable { craving = i }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("$i", color = if (craving == i) DeepNavyBackground else TextPrimaryDark)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(notes, craving) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSlipReset) AccentAmber else AccentTeal
                )
            ) {
                Text(
                    if (isSlipReset) "Log & Reset Streak" else "Complete Check-in",
                    color = DeepNavyBackground
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = SurfaceNavy
    )
}

@Composable
fun HabitHistoryDialog(
    habit: Habit,
    logs: List<HabitLog>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("History: ${habit.title}") },
        text = {
            if (logs.isEmpty()) {
                Text("No check-in history logged yet.", color = TextMutedDark)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(logs, key = { it.id }) { log ->
                        Surface(
                            color = SurfaceCard,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = log.dateStr,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TextPrimaryDark
                                    )
                                    Text(
                                        text = if (log.isCompleted) "Completed" else "Reset / Slip",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (log.isCompleted) AccentGreen else AccentAmber
                                    )
                                }
                                if (log.cravingIntensity > 0) {
                                    Text(
                                        text = "Craving intensity: ${log.cravingIntensity}/5",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondaryDark
                                    )
                                }
                                if (log.notes.isNotBlank()) {
                                    Text(
                                        text = log.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondaryDark
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        containerColor = SurfaceNavy
    )
}

@Composable
fun LocationPickerDialog(
    currentCity: String,
    onDismiss: () -> Unit,
    onSelect: (city: String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Prayer Location") },
        text = {
            LazyColumn(modifier = Modifier.height(300.dp)) {
                items(PrayerTimeCalculator.POPULAR_CITIES) { city ->
                    val isSel = city.name == currentCity
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(city.name) }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${city.name}, ${city.country}",
                            color = if (isSel) AccentAmber else TextPrimaryDark,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                        )
                        if (isSel) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = AccentAmber)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = SurfaceNavy
    )
}

@Composable
fun MedicineEditorDialog(
    existing: Medicine? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        dose: String,
        notes: String,
        times: String,
        startDate: Long,
        endDate: Long?,
        isActive: Boolean,
        supply: Int?,
        thresh: Int?
    ) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var dose by remember { mutableStateOf(existing?.dosageInstructions ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var times by remember { mutableStateOf(existing?.reminderTimes ?: "08:00") }
    var startDate by remember { mutableStateOf(existing?.startDate ?: System.currentTimeMillis()) }
    var endDate by remember { mutableStateOf(existing?.endDate) }
    var isActive by remember { mutableStateOf(existing?.isActive ?: true) }
    var supply by remember { mutableStateOf(existing?.remainingSupply?.toString() ?: "") }
    var threshold by remember { mutableStateOf(existing?.refillThreshold?.toString() ?: "") }

    val fmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Medication Reminder" else "Edit Medication") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Medication Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_medicine_name")
                )
                OutlinedTextField(
                    value = dose,
                    onValueChange = { dose = it },
                    label = { Text("Dosage (e.g. 1 Tablet / 10mg) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = times,
                    onValueChange = { times = it },
                    label = { Text("Reminder Times (HH:mm, comma sep)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Start Date Presets
                Text("Start Date: ${fmt.format(Date(startDate))}", style = MaterialTheme.typography.labelSmall, color = TextSecondaryDark)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DateChoiceChip("Today") { startDate = offsetDaysMs(0) }
                    DateChoiceChip("Tomorrow") { startDate = offsetDaysMs(1) }
                    DateChoiceChip("+3 Days") { startDate = offsetDaysMs(3) }
                }

                // Optional End Date Presets
                Text(
                    text = "End Date: ${endDate?.let { fmt.format(Date(it)) } ?: "Ongoing (No End Date)"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondaryDark
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DateChoiceChip("Ongoing", selected = endDate == null) { endDate = null }
                    DateChoiceChip("7 Days") { endDate = offsetDaysMs(7, baseMs = startDate) }
                    DateChoiceChip("14 Days") { endDate = offsetDaysMs(14, baseMs = startDate) }
                    DateChoiceChip("30 Days") { endDate = offsetDaysMs(30, baseMs = startDate) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = supply,
                        onValueChange = { supply = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Supply") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = threshold,
                        onValueChange = { threshold = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Refill Alert") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Schedule Active", style = MaterialTheme.typography.bodySmall, color = TextPrimaryDark)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && dose.isNotBlank()) {
                        onConfirm(
                            name,
                            dose,
                            notes,
                            times,
                            startDate,
                            endDate,
                            isActive,
                            supply.toIntOrNull(),
                            threshold.toIntOrNull()
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                modifier = Modifier.testTag("btn_confirm_add_medicine")
            ) {
                Text("Save Reminder", color = DeepNavyBackground)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = SurfaceNavy
    )
}

@Composable
private fun DateChoiceChip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentAmber else SurfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) DeepNavyBackground else TextSecondaryDark
        )
    }
}

private fun offsetDaysMs(days: Int, baseMs: Long = System.currentTimeMillis()): Long {
    return Calendar.getInstance().apply {
        timeInMillis = baseMs
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis
}
