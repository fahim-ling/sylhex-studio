package com.example.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for Habits, Recovery tracking, and historical HabitLogs.
 * Streak resets/slips preserve 100% of historical logs inside an atomic transaction.
 */
@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY title ASC")
    fun getAllHabits(): Flow<List<Habit>>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun getHabitById(id: Long): Habit?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: Habit): Long

    @Update
    suspend fun updateHabit(habit: Habit)

    @Delete
    suspend fun deleteHabit(habit: Habit)

    @Query("SELECT * FROM habit_logs ORDER BY dateStr DESC, id DESC")
    fun getAllHabitLogs(): Flow<List<HabitLog>>

    @Query("SELECT * FROM habit_logs WHERE dateStr = :dateStr")
    fun getLogsForDate(dateStr: String): Flow<List<HabitLog>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY dateStr DESC, id DESC")
    fun getLogsForHabit(habitId: Long): Flow<List<HabitLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabitLog(log: HabitLog): Long

    /**
     * Records either a positive check-in (incrementing streak) or a compassionate slip/reset
     * (setting streakCount to 0) while preserving [Habit.bestStreak] and all historical [HabitLog]s.
     */
    @Transaction
    suspend fun recordCheckInOrSlipAtomically(log: HabitLog): Long {
        val logId = insertHabitLog(log)
        val habit = getHabitById(log.habitId) ?: return logId
        if (log.isCompleted) {
            val newStreak = habit.streakCount + 1
            val best = maxOf(habit.bestStreak, newStreak)
            updateHabit(habit.copy(streakCount = newStreak, bestStreak = best))
        } else {
            // Preserve bestStreak and all prior HabitLog history; only reset active streak to 0.
            updateHabit(habit.copy(streakCount = 0))
        }
        return logId
    }

    @Query("SELECT * FROM habits")
    suspend fun getAllHabitsSync(): List<Habit>

    @Query("SELECT * FROM habit_logs")
    suspend fun getAllHabitLogsSync(): List<HabitLog>
}
