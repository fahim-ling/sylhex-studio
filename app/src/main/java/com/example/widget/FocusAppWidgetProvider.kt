package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.SylhexApplication
import com.example.data.model.SessionType
import com.example.engine.InsightsCalculator
import com.example.engine.InsightTimeframe
import com.example.engine.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Native dark-navy Home Screen Widget (`AppWidgetProvider` + `RemoteViews`) reading strictly from
 * the application-scoped [com.example.engine.FocusSessionController] and persisted Room sessions.
 *
 * Why native RemoteViews instead of Glance:
 * - Zero additional Compose/Glance compiler dependencies or version-alignment risk while keeping
 *   an ultra-fast, dark-navy aesthetic matching SYLHEX Focus.
 *
 * Live UI behavior:
 * - Displays today's completed/logged focus minutes, live countdown/next preset, and a 1-tap
 *   Start / Pause / Resume control plus tap-anywhere to open the Focus dashboard.
 */
class FocusAppWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_TOGGLE = "com.example.widget.ACTION_WIDGET_TOGGLE"

        fun requestUpdate(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, FocusAppWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                val intent = Intent(context, FocusAppWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            } catch (_: Exception) {
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                updateAllWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_TOGGLE) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val app = context.applicationContext as? SylhexApplication
                    val controller = app?.focusSessionController
                    if (controller != null) {
                        controller.restoreFromDataStore(allowForegroundService = false)
                        when (controller.timerState.value.status) {
                            TimerStatus.RUNNING -> controller.pauseSession()
                            TimerStatus.PAUSED -> controller.resumeSession()
                            TimerStatus.IDLE, TimerStatus.FINISHED -> controller.startSession()
                        }
                        val manager = AppWidgetManager.getInstance(context)
                        val ids = manager.getAppWidgetIds(
                            ComponentName(context, FocusAppWidgetProvider::class.java)
                        )
                        updateAllWidgets(context, manager, ids)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    private suspend fun updateAllWidgets(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as? SylhexApplication ?: return
        val timerState = app.focusSessionController.timerState.value
        val todayStart = InsightsCalculator.computeCutoffMs(InsightTimeframe.TODAY)
        val sessions = runCatching { app.focusRepository.getSessionsSince(todayStart) }
        val todayMins = runCatching {
            app.database.focusSessionDao().getAllSessionsSync()
                .filter { it.sessionType == SessionType.WORK && it.startTime >= todayStart }
                .sumOf { it.elapsedDurationSec } / 60
        }.getOrDefault(0)
        // Avoid unused variable warning cleanly
        sessions.hashCode()

        val mins = timerState.remainingSec / 60
        val secs = timerState.remainingSec % 60
        val timeFormatted = String.format("%02d:%02d", mins, secs)

        val statusLine = when (timerState.status) {
            TimerStatus.RUNNING -> {
                val label = when (timerState.sessionType) {
                    SessionType.WORK -> timerState.intention.ifBlank { "Focusing (${timerState.presetType})" }
                    SessionType.SHORT_BREAK -> "Short Break"
                    SessionType.LONG_BREAK -> "Long Break"
                }
                "Active • $label"
            }
            TimerStatus.PAUSED -> "Paused • ${timerState.intention.ifBlank { "Tap Resume" }}"
            TimerStatus.IDLE, TimerStatus.FINISHED -> {
                "Ready (${timerState.presetType}) • ${timerState.intention.ifBlank { "Tap Start" }}"
            }
        }

        val btnLabel = when (timerState.status) {
            TimerStatus.RUNNING -> "Pause"
            TimerStatus.PAUSED -> "Resume"
            TimerStatus.IDLE, TimerStatus.FINISHED -> "Start"
        }

        val openAppPending = PendingIntent.getActivity(
            context,
            301,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val togglePending = PendingIntent.getBroadcast(
            context,
            302,
            Intent(context, FocusAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_TOGGLE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_focus).apply {
                setTextViewText(R.id.widget_today_minutes, "• Today: ${todayMins}m")
                setTextViewText(R.id.widget_timer_text, timeFormatted)
                setTextViewText(R.id.widget_status_text, statusLine)
                setTextViewText(R.id.widget_action_btn, btnLabel)
                setOnClickPendingIntent(R.id.widget_root, openAppPending)
                setOnClickPendingIntent(R.id.widget_action_btn, togglePending)
            }
            manager.updateAppWidget(widgetId, views)
        }
    }
}
