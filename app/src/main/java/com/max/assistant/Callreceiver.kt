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
                val isSavedContact = !contactName.isNullOrBlank()

                // Real Production AI Call Screening (*67* Busy Forward -> Exotel Voicebot -> Max):
                // If unknown caller (not in contacts, not our Exotel callback, online & quota left),
                // silently reject to trigger carrier busy-forward so Max screens the caller FIRST!
                if (CallScreeningManager.shouldDivertUnknownCallToMax(context, rawNum, isSavedContact)) {
                    Log.i(TAG, "🛡️ Unknown caller '$rawNum' — diverting via Busy Forward to AI Max screening")
                    pendingCallNumber = rawNum
                    pendingCallName = "Screening via Max"
                    callHandled = true
                    lastAnnouncedTime = now
                    CallAnswerManager.rejectCall(context)
                    return
                }

                val name = contactName ?: if (CallScreeningManager.isVirtualScreeningNumber(context, rawNum)) {
                    "Verified Caller (Max)"
                } else {
                    formatNumber(rawNum)
                }
                pendingCallNumber = rawNum
                pendingCallName = name
                callHandled = true
                lastAnnouncedTime = now
                Log.d(TAG, "📞 Incoming (with number): '$name' ($rawNum)")
                onIncomingCall?.invoke(name, rawNum)
            } else if (!callHandled) {
                // If number is blank, wait 450ms in case the second broadcast/callback provides the number
                debounceJob?.cancel()
                debounceJob = coroutineScope.launch {
                    delay(450)
                    if (!callHandled && lastState == TelephonyManager.CALL_STATE_RINGING) {
                        callHandled = true
                        val name = "Unknown Caller"
                        pendingCallName = name
                        pendingCallNumber = ""
                        lastAnnouncedTime = System.currentTimeMillis()
                        Log.d(TAG, "📞 Ringing (fallback after debounce without number): '$name'")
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

        Log.d(TAG, "📞 State=$state number='$number' lastState=$lastState")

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