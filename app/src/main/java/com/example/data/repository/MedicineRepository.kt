package com.example.data.repository

import com.example.data.dao.MedicineDao
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import kotlinx.coroutines.flow.Flow

/**
 * Repository for medication schedules and local dose history.
 * Delegates dose recording to [MedicineDao.recordDoseAtomically] so supply only decrements on TAKEN doses.
 */
class MedicineRepository(private val medicineDao: MedicineDao) {
    val activeMedicines: Flow<List<Medicine>> = medicineDao.getActiveMedicines()
    val allMedicines: Flow<List<Medicine>> = medicineDao.getAllMedicines()
    val allLogs: Flow<List<MedicineLog>> = medicineDao.getAllLogs()

    fun getLogsForDate(datePrefix: String): Flow<List<MedicineLog>> =
        medicineDao.getLogsForDate(datePrefix)

    suspend fun saveMedicine(medicine: Medicine): Long = medicineDao.insertMedicine(medicine)
    suspend fun updateMedicine(medicine: Medicine) = medicineDao.updateMedicine(medicine)
    suspend fun deleteMedicine(medicine: Medicine) = medicineDao.deleteMedicine(medicine)

    suspend fun recordDoseLog(log: MedicineLog): Long =
        medicineDao.recordDoseAtomically(log)

    suspend fun getAllMedicinesSync(): List<Medicine> = medicineDao.getAllMedicinesSync()
    suspend fun getAllMedicineLogsSync(): List<MedicineLog> = medicineDao.getAllMedicineLogsSync()
}
