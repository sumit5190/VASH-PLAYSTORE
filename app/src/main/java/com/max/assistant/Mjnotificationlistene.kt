package com.max.assistant

import android.app.KeyguardManager
import android.app.Notification
import android.content.Context
import android.app.RemoteInput
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

class MJNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "MJNotificationListener"

        var instance: MJNotificationListener? = null
        var onNotificationReceived: ((appName: String, title: String, body: String) -> Unit)? = null
        var activeWhatsAppCallNotification: StatusBarNotification? = null
        var activePhoneCallNotification: StatusBarNotification? = null
        var onWhatsAppCallIncoming: ((callerName: String, isVideo: Boolean) -> Unit)? = null
        var onWhatsAppCallEnded: (() -> Unit)? = null

        fun answerWhatsAppCall(): Boolean {
            val sbn = activeWhatsAppCallNotification ?: instance?.activeNotifications?.firstOrNull {
                (it.packageName == "com.whatsapp" || it.packageName == "com.whatsapp.w4b") &&
                (it.notification.category == Notification.CATEGORY_CALL ||
                 it.notification.actions?.any { a ->
                     val t = a.title?.toString()?.lowercase() ?: ""
                     t.contains("answer") || t.contains("accept") || t.contains("receive") || t.contains("join") || t.contains("उत्तर")
                 } == true)
            } ?: return false

            val actions = sbn.notification.actions ?: return false
            for (action in actions) {
                val title = action.title?.toString()?.lowercase() ?: ""
                if (title.contains("answer") || title.contains("accept") || title.contains("receive") || title.contains("join") || title.contains("उत्तर")) {
                    return try {
                        action.actionIntent.send()
                        Log.d(TAG, "✅ WhatsApp call answered via Notification Action ($title)")
                        activeWhatsAppCallNotification = null
                        true
                    } catch (e: Exception) {
                        Log.e(TAG, "❌ Failed to send WhatsApp answer PendingIntent: ${e.message}")
                        false
                    }
                }
            }
            if (actions.size >= 2) {
                return try {
                    actions[1].actionIntent.send()
                    Log.d(TAG, "✅ WhatsApp call answered via 2nd Notification Action")
                    activeWhatsAppCallNotification = null
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Failed to send WhatsApp 2nd action PendingIntent: ${e.message}")
                    false
                }
            }
            return false
        }

        fun declineWhatsAppCall(): Boolean {
            val sbn = activeWhatsAppCallNotification ?: instance?.activeNotifications?.firstOrNull {
                (it.packageName == "com.whatsapp" || it.packageName == "com.whatsapp.w4b") &&
                (it.notification.category == Notification.CATEGORY_CALL ||
                 it.notification.actions?.any { a ->
                     val t = a.title?.toString()?.lowercase() ?: ""
                     t.contains("decline") || t.contains("reject") || t.contains("dismiss") || t.contains("cancel") || t.contains("काटें") || t.contains("अस्वीकार")
                 } == true)
            } ?: return false

            val actions = sbn.notification.actions ?: return false
            for (action in actions) {
                val title = action.title?.toString()?.lowercase() ?: ""
                if (title.contains("decline") || title.contains("reject") || title.contains("dismiss") || title.contains("cancel") || title.contains("काटें") || title.contains("अस्वीकार")) {
                    return try {
                        action.actionIntent.send()
                        Log.d(TAG, "✅ WhatsApp call declined via Notification Action ($title)")
                        activeWhatsAppCallNotification = null
                        true
                    } catch (e: Exception) {
                        Log.e(TAG, "❌ Failed to send WhatsApp decline PendingIntent: ${e.message}")
                        false
                    }
                }
            }
            if (actions.isNotEmpty()) {
                return try {
                    actions[0].actionIntent.send()
                    Log.d(TAG, "✅ WhatsApp call declined via 1st Notification Action")
                    activeWhatsAppCallNotification = null
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Failed to send WhatsApp 1st action PendingIntent: ${e.message}")
                    false
                }
            }
            return false
        }

        private fun isAnswerActionTitle(t: String): Boolean {
            val lower = t.lowercase()
            return lower.contains("answer") || lower.contains("accept") || lower.contains("receive") ||
                    lower.contains("uthao") || lower.contains("उत्तर") || lower.contains("उठाएं") ||
                    lower.contains("स्वीकार") || lower.contains("pick up")
        }

        private fun isDeclineActionTitle(t: String): Boolean {
            val lower = t.lowercase()
            return lower.contains("decline") || lower.contains("reject") || lower.contains("dismiss") ||
                    lower.contains("cancel") || lower.contains("hang up") || lower.contains("काटें") ||
                    lower.contains("अस्वीकार") || lower.contains("end") || lower.contains("मना")
        }

        /**
         * Extracts the real caller name (or formatted number) from the active regular incoming call
         * notification. Fixes "anjaan number" announcements on Android 9+/12+ where
         * TelephonyManager.EXTRA_INCOMING_NUMBER arrives blank or delayed.
         */
        fun getIncomingCallerNameFromNotification(context: Context): String? {
            val candidates = mutableListOf<StatusBarNotification>()
            activePhoneCallNotification?.let { candidates.add(it) }
            instance?.activeNotifications?.let { list ->
                candidates.addAll(list.filter { sbn ->
                    val pkg = sbn.packageName ?: ""
                    pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b" &&
                        (sbn.notification.category == Notification.CATEGORY_CALL ||
                            pkg in MJAccessibilityService.DIALER_PACKAGES ||
                            sbn.notification.actions?.any {
                                isAnswerActionTitle(it.title?.toString() ?: "") ||
                                    isDeclineActionTitle(it.title?.toString() ?: "")
                            } == true)
                })
            }

            val genericTitles = setOf(
                "incoming call", "incoming voice call", "incoming video call",
                "phone", "call", "ongoing call", "ringing", "dialing",
                "in-call", "voice call", "video call", "calling", "unknown",
                "unknown caller", "private number", "इनकमिंग कॉल", "इनकमिंग वॉइस कॉल", "कॉल",
                "sim 1", "sim 2", "sim1", "sim2", "mobile", "मोबाइल", "work", "home",
                "jio", "airtel", "vi", "bsnl", "vodafone", "idea", "jio 4g", "jio 5g", "airtel 5g"
            )

            for (sbn in candidates) {
                val extras = sbn.notification.extras ?: continue
                val rawCandidates = listOfNotNull(
                    extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim(),
                    extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim(),
                    extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim(),
                    extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim(),
                    extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
                )

                for (raw in rawCandidates) {
                    if (raw.isBlank()) continue
                    val cleaned = raw
                        .replace(Regex("(?i)^(incoming\\s+(voice\\s+|video\\s+)?call\\s*(from)?\\s*[:\\-]?\\s*)"), "")
                        .replace(Regex("(?i)\\s*(is calling|calling\\.{0,3})$"), "")
                        .trim()
                    if (cleaned.isBlank() || cleaned.lowercase() in genericTitles) continue
                    val phoneDigits = cleaned.filter { it.isDigit() || it == '+' }
                    val looksLikeNumber = phoneDigits.length >= 7 &&
                        cleaned.all { it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')' }
                    return if (looksLikeNumber) {
                        CallReceiver.getContactName(context, phoneDigits)
                            ?: CallReceiver.formatNumber(phoneDigits)
                    } else {
                        cleaned
                    }
                }
            }
            return null
        }

        fun answerRegularCall(): Boolean {
            val candidates = mutableListOf<StatusBarNotification>()
            activePhoneCallNotification?.let { candidates.add(it) }
            instance?.activeNotifications?.let { list ->
                candidates.addAll(list.filter { sbn ->
                    val pkg = sbn.packageName ?: ""
                    pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b" &&
                    (sbn.notification.category == Notification.CATEGORY_CALL ||
                     pkg in MJAccessibilityService.DIALER_PACKAGES ||
                     sbn.notification.actions?.any { isAnswerActionTitle(it.title?.toString() ?: "") } == true)
                })
            }

            for (sbn in candidates) {
                val actions = sbn.notification.actions ?: continue
                for (action in actions) {
                    val title = action.title?.toString() ?: ""
                    if (isAnswerActionTitle(title)) {
                        return try {
                            action.actionIntent.send()
                            Log.d(TAG, "✅ Regular call answered via Notification Action ($title)")
                            activePhoneCallNotification = null
                            true
                        } catch (e: Exception) {
                            Log.e(TAG, "❌ Failed to send Regular call answer PendingIntent: ${e.message}")
                            false
                        }
                    }
                }
            }
            return false
        }

        fun declineRegularCall(): Boolean {
            val candidates = mutableListOf<StatusBarNotification>()
            activePhoneCallNotification?.let { candidates.add(it) }
            instance?.activeNotifications?.let { list ->
                candidates.addAll(list.filter { sbn ->
                    val pkg = sbn.packageName ?: ""
                    pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b" &&
                    (sbn.notification.category == Notification.CATEGORY_CALL ||
                     pkg in MJAccessibilityService.DIALER_PACKAGES ||
                     sbn.notification.actions?.any { isDeclineActionTitle(it.title?.toString() ?: "") } == true)
                })
            }

            for (sbn in candidates) {
                val actions = sbn.notification.actions ?: continue
                for (action in actions) {
                    val title = action.title?.toString() ?: ""
                    if (isDeclineActionTitle(title)) {
                        return try {
                            action.actionIntent.send()
                            Log.d(TAG, "✅ Regular call declined via Notification Action ($title)")
                            activePhoneCallNotification = null
                            true
                        } catch (e: Exception) {
                            Log.e(TAG, "❌ Failed to send Regular call decline PendingIntent: ${e.message}")
                            false
                        }
                    }
                }
            }
            return false
        }

        private val IGNORED_PACKAGES = setOf(
            "com.example.nova",
            "com.max.assistant",
            "android",
            "com.android.systemui",
            "com.android.phone"
        )

        private data class NotificationRecord(
            val title: String,
            val text: String,
            val postTime: Long,
            val timestamp: Long
        )

        private val recentNotifications = ConcurrentHashMap<String, NotificationRecord>()
        private val recentContentTimes = ConcurrentHashMap<String, Long>()
        // 5-minute dedup window prevents Android/OEM screen-on re-posts from repeating the same unread notification
        private const val DEDUP_WINDOW_MS = 5 * 60 * 1000L
        private const val CONTENT_DEDUP_WINDOW_MS = 90 * 1000L

        private val whatsAppAutoReplyTimes = ConcurrentHashMap<String, Long>()
        private const val WHATSAPP_AUTO_REPLY_COOLDOWN_MS = 5 * 60 * 1000L
        @Volatile private var lastSentWhatsAppReply: String = ""
        private val autoReplyExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

        fun resetWhatsAppAutoReplyState() {
            whatsAppAutoReplyTimes.clear()
            lastSentWhatsAppReply = ""
            Log.d(TAG, "🔄 WhatsApp auto-reply cooldown & state reset after unlock")
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return

        val key = sbn.key ?: return
        val pkg = sbn.packageName ?: return

        // Never read or announce our own app's notifications (Max / Nova / server alerts / check-ins)
        if (pkg == packageName) return

        // Strict consent gate: do NOT process any notification unless the user explicitly agreed
        // on the full-screen Notification Access prominent disclosure.
        val prefs = AppPreferences.getInstance(this)
        if (!prefs.notificationConsentGranted) return

        // Intercept regular call notifications for caller-name announcement ONLY (no auto-answer)
        val isCallCategory = sbn.notification.category == Notification.CATEGORY_CALL
        val isDialerPkg = pkg in MJAccessibilityService.DIALER_PACKAGES
        val hasCallActions = sbn.notification.actions?.any { a ->
            val t = a.title?.toString() ?: ""
            isAnswerActionTitle(t) || isDeclineActionTitle(t)
        } == true

        if ((isCallCategory || isDialerPkg || hasCallActions) && pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") {
            Log.d(TAG, "📞 Regular Incoming Call Notification Detected: pkg=$pkg, key=$key")
            activePhoneCallNotification = sbn
            CallReceiver.onCallerNotificationUpdated(applicationContext)
        }

        if (pkg in IGNORED_PACKAGES) return

        // ── WHATSAPP CALL INTERCEPTOR ──
        if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
            val category = sbn.notification.category ?: ""
            val extras = sbn.notification.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
            val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
            val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim() ?: ""
            val convTitle = extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim() ?: ""
            val bigTitle = extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim() ?: ""
            val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: ""
            val channelId = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                sbn.notification.channelId?.lowercase() ?: ""
            } else ""
            val actions = sbn.notification.actions

            val isMissed = category == Notification.CATEGORY_MISSED_CALL ||
                    title.contains("missed", ignoreCase = true) ||
                    text.contains("missed", ignoreCase = true) ||
                    title.contains("छूटी", ignoreCase = true) ||
                    text.contains("छूटी", ignoreCase = true)

            if (!isMissed) {
                val hasIncomingAction = actions?.any { action ->
                    val at = action.title?.toString()?.lowercase() ?: ""
                    at.contains("answer") || at.contains("accept") || at.contains("receive") ||
                    at.contains("decline") || at.contains("reject") || at.contains("उत्तर") ||
                    at.contains("अस्वीकार") || at.contains("उठा")
                } ?: false

                val combinedContent = "$title $text $subText $convTitle $bigTitle $bigText".lowercase()
                val isCallCategory = category == Notification.CATEGORY_CALL || category == "call"
                val isCallChannel = channelId.contains("call")
                val isOutgoingOrOngoing = combinedContent.contains("ongoing") ||
                        combinedContent.contains("calling") ||
                        combinedContent.contains("dialing") ||
                        combinedContent.contains("connecting") ||
                        combinedContent.contains("reconnecting") ||
                        combinedContent.contains("on hold") ||
                        combinedContent.contains("कॉल हो रही") ||
                        combinedContent.contains("चालू कॉल")
                val isIncomingText = combinedContent.contains("incoming") ||
                        combinedContent.contains("इनकमिंग") ||
                        combinedContent.contains("का कॉल")

                // Only intercept actual call notifications — never drop normal chat messages containing "call" or "vc"
                if (isCallCategory || isCallChannel || hasIncomingAction || isIncomingText) {
                    if (isOutgoingOrOngoing || (!hasIncomingAction && !isIncomingText)) {
                        Log.d(TAG, "📵 Ignoring outgoing/ongoing WhatsApp call notification: title='$title' text='$text'")
                        return
                    }
                    val isVideo = combinedContent.contains("video") ||
                            combinedContent.contains("vc") ||
                            combinedContent.contains("वीडियो") ||
                            channelId.contains("video") ||
                            actions?.any { it.title?.toString()?.contains("video", ignoreCase = true) == true } == true

                    var callerName = extractWhatsAppCallerName(title, text, convTitle, bigTitle)
                    if (isPhoneNumber(callerName)) {
                        val resolvedName = CallReceiver.getContactName(this, callerName)
                        callerName = resolvedName ?: callerName
                    }

                    Log.d(TAG, "📞 WhatsApp Call Detected: Caller='$callerName', isVideo=$isVideo, key=$key")
                    activeWhatsAppCallNotification = sbn
                    onWhatsAppCallIncoming?.invoke(callerName, isVideo)
                    return
                }
            }
        }

        if (sbn.isOngoing) return
        if (!sbn.isClearable) return
        if (sbn.notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        if (sbn.notification.flags and Notification.FLAG_NO_CLEAR != 0) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras: Bundle = sbn.notification.extras ?: return

        // Extract title and text ONCE (with full fallbacks for Samsung/Xiaomi/Vivo/Oppo/Realme/OnePlus)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim()
                ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
            ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
                ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
                ?.takeIf { it.isNotBlank() }
            ?: sbn.notification.tickerText?.toString()?.trim()
            ?: ""

        // Ignore WhatsApp's own "You:" / self-reply notification echo (never drop real sender messages)
        val isWhatsApp = pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"
        if (isWhatsApp && (
                title.equals("you", ignoreCase = true) ||
                title.equals("आप", ignoreCase = true) ||
                text.startsWith("you:", ignoreCase = true) ||
                text.startsWith("आप:", ignoreCase = true)
            )
        ) {
            Log.d(TAG, "🤫 Skipping WhatsApp self-reply echo: title='$title'")
            return
        }

        // 1. In total Silent / DND mode, skip voice announcement (auto-reply is permanently disabled)
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        if (audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT) {
            Log.d(TAG, "🔕 Phone completely silent — skipping voice notification")
            return
        }

        // 2. Block OTP, verification codes, banking, UPI, payment, password & authenticator alerts on-device
        if (SensitiveNotificationFilter.isSensitive(pkg, title, text)) {
            Log.i(TAG, "🔒 Sensitive/OTP/banking notification blocked on-device (pkg=$pkg)")
            return
        }

        // ── Emergency 'help max' trigger check ──
        if (HelpMaxEmergencyManager.isHelpMaxCommand(this, text)) {
            var senderNum = title.replace(Regex("[^0-9+]"), "").trim()
            if (senderNum.length < 7) {
                val contacts = ContactManager.searchContacts(this, title)
                if (contacts.isNotEmpty()) {
                    senderNum = contacts[0].number
                }
            }
            if (senderNum.isNotBlank()) {
                Log.i(TAG, "🚨 Emergency trigger detected from notification of $pkg: $title ($senderNum) - executing direct local tools only (NO Gemini)")
                HelpMaxEmergencyManager.processIncomingMessage(applicationContext, senderNum, text)
            }
            // CRITICAL: Return immediately! Do not announce or connect to Gemini!
            return
        }

        if (title.isBlank() && text.isBlank()) return

        val combined = "$title $text".lowercase()
        if (combined.contains("checking for new messages") ||
            combined.contains("running in the background")
        ) {
            Log.d(TAG, "🤫 Sync/Background notification skipped: $title - $text")
            return
        }

        // 4. Key-based, postTime-based, and content-based deduplication to stop repeat announcements
        //    (especially when turning the phone screen ON or when apps silently refresh unread notifications).
        val now = System.currentTimeMillis()
        val postTime = sbn.postTime
        val isAlertOnce = (sbn.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
        val existing = recentNotifications[key]
        if (existing != null && existing.title == title && existing.text == text) {
            val samePostTime = postTime > 0L && postTime == existing.postTime
            val withinKeyWindow = (now - existing.timestamp) < DEDUP_WINDOW_MS
            if (samePostTime || isAlertOnce || withinKeyWindow) {
                Log.d(TAG, "🔁 Duplicate/refreshed notification skipped: key=$key samePostTime=$samePostTime alertOnce=$isAlertOnce")
                return
            }
        }
        val contentKey = "$pkg|$title|$text"
        val lastContentTime = recentContentTimes[contentKey]
        if (lastContentTime != null && (now - lastContentTime) < CONTENT_DEDUP_WINDOW_MS) {
            Log.d(TAG, "🔁 Duplicate notification content skipped: $pkg")
            return
        }
        recentNotifications[key] = NotificationRecord(title, text, postTime, now)
        recentContentTimes[contentKey] = now

        if (recentNotifications.size > 200) {
            val cutoff = now - DEDUP_WINDOW_MS
            recentNotifications.entries.removeAll { it.value.timestamp < cutoff }
        }
        if (recentContentTimes.size > 200) {
            val cutoff = now - CONTENT_DEDUP_WINDOW_MS
            recentContentTimes.entries.removeAll { it.value < cutoff }
        }

        val appName = try {
            val info = packageManager.getApplicationInfo(pkg, PackageManager.GET_META_DATA)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            pkg.substringAfterLast(".")
        }

        // Data minimization: send ONLY sender name and app name by default.
        // Message text is forwarded ONLY when the user explicitly turns on "Read messages aloud".
        val safeTitle = SensitiveNotificationFilter.sanitizeForPrompt(title, maxLength = 80)
        val safeAppName = SensitiveNotificationFilter.sanitizeForPrompt(appName, maxLength = 60)
        val safeBody = if (prefs.readMessageTextAloud) {
            SensitiveNotificationFilter.sanitizeForPrompt(text, maxLength = 180)
        } else {
            ""
        }

        Log.d(TAG, "📬 Notification from $safeAppName (bodyIncluded=${safeBody.isNotEmpty()})")
        // Announcement-only: NO auto-reply and NO auto-answer.
        onNotificationReceived?.invoke(safeAppName, safeTitle, safeBody)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (activePhoneCallNotification?.key == sbn?.key) {
            activePhoneCallNotification = null
        }
        val pkg = sbn?.packageName ?: return
        if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
            if (activeWhatsAppCallNotification?.key == sbn.key) {
                Log.d(TAG, "📞 WhatsApp Call Ended/Removed: ${sbn.key}")
                activeWhatsAppCallNotification = null
                onWhatsAppCallEnded?.invoke()
            }
        }
    }

    override fun onListenerConnected() {
        instance = this
        Log.d(TAG, "✅ Notification Listener connected — seeding existing notifications")
        try {
            val now = System.currentTimeMillis()
            activeNotifications?.forEach { sbn ->
                val key = sbn.key ?: return@forEach
                val extras = sbn.notification.extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
                val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
                recentNotifications[key] = NotificationRecord(title, text, sbn.postTime, now)
            }
            Log.d(TAG, "✅ Seeded ${recentNotifications.size} existing notifications, will not announce these")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Seeding failed: ${e.message}")
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
        Log.w(TAG, "❌ Notification Listener disconnected — requesting auto-rebind")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            try {
                requestRebind(android.content.ComponentName(this, MJNotificationListener::class.java))
            } catch (e: Exception) {
                Log.e(TAG, "requestRebind failed: ${e.message}")
            }
        }
    }

    private fun extractWhatsAppCallerName(title: String, text: String, convTitle: String, bigTitle: String): String {
        val candidates = listOf(convTitle, title, bigTitle, text).filter { it.isNotBlank() }
        for (cand in candidates) {
            val cleaned = cand
                .replace(Regex("(?i)^(incoming\\s+)?(video\\s+)?(audio\\s+)?(whatsapp\\s+)?call(\\s+from)?\\s*:?\\s*"), "")
                .replace(Regex("(?i)\\s+(is\\s+)?calling.*$"), "")
                .replace(Regex("(?i)^(इनकमिंग\\s+)?(वीडियो|ऑडियो)?\\s*कॉल\\s*(से)?\\s*:?\\s*"), "")
                .replace(Regex("(?i)^whatsapp\\s*:?\\s*"), "")
                .replace(Regex("(?i)video\\s+call"), "")
                .replace(Regex("(?i)audio\\s+call"), "")
                .replace(Regex("(?i)incoming\\s+call"), "")
                .replace(Regex("(?i)वीडियो\\s+कॉल"), "")
                .trim()
            if (cleaned.isNotBlank() &&
                !cleaned.equals("whatsapp", ignoreCase = true) &&
                !cleaned.equals("call", ignoreCase = true) &&
                !cleaned.equals("video", ignoreCase = true)
            ) {
                return cleaned
            }
        }
        return "WhatsApp Contact"
    }

    private fun trySendWhatsAppAwayAutoReply(sbn: StatusBarNotification, title: String, text: String) {
        try {
            val prefs = AppPreferences.getInstance(applicationContext)
            if (!prefs.isServiceEnabled || !prefs.whatsAppAwayAutoReply) return

            // Only auto-reply when BOTH screen is OFF AND phone is LOCKED
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            val keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
            val isScreenOff = !powerManager.isInteractive
            val isLocked = keyguardManager.isKeyguardLocked ||
                (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP_MR1 && keyguardManager.isDeviceLocked)
            if (!isScreenOff || !isLocked) {
                Log.d(TAG, "📱 Skipping WhatsApp away auto-reply (screenOff=$isScreenOff, locked=$isLocked)")
                return
            }

            if (title.isBlank() || text.isBlank() || title.length < 2) return
            if (text == lastSentWhatsAppReply) return

            val lowerCombined = "$title $text".lowercase()
            if (lowerCombined.contains("checking for new messages") ||
                lowerCombined.contains("syncing") ||
                lowerCombined.contains("backup") ||
                lowerCombined.contains("missed") ||
                lowerCombined.contains("छूटी") ||
                lowerCombined.contains("deleted") ||
                lowerCombined.contains("you:")
            ) {
                return
            }

            // Skip group conversations so we don't spam group chats
            val extras = sbn.notification.extras
            val isGroup = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                extras?.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) == true
            } else false
            val convTitle = extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim() ?: ""
            if (isGroup || (convTitle.isNotBlank() && !convTitle.equals(title, ignoreCase = true))) {
                Log.d(TAG, "👥 Group chat detected ($convTitle) — skipping WhatsApp away auto-reply")
                return
            }

            // Find inline RemoteInput reply action in BOTH standard actions AND WearableExtender actions
            val standardActions = sbn.notification.actions?.toList().orEmpty()
            val wearableActions = try {
                Notification.WearableExtender(sbn.notification).actions.orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            val allActions = standardActions + wearableActions
            if (allActions.isEmpty()) return

            val replyKeywords = listOf("reply", "respond", "answer", "उत्तर", "जवाब", "प्रत्युत्तर", "பதில்", "సమాధానం", "উত্তর", "જવાબ")
            val replyAction = allActions.firstOrNull { action ->
                val hasRemoteInput = action.remoteInputs != null && action.remoteInputs.isNotEmpty()
                val actionTitle = action.title?.toString()?.lowercase() ?: ""
                hasRemoteInput && action.actionIntent != null &&
                    replyKeywords.any { actionTitle.contains(it) }
            } ?: allActions.firstOrNull { action ->
                action.remoteInputs != null && action.remoteInputs.isNotEmpty() && action.actionIntent != null
            } ?: return

            // Cooldown per sender to avoid replying repeatedly in a short window
            val senderKey = title.lowercase().trim()
            val now = System.currentTimeMillis()
            val lastReplyTime = whatsAppAutoReplyTimes[senderKey] ?: 0L
            if (now - lastReplyTime < WHATSAPP_AUTO_REPLY_COOLDOWN_MS) {
                Log.d(TAG, "⏳ WhatsApp auto-reply cooldown active for '$title' — skipping")
                return
            }

            val userName = prefs.fullName.trim().ifBlank { prefs.callName }
            val customMsg = prefs.whatsAppAwayCustomMessage.trim()
            val replyMessage = if (customMsg.isNotBlank()) {
                customMsg
            } else {
                "Hi, I'm Max. $userName isn't using their phone right now, so I'll make sure to pass your message along as soon as they're back."
            }

            // Acquire short partial wake lock so reply succeeds reliably even when screen is off
            val wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Max::WhatsAppAwayReplyWakeLock"
            )
            wakeLock.setReferenceCounted(false)
            wakeLock.acquire(5_000L)
            try {
                val remoteInputs = replyAction.remoteInputs
                val resultsBundle = Bundle().apply {
                    for (ri in remoteInputs) {
                        putCharSequence(ri.resultKey, replyMessage)
                    }
                }
                val replyIntent = Intent()
                RemoteInput.addResultsToIntent(remoteInputs, replyIntent, resultsBundle)

                lastSentWhatsAppReply = replyMessage
                whatsAppAutoReplyTimes[senderKey] = now
                if (whatsAppAutoReplyTimes.size > 100) {
                    val cutoff = now - WHATSAPP_AUTO_REPLY_COOLDOWN_MS
                    whatsAppAutoReplyTimes.entries.removeAll { it.value < cutoff }
                }

                replyAction.actionIntent.send(applicationContext, 0, replyIntent)
                val allSenders = recordPendingWhatsAppAutoReply(prefs, title, text, replyMessage)
                postAutoReplySummaryNotification(allSenders)
                Log.i(TAG, "✅ Sent WhatsApp away auto-reply to '$title': \"$replyMessage\"")
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to send WhatsApp away auto-reply: ${e.message}")
        }
    }

    private fun recordPendingWhatsAppAutoReply(
        prefs: AppPreferences,
        sender: String,
        incomingMessage: String,
        sentReply: String
    ): List<String> {
        return try {
            val cleanSender = sender.trim()
            if (cleanSender.isBlank()) return emptyList()

            val existing = try {
                org.json.JSONArray(prefs.pendingWhatsAppAutoReplies)
            } catch (_: Exception) {
                org.json.JSONArray()
            }

            val updated = org.json.JSONArray()
            val entry = org.json.JSONObject().apply {
                put("sender", cleanSender)
                put("message", incomingMessage.trim())
                put("reply", sentReply.trim())
                put("timestamp", System.currentTimeMillis())
            }

            // Replace previous entry from the same sender so we don't repeat names on unlock
            var replaced = false
            for (i in 0 until existing.length()) {
                val obj = existing.optJSONObject(i) ?: continue
                if (obj.optString("sender").equals(cleanSender, ignoreCase = true)) {
                    if (!replaced) {
                        updated.put(entry)
                        replaced = true
                    }
                } else {
                    updated.put(obj)
                }
            }
            if (!replaced) {
                updated.put(entry)
            }

            // Keep only the most recent 20 entries
            val finalArray = if (updated.length() > 20) {
                val trimmed = org.json.JSONArray()
                for (i in (updated.length() - 20) until updated.length()) {
                    trimmed.put(updated.get(i))
                }
                trimmed
            } else {
                updated
            }

            prefs.pendingWhatsAppAutoReplies = finalArray.toString()
            val senderNames = mutableListOf<String>()
            for (i in 0 until finalArray.length()) {
                val s = finalArray.optJSONObject(i)?.optString("sender")?.trim().orEmpty()
                if (s.isNotBlank() && senderNames.none { it.equals(s, ignoreCase = true) }) {
                    senderNames.add(s)
                }
            }
            Log.d(TAG, "📝 Recorded pending WhatsApp auto-reply for '$cleanSender' (total=${finalArray.length()})")
            senderNames
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to record pending WhatsApp auto-reply: ${e.message}")
            emptyList()
        }
    }

    private fun postAutoReplySummaryNotification(senders: List<String>) {
        if (senders.isEmpty()) return
        try {
            val channelId = "max_proactive_channel"
            val nm = getSystemService(NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    channelId,
                    "MAX Check-ins",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "MAX alerts and WhatsApp auto-reply summaries"
                    enableVibration(false)
                }
                nm.createNotificationChannel(channel)
            }
            val title = if (senders.size == 1) {
                "WhatsApp Auto-Reply sent to ${senders[0]}"
            } else {
                "WhatsApp Auto-Replies sent (${senders.size})"
            }
            val body = if (senders.size == 1) {
                "Jab phone lock tha tab ${senders[0]} ka message aaya tha. Auto-reply de diya gaya hai."
            } else {
                val namesText = if (senders.size == 2) {
                    "${senders[0]} aur ${senders[1]}"
                } else {
                    senders.dropLast(1).joinToString(", ") + " aur " + senders.last()
                }
                "Jab phone lock tha tab $namesText ke messages aaye thay. Sabko auto-reply de diya gaya hai."
            }
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = android.app.PendingIntent.getActivity(
                this,
                2005,
                launchIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val notif = androidx.core.app.NotificationCompat.Builder(this, channelId)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
                .setSmallIcon(com.max.assistant.R.drawable.ic_notification_vash)
                .setColor(0xFFF3C64F.toInt())
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            nm.notify(2005, notif)
            Log.i(TAG, "📲 Immediate WhatsApp auto-reply summary notification posted: '$title'")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to post immediate auto-reply notification: ${e.message}")
        }
    }

    private fun isPhoneNumber(text: String): Boolean {
        val phoneRegex = Regex("^[+]?[0-9\\s\\-()]{7,20}$")
        return phoneRegex.matches(text.trim())
    }
}