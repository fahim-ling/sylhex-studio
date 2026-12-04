package com.example.engine

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.data.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.first

/**
 * Manages the optional **Focus Shield (Auto Do-Not-Disturb)** policy.
 *
 * Why this exists:
 * - Persists the user's pre-session `currentInterruptionFilter` into DataStore before switching
 *   to `INTERRUPTION_FILTER_PRIORITY`, ensuring their original ring/DND mode is never lost even
 *   if the app process is killed mid-session.
 * - Guards every `NotificationManager` policy call with `isNotificationPolicyAccessGranted` and
 *   `try/catch (SecurityException)` so revoking DND access mid-session never crashes the app.
 *
 * Live UI behavior:
 * - When enabled and granted, Focus WORK sessions engage Priority DND automatically and restore
 *   the saved filter on Pause, Break, Finish, Cancel, or process recovery.
 */
class FocusShieldManager(
    private val context: Context,
    private val prefsRepo: UserPreferencesRepository
) {
    private val notificationManager: NotificationManager?
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun isPolicyAccessGranted(): Boolean {
        return try {
            notificationManager?.isNotificationPolicyAccessGranted == true
        } catch (_: Exception) {
            false
        }
    }

    fun buildPolicyAccessIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Engages Focus Shield (Priority DND) if the user opted in and granted policy access.
     * Preserves the original interruption filter in DataStore if not already saved.
     */
    suspend fun engageIfEnabled() {
        val enabled = prefsRepo.focusShieldEnabled.first()
        if (!enabled) return
        val nm = notificationManager ?: return
        if (!isPolicyAccessGranted()) return

        try {
            val savedFilter = prefsRepo.previousInterruptionFilter.first()
            if (savedFilter == UserPreferencesRepository.NO_SAVED_FILTER) {
                prefsRepo.setPreviousInterruptionFilter(nm.currentInterruptionFilter)
            }
            if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            }
        } catch (_: SecurityException) {
            // Permission revoked mid-session; degrade silently without crashing.
        } catch (_: Exception) {
        }
    }

    /**
     * Restores the user's persisted interruption filter if Focus Shield modified it.
     * Clears the DataStore marker afterwards so subsequent manual DND changes aren't overwritten.
     */
    suspend fun restorePreviousFilterIfSaved() {
        val savedFilter = prefsRepo.previousInterruptionFilter.first()
        if (savedFilter == UserPreferencesRepository.NO_SAVED_FILTER) return

        val nm = notificationManager
        try {
            if (nm != null && isPolicyAccessGranted()) {
                nm.setInterruptionFilter(savedFilter)
            }
        } catch (_: SecurityException) {
            // Permission revoked mid-session; never crash.
        } catch (_: Exception) {
        } finally {
            prefsRepo.setPreviousInterruptionFilter(UserPreferencesRepository.NO_SAVED_FILTER)
        }
    }
}
