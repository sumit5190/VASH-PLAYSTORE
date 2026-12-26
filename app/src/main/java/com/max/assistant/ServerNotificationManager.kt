package com.max.assistant

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class ServerNotificationItem(
    val id: String,
    val type: String,
    val title: String,
    val message: String,
    val actionLabel: String = "",
    val actionUrl: String = "",
    val createdAt: Long = 0L,
    val createdAtReadable: String = ""
)

/**
 * Fetches broadcast notifications & automatic 3-day subscription expiry reminders
 * from the backend server (`/api/playstore/notifications`), exposes them to the
 * Home screen Liquid Glass notification card, and posts real Android system
 * notifications once per unique notification ID.
 */
object ServerNotificationManager {
    private const val TAG = "ServerNotifManager"
    private const val CHANNEL_ID = "vash_announcements"
    private const val CHANNEL_NAME = "Vash AI Updates & Alerts"
    private const val PREFS_NAME = "vash_server_notifs"
    private const val KEY_SEEN_IDS = "seen_ids"
    private const val MAX_SEEN_IDS = 120

    private val _notifications = MutableStateFlow<List<ServerNotificationItem>>(emptyList())
    val notifications: StateFlow<List<ServerNotificationItem>> = _notifications.asStateFlow()

    @Volatile
    private var lastSyncMs: Long = 0L

    suspend fun syncFromServer(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) {
            _notifications.value = emptyList()
            return@withContext
        }

        val now = System.currentTimeMillis()
        if (!force && (now - lastSyncMs) < 25_000L) return@withContext
        lastSyncMs = now

        val resp = ServerApiClient.get(
            context = appCtx,
            path = "/api/playstore/notifications",
            authenticated = true
        )
        if (!resp.ok || resp.json == null) return@withContext

        val arr = resp.json.optJSONArray("notifications") ?: JSONArray()
        val parsed = mutableListOf<ServerNotificationItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val title = obj.optString("title", "").trim()
            val message = obj.optString("message", "").trim()
            if (id.isBlank() || (title.isBlank() && message.isBlank())) continue
            parsed.add(
                ServerNotificationItem(
                    id = id,
                    type = obj.optString("type", "broadcast").trim(),
                    title = title.ifBlank { "Vash AI" },
                    message = message,
                    actionLabel = obj.optString("actionLabel", "").trim(),
                    actionUrl = obj.optString("actionUrl", "").trim(),
                    createdAt = obj.optLong("createdAt", 0L),
                    createdAtReadable = obj.optString("createdAtReadable", "").trim()
                )
            )
        }

        _notifications.value = parsed

        val seenPrefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seenList = loadSeenIds(seenPrefs).toMutableList()
        val seenSet = seenList.toMutableSet()
        var newlyAdded = false

        // Post Android system notifications for brand-new items (newest max 2 at once to avoid spam)
        val unseen = parsed.filter { it.id !in seenSet }
        unseen.take(2).forEach { item ->
            showSystemNotification(appCtx, item)
        }
        unseen.forEach { item ->
            seenList.add(item.id)
            seenSet.add(item.id)
            newlyAdded = true
        }

        if (newlyAdded) {
            val trimmed = if (seenList.size > MAX_SEEN_IDS) {
                seenList.takeLast(MAX_SEEN_IDS)
            } else {
                seenList
            }
            seenPrefs.edit().putString(KEY_SEEN_IDS, JSONArray(trimmed).toString()).apply()
        }
    }

    private fun loadSeenIds(sp: android.content.SharedPreferences): List<String> {
        val raw = sp.getString(KEY_SEEN_IDS, "[]") ?: "[]"
        val out = mutableListOf<String>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "")
                if (id.isNotBlank()) out.add(id)
            }
        }
        return out
    }

    private fun showSystemNotification(context: Context, item: ServerNotificationItem) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                Log.d(TAG, "Skipping system notification (POST_NOTIFICATIONS not granted)")
                return
            }
        }

        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Announcements, updates, and subscription expiry reminders from Vash AI"
                    enableVibration(true)
                }
                nm.createNotificationChannel(channel)
            }

            val contentIntent = if (item.actionUrl.startsWith("https://", ignoreCase = true)) {
                Intent(Intent.ACTION_VIEW, Uri.parse(item.actionUrl))
            } else {
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                } ?: Intent(context, MainActivity::class.java)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                item.id.hashCode(),
                contentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_vash)
                .setColor(0xFFF3C64F.toInt())
                .setContentTitle(item.title)
                .setContentText(item.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            nm.notify(item.id.hashCode(), notification)
            Log.i(TAG, "Posted system notification: type=${item.type}, id=${item.id}")
        }.onFailure { e ->
            Log.w(TAG, "Failed to post system notification: ${e.message}")
        }
    }
}
