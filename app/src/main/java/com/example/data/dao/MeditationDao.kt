package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.MeditationLog
import kotlinx.coroutines.flow.Flow

@Dao
interface MeditationDao {
    @Query("SELECT * FROM meditation_logs ORDER BY timestamp DESC")
    fun getAllMeditationLogs(): Flow<List<MeditationLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeditationLog(log: MeditationLog): Long

    @Query("SELECT * FROM meditation_logs")
    suspend fun getAllMeditationLogsSync(): List<MeditationLog>
}
