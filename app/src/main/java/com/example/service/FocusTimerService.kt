package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.SylhexApplication
import com.example.data.model.SessionType
import com.example.engine.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service (`foregroundServiceType="specialUse"`) keeping the ongoing Focus timer
 * notification synchronized with the application-scoped [com.example.engine.FocusSessionController].
 */
class FocusTimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observerJob: Job? = null

    companion object {
        const val ACTION_START = "com.example.service.ACTION_START"
        const val ACTION_STOP = "com.example.service.ACTION_STOP"
        const val ACTION_PAUSE = "com.example.service.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.service.ACTION_RESUME"
        const val ACTION_SKIP = "com.example.service.ACTION_SKIP"

        fun startService(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? SylhexApplication
        val controller = app?.focusSessionController

        when (intent?.action) {
            ACTION_STOP -> {
                controller?.cancelSession("Stopped from notification")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                controller?.pauseSession()
            }
            ACTION_RESUME -> {
                controller?.resumeSession()
            }
            ACTION_SKIP -> {
                controller?.skipBreak()
            }
        }

        startForegroundNotification()
        observeTimer()

        return START_STICKY
    }

    private fun startForegroundNotification() {
        val controller = (application as? SylhexApplication)?.focusSessionController
        val state = controller?.timerState?.value
        val mins = (state?.remainingSec ?: 1500) / 60
        val secs = (state?.remainingSec ?: 1500) % 60
        val notification = buildNotification(
            title = if (!state?.intention.isNullOrBlank()) "Focus: ${state?.intention}" else "Focus Session Active",
            content = String.format("%02d:%02d remaining", mins, secs),
            progress = 0,
            maxProgress = 100,
            isPaused = state?.status == TimerStatus.PAUSED
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NotificationHelper.NOTIFICATION_ID_TIMER,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    } else {
                        0
                    }
                )
            } else {
                startForeground(NotificationHelper.NOTIFICATION_ID_TIMER, notification)
            }
        }
    }

    private fun observeTimer() {
        val app = application as? SylhexApplication ?: return
        val controller = app.focusSessionController

        observerJob?.cancel()
        observerJob = serviceScope.launch {
            controller.timerState.collectLatest { state ->
                if (state.status == TimerStatus.IDLE) {
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                    return@collectLatest
                }

                val title = when (state.sessionType) {
                    SessionType.WORK -> if (state.intention.isNotBlank()) "Focus: ${state.intention}" else "Focus Session"
                    SessionType.SHORT_BREAK -> "Short Break"
                    SessionType.LONG_BREAK -> "Long Recovery Break"
                }

                val mins = state.remainingSec / 60
                val secs = state.remainingSec % 60
                val timeStr = String.format("%02d:%02d remaining", mins, secs)
                val statusText = if (state.status == TimerStatus.PAUSED) "$timeStr (Paused)" else timeStr

                val progress = if (state.totalDurationSec > 0) {
                    ((state.totalDurationSec - state.remainingSec).toFloat() / state.totalDurationSec * 100).toInt()
                } else 0

                val notification = buildNotification(title, statusText, progress, 100, state.status == TimerStatus.PAUSED)
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (NotificationHelper.canPostNotifications(this@FocusTimerService)) {
                    runCatching { manager?.notify(NotificationHelper.NOTIFICATION_ID_TIMER, notification) }
                }
            }
        }
    }

    private fun buildNotification(
        title: String,
        content: String,
        progress: Int,
        maxProgress: Int,
        isPaused: Boolean = false
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseResumeIntent = Intent(this, FocusTimerService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val pauseResumePending = PendingIntent.getService(
            this,
            1,
            pauseResumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FocusTimerService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // What: Attaches the full-color brand logo as the notification large icon alongside the monochrome status-bar icon.
        // Why: Gives the live timer notification recognizable SYLHEX branding without causing a solid square in the status bar.
        // How it looks to user: Shows the hourglass emblem inside the ongoing Focus countdown notification.
        return NotificationCompat.Builder(this, NotificationHelper.CHANNEL_TIMER_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setLargeIcon(NotificationHelper.brandLargeIcon(this))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(maxProgress, progress, false)
            .addAction(
                if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (isPaused) "Resume" else "Pause",
                pauseResumePending
            )
            .addAction(
                android.R.drawable.ic_delete,
                "Stop",
                stopPending
            )
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        observerJob?.cancel()
        serviceScope.cancel()
    }
}
