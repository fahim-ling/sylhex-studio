package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class HabitType { BUILD, QUIT_RECOVERY }

@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val habitType: HabitType = HabitType.BUILD,
    val targetDaysPerWeek: Int = 7,
    val startDate: Long = System.currentTimeMillis(),
    val streakCount: Int = 0,
    val bestStreak: Int = 0,
    val notes: String = "",
    val triggerNotes: String = ""
)

@Entity(tableName = "habit_logs")
data class HabitLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val dateStr: String,
    val isCompleted: Boolean = true,
    val notes: String = "",
    val cravingIntensity: Int = 0
)

@Entity(tableName = "meditation_logs")
data class MeditationLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val durationMinutes: Int,
    val reflection: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
