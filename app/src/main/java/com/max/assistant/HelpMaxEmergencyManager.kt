package com.max.assistant

import android.content.Context
import android.location.Geocoder
import android.os.Build
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.*
import java.util.Locale

/**
 * ═══════════════════════════════════════════════════════════════════════
 * HELP MAX EMERGENCY MANAGER
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Triggered strictly when an incoming message says "help max".
 * Automatically:
 * 1. Fetches phone battery percentage & charging status
 * 2. Fetches live GPS/Network location (Google Maps link & approximate area)
 * 3. Sends formatted premium emergency SMS response to sender
 * 4. Places a phone call to sender with loudspeaker ON
 * 5. Works even if phone screen is OFF or phone is locked (via WakeLock & Telecom)
 */
object HelpMaxEmergencyManager {

    private const val TAG = "HelpMaxEmergency"
    private var lastTriggeredNumber: String = ""
    private var lastTriggeredTime: Long = 0L
    private const val DEBOUNCE_WINDOW_MS = 30_000L

    fun isHelpMaxCommand(context: Context, body: String): Boolean {
        val prefs = AppPreferences(context)
        if (!prefs.findMyDeviceEnabled) {
            return false
        }
        val clean = body.trim().lowercase().replace(Regex("\\s+"), " ").replace(Regex("[!.,?]+$"), "").trim()
        if (clean == "help max" || clean == "max help") {
            return true
        }
        val custom = prefs.findMyDeviceCustomPhrase.trim().lowercase().replace(Regex("\\s+"), " ").replace(Regex("[!.,?]+$"), "").trim()
        if (custom.isNotBlank() && clean == custom) {
            return true
        }
        return false
    }

    fun isHelpMaxCommand(body: String): Boolean {
        val clean = body.trim().lowercase().replace(Regex("\\s+"), " ").replace(Regex("[!.,?]+$"), "").trim()
        return clean == "help max" || clean == "max help"
    }

    fun processIncomingMessage(context: Context, senderNumber: String, messageBody: String): Boolean {
        if (!isHelpMaxCommand(context, messageBody)) {
            return false
        }

        val cleanNumber = senderNumber.replace(Regex("[^0-9+]"), "").trim()
        if (cleanNumber.isEmpty()) {
            Log.w(TAG, "⚠️ 'help max' detected but sender number is empty: '$senderNumber'")
            return false
        }

        val now = System.currentTimeMillis()
        if (cleanNumber == lastTriggeredNumber && (now - lastTriggeredTime) < DEBOUNCE_WINDOW_MS) {
            Log.d(TAG, "⏱ Debounce: ignoring duplicate 'help max' trigger from $cleanNumber within window")
            return true
        }

        lastTriggeredNumber = cleanNumber
        lastTriggeredTime = now

        Log.i(TAG, "🚨 [HELP MAX TRIGGERED] From: $cleanNumber, msg: '$messageBody' - executing direct on-device tools (NO Gemini)")

        // Mute any ongoing speech immediately
        try {
            OfflineTTS.stop()
        } catch (_: Exception) {}

        // Acquire WakeLock to wake screen and keep CPU active even if phone is off/locked
        var wakeLock: PowerManager.WakeLock? = null
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                @Suppress("DEPRECATION")
                wakeLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "Nova:HelpMaxEmergencyWakeLock"
                )
                wakeLock.acquire(60_000L) // 60 seconds
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock acquire error: ${e.message}")
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 1. Get Battery percentage & charging status
                val battery = SystemInfoTools.getBatteryPercentage(context)
                val isCharging = SystemInfoTools.isCharging(context)
                val batteryStatus = if (battery >= 0) {
                    if (isCharging) "$battery% ⚡ (Charging)" else "$battery% 🔋"
                } else "Unknown"

                // 2. Get Live Location
                var loc = WeatherManager.getLastKnownLocation(context)

                // Try to get fresh location with timeout
                try {
                    val freshLoc = withTimeoutOrNull(7000L) {
                        suspendCancellableCoroutine { cont ->
                            WeatherManager.getFreshLocation(context) { fresh ->
                                if (cont.isActive) cont.resumeWith(Result.success(fresh))
                            }
                        }
                    }
                    if (freshLoc != null) {
                        loc = freshLoc
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Error obtaining fresh location: ${e.message}")
                }

                // Fallback to last saved coords in prefs if still null
                val prefs = AppPreferences(context)
                val lat = loc?.latitude ?: prefs.lastSavedLatitude.toDoubleOrNull()
                val lon = loc?.longitude ?: prefs.lastSavedLongitude.toDoubleOrNull()

                // Approximate area via Geocoder
                var addressText: String? = null
                if (lat != null && lon != null) {
                    try {
                        val geocoder = Geocoder(context, Locale.getDefault())
                        @Suppress("DEPRECATION")
                        val addresses = geocoder.getFromLocation(lat, lon, 1)
                        if (!addresses.isNullOrEmpty()) {
                            val addr = addresses[0]
                            val thoroughfare = addr.thoroughfare ?: addr.subLocality ?: ""
                            val city = addr.locality ?: addr.subAdminArea ?: ""
                            val state = addr.adminArea ?: ""
                            val parts = listOf(thoroughfare, city, state).filter { it.isNotBlank() }
                            if (parts.isNotEmpty()) {
                                addressText = parts.joinToString(", ")
                            }
                        }
                    } catch (_: Exception) {}
                }

                val ownerName = prefs.callName.trim().ifBlank { "User" }
                val time = SystemInfoTools.getTime()
                val date = SystemInfoTools.getDate()
                val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim()

                // Format beautiful, clear emergency alert SMS
                val sb = StringBuilder()
                sb.append("🚨 *MAX FIND MY DEVICE ASSIST* 🚨\n")
                sb.append("Automated emergency response from $ownerName's phone.\n\n")

                if (lat != null && lon != null) {
                    sb.append("📍 *Live Location Link:*\nhttps://maps.google.com/?q=$lat,$lon\n")
                    if (!addressText.isNullOrBlank()) {
                        sb.append("📌 *Area:* $addressText\n\n")
                    } else {
                        sb.append("\n")
                    }
                } else {
                    sb.append("📍 *Location:* GPS signal not found\n\n")
                }

                sb.append("🔋 *Battery:* $batteryStatus\n")
                sb.append("🕒 *Time:* $time | $date\n")
                if (deviceName.isNotBlank()) {
                    sb.append("📱 *Device:* $deviceName\n")
                }
                sb.append("\n📞 *Initiating automatic callback on speakerphone...*")

                val emergencySms = sb.toString()

                Log.i(TAG, "📤 Sending emergency SMS to $cleanNumber:\n$emergencySms")
                MJSmsManager.sendSmsToNumber(cleanNumber, emergencySms)

                // 3. Delay slightly so SMS transmission completes before placing the call
                delay(2000L)

                Log.i(TAG, "📞 Calling emergency sender: $cleanNumber")
                ContactManager.makeCall(context, cleanNumber, enableSpeaker = true)

            } catch (e: Exception) {
                Log.e(TAG, "❌ Emergency handler error: ${e.message}", e)
            } finally {
                try {
                    if (wakeLock?.isHeld == true) {
                        wakeLock.release()
                    }
                } catch (_: Exception) {}
            }
        }

        return true
    }
}
