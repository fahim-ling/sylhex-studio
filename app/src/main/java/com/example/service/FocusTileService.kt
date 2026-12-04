package com.example.service

import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.MainActivity
import com.example.SylhexApplication
import com.example.data.model.SessionType
import com.example.engine.TimerState
import com.example.engine.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile synchronized with the application-scoped
 * [com.example.engine.FocusSessionController].
 *
 * Why this exists:
 * - Lets the user check timer state and Start/Pause Focus straight from the Android Quick Settings shade.
 * - Guards against Android 14/15 `ForegroundServiceStartNotAllowedException` when toggling from a
 *   backgrounded/locked Quick Settings state, falling back safely to launching `MainActivity`.
 *
 * Live UI behavior:
 * - Shows `STATE_ACTIVE` while running and `STATE_INACTIVE` while idle/paused, with remaining time
 *   in the tile subtitle on Android 10+.
 */
@RequiresApi(Build.VERSION_CODES.N)
class FocusTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observerJob: Job? = null

    companion object {
        fun requestTileRefresh(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    requestListeningState(
                        context,
                        ComponentName(context, FocusTileService::class.java)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        val controller = (application as? SylhexApplication)?.focusSessionController ?: return
        observerJob?.cancel()
        observerJob = tileScope.launch {
            controller.timerState.collectLatest { state ->
                applyStateToTile(state)
            }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        observerJob?.cancel()
        observerJob = null
    }

    override fun onClick() {
        super.onClick()
        val controller = (application as? SylhexApplication)?.focusSessionController
        if (controller == null) {
            openAppFallback()
            return
        }

        val action: () -> Unit = {
            try {
                when (controller.timerState.value.status) {
                    TimerStatus.RUNNING -> controller.pauseSession()
                    TimerStatus.PAUSED -> controller.resumeSession()
                    TimerStatus.IDLE, TimerStatus.FINISHED -> controller.startSession()
                }
                applyStateToTile(controller.timerState.value)
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                    openAppFallback()
                } else {
                    openAppFallback()
                }
            }
        }

        if (isLocked) {
            unlockAndRun(action)
        } else {
            action()
        }
    }

    private fun applyStateToTile(state: TimerState) {
        val tile = qsTile ?: return
        val mins = state.remainingSec / 60
        val secs = state.remainingSec % 60
        val formatted = String.format("%02d:%02d", mins, secs)

        tile.label = "SYLHEX Focus"
        tile.state = when (state.status) {
            TimerStatus.RUNNING -> Tile.STATE_ACTIVE
            TimerStatus.PAUSED, TimerStatus.IDLE, TimerStatus.FINISHED -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (state.status) {
                TimerStatus.RUNNING -> {
                    val phase = when (state.sessionType) {
                        SessionType.WORK -> "Focus"
                        SessionType.SHORT_BREAK -> "Break"
                        SessionType.LONG_BREAK -> "Recovery"
                    }
                    "$formatted • $phase"
                }
                TimerStatus.PAUSED -> "Paused • $formatted"
                TimerStatus.IDLE, TimerStatus.FINISHED -> "Start ${state.workDurationMin}m"
            }
        }
        try {
            tile.updateTile()
        } catch (_: Exception) {
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAppFallback() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    401,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        observerJob?.cancel()
        tileScope.cancel()
    }
}
