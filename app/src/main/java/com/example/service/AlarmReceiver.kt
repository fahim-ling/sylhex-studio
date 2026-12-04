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
 * Receives scheduled local Medication and optional Prayer alarms.
 * Enforces Focus-First priority for Prayer alarms and reschedules subsequent occurrences.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? SylhexApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    AlarmScheduler.ACTION_MEDICINE_ALARM -> {
                        val medId = intent.getLongExtra(AlarmScheduler.EXTRA_MEDICINE_ID, -1L)
                        val medName = intent.getStringExtra(AlarmScheduler.EXTRA_MEDICINE_NAME) ?: "Medication"
                        val dosage = intent.getStringExtra(AlarmScheduler.EXTRA_MEDICINE_DOSAGE) ?: ""
                        val timeStr = intent.getStringExtra(AlarmScheduler.EXTRA_TIME_STR) ?: ""
                        val meds = app.medicineRepository.getAllMedicinesSync()
                        val target = meds.firstOrNull { it.id == medId }
                        val now = System.currentTimeMillis()

                        if (target != null && target.isActive && target.notifyEnabled &&
                            now >= AlarmScheduler.startOfDayMs(target.startDate) &&
                            (target.endDate == null || now <= AlarmScheduler.endOfDayMs(target.endDate))
                        ) {
                            NotificationHelper.postMedicineReminder(
                                context = context,
                                medicineId = medId,
                                medicineName = medName,
                                dosage = dosage,
                                scheduledTime = timeStr
                            )
                        }
                        AlarmScheduler.rescheduleAllMedicationAlarms(context, meds, now)
                    }

                    AlarmScheduler.ACTION_PRAYER_ALARM -> {
                        val prayerName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_NAME) ?: "Prayer"
                        val prayerTime = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_TIME) ?: ""
                        // FocusSessionController checks prayerModuleEnabled & prayerFocusPolicy (NOTIFY_ONLY default)
                        app.focusSessionController.handlePrayerAlarm(prayerName, prayerTime)

                        val enabled = app.preferencesRepository.prayerModuleEnabled.first()
                        val city = app.preferencesRepository.prayerCity.first()
                        val method = app.preferencesRepository.prayerMethod.first()
                        val asr = app.preferencesRepository.asrMethod.first()
                        AlarmScheduler.reschedulePrayerAlarms(context, enabled, city, method, asr)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
