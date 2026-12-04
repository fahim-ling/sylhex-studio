package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.FocusSession
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusSessionDao {
    @Query("SELECT * FROM focus_sessions ORDER BY endTime DESC")
    fun getAllSessions(): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions WHERE startTime >= :sinceTime ORDER BY endTime DESC")
    fun getSessionsSince(sinceTime: Long): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions WHERE projectId = :projectId ORDER BY endTime DESC")
    fun getSessionsByProject(projectId: Long): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions WHERE taskId = :taskId ORDER BY endTime DESC")
    fun getSessionsByTask(taskId: Long): Flow<List<FocusSession>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: FocusSession): Long

    @Query("SELECT * FROM focus_sessions")
    suspend fun getAllSessionsSync(): List<FocusSession>
}
