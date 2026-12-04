package com.example.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.model.Medicine
import com.example.engine.AsrMethod
import com.example.engine.CalculationMethod
import com.example.engine.PrayerTimeCalculator
import java.util.Calendar

/**
 * Schedules and cancels local exact alarms via [AlarmManager] for active Medication schedules
 * and (when explicitly enabled) Prayer times. Falls back gracefully to inexact `setAndAllowWhileIdle`
 * if `SCHEDULE_EXACT_ALARM` has not been granted by the user on Android 12+.
 */
object AlarmScheduler {

    const val ACTION_MEDICINE_ALARM = "com.example.service.ACTION_MEDICINE_ALARM"
    const val ACTION_PRAYER_ALARM = "com.example.service.ACTION_PRAYER_ALARM"

    const val EXTRA_MEDICINE_ID = "extra_medicine_id"
    const val EXTRA_MEDICINE_NAME = "extra_medicine_name"
    const val EXTRA_MEDICINE_DOSAGE = "extra_medicine_dosage"
    const val EXTRA_TIME_STR = "extra_time_str"
    const val EXTRA_PRAYER_NAME = "extra_prayer_name"
    const val EXTRA_PRAYER_TIME = "extra_prayer_time"

    private const val MED_REQUEST_BASE = 20_000
    private const val PRAYER_REQUEST_BASE = 30_000
    private const val MAX_SLOTS_PER_MED = 8

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            alarmManager.canScheduleExactAlarms()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reconciles all medication alarms: cancels alarms for paused/expired medications and
     * schedules the next valid firing timestamp for each active medication reminder slot.
     */
    fun rescheduleAllMedicationAlarms(context: Context, medicines: List<Medicine>, nowMs: Long = System.currentTimeMillis()) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        medicines.forEach { med ->
            // Cancel existing slots first so edits/pauses never leave stale alarms behind.
            for (slot in 0 until MAX_SLOTS_PER_MED) {
                cancelPendingIntent(alarmManager, context, medRequestCode(med.id, slot), ACTION_MEDICINE_ALARM)
            }

            if (!med.isActive || !med.notifyEnabled) return@forEach
            if (med.endDate != null && nowMs > endOfDayMs(med.endDate)) return@forEach

            val times = med.reminderTimes.split(",")
                .map { it.trim() }
                .filter { it.matches(Regex("\\d{1,2}:\\d{2}")) }
                .take(MAX_SLOTS_PER_MED)

            val allowedDays = med.daysOfWeek.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .toSet()
                .ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }

