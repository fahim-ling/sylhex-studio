package com.example.data.repository

import com.example.data.dao.HabitDao
import com.example.data.dao.MeditationDao
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.MeditationLog
import kotlinx.coroutines.flow.Flow

/**
 * Repository for Habits, Recovery logs, and Meditation reflections.
 * Uses atomic Room transactions so streak updates and compassionate slip resets preserve 100% of history.
 */
class RhythmRepository(
    private val habitDao: HabitDao,
    private val meditationDao: MeditationDao
) {
    val allHabits: Flow<List<Habit>> = habitDao.getAllHabits()
    val allHabitLogs: Flow<List<HabitLog>> = habitDao.getAllHabitLogs()
    val allMeditationLogs: Flow<List<MeditationLog>> = meditationDao.getAllMeditationLogs()

    fun getHabitLogsForDate(dateStr: String): Flow<List<HabitLog>> =
        habitDao.getLogsForDate(dateStr)

    fun getLogsForHabit(habitId: Long): Flow<List<HabitLog>> =
        habitDao.getLogsForHabit(habitId)

    suspend fun saveHabit(habit: Habit): Long = habitDao.insertHabit(habit)
    suspend fun updateHabit(habit: Habit) = habitDao.updateHabit(habit)
    suspend fun deleteHabit(habit: Habit) = habitDao.deleteHabit(habit)

    suspend fun recordHabitCheckIn(log: HabitLog): Long =
        habitDao.recordCheckInOrSlipAtomically(log)

    suspend fun recordMeditation(log: MeditationLog): Long =
        meditationDao.insertMeditationLog(log)

    suspend fun getAllHabitsSync(): List<Habit> = habitDao.getAllHabitsSync()
    suspend fun getAllHabitLogsSync(): List<HabitLog> = habitDao.getAllHabitLogsSync()
    suspend fun getAllMeditationLogsSync(): List<MeditationLog> = meditationDao.getAllMeditationLogsSync()
}
