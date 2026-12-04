package com.example.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.ProjectBookmark
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for Project Bookmarks and External Reference URLs.
 * Exposes reactive Flows for the Project Workspace UI and synchronous reads for encrypted backups.
 */
@Dao
interface ProjectBookmarkDao {
    @Query("SELECT * FROM project_bookmarks WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun getBookmarksForProject(projectId: Long): Flow<List<ProjectBookmark>>

    @Query("SELECT * FROM project_bookmarks ORDER BY createdAt DESC")
    fun getAllBookmarks(): Flow<List<ProjectBookmark>>

    @Query("SELECT * FROM project_bookmarks")
    suspend fun getAllBookmarksSync(): List<ProjectBookmark>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: ProjectBookmark): Long

    @Update
    suspend fun updateBookmark(bookmark: ProjectBookmark)

    @Delete
    suspend fun deleteBookmark(bookmark: ProjectBookmark)

    @Query("SELECT * FROM project_bookmarks WHERE projectId = :projectId")
    suspend fun getBookmarksForProjectSync(projectId: Long): List<ProjectBookmark>
}