            times.forEachIndexed { index, timeStr ->
                val triggerAt = computeNextMedicineTriggerMs(
                    timeStr = timeStr,
                    allowedDays = allowedDays,
                    startDateMs = med.startDate,
                    endDateMs = med.endDate,
                    nowMs = nowMs
                ) ?: return@forEachIndexed

                val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = ACTION_MEDICINE_ALARM
                    putExtra(EXTRA_MEDICINE_ID, med.id)
                    putExtra(EXTRA_MEDICINE_NAME, med.name)
                    putExtra(EXTRA_MEDICINE_DOSAGE, med.dosageInstructions)
                    putExtra(EXTRA_TIME_STR, timeStr)
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    medRequestCode(med.id, index),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                scheduleSafely(alarmManager, context, triggerAt, pi)
            }
        }
    }

    fun cancelMedicationAlarms(context: Context, medicineId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        for (slot in 0 until MAX_SLOTS_PER_MED) {
            cancelPendingIntent(alarmManager, context, medRequestCode(medicineId, slot), ACTION_MEDICINE_ALARM)
        }
    }

    /**
     * Schedules or cancels all 5 daily prayer alarms depending on [enabled].
     * When [enabled] is false, every prayer alarm is immediately cancelled.
     */
    fun reschedulePrayerAlarms(
        context: Context,
        enabled: Boolean,
        cityName: String,
        method: CalculationMethod,
        asrMethod: AsrMethod,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        // Always clear existing prayer alarms before re-evaluating.
        for (slot in 0 until 5) {
            cancelPendingIntent(alarmManager, context, PRAYER_REQUEST_BASE + slot, ACTION_PRAYER_ALARM)
        }
        if (!enabled) return

        val preset = PrayerTimeCalculator.POPULAR_CITIES.firstOrNull { it.name == cityName }
            ?: PrayerTimeCalculator.POPULAR_CITIES[2]
        val calToday = Calendar.getInstance().apply { timeInMillis = nowMs }
        val scheduleToday = PrayerTimeCalculator.calculate(
            calendar = calToday,
            latitude = preset.lat,
            longitude = preset.lng,
            timezoneHours = preset.timezoneHours,
            method = method,
            asrMethod = asrMethod
        )
        val calTomorrow = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val scheduleTomorrow = PrayerTimeCalculator.calculate(
            calendar = calTomorrow,
            latitude = preset.lat,
            longitude = preset.lng,
            timezoneHours = preset.timezoneHours,
            method = method,
            asrMethod = asrMethod
        )

        val todaySlots = listOf(
            "Fajr" to scheduleToday.fajr,
            "Dhuhr" to scheduleToday.dhuhr,
            "Asr" to scheduleToday.asr,
            "Maghrib" to scheduleToday.maghrib,
            "Isha" to scheduleToday.isha
        )
        val tomorrowSlots = listOf(
            "Fajr" to scheduleTomorrow.fajr,
            "Dhuhr" to scheduleTomorrow.dhuhr,
            "Asr" to scheduleTomorrow.asr,
            "Maghrib" to scheduleTomorrow.maghrib,
            "Isha" to scheduleTomorrow.isha
        )

        todaySlots.forEachIndexed { index, (name, timeStr) ->
            val todayTrigger = parseTimeOnDay(calToday, timeStr)
            val (triggerAt, targetTimeStr) = if (todayTrigger > nowMs + 1000L) {
                todayTrigger to timeStr
            } else {
                val tmrwTime = tomorrowSlots[index].second
                parseTimeOnDay(calTomorrow, tmrwTime) to tmrwTime
            }

            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_PRAYER_ALARM
                putExtra(EXTRA_PRAYER_NAME, name)
                putExtra(EXTRA_PRAYER_TIME, targetTimeStr)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                PRAYER_REQUEST_BASE + index,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleSafely(alarmManager, context, triggerAt, pi)
        }
    }

    private fun scheduleSafely(
        alarmManager: AlarmManager,
        context: Context,
        triggerAtMs: Long,
        pendingIntent: PendingIntent
    ) {
        // What: Schedules exact alarm when permitted, falling back to inexact or safe no-op.
        // Why: Prevents SecurityException or IllegalStateException (OEM 500-alarm cap) crashes.
        // Live UI behavior: Reminders fire on time when allowed without destabilizing app launch.
        try {
            if (canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } catch (_: Exception) {}
        } catch (_: Exception) {}
    }

    private fun cancelPendingIntent(
        alarmManager: AlarmManager,
        context: Context,
        requestCode: Int,
        action: String
    ) {
        try {
            val intent = Intent(context, AlarmReceiver::class.java).apply { this.action = action }
            val pi = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        } catch (_: Exception) {}
    }

    private fun medRequestCode(medicineId: Long, slotIndex: Int): Int =
        MED_REQUEST_BASE + ((medicineId.toInt() % 1000) * MAX_SLOTS_PER_MED) + slotIndex

    private fun computeNextMedicineTriggerMs(
        timeStr: String,
        allowedDays: Set<Int>,
        startDateMs: Long,
        endDateMs: Long?,
        nowMs: Long
    ): Long? {
        val parts = timeStr.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val startFloor = startOfDayMs(startDateMs)
        val endCeiling = endDateMs?.let { endOfDayMs(it) }

        for (dayOffset in 0..7) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, dayOffset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val trigger = cal.timeInMillis
            if (trigger <= nowMs + 1000L) continue
            if (trigger < startFloor) continue
            if (endCeiling != null && trigger > endCeiling) return null

            // Convert Calendar.DAY_OF_WEEK (Sun=1..Sat=7) to ISO-style 1=Mon..7=Sun
            val isoDay = when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                else -> 7
            }
            if (isoDay in allowedDays) return trigger
        }
        return null
    }

    private fun parseTimeOnDay(baseDay: Calendar, hhMm: String): Long {
        val parts = hhMm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return (baseDay.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun startOfDayMs(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun endOfDayMs(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis
}
