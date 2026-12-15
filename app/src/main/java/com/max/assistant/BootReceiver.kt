package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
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

            // 2. Start WakeWordService if wake word is enabled
            try {
                val prefs = AppPreferences(context)
                if (prefs.isServiceEnabled) {
                    val serviceIntent = Intent(context, WakeWordService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                    Log.d(TAG, "🎙️ WakeWordService started after boot")
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error starting WakeWordService on boot: ${e.message}")
            }
        }
    }
}