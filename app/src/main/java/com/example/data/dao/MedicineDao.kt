package com.example.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.DoseAction
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for [Medicine] schedules and [MedicineLog] dose history.
 * Supply decrements atomically only when a dose is marked [DoseAction.TAKEN].
 */
@Dao
interface MedicineDao {
    @Query("SELECT * FROM medicines WHERE isActive = 1 ORDER BY name ASC")
    fun getActiveMedicines(): Flow<List<Medicine>>

    @Query("SELECT * FROM medicines ORDER BY isActive DESC, name ASC")
    fun getAllMedicines(): Flow<List<Medicine>>

    @Query("SELECT * FROM medicines WHERE id = :id")
    suspend fun getMedicineById(id: Long): Medicine?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicine(medicine: Medicine): Long

    @Update
    suspend fun updateMedicine(medicine: Medicine)

    @Delete
    suspend fun deleteMedicine(medicine: Medicine)

    @Query("UPDATE medicines SET remainingSupply = MAX(0, remainingSupply - 1) WHERE id = :medicineId AND remainingSupply IS NOT NULL")
    suspend fun decrementSupply(medicineId: Long)

    // Dose Logs
    @Query("SELECT * FROM medicine_logs ORDER BY timestamp DESC")
    fun getAllLogs(): Flow<List<MedicineLog>>

    @Query("SELECT * FROM medicine_logs WHERE scheduledTime LIKE :datePrefix || '%' ORDER BY timestamp DESC")
    fun getLogsForDate(datePrefix: String): Flow<List<MedicineLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: MedicineLog): Long

    /**
     * Atomically records a dose log and decrements remaining supply only when Taken.
     */
    @Transaction
    suspend fun recordDoseAtomically(log: MedicineLog): Long {
        val logId = insertLog(log)
        if (log.action == DoseAction.TAKEN) {
            decrementSupply(log.medicineId)
        }
        return logId
    }

    @Query("SELECT * FROM medicines")
    suspend fun getAllMedicinesSync(): List<Medicine>

    @Query("SELECT * FROM medicine_logs")
    suspend fun getAllMedicineLogsSync(): List<MedicineLog>
}
