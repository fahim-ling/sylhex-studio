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
import com.example.MainActivity
import com.example.SylhexApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground media playback service (`foregroundServiceType="mediaPlayback"`) exposing
 * lock-screen and notification transport controls linked to [com.example.engine.AudioPlaybackController.mediaSession].
 */
class AudioPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observerJob: Job? = null

    companion object {
        const val ACTION_START = "com.example.service.MEDIA_START"
        const val ACTION_PLAY_PAUSE = "com.example.service.MEDIA_PLAY_PAUSE"
        const val ACTION_STOP = "com.example.service.MEDIA_STOP"

        fun startService(context: Context) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as? SylhexApplication)?.audioPlaybackController

        when (intent?.action) {
            ACTION_STOP -> {
                controller?.pause()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> {
                controller?.togglePlayPause()
            }
        }

        startMediaForeground()
        observePlayback()
        return START_STICKY
    }

    private fun startMediaForeground() {
        val controller = (application as? SylhexApplication)?.audioPlaybackController ?: return
        val state = controller.playbackState.value
        val notification = buildMediaNotification(state.currentTrackTitle, state.isPlaying)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NotificationHelper.NOTIFICATION_ID_MEDIA,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NotificationHelper.NOTIFICATION_ID_MEDIA, notification)
            }
        }
    }

    private fun observePlayback() {
        val controller = (application as? SylhexApplication)?.audioPlaybackController ?: return
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            controller.playbackState.collectLatest { state ->
                val notification = buildMediaNotification(state.currentTrackTitle, state.isPlaying)
                if (state.isPlaying) {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            startForeground(
                                NotificationHelper.NOTIFICATION_ID_MEDIA,
                                notification,
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                            )
                        } else {
                            startForeground(NotificationHelper.NOTIFICATION_ID_MEDIA, notification)
                        }
                    }
                } else {
                    // Detach from foreground on pause so the notification remains swipeable yet controllable
                    runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
                    if (NotificationHelper.canPostNotifications(this@AudioPlaybackService)) {
                        runCatching {
                            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                            nm?.notify(NotificationHelper.NOTIFICATION_ID_MEDIA, notification)
                        }
                    }
                }
            }
        }
    }

    private fun buildMediaNotification(title: String, isPlaying: Boolean): Notification {
        val controller = (application as? SylhexApplication)?.audioPlaybackController
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPausePending = PendingIntent.getService(
            this,
            11,
            Intent(this, AudioPlaybackService::class.java).apply { action = ACTION_PLAY_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            12,
            Intent(this, AudioPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1)
        controller?.mediaSessionToken?.let { mediaStyle.setMediaSession(it) }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NotificationHelper.CHANNEL_MEDIA_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        // What: Attaches the full-color brand logo as the media notification artwork.
        // Why: Provides consistent brand identity on lock-screen and shade media controls.
        // How it looks to user: Displays the hourglass logo alongside play/pause and stop controls during audio playback.
        return builder
            .setContentTitle(title)
            .setContentText(if (isPlaying) "SYLHEX Listening Studio • Playing" else "SYLHEX Listening Studio • Paused")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setLargeIcon(NotificationHelper.brandLargeIcon(this))
            .setContentIntent(openAppIntent)
            .setOngoing(isPlaying)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this,
                        if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                    ),
                    if (isPlaying) "Pause" else "Play",
                    playPausePending
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this,
                        android.R.drawable.ic_delete
                    ),
                    "Stop",
                    stopPending
                ).build()
            )
            .setStyle(mediaStyle)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        observerJob?.cancel()
        serviceScope.cancel()
    }
}
