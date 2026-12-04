package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Represents a user project workspace stored locally in Room.
 * Preserves v1 fields (`bookmarksJson`, `notes`, `nextStep`) while v2 adds normalized
 * [ProjectBookmark] records for full Bookmark and Reference URL CRUD.
 */
@Entity(tableName = "projects")
data class Project(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val colorHex: String = "#38BDF8",
    val notes: String = "",
    val bookmarksJson: String = "[]",
    val nextStep: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Distinguishes between general project bookmarks and external technical/reference URLs
 * inside a Project Workspace and in SYLHEX Strategist exports.
 */
enum class ProjectLinkType { BOOKMARK, REFERENCE }

/**
 * Normalized Room entity for project bookmarks and external reference URLs.
 * Cascade-deleted when the parent [Project] is deleted so no orphan links remain.
 * Shown in the Project Workspace screen with one-tap safe browser launch.
 */
@Entity(
    tableName = "project_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = Project::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class ProjectBookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val title: String,
    val url: String,
    val description: String = "",
    val linkType: ProjectLinkType = ProjectLinkType.BOOKMARK,
    val createdAt: Long = System.currentTimeMillis()
)

// Legacy v1 helper model retained for backward compatibility with v1 bookmarksJson parsing.
data class Bookmark(
    val title: String,
    val url: String,
    val description: String = ""
)
