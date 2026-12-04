package com.example.engine

import android.util.Base64
import androidx.room.withTransaction
import com.example.data.AppDatabase
import com.example.data.model.DoseAction
import com.example.data.model.FocusSession
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.HabitType
import com.example.data.model.MeditationLog
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import com.example.data.model.Priority
import com.example.data.model.Project
import com.example.data.model.ProjectBookmark
import com.example.data.model.ProjectLinkType
import com.example.data.model.RecurrenceRule
import com.example.data.model.SessionType
import com.example.data.model.Task
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Decrypted backup metadata displayed in the confirmation dialog prior to overwriting Room tables.
 */
data class BackupPreview(
    val backupVersion: Int,
    val exportDate: Long,
    val projectCount: Int,
    val bookmarkCount: Int,
    val taskCount: Int,
    val focusSessionCount: Int,
    val medicineCount: Int,
    val medicineLogCount: Int,
    val habitCount: Int,
    val habitLogCount: Int,
    val meditationCount: Int,
    val decryptedJson: String
)

/**
 * Local-first PBKDF2-HMAC-SHA256 + AES-256-GCM encrypted backup engine.
 *
 * Why this exists:
 * - Protects sensitive focus, project, medication, and recovery records using authenticated
 *   encryption without ever touching external servers.
 * - Backup v2 exports all v2.0 tables (`project_bookmarks`, recurrence rules, session analytics,
 *   `medicine_logs`, `habit_logs`) while remaining 100% backward-compatible when restoring v1 files.
 */
object BackupCryptoManager {
    const val BACKUP_VERSION = 2
    private const val ITERATION_COUNT = 65536
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_LENGTH_BYTES = 16
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128

