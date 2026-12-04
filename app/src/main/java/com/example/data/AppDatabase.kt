package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.dao.FocusSessionDao
import com.example.data.dao.HabitDao
import com.example.data.dao.MeditationDao
import com.example.data.dao.MedicineDao
import com.example.data.dao.ProjectBookmarkDao
import com.example.data.dao.ProjectDao
import com.example.data.dao.TaskDao
import com.example.data.model.FocusSession
import com.example.data.model.Habit
import com.example.data.model.HabitLog
import com.example.data.model.MeditationLog
import com.example.data.model.Medicine
import com.example.data.model.MedicineLog
import com.example.data.model.Project
import com.example.data.model.ProjectBookmark
import com.example.data.model.Task

/**
 * Central Room database for SYLHEX Focus (v2.0, schema version 2).
 * Uses explicit schema export (`exportSchema = true`) and non-destructive migrations
 * so local user data from v1.0 is preserved across upgrades.
 */
@Database(
    entities = [
        Project::class,
        ProjectBookmark::class,
        Task::class,
        FocusSession::class,
        Medicine::class,
        MedicineLog::class,
        Habit::class,
        HabitLog::class,
        MeditationLog::class
    ],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun projectBookmarkDao(): ProjectBookmarkDao
    abstract fun taskDao(): TaskDao
    abstract fun focusSessionDao(): FocusSessionDao
    abstract fun medicineDao(): MedicineDao
    abstract fun habitDao(): HabitDao
    abstract fun meditationDao(): MeditationDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Explicit non-destructive migration from v1.0 (version 1) to v2.0 (version 2):
         * 1. Creates `project_bookmarks` table with CASCADE delete FK to `projects`.
         * 2. Rebuilds `tasks` table to replace legacy `recurrence` with `recurrenceType`,
         *    `recurrenceInterval`, and `nextDueAt` while preserving 100% of v1 tasks.
         * 3. Adds `presetType` and `interruptionMinuteOffset` columns to `focus_sessions`.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // What: Helper to inspect existing SQLite columns before altering/copying tables.
                // Why: Prevents duplicate-column or missing-column SQLiteException during v1->v2 upgrades.
                // Live UI behavior: Existing v1 user projects, tasks, and focus logs migrate cleanly on launch.
                fun tableColumns(tableName: String): Set<String> {
                    val cols = mutableSetOf<String>()
                    db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                        val nameIdx = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) {
                            if (nameIdx >= 0) cols.add(cursor.getString(nameIdx))
                        }
                    }
                    return cols
                }

                // 1. Project Bookmarks & External Reference URLs
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_bookmarks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `linkType` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_project_bookmarks_projectId` ON `project_bookmarks` (`projectId`)"
                )

                // 2. Tasks recurrence rules upgrade (preserving every v1 row and normalizing enum strings)
                val taskCols = tableColumns("tasks")
                if (!taskCols.contains("recurrenceType") || !taskCols.contains("recurrenceInterval") || !taskCols.contains("nextDueAt")) {
                    val legacyRecCol = if (taskCols.contains("recurrence")) "`recurrence`" else "'NONE'"
                    val intervalExpr = if (taskCols.contains("recurrenceInterval")) {
                        "COALESCE(`recurrenceInterval`, 1)"
                    } else {
                        "CASE UPPER(COALESCE($legacyRecCol, 'NONE')) WHEN 'WEEKLY' THEN 7 ELSE 1 END"
                    }
                    val nextDueExpr = if (taskCols.contains("nextDueAt")) "`nextDueAt`" else "`dueDate`"
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `tasks_new` (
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
                            `recurrenceType` TEXT NOT NULL,
                            `recurrenceInterval` INTEGER NOT NULL,
                            `nextDueAt` INTEGER,
                            `createdAt` INTEGER NOT NULL,
                            `completedAt` INTEGER
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO `tasks_new` (
                            `id`, `projectId`, `title`, `description`, `priority`, `dueDate`,
                            `estimatedPomodoros`, `completedPomodoros`, `tags`, `isCompleted`,
                            `recurrenceType`, `recurrenceInterval`, `nextDueAt`, `createdAt`, `completedAt`
                        )
                        SELECT
                            `id`, `projectId`, `title`, `description`, `priority`, `dueDate`,
                            `estimatedPomodoros`, `completedPomodoros`, `tags`, `isCompleted`,
                            CASE UPPER(COALESCE($legacyRecCol, 'NONE'))
                                WHEN 'DAILY' THEN 'DAILY'
                                WHEN 'WEEKLY' THEN 'WEEKLY'
                                WHEN 'CUSTOM' THEN 'CUSTOM'
                                ELSE 'NONE'
                            END,
                            $intervalExpr,
                            $nextDueExpr,
                            `createdAt`,
                            `completedAt`
                        FROM `tasks`
                        """.trimIndent()
                    )
                    db.execSQL("DROP TABLE `tasks`")
                    db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
                }

                // 3. FocusSession analytics metadata (added safely only if absent)
                val sessionCols = tableColumns("focus_sessions")
                if (!sessionCols.contains("presetType")) {
                    db.execSQL(
                        "ALTER TABLE `focus_sessions` ADD COLUMN `presetType` TEXT NOT NULL DEFAULT 'CUSTOM'"
                    )
                }
                if (!sessionCols.contains("interruptionMinuteOffset")) {
                    db.execSQL(
                        "ALTER TABLE `focus_sessions` ADD COLUMN `interruptionMinuteOffset` INTEGER"
                    )
                }
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "sylhex_focus.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
