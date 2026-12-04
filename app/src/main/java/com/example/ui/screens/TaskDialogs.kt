package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.Priority
import com.example.data.model.Project
import com.example.data.model.RecurrenceRule
import com.example.data.model.Task
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Dialog for creating or editing a [Task], including project link, due date preset,
 * tags, priority, estimated pomodoros, and Daily / Weekly / Custom-interval recurrence rules.
 */
@Composable
fun TaskEditorDialog(
    existingTask: Task? = null,
    projects: List<Project>,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        desc: String,
        priority: Priority,
        dueDate: Long?,
        projectId: Long?,
        pomos: Int,
        tags: String,
        recurrenceType: RecurrenceRule,
        recurrenceInterval: Int
    ) -> Unit
) {
    var title by remember { mutableStateOf(existingTask?.title ?: "") }
    var desc by remember { mutableStateOf(existingTask?.description ?: "") }
    var priority by remember { mutableStateOf(existingTask?.priority ?: Priority.MEDIUM) }
    var selectedProjectId by remember { mutableStateOf(existingTask?.projectId) }
    var dueDate by remember { mutableStateOf(existingTask?.dueDate) }
    var estimatedPomos by remember { mutableStateOf((existingTask?.estimatedPomodoros ?: 1).toString()) }
    var tags by remember { mutableStateOf(existingTask?.tags ?: "") }
    var recurrenceType by remember { mutableStateOf(existingTask?.recurrenceType ?: RecurrenceRule.NONE) }
    var recurrenceIntervalStr by remember { mutableStateOf((existingTask?.recurrenceInterval ?: 1).toString()) }

    val dateFormatter = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existingTask == null) "New Focus Task" else "Edit Task") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_task_title")
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = estimatedPomos,
                        onValueChange = { estimatedPomos = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Est. Pomos") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        label = { Text("Tags (comma sep)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }

                // Due Date Presets
                Text(
                    text = "Due Date: ${dueDate?.let { dateFormatter.format(Date(it)) } ?: "None"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondaryDark
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DueChip("None", selected = dueDate == null) { dueDate = null }
                    DueChip("Today", selected = false) { dueDate = endOfOffsetDay(0) }
                    DueChip("Tomorrow", selected = false) { dueDate = endOfOffsetDay(1) }
                    DueChip("+3 Days", selected = false) { dueDate = endOfOffsetDay(3) }
                    DueChip("+1 Week", selected = false) { dueDate = endOfOffsetDay(7) }
                }

                // Priority picker
                Text("Priority:", style = MaterialTheme.typography.labelSmall, color = TextSecondaryDark)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Priority.values().forEach { p ->
                        val isSelected = priority == p
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) AccentBlue else SurfaceCard,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { priority = p }
                        ) {
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) DeepNavyBackground else TextSecondaryDark,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Recurrence Picker (None, Daily, Weekly, Custom interval)
                Text("Recurrence:", style = MaterialTheme.typography.labelSmall, color = TextSecondaryDark)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RecurrenceRule.values().forEach { rule ->
                        val isSelected = recurrenceType == rule
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) AccentTeal else SurfaceCard,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { recurrenceType = rule }
                        ) {
                            Text(
                                text = rule.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) DeepNavyBackground else TextSecondaryDark,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (recurrenceType == RecurrenceRule.CUSTOM) {
                    OutlinedTextField(
                        value = recurrenceIntervalStr,
                        onValueChange = { recurrenceIntervalStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Repeat every N days") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_recurrence_interval")
                    )
                }

                // Project Assignment
                if (projects.isNotEmpty()) {
                    Text("Project:", style = MaterialTheme.typography.labelSmall, color = TextSecondaryDark)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DueChip("No Project", selected = selectedProjectId == null) {
                            selectedProjectId = null
                        }
                        projects.forEach { proj ->
                            DueChip(proj.name, selected = selectedProjectId == proj.id) {
                                selectedProjectId = proj.id
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        val interval = when (recurrenceType) {
                            RecurrenceRule.DAILY -> 1
                            RecurrenceRule.WEEKLY -> 7
                            RecurrenceRule.CUSTOM -> (recurrenceIntervalStr.toIntOrNull() ?: 2).coerceAtLeast(1)
                            RecurrenceRule.NONE -> 1
                        }
                        onConfirm(
                            title,
                            desc,
                            priority,
                            dueDate,
                            selectedProjectId,
                            (estimatedPomos.toIntOrNull() ?: 1).coerceAtLeast(1),
                            tags,
                            recurrenceType,
                            interval
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                modifier = Modifier.testTag("btn_confirm_add_task")
            ) {
                Text(if (existingTask == null) "Add Task" else "Save Task", color = DeepNavyBackground)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = SurfaceNavy
    )
}

@Composable
private fun DueChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentBlue else SurfaceCard)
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

private fun endOfOffsetDay(daysOffset: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, daysOffset)
    set(Calendar.HOUR_OF_DAY, 23)
    set(Calendar.MINUTE, 59)
    set(Calendar.SECOND, 59)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
fun AddProjectDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, desc: String, colorHex: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Project Workspace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_project_name")
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Short Description") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name, desc, "#38BDF8")
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                modifier = Modifier.testTag("btn_confirm_add_project")
            ) {
                Text("Create Project", color = DeepNavyBackground)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = SurfaceNavy
    )
}