    suspend fun createEncryptedBackup(database: AppDatabase, passwordChars: CharArray): String {
        val projects = database.projectDao().getAllProjectsSync()
        val bookmarks = database.projectBookmarkDao().getAllBookmarksSync()
        val tasks = database.taskDao().getAllTasksSync()
        val sessions = database.focusSessionDao().getAllSessionsSync()
        val medicines = database.medicineDao().getAllMedicinesSync()
        val medLogs = database.medicineDao().getAllMedicineLogsSync()
        val habits = database.habitDao().getAllHabitsSync()
        val habitLogs = database.habitDao().getAllHabitLogsSync()
        val meditations = database.meditationDao().getAllMeditationLogsSync()

        val rootJson = JSONObject().apply {
            put("schemaVersion", BACKUP_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("projects", JSONArray().apply {
                projects.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("description", p.description)
                        put("colorHex", p.colorHex)
                        put("notes", p.notes)
                        put("bookmarksJson", p.bookmarksJson)
                        put("nextStep", p.nextStep)
                        put("isArchived", p.isArchived)
                        put("createdAt", p.createdAt)
                        put("updatedAt", p.updatedAt)
                    })
                }
            })
            put("projectBookmarks", JSONArray().apply {
                bookmarks.forEach { bm ->
                    put(JSONObject().apply {
                        put("id", bm.id)
                        put("projectId", bm.projectId)
                        put("title", bm.title)
                        put("url", bm.url)
                        put("description", bm.description)
                        put("linkType", bm.linkType.name)
                        put("createdAt", bm.createdAt)
                    })
                }
            })
            put("tasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        t.projectId?.let { put("projectId", it) }
                        put("title", t.title)
                        put("description", t.description)
                        put("priority", t.priority.name)
                        t.dueDate?.let { put("dueDate", it) }
                        put("estimatedPomodoros", t.estimatedPomodoros)
                        put("completedPomodoros", t.completedPomodoros)
                        put("tags", t.tags)
                        put("isCompleted", t.isCompleted)
                        put("recurrence", t.recurrenceType.name)
                        put("recurrenceType", t.recurrenceType.name)
                        put("recurrenceInterval", t.recurrenceInterval)
                        t.nextDueAt?.let { put("nextDueAt", it) }
                        put("createdAt", t.createdAt)
                        t.completedAt?.let { put("completedAt", it) }
                    })
                }
            })
            put("sessions", JSONArray().apply {
                sessions.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        s.taskId?.let { put("taskId", it) }
                        s.projectId?.let { put("projectId", it) }
                        put("sessionType", s.sessionType.name)
                        put("targetDurationSec", s.targetDurationSec)
                        put("elapsedDurationSec", s.elapsedDurationSec)
                        put("intention", s.intention)
                        put("isCompleted", s.isCompleted)
                        put("isInterrupted", s.isInterrupted)
                        s.interruptionReason?.let { put("interruptionReason", it) }
                        put("presetType", s.presetType)
                        s.interruptionMinuteOffset?.let { put("interruptionMinuteOffset", it) }
                        put("startTime", s.startTime)
                        put("endTime", s.endTime)
                    })
                }
            })
            put("medicines", JSONArray().apply {
                medicines.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("name", m.name)
                        put("dosageInstructions", m.dosageInstructions)
                        put("notes", m.notes)
                        put("reminderTimes", m.reminderTimes)
                        put("daysOfWeek", m.daysOfWeek)
                        put("startDate", m.startDate)
                        m.endDate?.let { put("endDate", it) }
                        put("isActive", m.isActive)
                        m.remainingSupply?.let { put("remainingSupply", it) }
                        m.refillThreshold?.let { put("refillThreshold", it) }
                        put("notifyEnabled", m.notifyEnabled)
                    })
                }
            })
            put("medicineLogs", JSONArray().apply {
                medLogs.forEach { ml ->
                    put(JSONObject().apply {
                        put("id", ml.id)
                        put("medicineId", ml.medicineId)
                        put("scheduledTime", ml.scheduledTime)
                        put("action", ml.action.name)
                        put("timestamp", ml.timestamp)
                        put("notes", ml.notes)
                    })
                }
            })
            put("habits", JSONArray().apply {
                habits.forEach { h ->
                    put(JSONObject().apply {
                        put("id", h.id)
                        put("title", h.title)
                        put("habitType", h.habitType.name)
                        put("targetDaysPerWeek", h.targetDaysPerWeek)
                        put("startDate", h.startDate)
                        put("streakCount", h.streakCount)
                        put("bestStreak", h.bestStreak)
                        put("notes", h.notes)
                        put("triggerNotes", h.triggerNotes)
                    })
                }
            })
            put("habitLogs", JSONArray().apply {
                habitLogs.forEach { hl ->
                    put(JSONObject().apply {
                        put("id", hl.id)
                        put("habitId", hl.habitId)
                        put("dateStr", hl.dateStr)
                        put("isCompleted", hl.isCompleted)
                        put("notes", hl.notes)
                        put("cravingIntensity", hl.cravingIntensity)
                    })
                }
            })
            put("meditations", JSONArray().apply {
                meditations.forEach { med ->
                    put(JSONObject().apply {
                        put("id", med.id)
                        put("durationMinutes", med.durationMinutes)
                        put("reflection", med.reflection)
                        put("timestamp", med.timestamp)
                    })
                }
            })
        }

        val plainTextBytes = rootJson.toString().toByteArray(StandardCharsets.UTF_8)

        val random = SecureRandom()
        val salt = ByteArray(SALT_LENGTH_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LENGTH_BYTES).also { random.nextBytes(it) }

        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passwordChars, salt, ITERATION_COUNT, KEY_LENGTH_BITS)
        val secretKey = SecretKeySpec(factory.generateSecret(spec).encoded, "AES")

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, iv))

        val cipherBytes = cipher.doFinal(plainTextBytes)

        val envelope = JSONObject().apply {
            put("format", "SYLHEX_FOCUS_ENCRYPTED")
            put("version", BACKUP_VERSION)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ciphertext", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
            put("createdAt", System.currentTimeMillis())
        }

        return envelope.toString(2)
    }

    /**
     * Decrypts and validates a v1 or v2 encrypted backup envelope without mutating Room yet.
     * Distinguishes wrong passwords (`AEADBadTagException`) from malformed JSON/envelopes.
     */
    fun previewBackup(backupEnvelopeStr: String, passwordChars: CharArray): Result<BackupPreview> {
        return runCatching {
            val envelope = try {
                JSONObject(backupEnvelopeStr.trim())
            } catch (e: JSONException) {
                throw IllegalArgumentException("Invalid JSON format in backup file.", e)
            }

            val format = envelope.optString("format")
            if (format != "SYLHEX_FOCUS_ENCRYPTED") {
                throw IllegalArgumentException("Not a SYLHEX Focus encrypted backup file.")
            }
            val version = envelope.optInt("version", 0)
            if (version < 1 || version > BACKUP_VERSION) {
                throw IllegalArgumentException("Unsupported backup version $version. Please update the app.")
            }

            val salt = Base64.decode(envelope.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val ciphertext = Base64.decode(envelope.getString("ciphertext"), Base64.NO_WRAP)

            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val spec = PBEKeySpec(passwordChars, salt, ITERATION_COUNT, KEY_LENGTH_BITS)
            val secretKey = SecretKeySpec(factory.generateSecret(spec).encoded, "AES")

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, iv))

            val decryptedBytes = try {
                cipher.doFinal(ciphertext)
            } catch (e: AEADBadTagException) {
                throw SecurityException("Incorrect password or tampered backup ciphertext.", e)
            }

            val decryptedStr = String(decryptedBytes, StandardCharsets.UTF_8)
            val root = try {
                JSONObject(decryptedStr)
            } catch (e: JSONException) {
                throw IllegalArgumentException("Decrypted payload is corrupted JSON.", e)
            }

            BackupPreview(
                backupVersion = version,
                exportDate = root.optLong("exportedAt", System.currentTimeMillis()),
                projectCount = root.optJSONArray("projects")?.length() ?: 0,
                bookmarkCount = root.optJSONArray("projectBookmarks")?.length() ?: 0,
                taskCount = root.optJSONArray("tasks")?.length() ?: 0,
                focusSessionCount = root.optJSONArray("sessions")?.length() ?: 0,
                medicineCount = root.optJSONArray("medicines")?.length() ?: 0,
                medicineLogCount = root.optJSONArray("medicineLogs")?.length() ?: 0,
                habitCount = root.optJSONArray("habits")?.length() ?: 0,
                habitLogCount = root.optJSONArray("habitLogs")?.length() ?: 0,
                meditationCount = root.optJSONArray("meditations")?.length() ?: 0,
                decryptedJson = decryptedStr
            )
        }
    }

    /**
     * Atomically restores all tables from either a v1 or v2 decrypted backup payload inside a single
     * Room database transaction so partial failures cannot corrupt existing local records.
     */
    suspend fun restoreFromDecryptedJson(database: AppDatabase, decryptedJson: String) {
        val root = JSONObject(decryptedJson)

        database.withTransaction {
            // 1. Restore Projects
            val projectsArr = root.optJSONArray("projects")
            if (projectsArr != null) {
                for (i in 0 until projectsArr.length()) {
                    val pObj = projectsArr.getJSONObject(i)
                    val project = Project(
                        id = pObj.optLong("id", 0),
                        name = pObj.getString("name"),
                        description = pObj.optString("description", ""),
                        colorHex = pObj.optString("colorHex", "#38BDF8"),
                        notes = pObj.optString("notes", ""),
                        bookmarksJson = pObj.optString("bookmarksJson", "[]"),
                        nextStep = pObj.optString("nextStep", ""),
                        isArchived = pObj.optBoolean("isArchived", false),
                        createdAt = pObj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = pObj.optLong("updatedAt", System.currentTimeMillis())
                    )
                    database.projectDao().insertProject(project)
                }
            }

            // 2. Restore Project Bookmarks & Reference URLs (v2 table, safe no-op if absent in v1)
            val bookmarksArr = root.optJSONArray("projectBookmarks")
            if (bookmarksArr != null) {
                for (i in 0 until bookmarksArr.length()) {
                    val bObj = bookmarksArr.getJSONObject(i)
                    val bm = ProjectBookmark(
                        id = bObj.optLong("id", 0),
                        projectId = bObj.getLong("projectId"),
                        title = bObj.getString("title"),
                        url = bObj.getString("url"),
                        description = bObj.optString("description", ""),
                        linkType = runCatching {
                            ProjectLinkType.valueOf(bObj.optString("linkType", "BOOKMARK"))
                        }.getOrDefault(ProjectLinkType.BOOKMARK),
                        createdAt = bObj.optLong("createdAt", System.currentTimeMillis())
                    )
                    database.projectBookmarkDao().insertBookmark(bm)
                }
            }

            // 3. Restore Tasks (supporting both v1 legacy `recurrence` and v2 `recurrenceType`)
            val tasksArr = root.optJSONArray("tasks")
            if (tasksArr != null) {
                for (i in 0 until tasksArr.length()) {
                    val tObj = tasksArr.getJSONObject(i)
                    val recType = runCatching {
                        RecurrenceRule.valueOf(
                            tObj.optString("recurrenceType", tObj.optString("recurrence", "NONE"))
                        )
                    }.getOrDefault(RecurrenceRule.NONE)
                    val dueDate = if (tObj.has("dueDate") && !tObj.isNull("dueDate")) tObj.getLong("dueDate") else null
                    val task = Task(
                        id = tObj.optLong("id", 0),
                        projectId = if (tObj.has("projectId") && !tObj.isNull("projectId")) tObj.getLong("projectId") else null,
                        title = tObj.getString("title"),
                        description = tObj.optString("description", ""),
                        priority = runCatching { Priority.valueOf(tObj.optString("priority", "MEDIUM")) }.getOrDefault(Priority.MEDIUM),
                        dueDate = dueDate,
                        estimatedPomodoros = tObj.optInt("estimatedPomodoros", 1),
                        completedPomodoros = tObj.optInt("completedPomodoros", 0),
                        tags = tObj.optString("tags", ""),
                        isCompleted = tObj.optBoolean("isCompleted", false),
                        recurrenceType = recType,
                        recurrenceInterval = tObj.optInt(
                            "recurrenceInterval",
                            if (recType == RecurrenceRule.WEEKLY) 7 else 1
                        ).coerceAtLeast(1),
                        nextDueAt = if (tObj.has("nextDueAt") && !tObj.isNull("nextDueAt")) tObj.getLong("nextDueAt") else dueDate,
                        createdAt = tObj.optLong("createdAt", System.currentTimeMillis()),
                        completedAt = if (tObj.has("completedAt") && !tObj.isNull("completedAt")) tObj.getLong("completedAt") else null
                    )
                    database.taskDao().insertTask(task)
                }
            }

            // 4. Restore Focus Sessions (deriving presetType / interruptionMinuteOffset on v1 files)
            val sessionsArr = root.optJSONArray("sessions")
            if (sessionsArr != null) {
                for (i in 0 until sessionsArr.length()) {
                    val sObj = sessionsArr.getJSONObject(i)
                    val targetSec = sObj.getInt("targetDurationSec")
                    val elapsedSec = sObj.getInt("elapsedDurationSec")
                    val isInterrupted = sObj.optBoolean("isInterrupted", false)
                    val defaultPreset = when (targetSec) {
                        25 * 60 -> "25/5"
                        50 * 60 -> "50/10"
                        else -> "CUSTOM"
                    }
                    val session = FocusSession(
                        id = sObj.optLong("id", 0),
                        taskId = if (sObj.has("taskId") && !sObj.isNull("taskId")) sObj.getLong("taskId") else null,
                        projectId = if (sObj.has("projectId") && !sObj.isNull("projectId")) sObj.getLong("projectId") else null,
                        sessionType = runCatching { SessionType.valueOf(sObj.optString("sessionType", "WORK")) }.getOrDefault(SessionType.WORK),
                        targetDurationSec = targetSec,
                        elapsedDurationSec = elapsedSec,
                        intention = sObj.optString("intention", ""),
                        isCompleted = sObj.optBoolean("isCompleted", true),
                        isInterrupted = isInterrupted,
                        interruptionReason = if (sObj.has("interruptionReason") && !sObj.isNull("interruptionReason")) {
                            sObj.getString("interruptionReason")
                        } else null,
                        presetType = sObj.optString("presetType", defaultPreset),
                        interruptionMinuteOffset = if (sObj.has("interruptionMinuteOffset") && !sObj.isNull("interruptionMinuteOffset")) {
                            sObj.getInt("interruptionMinuteOffset")
                        } else if (isInterrupted) {
                            elapsedSec / 60
                        } else null,
                        startTime = sObj.getLong("startTime"),
                        endTime = sObj.getLong("endTime")
                    )
                    database.focusSessionDao().insertSession(session)
                }
            }

            // 5. Restore Medicines & MedicineLogs
            val medsArr = root.optJSONArray("medicines")
            if (medsArr != null) {
                for (i in 0 until medsArr.length()) {
                    val mObj = medsArr.getJSONObject(i)
                    val med = Medicine(
                        id = mObj.optLong("id", 0),
                        name = mObj.getString("name"),
                        dosageInstructions = mObj.getString("dosageInstructions"),
                        notes = mObj.optString("notes", ""),
                        reminderTimes = mObj.optString("reminderTimes", "08:00"),
                        daysOfWeek = mObj.optString("daysOfWeek", "1,2,3,4,5,6,7"),
                        startDate = mObj.optLong("startDate", System.currentTimeMillis()),
                        endDate = if (mObj.has("endDate") && !mObj.isNull("endDate")) mObj.getLong("endDate") else null,
                        isActive = mObj.optBoolean("isActive", true),
                        remainingSupply = if (mObj.has("remainingSupply") && !mObj.isNull("remainingSupply")) mObj.getInt("remainingSupply") else null,
                        refillThreshold = if (mObj.has("refillThreshold") && !mObj.isNull("refillThreshold")) mObj.getInt("refillThreshold") else null,
                        notifyEnabled = mObj.optBoolean("notifyEnabled", true)
                    )
                    database.medicineDao().insertMedicine(med)
                }
            }

            val medLogsArr = root.optJSONArray("medicineLogs")
            if (medLogsArr != null) {
                for (i in 0 until medLogsArr.length()) {
                    val mlObj = medLogsArr.getJSONObject(i)
                    val log = MedicineLog(
                        id = mlObj.optLong("id", 0),
                        medicineId = mlObj.getLong("medicineId"),
                        scheduledTime = mlObj.getString("scheduledTime"),
                        action = runCatching { DoseAction.valueOf(mlObj.optString("action", "TAKEN")) }.getOrDefault(DoseAction.TAKEN),
                        timestamp = mlObj.optLong("timestamp", System.currentTimeMillis()),
                        notes = mlObj.optString("notes", "")
                    )
                    database.medicineDao().insertLog(log)
                }
            }

            // 6. Restore Habits & HabitLogs
            val habitsArr = root.optJSONArray("habits")
            if (habitsArr != null) {
                for (i in 0 until habitsArr.length()) {
                    val hObj = habitsArr.getJSONObject(i)
                    val habit = Habit(
                        id = hObj.optLong("id", 0),
                        title = hObj.getString("title"),
                        habitType = runCatching { HabitType.valueOf(hObj.optString("habitType", "BUILD")) }.getOrDefault(HabitType.BUILD),
                        targetDaysPerWeek = hObj.optInt("targetDaysPerWeek", 7),
                        startDate = hObj.optLong("startDate", System.currentTimeMillis()),
                        streakCount = hObj.optInt("streakCount", 0),
                        bestStreak = hObj.optInt("bestStreak", 0),
                        notes = hObj.optString("notes", ""),
                        triggerNotes = hObj.optString("triggerNotes", "")
                    )
                    database.habitDao().insertHabit(habit)
                }
            }

            val habitLogsArr = root.optJSONArray("habitLogs")
            if (habitLogsArr != null) {
                for (i in 0 until habitLogsArr.length()) {
                    val hlObj = habitLogsArr.getJSONObject(i)
                    val log = HabitLog(
                        id = hlObj.optLong("id", 0),
                        habitId = hlObj.getLong("habitId"),
                        dateStr = hlObj.getString("dateStr"),
                        isCompleted = hlObj.optBoolean("isCompleted", true),
                        notes = hlObj.optString("notes", ""),
                        cravingIntensity = hlObj.optInt("cravingIntensity", 0)
                    )
                    database.habitDao().insertHabitLog(log)
                }
            }

            // 7. Restore Meditations
            val medsLogArr = root.optJSONArray("meditations")
            if (medsLogArr != null) {
                for (i in 0 until medsLogArr.length()) {
                    val medObj = medsLogArr.getJSONObject(i)
                    val log = MeditationLog(
                        id = medObj.optLong("id", 0),
                        durationMinutes = medObj.getInt("durationMinutes"),
                        reflection = medObj.optString("reflection", ""),
                        timestamp = medObj.optLong("timestamp", System.currentTimeMillis())
                    )
                    database.meditationDao().insertMeditationLog(log)
                }
            }
        }
    }
}
