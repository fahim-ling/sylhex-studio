package com.example.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.RecurrenceRule
import com.example.data.model.Task
import kotlinx.coroutines.flow.Flow
import java.util.Calendar

/**
 * Room DAO for [Task] persistence.
 * Includes an atomic `@Transaction` method for completing recurring tasks so rapid double-taps
 * cannot spawn duplicate next occurrences.
 */
@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, priority DESC, createdAt DESC")
    fun getAllTasks(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 ORDER BY priority DESC, createdAt DESC")
    fun getActiveTasks(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE projectId = :projectId ORDER BY isCompleted ASC, priority DESC, createdAt DESC")
    fun getTasksByProject(projectId: Long): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getTaskById(id: Long): Task?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: Task): Long

    @Update
    suspend fun updateTask(task: Task)

    @Delete
    suspend fun deleteTask(task: Task)

    @Query("UPDATE tasks SET completedPomodoros = completedPomodoros + 1 WHERE id = :taskId")
    suspend fun incrementPomodoros(taskId: Long)

    @Query("SELECT * FROM tasks")
    suspend fun getAllTasksSync(): List<Task>

    /**
     * Atomically toggles task completion and, when completing a recurring task, inserts at most
     * one next occurrence. Guarded by SQLite transaction isolation so rapid UI taps are safe.
     */
    @Transaction
    suspend fun toggleCompletionAtomically(taskId: Long, nowMs: Long = System.currentTimeMillis()): Long? {
        val current = getTaskById(taskId) ?: return null
        if (current.isCompleted) {
            // Re-opening a completed task simply clears completion state without touching other tasks.
            updateTask(current.copy(isCompleted = false, completedAt = null))
            return null
        }

        // Mark current task completed inside the transaction before creating next occurrence.
        updateTask(current.copy(isCompleted = true, completedAt = nowMs))

        if (current.recurrenceType == RecurrenceRule.NONE) {
            return null
        }

        val intervalDays = when (current.recurrenceType) {
            RecurrenceRule.NONE -> 0
            RecurrenceRule.DAILY -> 1
            RecurrenceRule.WEEKLY -> 7
            RecurrenceRule.CUSTOM -> current.recurrenceInterval.coerceAtLeast(1)
        }

        val baseDue = current.dueDate ?: current.nextDueAt ?: nowMs
        val nextDue = Calendar.getInstance().apply {
            timeInMillis = baseDue
            add(Calendar.DAY_OF_YEAR, intervalDays)
        }.timeInMillis

        val nextTask = current.copy(
            id = 0,
            isCompleted = false,
            completedAt = null,
            completedPomodoros = 0,
            dueDate = nextDue,
            nextDueAt = nextDue,
            createdAt = nowMs
        )
        return insertTask(nextTask)
    }
}
