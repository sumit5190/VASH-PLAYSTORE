package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import android.util.Log
import kotlinx.coroutines.*

class CallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "CallReceiver"

        private var lastState = TelephonyManager.CALL_STATE_IDLE
        private var callHandled = false
        private var lastAnnouncedTime = 0L

        private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        private var debounceJob: Job? = null

        var pendingCallNumber: String? = null
        var pendingCallName: String?   = null

        var onIncomingCall: ((name: String, number: String) -> Unit)? = null
        var onCallAnswered: (() -> Unit)?                             = null
        var onCallEnded:    (() -> Unit)?                             = null

        fun clearPending() {
            debounceJob?.cancel()
            debounceJob = null
            pendingCallName   = null
            pendingCallNumber = null
            callHandled       = false
            MJNotificationListener.activePhoneCallNotification = null
        }

        fun isRingingOrOffhook(): Boolean {
            return lastState == TelephonyManager.CALL_STATE_RINGING || lastState == TelephonyManager.CALL_STATE_OFFHOOK
        }

        // Number ko readable format mein
        fun formatNumber(number: String): String {
            val digitsOnly = number.filter { it.isDigit() || it == '+' }
            return if (digitsOnly.length >= 10) {
                val last10 = digitsOnly.takeLast(10)
                "${last10.take(5)} ${last10.drop(5)}"
            } else digitsOnly.ifBlank { number }
        }

        // ContactsProvider se naam lookup (handles +91, leading 0, spaces, dashes, and OEM PhoneLookup quirks)
        fun getContactName(context: Context, number: String): String? {
            val raw = number.trim()
            if (raw.isBlank()) return null

            val digitsWithPlus = raw.filter { it.isDigit() || it == '+' }
            val digitsOnly = raw.filter { it.isDigit() }
            val last10 = if (digitsOnly.length >= 10) digitsOnly.takeLast(10) else digitsOnly

            val candidates = linkedSetOf<String>()
            candidates.add(raw)
            if (digitsWithPlus.isNotBlank()) candidates.add(digitsWithPlus)
            if (last10.length >= 7) {
                candidates.add(last10)
                if (last10.length == 10) {
                    candidates.add("+91$last10")
                    candidates.add("0$last10")
                }
            }

            // 1. Fast PhoneLookup across normalized variants
            for (candidate in candidates) {
                try {
                    val uri = Uri.withAppendedPath(
                        ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                        Uri.encode(candidate)
                    )
                    context.contentResolver.query(
                        uri,
                        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                        null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val name = cursor.getString(0)?.trim()
                            if (!name.isNullOrBlank()) {
                                Log.d(TAG, "📞 Contact resolved via PhoneLookup: '$name'")
                                return name
                            }
                        }
                    }
                } catch (e: SecurityException) {
                    Log.e(TAG, "READ_CONTACTS permission missing for lookup: ${e.message}")
                    return null
                } catch (e: Exception) {
                    Log.w(TAG, "PhoneLookup variant failed: ${e.message}")
                }
            }

            // 2. Fallback: match last 10 digits directly against CommonDataKinds.Phone
            if (last10.length >= 7) {
                try {
                    val suffixSelection = "${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
                    val suffixPattern = "%${last10.takeLast(minOf(4, last10.length))}"
                    context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                        ),
                        suffixSelection,
                        arrayOf(suffixPattern),
                        null
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val dispName = cursor.getString(0)?.trim()
                            val savedNum = cursor.getString(1)?.filter { it.isDigit() } ?: ""
                            if (!dispName.isNullOrBlank() && savedNum.isNotBlank()) {
                                val savedLast10 = if (savedNum.length >= 10) savedNum.takeLast(10) else savedNum
                                if (savedLast10 == last10 || savedNum.endsWith(last10) || last10.endsWith(savedLast10)) {
                                    Log.d(TAG, "📞 Contact resolved via Phone fallback: '$dispName'")
                                    return dispName
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Phone fallback lookup failed: ${e.message}")
                }
            }

            Log.d(TAG, "📞 Contact not found for incoming number (len=${digitsOnly.length})")
            return null
        }

        /**
         * Called when a regular call notification arrives/updates after CALL_STATE_RINGING.
         * If we had previously fallen back to "Unknown Caller", immediately update & re-announce
         * with the real saved contact name.
         */
        fun onCallerNotificationUpdated(context: Context) {
            if (lastState != TelephonyManager.CALL_STATE_RINGING) return
            val existing = pendingCallName
            if (!existing.isNullOrBlank() && existing != "Unknown Caller") return

            val resolved = MJNotificationListener.getIncomingCallerNameFromNotification(context)
                ?: MJAccessibilityService.instance?.getIncomingCallerNameFromScreen(context)
            if (!resolved.isNullOrBlank() && resolved != "Unknown Caller") {
                debounceJob?.cancel()
                callHandled = true
                pendingCallName = resolved
                lastAnnouncedTime = System.currentTimeMillis()
                Log.d(TAG, "📞 Late dialer notification resolved caller: '$resolved'")
                onIncomingCall?.invoke(resolved, pendingCallNumber ?: "")
            }
        }

        fun triggerIncomingCall(context: Context, number: String?) {
            val rawNum = number?.trim() ?: ""
            lastState = TelephonyManager.CALL_STATE_RINGING

            val now = System.currentTimeMillis()
            // Ignore if we already announced this exact number in last 3 seconds
            if (rawNum.isNotBlank() && rawNum == pendingCallNumber && (now - lastAnnouncedTime < 3000L)) {
                Log.d(TAG, "📞 Skipping duplicate ringing event for: $rawNum")
                return
            }

            if (rawNum.isNotBlank()) {
                debounceJob?.cancel()
                val contactName = getContactName(context, rawNum)
                val name = contactName ?: formatNumber(rawNum)
                pendingCallNumber = rawNum
                pendingCallName = name
                callHandled = true
                lastAnnouncedTime = now
                Log.d(TAG, "📞 Incoming (with number): resolved=${contactName != null}")
                onIncomingCall?.invoke(name, rawNum)
            } else if (!callHandled) {
                // On Android 9+/12+, EXTRA_INCOMING_NUMBER often arrives blank/delayed.
                // Poll up to 1.8s for a second broadcast OR the dialer call notification
                // so we announce the real contact name/number instead of "Unknown Caller".
                debounceJob?.cancel()
                val appCtx = context.applicationContext
                debounceJob = coroutineScope.launch {
                    var resolvedFromNotif: String? = null
                    for (attempt in 0 until 16) {
                        delay(150)
                        if (callHandled || lastState != TelephonyManager.CALL_STATE_RINGING) return@launch
                        resolvedFromNotif = MJNotificationListener.getIncomingCallerNameFromNotification(appCtx)
                            ?: MJAccessibilityService.instance?.getIncomingCallerNameFromScreen(appCtx)
                        if (!resolvedFromNotif.isNullOrBlank()) break
                    }
                    if (!callHandled && lastState == TelephonyManager.CALL_STATE_RINGING) {
                        callHandled = true
                        val name = resolvedFromNotif?.takeIf { it.isNotBlank() } ?: "Unknown Caller"
                        pendingCallName = name
                        pendingCallNumber = ""
                        lastAnnouncedTime = System.currentTimeMillis()
                        Log.d(TAG, "📞 Ringing (after lookup): '$name' (a11yInstance=${MJAccessibilityService.instance != null}, a11yRaw=${MJAccessibilityService.isEnabledInSystemSettings(appCtx)}, consent=${MJAccessibilityService.hasConsent(appCtx)})")
                        onIncomingCall?.invoke(name, "")
                    }
                }
            }
        }

        fun triggerCallAnswered() {
            debounceJob?.cancel()
            lastState = TelephonyManager.CALL_STATE_OFFHOOK
            Log.d(TAG, "📞 Call answered / offhook")
            onCallAnswered?.invoke()
        }

        fun triggerCallEnded() {
            debounceJob?.cancel()
            if (lastState != TelephonyManager.CALL_STATE_IDLE) {
                Log.d(TAG, "📞 Call ended")
                lastState = TelephonyManager.CALL_STATE_IDLE
                onCallEnded?.invoke()
                clearPending()
            }
        }
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        context ?: return
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: ""

        Log.d(TAG, "📞 State=$state hasNumber=${number.isNotBlank()} lastState=$lastState")

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                triggerIncomingCall(context, number)
            }

            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                triggerCallAnswered()
            }

            TelephonyManager.EXTRA_STATE_IDLE -> {
                triggerCallEnded()
            }
        }
    }
}