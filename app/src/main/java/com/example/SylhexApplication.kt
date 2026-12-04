package com.example

import android.app.Application
import com.example.data.AppDatabase
import com.example.data.repository.FocusRepository
import com.example.data.repository.MedicineRepository
import com.example.data.repository.RhythmRepository
import com.example.data.repository.TaskRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.engine.AudioPlaybackController
import com.example.engine.FocusSessionController
import com.example.engine.FocusShieldManager
import com.example.service.FocusTileService
import com.example.service.NotificationHelper
import com.example.widget.FocusAppWidgetProvider
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application singleton providing shared Room repositories, DataStore preferences,
 * [AudioPlaybackController], [FocusShieldManager], and application-scoped [FocusSessionController].
 * Keeping controllers here guarantees Activity, Services, Receivers, Tile, and Widget share one truth.
 */
class SylhexApplication : Application() {

    // What: Root application coroutine scope guarded by a CoroutineExceptionHandler.
    // Why: Prevents any background DataStore/audio/timer exception from escalating to Android's uncaught crash dialog.
    // Live UI behavior: Keeps background timer recovery and audio engines resilient without app-keeps-stopping dialogs.
    private val backgroundExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + backgroundExceptionHandler)

    val database by lazy { AppDatabase.getDatabase(this) }

    val preferencesRepository by lazy { UserPreferencesRepository(this) }

    val focusRepository by lazy { FocusRepository(database.focusSessionDao()) }
    val taskRepository by lazy {
        TaskRepository(database.taskDao(), database.projectDao(), database.projectBookmarkDao())
    }
    val medicineRepository by lazy { MedicineRepository(database.medicineDao()) }
    val rhythmRepository by lazy { RhythmRepository(database.habitDao(), database.meditationDao()) }

    val audioPlaybackController by lazy {
        AudioPlaybackController(
            context = this,
            prefsRepo = preferencesRepository,
            scope = applicationScope
        )
    }

    val focusShieldManager by lazy {
        FocusShieldManager(
            context = this,
            prefsRepo = preferencesRepository
        )
    }

    val focusSessionController by lazy {
        FocusSessionController(
            context = this,
            focusRepository = focusRepository,
            taskRepository = taskRepository,
            prefsRepo = preferencesRepository,
            scope = applicationScope,
            audioPlaybackController = audioPlaybackController,
            focusShieldManager = focusShieldManager,
            onSurfaceSyncRequested = {
                // What: Refreshes home-screen Widget and Quick Settings Tile on timer transitions.
                // Why: Guards against OEM Launcher/SystemUI binder exceptions crashing the active timer.
                // Live UI behavior: Widget and QS Tile stay synced while in-app Focus continues uninterrupted.
                runCatching { FocusAppWidgetProvider.requestUpdate(this) }
                runCatching { FocusTileService.requestTileRefresh(this) }
            }
        )
    }

    override fun onCreate() {
        super.onCreate()
        // What: Registers local notification channels once at app startup.
        // Why: Wrapped defensively so OEM notification-service quirks never crash cold launch.
        // Live UI behavior: Ensures timer, medicine, and media alerts appear immediately when permitted.
        runCatching { NotificationHelper.createChannels(this) }
    }
}
