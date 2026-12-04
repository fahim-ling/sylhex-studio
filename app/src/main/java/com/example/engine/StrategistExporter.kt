package com.example.engine

import com.example.data.model.FocusSession
import com.example.data.model.Project
import com.example.data.model.ProjectBookmark
import com.example.data.model.ProjectLinkType
import com.example.data.model.SessionType
import com.example.data.model.Task
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SYLHEX Strategist Project Export Bridge.
 *
 * Why this exists:
 * - Exports a clean, portable, schema-versioned `.json` bundle or `.md` brief for a single
 *   Project Workspace so users can hand off project plans to external Strategist tools.
 * - Privacy-by-architecture: strictly scopes export to `project`, `tasks`, `notes`,
 *   `bookmarks`, `referenceUrls`, and `focusSessions` — NEVER medication, habit, meditation, or prayer data.
 *
 * Live UI behavior:
 * - Launched via SAF `CreateDocument` inside `ProjectDetailScreen` without requiring storage permissions.
 */
object StrategistExporter {

    const val SCHEMA_VERSION = 1

    fun buildJsonBundle(
        project: Project,
        tasks: List<Task>,
        bookmarks: List<ProjectBookmark>,
        sessions: List<FocusSession>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val pureBookmarks = bookmarks.filter { it.linkType == ProjectLinkType.BOOKMARK }
        val referenceUrls = bookmarks.filter { it.linkType == ProjectLinkType.REFERENCE }
        val workSessions = sessions.filter { it.sessionType == SessionType.WORK }

        val root = JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("sourceApp", "SYLHEX Focus")
            put("exportedAt", nowMs)
            put("exportedAtIso", formatIso(nowMs))
            put(
                "privacyScope",
                "Project workspace only. Medication, habit, meditation, and prayer logs are strictly excluded."
            )
            put(
                "project",
                JSONObject().apply {
                    put("id", project.id)
                    put("name", project.name)
                    put("description", project.description)
                    put("colorHex", project.colorHex)
                    put("nextStep", project.nextStep)
                    put("isArchived", project.isArchived)
                    put("createdAt", project.createdAt)
                    put("updatedAt", project.updatedAt)
                }
            )
            put("notes", project.notes)
            put(
                "tasks",
                JSONArray().apply {
                    tasks.forEach { task ->
                        put(
                            JSONObject().apply {
                                put("id", task.id)
                                put("title", task.title)
                                put("description", task.description)
                                put("priority", task.priority.name)
                                put("dueDate", task.dueDate ?: JSONObject.NULL)
                                put("estimatedPomodoros", task.estimatedPomodoros)
                                put("completedPomodoros", task.completedPomodoros)
                                put("tags", task.tags)
                                put("isCompleted", task.isCompleted)
                                put("recurrenceType", task.recurrenceType.name)
                                put("recurrenceInterval", task.recurrenceInterval)
                                put("nextDueAt", task.nextDueAt ?: JSONObject.NULL)
                                put("createdAt", task.createdAt)
                                put("completedAt", task.completedAt ?: JSONObject.NULL)
                            }
                        )
                    }
                }
            )
            put(
                "bookmarks",
                JSONArray().apply {
                    pureBookmarks.forEach { put(bookmarkToJson(it)) }
                }
            )
            put(
                "referenceUrls",
                JSONArray().apply {
                    referenceUrls.forEach { put(bookmarkToJson(it)) }
                }
            )
            put(
                "focusSessions",
                JSONArray().apply {
                    workSessions.forEach { s ->
                        put(
                            JSONObject().apply {
                                put("id", s.id)
                                put("taskId", s.taskId ?: JSONObject.NULL)
                                put("presetType", InsightsCalculator.normalizePresetLabel(s))
                                put("targetDurationSec", s.targetDurationSec)
                                put("elapsedDurationSec", s.elapsedDurationSec)
                                put("intention", s.intention)
                                put("isCompleted", s.isCompleted)
                                put("isInterrupted", s.isInterrupted)
                                put("interruptionMinuteOffset", s.interruptionMinuteOffset ?: JSONObject.NULL)
                                put("startTime", s.startTime)
                                put("endTime", s.endTime)
                            }
                        )
                    }
                }
            )
        }
        return root.toString(2)
    }

    fun buildMarkdownBrief(
        project: Project,
        tasks: List<Task>,
        bookmarks: List<ProjectBookmark>,
        sessions: List<FocusSession>,
        nowMs: Long = System.currentTimeMillis()
    ): String = buildString {
        val workSessions = sessions.filter { it.sessionType == SessionType.WORK }
        val totalMinutes = workSessions.sumOf { it.elapsedDurationSec } / 60
        val completedCount = workSessions.count { it.isCompleted }
        val pureBookmarks = bookmarks.filter { it.linkType == ProjectLinkType.BOOKMARK }
        val referenceUrls = bookmarks.filter { it.linkType == ProjectLinkType.REFERENCE }

        appendLine("# SYLHEX Strategist Brief: ${project.name}")
        appendLine()
        appendLine("- **Exported:** ${formatIso(nowMs)}")
        appendLine("- **Total Logged Focus:** ${totalMinutes}m across ${workSessions.size} session(s) ($completedCount completed)")
        if (project.description.isNotBlank()) {
            appendLine("- **Summary:** ${project.description}")
        }
        if (project.nextStep.isNotBlank()) {
            appendLine("- **Saved Next Step:** ${project.nextStep}")
        }
        appendLine()

        appendLine("## Notes & Context")
        appendLine(if (project.notes.isNotBlank()) project.notes else "_No project notes recorded._")
        appendLine()

        appendLine("## Tasks (${tasks.size})")
        if (tasks.isEmpty()) {
            appendLine("_No tasks attached._")
        } else {
            tasks.forEach { t ->
                val check = if (t.isCompleted) "[x]" else "[ ]"
                val meta = buildList {
                    add(t.priority.name)
                    if (t.tags.isNotBlank()) add(t.tags)
                    if (t.completedPomodoros > 0) add("${t.completedPomodoros}/${t.estimatedPomodoros} rounds")
                }.joinToString(" • ")
                appendLine("- $check **${t.title}** ($meta)")
                if (t.description.isNotBlank()) {
                    appendLine("  - ${t.description}")
                }
            }
        }
        appendLine()

        appendLine("## Bookmarks (${pureBookmarks.size})")
        if (pureBookmarks.isEmpty()) {
            appendLine("_None_")
        } else {
            pureBookmarks.forEach { b ->
                val desc = if (b.description.isNotBlank()) " — ${b.description}" else ""
                appendLine("- [${b.title}](${b.url})$desc")
            }
        }
        appendLine()

        appendLine("## Reference URLs (${referenceUrls.size})")
        if (referenceUrls.isEmpty()) {
            appendLine("_None_")
        } else {
            referenceUrls.forEach { r ->
                val desc = if (r.description.isNotBlank()) " — ${r.description}" else ""
                appendLine("- [${r.title}](${r.url})$desc")
            }
        }
        appendLine()
        appendLine("_Privacy note: Medication, habit, meditation, and prayer logs are strictly excluded from this export._")
    }

    private fun bookmarkToJson(bm: ProjectBookmark): JSONObject = JSONObject().apply {
        put("id", bm.id)
        put("title", bm.title)
        put("url", bm.url)
        put("description", bm.description)
        put("linkType", bm.linkType.name)
        put("createdAt", bm.createdAt)
    }

    private fun formatIso(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        return sdf.format(Date(epochMs))
    }
}
