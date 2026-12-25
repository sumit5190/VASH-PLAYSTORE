package com.max.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object EmergencySOSManager {

    private const val TAG = "EmergencySOSManager"
    private val scope = CoroutineScope(Dispatchers.Default)

    @Volatile
    var isEmergencyActive: Boolean = false

    fun triggerSOS(context: Context, query: String): String {
        Log.d(TAG, "🚨 triggerSOS: query='$query'")
        isEmergencyActive = true
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val emergencyContacts = prefs.getEmergencyContacts()

        if (emergencyContacts.isEmpty()) {
            return "$callName, aapka koi emergency contact set nahi hai. Kripya app settings mein add karein."
        }

        if (query.isNotBlank()) {
            val lowerQuery = query.lowercase().trim()
            val matchedContacts = emergencyContacts.filter { 
                it.name.lowercase().contains(lowerQuery) || 
                it.number.replace(" ", "").contains(lowerQuery)
            }

            if (matchedContacts.isNotEmpty()) {
                scope.launch {
                    sendSOSToSavedContacts(context, matchedContacts)
                }
                val names = matchedContacts.joinToString(" aur ") { it.name }
                return "Emergency SOS message $names ko bhej rahi hoon $callName!"
            } else {
                scope.launch {
                    sendSOSToSavedContacts(context, emergencyContacts)
                }
                return "$callName, '$query' emergency contacts mein nahi mila. Sabhi emergency contacts ko message bhej rahi hoon $callName!"
            }
        }

        // Send to all emergency contacts if no specific query
        scope.launch {
            sendSOSToSavedContacts(context, emergencyContacts)
        }
        return "Emergency SOS message sabhi emergency contacts ko bhej rahi hoon $callName!"
    }

    private fun sendSOSToSavedContacts(context: Context, contacts: List<AppPreferences.FavoriteContact>) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        WeatherManager.getFreshLocation(context) { loc ->
            val mapLink = if (loc != null) {
                "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            } else {
                val backupLat = prefs.lastSavedLatitude
                val backupLon = prefs.lastSavedLongitude
                val backupTime = prefs.lastSavedLocationTime
                if (backupLat.isNotBlank() && backupLon.isNotBlank()) {
                    val ageMins = (System.currentTimeMillis() - backupTime) / (60 * 1000)
                    val ageStr = when {
                        ageMins < 1 -> "just now"
                        ageMins < 60 -> "$ageMins mins ago"
                        else -> "${ageMins / 60} hours ago"
                    }
                    "https://maps.google.com/?q=$backupLat,$backupLon (Approx location, $ageStr)"
                } else null
            }

            val message = if (mapLink != null) {
                "EMERGENCY! $callName (${prefs.userName.ifBlank { "User" }}) is in danger! Current location: $mapLink"
            } else {
                "EMERGENCY! $callName (${prefs.userName.ifBlank { "User" }}) is in danger! (Location could not be fetched immediately)"
            }

            val numbers = contacts.joinToString(";") { it.number.replace(Regex("[^+\\d]"), "") }
            val opened = MJSmsManager.openSmsComposer(context, numbers, message)

            val response = if (opened) {
                val names = contacts.joinToString(" aur ") { it.name }
                "$callName, $names ke liye location ke saath emergency SMS open kar diya hai — please Send dabao!"
            } else {
                "$callName, emergency SMS app open nahi ho paya. Please manually message bhejein."
            }

            notifyUser(context, response)
        }
    }

    private fun notifyUser(context: Context, message: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val prefs = AppPreferences(context)
            val userLang = prefs.language.ifBlank { "Hinglish" }
            val translated = if (userLang.lowercase() == "hinglish" || userLang.lowercase() == "hindi") {
                message
            } else {
                try {
                    TranslationManager.translateToUserLanguage(message, userLang)
                } catch (e: Exception) {
                    message
                }
            }
            withContext(Dispatchers.Main) {
                WakeWordService.activeInstance?.injectReminderMessage(translated)
            }
        }
    }
}
