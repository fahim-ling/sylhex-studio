package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.SylhexApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Handles BOOT_COMPLETED, TIMEZONE_CHANGED, and TIME_SET broadcasts.
 * Reschedules active Medication and (if enabled) Prayer alarms, and reconciles persisted
 * Pomodoro timestamps safely without launching a foreground service from background boot on Android 15+.
 */
class SystemEventsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_TIME_CHANGED
        ) {
            return
        }

        val app = context.applicationContext as? SylhexApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 1. Reconcile Pomodoro timestamps without illegally starting an FGS from background boot
                app.focusSessionController.restoreFromDataStore(allowForegroundService = false)

                // 2. Reschedule active Medication alarms
                val medicines = app.medicineRepository.getAllMedicinesSync()
                AlarmScheduler.rescheduleAllMedicationAlarms(context, medicines)

                // 3. Reschedule (or cancel if disabled) Prayer alarms
                val prayerEnabled = app.preferencesRepository.prayerModuleEnabled.first()
                val city = app.preferencesRepository.prayerCity.first()
                val method = app.preferencesRepository.prayerMethod.first()
                val asr = app.preferencesRepository.asrMethod.first()
                AlarmScheduler.reschedulePrayerAlarms(context, prayerEnabled, city, method, asr)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
