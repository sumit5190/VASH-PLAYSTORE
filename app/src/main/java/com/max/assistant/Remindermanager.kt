package com.max.assistant

import android.R
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.Calendar
import java.util.Locale

// ── Broadcast Receiver — alarm fire hone pe Max bolti hai + notification ──
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        context ?: return
        val message = intent?.getStringExtra("reminder_message") ?: "Reminder Boss!"
        val triggerMs = intent?.getLongExtra("reminder_trigger_ms", 0L) ?: 0L
        Log.d("ReminderReceiver", "⏰ Reminder fired: $message")

        // Mark completed in database
        try {
            if (triggerMs > 0) {
                DatabaseHelper(context).markReminderCompleted(triggerMs)
            }
        } catch (e: Exception) {
            Log.e("ReminderReceiver", "Error marking reminder completed: ${e.message}")
        }

        // 1. Notification hamesha dikhao — chahe Max bole ya na bole
        showReminderNotification(context, message)

        // 2. Max ko bolne ke liye WakeWordService instance use karo
        val mjMessage = "Boss, aapka reminder hai: $message"

        when {
            // ── Case A: Main Gemini session active hai — inject karo ──
            WakeWordService.activeInstance?.isGeminiActive() == true -> {
                Log.d("ReminderReceiver", "💉 Injecting reminder to active session")
                WakeWordService.activeInstance?.injectReminderMessage(mjMessage)
            }

            // ── Case B: Session nahi hai — one-shot Gemini start karo ──
            else -> {
                Log.d("ReminderReceiver", "🔔 Starting one-shot session for reminder")
                WakeWordService.activeInstance?.startReminderSession(mjMessage)
                    ?: Log.w("ReminderReceiver", "⚠️ WakeWordService not running — only notification shown")
            }
        }
    }

    private fun showReminderNotification(context: Context, message: String) {
        val channelId = "reminder_channel"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "MJ Reminders", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "MJ ke reminders"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }

        val notif = NotificationCompat.Builder(context, channelId)
            .setContentTitle("⏰ Vash Reminder")
            .setContentText(message)
            .setSmallIcon(com.max.assistant.R.drawable.ic_notification_vash)
            .setColor(0xFFF3C64F.toInt())
            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(context.resources, com.max.assistant.R.drawable.app_logo))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()

        nm.notify(System.currentTimeMillis().toInt(), notif)
    }
}

// ── Main Manager ──────────────────────────────────────────────────────
object ReminderManager {

    private const val TAG = "ReminderManager"

    fun setReminder(context: Context, timeStr: String, message: String, isAlarm: Boolean = false): String {
        val triggerMs = parseTime(timeStr) ?: return "Boss, yeh time samajh nahi aaya: \"$timeStr\""

        val now = System.currentTimeMillis()
        if (triggerMs <= now) return "Boss, yeh time toh nikal gaya. Aage ka time bolo!"

        val diffMin = (triggerMs - now) / 60_000
        val diffSec = (triggerMs - now) / 1000

        // 1. Save in persistent SQLite database
        try {
            DatabaseHelper(context).saveReminder(message, triggerMs)
            Log.d(TAG, "💾 Saved reminder in DB: $message at $triggerMs")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save reminder in DB: ${e.message}")
        }

        // 2. Apne custom internal system mein schedule karo (jis se voice/TTS trigger ho)
        scheduleAlarm(context, triggerMs, message)

        // 3. Default System Clock App mein Alarm ya Timer set karo
        val clockSet = setSystemClockAlarmOrTimer(context, timeStr, triggerMs, message, isAlarm)

        if (isAlarm) {
            val cal = Calendar.getInstance().apply { timeInMillis = triggerMs }
            val hour24 = cal.get(Calendar.HOUR_OF_DAY)
            val min = cal.get(Calendar.MINUTE)
            val amPm = if (hour24 < 12) "AM" else "PM"
            val hour12 = when {
                hour24 == 0 -> 12
                hour24 > 12 -> hour24 - 12
                else -> hour24
            }
            val formattedTime = String.format(Locale.getDefault(), "%d:%02d %s", hour12, min, amPm)
            return if (clockSet) {
                "Theek hai Boss! $formattedTime ka alarm laga diya hai!"
            } else {
                "Theek hai Boss! $formattedTime ka alarm schedule kar diya hai!"
            }
        }

        return when {
            diffSec < 60 -> "Theek hai Boss! $diffSec second mein yaad dilaungi — \"$message\""
            diffMin < 60 -> "Theek hai Boss! $diffMin minute mein yaad dilaungi — \"$message\""
            else -> {
                val h = diffMin / 60
                val m = diffMin % 60
                val timeLabel = if (m > 0) "$h ghante $m minute" else "$h ghante"
                "Theek hai Boss! $timeLabel mein yaad dilaungi — \"$message\""
            }
        }
    }

