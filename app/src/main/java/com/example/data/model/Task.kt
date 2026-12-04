package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Task urgency levels displayed as color-coded priority badges in the Tasks tab and Project Workspace.
 */
enum class Priority { LOW, MEDIUM, HIGH, URGENT }

/**
 * Supported recurrence schedules for tasks.
 * CUSTOM repeats every [Task.recurrenceInterval] days when completed inside an atomic Room transaction.
 */
enum class RecurrenceRule { NONE, DAILY, WEEKLY, CUSTOM }

/**
 * Local-first Task entity stored in the `tasks` table.
 * v2 replaces the single `recurrence` field with `recurrenceType`, `recurrenceInterval`, and `nextDueAt`
 * via explicit MIGRATION_1_2 so recurring completions schedule accurately without data loss.
 */
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long? = null,
    val title: String,
    val description: String = "",
    val priority: Priority = Priority.MEDIUM,
    val dueDate: Long? = null,
    val estimatedPomodoros: Int = 1,
    val completedPomodoros: Int = 0,
    val tags: String = "",
    val isCompleted: Boolean = false,
    val recurrenceType: RecurrenceRule = RecurrenceRule.NONE,
    val recurrenceInterval: Int = 1,
    val nextDueAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)
