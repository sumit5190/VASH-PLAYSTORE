package com.max.assistant

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Periodically syncs server notifications in the background (even when the app is closed)
 * whenever the device has internet, and triggers 2–3 friendly idle reminder notifications
 * per day when the user hasn't talked to Max/Nova for 2+ hours.
 */
class BackgroundNotificationJobService : JobService() {

    private var serviceScope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serviceScope = scope

        scope.launch {
            try {
                ServerNotificationManager.syncFromServer(appCtx, force = true)
            } catch (e: Exception) {
                Log.w(TAG, "Background server notif sync failed: ${e.message}")
            }

            try {
                ProactiveIdleNotifier.maybeSend(appCtx)
            } catch (e: Exception) {
                Log.w(TAG, "Proactive idle notif check failed: ${e.message}")
            }

            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        serviceScope?.cancel()
        serviceScope = null
        return true
    }

    companion object {
        private const val TAG = "BgNotifJobService"
        private const val JOB_ID = 7401
        private const val PERIOD_MS = 15L * 60L * 1000L // 15 min minimum allowed by Android JobScheduler

        fun schedule(context: Context) {
            val appCtx = context.applicationContext
            val js = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val alreadyScheduled = js.allPendingJobs.any { it.id == JOB_ID }
            if (alreadyScheduled) return

            val component = ComponentName(appCtx, BackgroundNotificationJobService::class.java)
            val builder = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setPeriodic(PERIOD_MS, 5L * 60L * 1000L)
            } else {
                builder.setPeriodic(PERIOD_MS)
            }

            val result = js.schedule(builder.build())
            Log.i(TAG, "Scheduled background notification sync job: result=$result")
        }
    }
}

/**
 * Posts up to 3 warm, friendly idle check-in notifications per day when the user
 * hasn't talked to Max/Nova for 2+ hours (only during daytime 10:00 AM – 9:30 PM).
 */
object ProactiveIdleNotifier {
    private const val TAG = "ProactiveIdleNotifier"
    private const val CHANNEL_ID = "vash_idle_reminders"
    private const val CHANNEL_NAME = "Max & Nova Check-ins"
    private const val NOTIFICATION_ID = 98021

    private const val MAX_PER_DAY = 3
    private const val MIN_IDLE_MS = 2L * 60L * 60L * 1000L          // 2 hours since last talk
    private const val MIN_GAP_MS = 3L * 60L * 60L * 1000L + 30L * 60L * 1000L // 3.5 hours between check-ins

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun recordInteraction(context: Context) {
        val prefs = AppPreferences(context.applicationContext)
        prefs.lastUserTalkMs = System.currentTimeMillis()
    }

    fun maybeSend(context: Context) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        if (!prefs.isLoggedIn) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        // Daytime window only: 10:00 AM to 9:30 PM local time
        val cal = Calendar.getInstance()
        val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (minutesOfDay < 10 * 60 || minutesOfDay > 21 * 60 + 30) return

        val today = todayKey()
        if (prefs.proactiveNotifDate != today) {
            prefs.proactiveNotifDate = today
            prefs.proactiveNotifCount = 0
        }

        val countToday = prefs.proactiveNotifCount
        if (countToday >= MAX_PER_DAY) return

        val now = System.currentTimeMillis()
        val lastTalk = prefs.lastUserTalkMs
        if (lastTalk > 0L && (now - lastTalk) < MIN_IDLE_MS) return

        val lastSent = prefs.proactiveNotifLastSentMs
        if (lastSent > 0L && (now - lastSent) < MIN_GAP_MS) return

        val callName = prefs.callName.ifBlank { "Boss" }
        val isNova = prefs.isNovaActive
        val title = if (isNova) "Nova" else "Max"
        val messages = listOf(
            "2 ghante se baat nahi hui $callName, aap kya kar rahe ho?",
            "$callName, kaafi der ho gayi! Koi kaam ho to bas bol dena.",
            if (isNova) "$callName, kuch smart plan ya task ho to bolo." else "Miss kar rahi hoon $callName — ek chhota hi hello hi kar lo!",
            "Sab theek hai na $callName? Kuch help chahiye to main yahin hoon.",
            "Break le rahe ho $callName? Koi reminder lagana ho to batao.",
            "Hey $callName, main ready hoon! Koi sawaal ho to pooch lena."
        )
        val idx = (cal.get(Calendar.DAY_OF_YEAR) + countToday) % messages.size
        val body = messages[idx]

        postNotification(appCtx, title, body)
        prefs.proactiveNotifCount = countToday + 1
        prefs.proactiveNotifLastSentMs = now
        Log.i(TAG, "Posted proactive idle check-in (${countToday + 1}/$MAX_PER_DAY): $body")
    }

    private fun postNotification(context: Context, title: String, body: String) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Friendly daily check-in reminders from Max & Nova"
                    enableVibration(true)
                }
                nm.createNotificationChannel(channel)
            }

            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            } ?: Intent(context, MainActivity::class.java)

            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_vash)
                .setColor(0xFFF3C64F.toInt())
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        }.onFailure { e ->
            Log.w(TAG, "Failed posting idle reminder: ${e.message}")
        }
    }
}
