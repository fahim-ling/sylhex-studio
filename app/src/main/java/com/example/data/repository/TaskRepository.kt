package com.example.data.repository

import com.example.data.dao.ProjectBookmarkDao
import com.example.data.dao.ProjectDao
import com.example.data.dao.TaskDao
import com.example.data.model.Project
import com.example.data.model.ProjectBookmark
import com.example.data.model.Task
import kotlinx.coroutines.flow.Flow

/**
 * Repository mediating access to Tasks, Projects, and Project Bookmarks/Reference URLs.
 * Keeps Room DAOs decoupled from ViewModels and ensures recurring completion runs atomically.
 */
class TaskRepository(
    private val taskDao: TaskDao,
    private val projectDao: ProjectDao,
    private val projectBookmarkDao: ProjectBookmarkDao
) {
    val allTasks: Flow<List<Task>> = taskDao.getAllTasks()
    val activeTasks: Flow<List<Task>> = taskDao.getActiveTasks()
    val activeProjects: Flow<List<Project>> = projectDao.getAllActiveProjects()
    val allProjects: Flow<List<Project>> = projectDao.getAllProjects()

    fun getTasksByProject(projectId: Long): Flow<List<Task>> =
        taskDao.getTasksByProject(projectId)

    fun getProjectByIdFlow(projectId: Long): Flow<Project?> =
        projectDao.getProjectByIdFlow(projectId)

    fun getBookmarksForProject(projectId: Long): Flow<List<ProjectBookmark>> =
        projectBookmarkDao.getBookmarksForProject(projectId)

    suspend fun getTaskById(taskId: Long): Task? = taskDao.getTaskById(taskId)
    suspend fun getProjectById(projectId: Long): Project? = projectDao.getProjectById(projectId)

    suspend fun saveTask(task: Task): Long = taskDao.insertTask(task)
    suspend fun updateTask(task: Task) = taskDao.updateTask(task)
    suspend fun deleteTask(task: Task) = taskDao.deleteTask(task)
    suspend fun incrementTaskPomodoro(taskId: Long) = taskDao.incrementPomodoros(taskId)

    /**
     * Atomically completes a task and generates its next recurring occurrence if applicable.
     * Prevents duplicate recurring tasks on rapid double-taps.
     */
    suspend fun toggleTaskCompletionAtomically(taskId: Long, nowMs: Long = System.currentTimeMillis()): Long? =
        taskDao.toggleCompletionAtomically(taskId, nowMs)

    suspend fun saveProject(project: Project): Long = projectDao.insertProject(project)
    suspend fun updateProject(project: Project) = projectDao.updateProject(project)
    suspend fun deleteProject(project: Project) = projectDao.deleteProject(project)

    suspend fun saveBookmark(bookmark: ProjectBookmark): Long = projectBookmarkDao.insertBookmark(bookmark)
    suspend fun updateBookmark(bookmark: ProjectBookmark) = projectBookmarkDao.updateBookmark(bookmark)
    suspend fun deleteBookmark(bookmark: ProjectBookmark) = projectBookmarkDao.deleteBookmark(bookmark)

    suspend fun getAllTasksSync(): List<Task> = taskDao.getAllTasksSync()
    suspend fun getAllProjectsSync(): List<Project> = projectDao.getAllProjectsSync()
    suspend fun getAllBookmarksSync(): List<ProjectBookmark> = projectBookmarkDao.getAllBookmarksSync()
}
