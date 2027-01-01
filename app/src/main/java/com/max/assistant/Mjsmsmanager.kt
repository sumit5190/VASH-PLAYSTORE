package com.max.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * Opens the user's default SMS app via Intent.ACTION_SENDTO (smsto:).
 * Direct SmsManager sending has been removed for Google Play compliance.
 */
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
                val opened = openSmsComposer(context, contact.number, message)
                if (opened) {
                    Log.d(TAG, "✅ SMS composer opened for ${contact.name}")
                    SmsResult.Success(contact.name)
                } else {
                    SmsResult.Error("SMS app open nahi ho saka")
                }
            }
        }
    }

    /**
     * Opens the user's default SMS app pre-filled with recipient and message.
     * User explicitly reviews and taps Send inside their SMS app.
     */
    fun openSmsComposer(context: Context, number: String, message: String): Boolean {
        return try {
            val cleanNumber = number.replace(Regex("[^+\\d;,]"), "")
            if (cleanNumber.isBlank()) {
                Log.e(TAG, "❌ SMS composer target number is empty (raw='$number')")
                return false
            }
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$cleanNumber")
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Log.d(TAG, "✅ SMS composer opened for $cleanNumber")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to open SMS composer: ${e.message}", e)
            false
        }
    }

    fun sendSmsToNumber(number: String, message: String): Boolean = false

    fun sendSmsToNumber(context: Context, number: String, message: String): Boolean =
        openSmsComposer(context, number, message)
}