    private fun setSystemClockAlarmOrTimer(
        context: Context,
        timeStr: String,
        triggerMs: Long,
        message: String,
        isAlarm: Boolean = false
    ): Boolean {
        try {
            val now = System.currentTimeMillis()
            val diffSec = ((triggerMs - now) / 1000).toInt()
            val s = timeStr.lowercase(Locale.getDefault())

            // Check if relative time (e.g. seconds/minutes) under 1 hour or contains explicit timer keywords
            val relativeRegex = Regex("""(\d+)\s*(minute|min|second|sec|ghante|ghanta|hour|hrs?)""")
            val isRelative = relativeRegex.containsMatchIn(s)
            val isTimerRequested = !isAlarm && (s.contains("timer") || s.contains("sec") || s.contains("second") || (isRelative && diffSec in 1..3599))

            if (isTimerRequested && diffSec > 0) {
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, diffSec)
                    putExtra(AlarmClock.EXTRA_MESSAGE, message)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    Log.d(TAG, "⏱️ System Timer set for $diffSec seconds: $message")
                    return true
                }
            } else {
                val cal = Calendar.getInstance().apply { timeInMillis = triggerMs }
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                val minute = cal.get(Calendar.MINUTE)

                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    putExtra(AlarmClock.EXTRA_MESSAGE, message)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    try {
                        context.startActivity(intent)
                        Log.d(TAG, "⏰ System Alarm set for $hour:$minute: $message")
                        return true
                    } catch (e: Exception) {
                        Log.w(TAG, "EXTRA_SKIP_UI failed, retrying with UI: ${e.message}")
                        intent.putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        context.startActivity(intent)
                        return true
                    }
                } else {
                    Log.w(TAG, "⚠️ No Clock app resolved ACTION_SET_ALARM")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to set system clock alarm/timer: ${e.message}", e)
        }
        return false
    }

    fun scheduleAlarm(context: Context, triggerMs: Long, message: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("reminder_message", message)
            putExtra("reminder_trigger_ms", triggerMs)
        }

        val requestCode = (triggerMs % Int.MAX_VALUE).toInt()
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            else -> am.setExact(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }

        Log.d(TAG, "⏰ Alarm set for: $triggerMs (msg: $message)")
    }

    private fun parseTime(input: String): Long? {
        val s = input.lowercase(Locale.getDefault()).trim()
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()

        // ── RELATIVE: "aadha ghanta" / "half an hour" ──
        if (s.contains("aadha ghant") || s.contains("half hour") || s.contains("half an hour")) {
            return now + 30 * 60_000L
        }

        // ── RELATIVE: "X minute/second/ghante mein" ──
        val relativeRegex = Regex("""(\d+)\s*(minute|min|mins|second|sec|secs|ghante|ghanta|hour|hours|hrs|hr)""")
        relativeRegex.find(s)?.let { match ->
            val value = match.groupValues[1].toLongOrNull() ?: return@let
            val unit = match.groupValues[2]
            val msToAdd = when {
                unit.startsWith("sec") -> value * 1000L
                unit.startsWith("min") -> value * 60_000L
                unit.startsWith("ghant") || unit.startsWith("hour") || unit.startsWith("hr") -> value * 3_600_000L
                else -> return@let
            }
            return now + msToAdd
        }

        // ── ABSOLUTE: "07:00", "7:30 AM", "19:30", "7.30 pm", "6 am", "7 baje", "subah 7" ──
        // Prefer matching a number that is explicitly followed by :MM, .MM, am/pm, or baje, or standalone hour 0..23
        val explicitMatch = Regex("""(\d{1,2})[:.](\d{2})(?::\d{2})?\s*(a\.?m\.?|p\.?m\.?)?""").find(s)
            ?: Regex("""(\d{1,2})\s*(a\.?m\.?|p\.?m\.?|baje|baj)""").find(s)
            ?: Regex("""\b(\d{1,2})\b""").find(s)?.takeIf {
                val h = it.groupValues[1].toIntOrNull() ?: -1
                h in 0..23
            }

        explicitMatch?.let { match ->
            val rawHourStr = match.groupValues[1]
            val hour = rawHourStr.toIntOrNull() ?: return@let
            val minute = if (match.groupValues.size > 2 && match.groupValues[2].all { it.isDigit() } && match.groupValues[2].isNotEmpty()) {
                match.groupValues[2].toIntOrNull() ?: 0
            } else {
                0
            }
            val merStr = match.groupValues.lastOrNull()?.replace(".", "")?.lowercase() ?: ""

            if (hour !in 0..23 || minute !in 0..59) return@let

            val hasExplicitAm = merStr == "am" || s.contains("subah") || s.contains("morning") || s.contains("savere")
            val hasExplicitPm = merStr == "pm" || s.contains("raat") || s.contains("night") ||
                    s.contains("shaam") || s.contains("evening") || (s.contains("dopahar") && hour in 1..5)
            val is24HourFormat = hour >= 13 || hour == 0 || (rawHourStr.length == 2 && rawHourStr.startsWith("0"))

            var targetHour = hour
            when {
                hasExplicitPm -> {
                    if (hour in 1..11) targetHour = hour + 12
                    else if (hour == 12) targetHour = 12
                }
                hasExplicitAm -> {
                    if (hour == 12) targetHour = 0
                }
                is24HourFormat -> {
                    targetHour = hour
                }
                else -> {
                    // Ambiguous 1..12 without AM/PM/subah/shaam: pick nearest future occurrence
                    val amCal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, if (hour == 12) 0 else hour)
                        set(Calendar.MINUTE, minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val pmCal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, if (hour == 12) 12 else hour + 12)
                        set(Calendar.MINUTE, minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (!s.contains("kal") && !s.contains("tomorrow")) {
                        targetHour = when {
                            amCal.timeInMillis > now -> amCal.get(Calendar.HOUR_OF_DAY)
                            pmCal.timeInMillis > now -> pmCal.get(Calendar.HOUR_OF_DAY)
                            else -> amCal.get(Calendar.HOUR_OF_DAY) // Next day morning
                        }
                    }
                }
            }

            cal.set(Calendar.HOUR_OF_DAY, targetHour)
            cal.set(Calendar.MINUTE, minute)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)

            if (s.contains("kal") || s.contains("tomorrow")) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            } else if (cal.timeInMillis <= now) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }

            return cal.timeInMillis
        }

        return null
    }
}