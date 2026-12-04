package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Centralizes notification channel creation and permission-safe local notification dispatch
 * for Focus timer alerts, Medication reminders, optional Prayer notifications, and Media playback.
 */
object NotificationHelper {
    const val CHANNEL_TIMER_ID = "sylhex_timer_channel"
    const val CHANNEL_ALERTS_ID = "sylhex_alerts_channel"
    const val CHANNEL_MEDICINE_ID = "sylhex_medicine_channel"
    const val CHANNEL_PRAYER_ID = "sylhex_prayer_channel"
    const val CHANNEL_MEDIA_ID = "sylhex_media_channel"

    const val NOTIFICATION_ID_TIMER = 1001
    const val NOTIFICATION_ID_TIMER_RECOVERED = 1002
    const val NOTIFICATION_ID_MEDICINE_BASE = 2000
    const val NOTIFICATION_ID_PRAYER = 3001
    const val NOTIFICATION_ID_MEDIA = 4001

    @Volatile
    private var cachedBrandIcon: Bitmap? = null

    /**
     * What: Loads and caches a Binder-safe (~256x256) copy of the exact brand logo bitmap for notifications.
     * Why: Status-bar small icons require monochrome masks, while setLargeIcon renders full-color artwork without exceeding Binder limits.
     * How it looks to user: Displays the crisp full-color hourglass logo inside expanded and collapsed notification cards.
     */
    fun brandLargeIcon(context: Context): Bitmap? {
        cachedBrandIcon?.let { return it }
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_brand_logo, opts)?.also {
                cachedBrandIcon = it
            }
        } catch (_: Exception) {
            null
        }
    }

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

                val timerChannel = NotificationChannel(
                    CHANNEL_TIMER_ID,
                    "Ongoing Focus Timer",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live remaining time during active focus and break sessions"
                    setShowBadge(false)
                }

                val alertsChannel = NotificationChannel(
                    CHANNEL_ALERTS_ID,
                    "Timer Completion Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts when a Pomodoro or break session ends"
                    enableVibration(true)
                }

                val medicineChannel = NotificationChannel(
                    CHANNEL_MEDICINE_ID,
                    "Medication Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Reminders for scheduled medication doses"
                    enableVibration(true)
                }

                val prayerChannel = NotificationChannel(
                    CHANNEL_PRAYER_ID,
                    "Prayer Times",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Optional daily prayer notifications"
                    enableVibration(true)
                }

                val mediaChannel = NotificationChannel(
                    CHANNEL_MEDIA_ID,
                    "Listening Studio Playback",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Lock-screen and notification controls for focus soundscapes and tracks"
                    setShowBadge(false)
                }

                manager.createNotificationChannels(
                    listOf(timerChannel, alertsChannel, medicineChannel, prayerChannel, mediaChannel)
                )
            } catch (_: Exception) {}
        }
    }

    /**
     * Returns true when notifications can actually be posted to the user.
     */
    fun canPostNotifications(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun postMedicineReminder(
        context: Context,
        medicineId: Long,
        medicineName: String,
        dosage: String,
        scheduledTime: String
    ) {
        if (!canPostNotifications(context)) return
        val openIntent = PendingIntent.getActivity(
            context,
            (NOTIFICATION_ID_MEDICINE_BASE + medicineId.toInt()),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MEDICINE_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setLargeIcon(brandLargeIcon(context))
            .setContentTitle("Medication Reminder: $medicineName")
            .setContentText("$dosage • Scheduled at $scheduledTime")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_ID_MEDICINE_BASE + (medicineId.toInt() % 500), notification)
        } catch (_: SecurityException) {}
    }

    fun postPrayerNotification(
        context: Context,
        prayerName: String,
        prayerTime: String,
        pausedFocus: Boolean
    ) {
        if (!canPostNotifications(context)) return
        val openIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_PRAYER,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = if (pausedFocus) {
            "$prayerTime • Active Focus session paused per your preference."
        } else {
            "$prayerTime • Your active Focus timer remains undisturbed."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_PRAYER_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setLargeIcon(brandLargeIcon(context))
            .setContentTitle("$prayerName Time")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_PRAYER, notification)
        } catch (_: SecurityException) {}
    }

    /**
     * Safe fallback notification when a timer is still active after reboot/time-change
     * and Android 14/15 prohibits starting a foreground service from background boot.
     */
    fun postSessionRecoveredNotification(
        context: Context,
        remainingSec: Int,
        intention: String
    ) {
        if (!canPostNotifications(context)) return
        val mins = remainingSec / 60
        val secs = remainingSec % 60
        val openIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_TIMER_RECOVERED,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (intention.isNotBlank()) "Focus in progress: $intention" else "Focus session in progress"
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setLargeIcon(brandLargeIcon(context))
            .setContentTitle(title)
            .setContentText(String.format("%02d:%02d remaining — tap to resume live timer", mins, secs))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_TIMER_RECOVERED, notification)
        } catch (_: SecurityException) {}
    }
}
