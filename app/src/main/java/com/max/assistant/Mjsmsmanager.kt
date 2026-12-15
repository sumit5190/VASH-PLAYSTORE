package com.max.assistant

import android.content.Context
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
        return try {
            val cleanNumber = number.replace(Regex("[^+\\d]"), "")
            val smsManager = SmsManager.getDefault()

            // Long messages ke liye auto-split
            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(cleanNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(cleanNumber, null, message, null, null)
            }
            Log.d(TAG, "✅ SMS sent to $cleanNumber")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ SMS failed: ${e.message}")
            false
        }
    }
}