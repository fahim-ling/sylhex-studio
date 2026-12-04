package com.example.data.repository

import com.example.data.dao.FocusSessionDao
import com.example.data.model.FocusSession
import kotlinx.coroutines.flow.Flow

class FocusRepository(private val focusSessionDao: FocusSessionDao) {
    val allSessions: Flow<List<FocusSession>> = focusSessionDao.getAllSessions()

    fun getSessionsSince(sinceMs: Long): Flow<List<FocusSession>> =
        focusSessionDao.getSessionsSince(sinceMs)

    fun getSessionsByProject(projectId: Long): Flow<List<FocusSession>> =
        focusSessionDao.getSessionsByProject(projectId)

    fun getSessionsByTask(taskId: Long): Flow<List<FocusSession>> =
        focusSessionDao.getSessionsByTask(taskId)

    suspend fun recordSession(session: FocusSession): Long =
        focusSessionDao.insertSession(session)

    suspend fun getAllSessionsSync(): List<FocusSession> =
        focusSessionDao.getAllSessionsSync()
}
