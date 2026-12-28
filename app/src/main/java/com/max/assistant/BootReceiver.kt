package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            Log.d(TAG, "📱 Device boot completed, initializing MAX services and restoring alarms")

            // 1. Reschedule all active future reminders from SQLite
            try {
                val db = DatabaseHelper(context)
                val activeReminders = db.getActiveReminders()
                val now = System.currentTimeMillis()
                var restoredCount = 0

                for (reminder in activeReminders) {
                    if (reminder.triggerMs > now) {
                        ReminderManager.scheduleAlarm(context, reminder.triggerMs, reminder.message)
                        restoredCount++
                    } else {
                        db.markReminderCompleted(reminder.triggerMs)
                    }
                }
                Log.d(TAG, "⏰ Successfully restored $restoredCount pending reminders after boot")
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error restoring reminders on boot: ${e.message}")
            }

            // 2. Schedule periodic background sync for server notifications & idle reminders
            try {
                BackgroundNotificationJobService.schedule(context)
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Failed scheduling BackgroundNotificationJobService on boot: ${e.message}")
            }

            // 3. Do NOT start WakeWordService (microphone/camera FGS) from BOOT_COMPLETED.
            // Android 15+ (API 35+) forbids launching restricted foreground service types
            // (microphone, camera) from BOOT_COMPLETED broadcast receivers and throws
            // ForegroundServiceStartNotAllowedException. Reminders above are safely restored.
            Log.d(TAG, "ℹ️ Skipping WakeWordService auto-start on boot for Android 15+ FGS compliance")
        }
    }
}