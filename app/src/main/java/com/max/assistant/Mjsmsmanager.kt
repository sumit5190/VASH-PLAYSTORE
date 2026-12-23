package com.max.assistant

import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.util.Log

object MJSmsManager {

    private const val TAG = "MJSmsManager"

    sealed class SmsResult {
        data class Success(val name: String) : SmsResult()
        data class MultipleContacts(val contacts: List<ContactManager.Contact>) : SmsResult()
        data class NotFound(val query: String) : SmsResult()
        data class Error(val reason: String) : SmsResult()
    }

    fun sendSms(context: Context, contactName: String, message: String): SmsResult {
        Log.d(TAG, "📩 sendSms: contact='$contactName'")

        val contacts = ContactManager.searchContacts(context, contactName)
        Log.d(TAG, "📞 Contacts found: ${contacts.size}")

        return when {
            contacts.isEmpty() -> SmsResult.NotFound(contactName)
            contacts.size > 1  -> SmsResult.MultipleContacts(contacts)
            else -> {
                val contact = contacts[0]
                val result = sendSmsToNumber(contact.number, message)
                if (result) {
                    Log.d(TAG, "✅ SMS sent to ${contact.name}")
                    SmsResult.Success(contact.name)
                } else {
                    SmsResult.Error("SMS nahi bheja ja saka")
                }
            }
        }
    }

    fun sendSmsToNumber(number: String, message: String): Boolean {
        return sendSmsInternal(null, number, message)
    }

    fun sendSmsToNumber(context: Context, number: String, message: String): Boolean {
        return sendSmsInternal(context, number, message)
    }

    private fun resolveSmsManager(context: Context?): SmsManager {
        if (context != null) {
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP_MR1) {
                    val subMgr = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? android.telephony.SubscriptionManager
                    val defaultSubId = android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId()
                    val pickedSubId = when {
                        android.telephony.SubscriptionManager.isValidSubscriptionId(defaultSubId) -> defaultSubId
                        else -> {
                            val activeList = try { subMgr?.activeSubscriptionInfoList } catch (_: SecurityException) { null }
                            activeList?.firstOrNull()?.subscriptionId ?: android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID
                        }
                    }
                    Log.d(TAG, "📶 SMS SubscriptionId picked=$pickedSubId (default=$defaultSubId)")
                    if (android.telephony.SubscriptionManager.isValidSubscriptionId(pickedSubId)) {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            context.getSystemService(SmsManager::class.java)?.createForSubscriptionId(pickedSubId)?.let { return it }
                        } else {
                            @Suppress("DEPRECATION")
                            return SmsManager.getSmsManagerForSubscriptionId(pickedSubId)
                        }
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)?.let { return it }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Modern SmsManager resolution failed, falling back: ${e.message}")
            }
        }
        @Suppress("DEPRECATION")
        return SmsManager.getDefault()
    }

    private fun buildSentPendingIntent(context: Context?, number: String): android.app.PendingIntent? {
        if (context == null) return null
        return try {
            val action = "com.max.assistant.SMS_SENT_${System.currentTimeMillis()}"
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val code = resultCode
                    val status = when (code) {
                        android.app.Activity.RESULT_OK -> "RESULT_OK (Delivered to network)"
                        SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "RESULT_ERROR_GENERIC_FAILURE"
                        SmsManager.RESULT_ERROR_NO_SERVICE -> "RESULT_ERROR_NO_SERVICE"
                        SmsManager.RESULT_ERROR_NULL_PDU -> "RESULT_ERROR_NULL_PDU"
                        SmsManager.RESULT_ERROR_RADIO_OFF -> "RESULT_ERROR_RADIO_OFF"
                        SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "RESULT_ERROR_LIMIT_EXCEEDED"
                        SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "RESULT_ERROR_SHORT_CODE_NOT_ALLOWED"
                        else -> "CODE_$code"
                    }
                    Log.i(TAG, "📨 [SMS_SENT_STATUS] to=$number status=$status")
                    try { context.applicationContext.unregisterReceiver(this) } catch (_: Exception) {}
                }
            }
            val filter = android.content.IntentFilter(action)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.applicationContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.applicationContext.registerReceiver(receiver, filter)
            }
            val flags = android.app.PendingIntent.FLAG_ONE_SHOT or android.app.PendingIntent.FLAG_IMMUTABLE
            android.app.PendingIntent.getBroadcast(context.applicationContext, 0, Intent(action), flags)
        } catch (e: Exception) {
            Log.w(TAG, "Could not attach sentIntent: ${e.message}")
            null
        }
    }

    private fun sendSmsInternal(context: Context?, number: String, message: String): Boolean {
        return try {
            if (context != null &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.SEND_SMS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                Log.e(TAG, "❌ SEND_SMS permission not granted!")
                return false
            }

            val cleanNumber = number.replace(Regex("[^+\\d]"), "")
            if (cleanNumber.isBlank()) {
                Log.e(TAG, "❌ SMS target number is empty (raw='$number')")
                return false
            }

            val smsManager = resolveSmsManager(context)
            val sentPi = buildSentPendingIntent(context, cleanNumber)
            // Long messages ke liye auto-split
            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                val sentList = sentPi?.let { ArrayList(List(parts.size) { index -> if (index == 0) it else null }) }
                smsManager.sendMultipartTextMessage(cleanNumber, null, parts, sentList, null)
            } else {
                smsManager.sendTextMessage(cleanNumber, null, message, sentPi, null)
            }
            Log.d(TAG, "✅ SMS queued to $cleanNumber (parts=${parts.size}, len=${message.length})")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ SMS failed: ${e.message}", e)
            false
        }
    }
}