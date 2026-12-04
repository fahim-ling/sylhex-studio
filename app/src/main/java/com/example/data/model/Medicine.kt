package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "medicines")
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dosageInstructions: String,
    val notes: String = "",
    val reminderTimes: String = "08:00",
    val daysOfWeek: String = "1,2,3,4,5,6,7",
    val startDate: Long = System.currentTimeMillis(),
    val endDate: Long? = null,
    val isActive: Boolean = true,
    val remainingSupply: Int? = null,
    val refillThreshold: Int? = null,
    val notifyEnabled: Boolean = true
)

enum class DoseAction { TAKEN, SKIPPED, MISSED }

@Entity(tableName = "medicine_logs")
data class MedicineLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    val scheduledTime: String,
    val action: DoseAction = DoseAction.TAKEN,
    val timestamp: Long = System.currentTimeMillis(),
    val notes: String = ""
)
