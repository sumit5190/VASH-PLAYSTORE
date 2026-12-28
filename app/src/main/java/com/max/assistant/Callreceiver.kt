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

        // ContactsProvider se naam lookup
        fun getContactName(context: Context, number: String): String? {
            return try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number)
                )
                context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Contact lookup failed: ${e.message}")
                null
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
                // Poll briefly (up to 900ms) for a second broadcast OR the dialer call notification
                // so we announce the real contact name/number instead of "Unknown Caller".
                debounceJob?.cancel()
                val appCtx = context.applicationContext
                debounceJob = coroutineScope.launch {
                    var resolvedFromNotif: String? = null
                    repeat(6) {
                        delay(150)
                        if (callHandled || lastState != TelephonyManager.CALL_STATE_RINGING) return@launch
                        resolvedFromNotif = MJNotificationListener.getIncomingCallerNameFromNotification(appCtx)
                        if (!resolvedFromNotif.isNullOrBlank()) return@repeat
                    }
                    if (!callHandled && lastState == TelephonyManager.CALL_STATE_RINGING) {
                        callHandled = true
                        val name = resolvedFromNotif?.takeIf { it.isNotBlank() } ?: "Unknown Caller"
                        pendingCallName = name
                        pendingCallNumber = ""
                        lastAnnouncedTime = System.currentTimeMillis()
                        Log.d(TAG, "📞 Ringing (fallback after notification lookup): '$name'")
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