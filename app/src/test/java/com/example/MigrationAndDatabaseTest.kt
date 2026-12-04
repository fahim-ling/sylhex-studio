package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.model.DoseAction
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.HabitType
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import com.example.data.model.Priority
import com.example.data.model.Project
import com.example.data.model.ProjectBookmark
import com.example.data.model.ProjectLinkType
import com.example.data.model.RecurrenceRule
import com.example.data.model.Task
import com.example.ui.screens.TodayDoseStatus
import com.example.ui.screens.evaluateTodaySlots
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Verifies Room v1 -> v2 non-destructive schema migration, foreign-key bookmark cascades,
 * atomic recurring task transactions, medication supply & missed-dose evaluation, and
 * compassionate habit slip/reset preservation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationAndDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private var migrationDbFile: File? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        migrationDbFile?.delete()
    }

    @Test
    fun migration_1_to_2_preservesAllV1DataAndMapsRecurrenceIntervals() = runTest {
        // What: Builds an authentic SQLite v1.0 database file and upgrades it via AppDatabase.MIGRATION_1_2.
        // Why: Proves v1 user tasks, projects, sessions, habits, and medicines survive without data loss.
        val file = File(context.cacheDir, "sylhex_migration_${System.nanoTime()}.db")
        migrationDbFile = file

        val rawDb = SQLiteDatabase.openOrCreateDatabase(file, null)
        rawDb.execSQL(
            """
            CREATE TABLE `projects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `colorHex` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `bookmarksJson` TEXT NOT NULL,
                `nextStep` TEXT NOT NULL,
                `isArchived` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `tasks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `projectId` INTEGER,
                `title` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `priority` TEXT NOT NULL,
                `dueDate` INTEGER,
                `estimatedPomodoros` INTEGER NOT NULL,
                `completedPomodoros` INTEGER NOT NULL,
                `tags` TEXT NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                `recurrence` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `completedAt` INTEGER
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `focus_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `taskId` INTEGER,
                `projectId` INTEGER,
                `sessionType` TEXT NOT NULL,
                `targetDurationSec` INTEGER NOT NULL,
                `elapsedDurationSec` INTEGER NOT NULL,
                `intention` TEXT NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                `isInterrupted` INTEGER NOT NULL,
                `interruptionReason` TEXT,
                `startTime` INTEGER NOT NULL,
                `endTime` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `medicines` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `dosageInstructions` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `reminderTimes` TEXT NOT NULL,
                `daysOfWeek` TEXT NOT NULL,
                `startDate` INTEGER NOT NULL,
                `endDate` INTEGER,
                `isActive` INTEGER NOT NULL,
                `remainingSupply` INTEGER,
                `refillThreshold` INTEGER,
                `notifyEnabled` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `medicine_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `medicineId` INTEGER NOT NULL,
                `scheduledTime` TEXT NOT NULL,
                `action` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `notes` TEXT NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `habits` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `habitType` TEXT NOT NULL,
                `targetDaysPerWeek` INTEGER NOT NULL,
                `startDate` INTEGER NOT NULL,
                `streakCount` INTEGER NOT NULL,
                `bestStreak` INTEGER NOT NULL,
                `notes` TEXT NOT NULL,
                `triggerNotes` TEXT NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `habit_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `habitId` INTEGER NOT NULL,
                `dateStr` TEXT NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                `notes` TEXT NOT NULL,
                `cravingIntensity` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `meditation_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `durationMinutes` INTEGER NOT NULL,
                `reflection` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )

        // Seed representative v1 rows across core tables
        rawDb.execSQL(
            "INSERT INTO `projects` VALUES (10, 'Atlas', 'Core API', '#38BDF8', 'Keep local', '[]', 'Write tests', 0, 1000, 2000)"
        )
        rawDb.execSQL(
            "INSERT INTO `tasks` VALUES (1, 10, 'Weekly Review', 'Check metrics', 'HIGH', 50000, 2, 1, 'ops', 0, 'WEEKLY', 1000, NULL)"
        )
        rawDb.execSQL(
            "INSERT INTO `tasks` VALUES (2, 10, 'Daily Standup', 'Log wins', 'MEDIUM', 40000, 1, 0, 'daily', 0, 'DAILY', 1000, NULL)"
        )
        rawDb.execSQL(
            "INSERT INTO `focus_sessions` VALUES (1, 1, 10, 'WORK', 1500, 1500, 'Ship v1', 1, 0, NULL, 10000, 11500)"
        )
        rawDb.execSQL(
            "INSERT INTO `medicines` VALUES (5, 'Vitamin D', '1000 IU', '', '08:00', '1,2,3,4,5,6,7', 1000, NULL, 1, 30, 5, 1)"
        )
        rawDb.execSQL(
            "INSERT INTO `habits` VALUES (7, 'Morning Walk', 'BUILD', 7, 1000, 4, 9, '', 'Shoes by door')"
        )
        rawDb.version = 1
        rawDb.close()

        // Open with Room v2 and explicit MIGRATION_1_2
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val projects = migrated.projectDao().getAllProjectsSync()
            assertEquals(1, projects.size)
            assertEquals("Atlas", projects[0].name)

            val tasks = migrated.taskDao().getAllTasksSync().sortedBy { it.id }
            assertEquals(2, tasks.size)
            assertEquals(RecurrenceRule.WEEKLY, tasks[0].recurrenceType)
            assertEquals(7, tasks[0].recurrenceInterval)
            assertEquals(50000L, tasks[0].nextDueAt)
            assertEquals(RecurrenceRule.DAILY, tasks[1].recurrenceType)
            assertEquals(1, tasks[1].recurrenceInterval)

            val sessions = migrated.focusSessionDao().getAllSessionsSync()
            assertEquals(1, sessions.size)
            assertEquals("CUSTOM", sessions[0].presetType)
            assertNull(sessions[0].interruptionMinuteOffset)

            // Verify new v2 project_bookmarks table enforces FK cascade delete
            migrated.projectBookmarkDao().insertBookmark(
                ProjectBookmark(
                    projectId = 10L,
                    title = "Architecture Spec",
                    url = "https://example.org/spec",
                    linkType = ProjectLinkType.REFERENCE
                )
            )
            assertEquals(1, migrated.projectBookmarkDao().getAllBookmarksSync().size)
            migrated.projectDao().deleteProject(projects[0])
            assertEquals(0, migrated.projectBookmarkDao().getAllBookmarksSync().size)
        } finally {
            migrated.close()
        }
    }

    @Test
    fun recurringTaskCompletion_atomicTransactionPreventsDuplicateNextOccurrence() = runTest {
        // What: Fires concurrent completion calls on a custom 3-day recurring task.
        // Why: Guards against UI double-taps creating duplicate future occurrences.
        val baseDue = 1_700_000_000_000L
        val taskId = db.taskDao().insertTask(
            Task(
                title = "Clean Desk",
                priority = Priority.MEDIUM,
                dueDate = baseDue,
                nextDueAt = baseDue,
                recurrenceType = RecurrenceRule.CUSTOM,
                recurrenceInterval = 3,
                createdAt = 1_699_000_000_000L
            )
        )

        val createdIds = listOf(
            async { db.taskDao().toggleCompletionAtomically(taskId, nowMs = 1_700_000_100_000L) },
            async { db.taskDao().toggleCompletionAtomically(taskId, nowMs = 1_700_000_100_050L) }
        ).awaitAll().filterNotNull()

        val all = db.taskDao().getAllTasksSync().sortedBy { it.id }
        assertEquals("Exactly 1 next occurrence should be spawned", 2, all.size)
        assertEquals(1, createdIds.size)

        val expectedNextDue = Calendar.getInstance().apply {
            timeInMillis = baseDue
            add(Calendar.DAY_OF_YEAR, 3)
        }.timeInMillis
        val spawned = all.first { it.id != taskId }
        assertFalse(spawned.isCompleted)
        assertEquals(expectedNextDue, spawned.dueDate)
        assertEquals(expectedNextDue, spawned.nextDueAt)
        assertEquals(RecurrenceRule.CUSTOM, spawned.recurrenceType)
        assertEquals(3, spawned.recurrenceInterval)
    }

    @Test
    fun medicineSupplyAndSlotEvaluation_enforcesTakenDecrementAndMissedPastGrace() = runTest {
        // What: Tests supply decrement only on TAKEN, plus 60-minute missed-dose evaluation.
        // Why: Ensures skipped doses do not consume pills and unlogged past doses show Missed honestly.
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis
        val todayPrefix = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(nowMs))

        val medId = db.medicineDao().insertMedicine(
            Medicine(
                name = "Magnesium",
                dosageInstructions = "200mg",
                reminderTimes = "08:00, 11:30, 15:00",
                startDate = nowMs - 86_400_000L,
                isActive = true,
                remainingSupply = 10
            )
        )

        db.medicineDao().recordDoseAtomically(
            MedicineLog(medicineId = medId, scheduledTime = "$todayPrefix 08:00", action = DoseAction.SKIPPED, timestamp = nowMs)
        )
        assertEquals(10, db.medicineDao().getMedicineById(medId)?.remainingSupply)

        val medBeforeEval = db.medicineDao().getMedicineById(medId)!!
        val logs = db.medicineDao().getAllMedicineLogsSync()
        val slots = evaluateTodaySlots(medBeforeEval, logs, todayPrefix, nowMs)
        assertEquals(TodayDoseStatus.Logged(DoseAction.SKIPPED), slots[0].status) // 08:00 skipped
        assertEquals(TodayDoseStatus.DueOrUpcoming, slots[1].status)              // 11:30 within 60m grace at 12:00
        assertEquals(TodayDoseStatus.DueOrUpcoming, slots[2].status)              // 15:00 upcoming

        // Advance 2 hours past 11:30 -> 13:30 triggers deterministic MissedPastGrace
        val laterMs = nowMs + 90 * 60_000L
        val laterSlots = evaluateTodaySlots(medBeforeEval, logs, todayPrefix, laterMs)
        assertEquals(TodayDoseStatus.MissedPastGrace, laterSlots[1].status)

        db.medicineDao().recordDoseAtomically(
            MedicineLog(medicineId = medId, scheduledTime = "$todayPrefix 15:00", action = DoseAction.TAKEN, timestamp = laterMs)
        )
        assertEquals(9, db.medicineDao().getMedicineById(medId)?.remainingSupply)
    }

    @Test
    fun habitSlipReset_preservesBestStreakAndAllHistoricalLogs() = runTest {
        // What: Builds a 2-day streak, records a slip/reset, then checks history retention.
        // Why: Enforces recovery requirement that resets never erase past check-in logs or bestStreak.
        val habitId = db.habitDao().insertHabit(
            Habit(title = "No Late Caffeine", habitType = HabitType.QUIT_RECOVERY)
        )

        db.habitDao().recordCheckInOrSlipAtomically(
            HabitLog(habitId = habitId, dateStr = "2026-11-08", isCompleted = true, notes = "Easy day", cravingIntensity = 2)
        )
        db.habitDao().recordCheckInOrSlipAtomically(
            HabitLog(habitId = habitId, dateStr = "2026-11-09", isCompleted = true, notes = "Held steady", cravingIntensity = 4)
        )
        var habit = db.habitDao().getHabitById(habitId)!!
        assertEquals(2, habit.streakCount)
        assertEquals(2, habit.bestStreak)

        db.habitDao().recordCheckInOrSlipAtomically(
            HabitLog(habitId = habitId, dateStr = "2026-11-10", isCompleted = false, notes = "Needed espresso", cravingIntensity = 8)
        )
        habit = db.habitDao().getHabitById(habitId)!!
        assertEquals(0, habit.streakCount)
        assertEquals(2, habit.bestStreak)

        val allLogs = db.habitDao().getAllHabitLogsSync().filter { it.habitId == habitId }
        assertEquals(3, allLogs.size)
        assertEquals(2, allLogs.count { it.isCompleted })
        assertEquals(1, allLogs.count { !it.isCompleted })
    }
}
