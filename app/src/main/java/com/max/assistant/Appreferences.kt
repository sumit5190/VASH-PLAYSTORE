package com.max.assistant

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

class AppPreferences(context: Context) {

    companion object {
        @Volatile private var instance: AppPreferences? = null
        fun getInstance(context: Context): AppPreferences {
            return instance ?: synchronized(this) {
                instance ?: AppPreferences(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs = context.getSharedPreferences("max_app_prefs", Context.MODE_PRIVATE)

    private fun getEncryptedString(key: String): String {
        val raw = prefs.getString(key, "") ?: ""
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(SecurePrefsCipher.PREFIX)) {
            val encrypted = SecurePrefsCipher.encrypt(raw)
            if (encrypted.startsWith(SecurePrefsCipher.PREFIX)) {
                prefs.edit().putString(key, encrypted).apply()
            }
            return raw
        }
        return SecurePrefsCipher.decrypt(raw)
    }

    private fun putEncryptedString(key: String, value: String, commit: Boolean = false) {
        val encoded = if (value.isEmpty()) "" else SecurePrefsCipher.encrypt(value)
        val editor = prefs.edit().putString(key, encoded)
        if (commit) editor.commit() else editor.apply()
    }

    init {
        val oldPrefs = context.getSharedPreferences("max_prefs", Context.MODE_PRIVATE)
        if (oldPrefs.contains("access_key") && !prefs.contains("access_key")) {
            val oldKey = oldPrefs.getString("access_key", "") ?: ""
            if (oldKey.isNotBlank()) {
                prefs.edit().putString("access_key", oldKey).apply()
                Log.d("AppPreferences", "Migrated access_key from old max_prefs to max_app_prefs")
            }
        }
        if (oldPrefs.contains("user_name") && !prefs.contains("user_name")) {
            val oldName = oldPrefs.getString("user_name", "") ?: ""
            if (oldName.isNotBlank()) {
                prefs.edit().putString("user_name", oldName).apply()
            }
        }
        if (oldPrefs.contains("language") && !prefs.contains("language")) {
            val oldLang = oldPrefs.getString("language", "") ?: ""
            if (oldLang.isNotBlank()) {
                prefs.edit().putString("language", oldLang).apply()
            }
        }
        if (oldPrefs.contains("google_api_key") && !prefs.contains("google_api_key")) {
            val oldGKey = oldPrefs.getString("google_api_key", "") ?: ""
            if (oldGKey.isNotBlank()) {
                prefs.edit().putString("google_api_key", oldGKey).apply()
            }
        }
    }

    /** Whether WakeWord service should be running */
    var isServiceEnabled: Boolean
        get()      = prefs.getBoolean("service_enabled", false)
        set(value) = prefs.edit().putBoolean("service_enabled", value).apply()

    var isDarkMode: Boolean
        get()      = prefs.getBoolean("is_dark_mode", true)
        set(value) = prefs.edit().putBoolean("is_dark_mode", value).apply()

    var permissionsRequested: Boolean
        get()      = prefs.getBoolean("permissions_requested", false)
        set(value) = prefs.edit().putBoolean("permissions_requested", value).apply()

    // ── Onboarding fields ─────────────────────────────────

    var accountName: String
        get()      = prefs.getString("account_name", "") ?: ""
        set(value) = prefs.edit().putString("account_name", value).apply()

    var fullName: String
        get()      = prefs.getString("profile_full_name", "") ?: ""
        set(value) = prefs.edit().putString("profile_full_name", value).apply()

    var userName: String
        get()      = prefs.getString("user_name", "") ?: ""
        set(value) = prefs.edit().putString("user_name", value).apply()

    val callName: String
        get() = userName.trim().ifBlank { "Boss" }

    var onboardingName: String
        get() = prefs.getString("onboarding_name", "") ?: ""
        set(value) = prefs.edit().putString("onboarding_name", value).apply()

    var onboardingCallName: String
        get() = prefs.getString("onboarding_call_name", "") ?: ""
        set(value) = prefs.edit().putString("onboarding_call_name", value).apply()

    var onboardingLanguage: String
        get() = prefs.getString("onboarding_language", "") ?: ""
        set(value) = prefs.edit().putString("onboarding_language", value).apply()

    var onboardingAccessKey: String
        get() = getEncryptedString("onboarding_access_key")
        set(value) = putEncryptedString("onboarding_access_key", value)

    var onboardingGoogleApiKey: String
        get() = getEncryptedString("onboarding_google_api_key")
        set(value) = putEncryptedString("onboarding_google_api_key", value)

    @Deprecated("Unified under Google Gemini in Phase 6")
    var onboardingOpenRouterApiKey: String
        get() = ""
        set(_) {}

    var onboardingMicTested: Boolean
        get() = prefs.getBoolean("onboarding_mic_tested", false)
        set(value) = prefs.edit().putBoolean("onboarding_mic_tested", value).apply()

    var onboardingCurrentStep: Int
        get() = prefs.getInt("onboarding_current_step", 0)
        set(value) = prefs.edit().putInt("onboarding_current_step", value).apply()

    var onboardingCurrentScene: String
        get() = prefs.getString("onboarding_current_scene", "") ?: ""
        set(value) = prefs.edit().putString("onboarding_current_scene", value).apply()

    var onboardingOwnerUid: String
        get() = prefs.getString("onboarding_owner_uid", "") ?: ""
        set(value) = prefs.edit().putString("onboarding_owner_uid", value).apply()

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean("onboarding_completed", false)
        set(value) = prefs.edit().putBoolean("onboarding_completed", value).apply()

    var onboardingKeyVerified: Boolean
        get() = prefs.getBoolean("onboarding_key_verified", false)
        set(value) = prefs.edit().putBoolean("onboarding_key_verified", value).apply()

    /**
     * Clear temporary onboarding cache after completion
     */
    fun clearOnboardingCache() {
        prefs.edit()
            .remove("onboarding_name")
            .remove("onboarding_call_name")
            .remove("onboarding_language")
            .remove("onboarding_access_key")
            .remove("onboarding_google_api_key")
            .remove("onboarding_openrouter_api_key")
            .remove("onboarding_mic_tested")
            .remove("onboarding_current_step")
            .remove("onboarding_current_scene")
            .remove("onboarding_key_verified")
            .apply()
    }

    var toolAutoType: Boolean
        get() = prefs.getBoolean("tool_auto_type", true)
        set(value) = prefs.edit().putBoolean("tool_auto_type", value).apply()

    var language: String
        get()      = prefs.getString("language", "") ?: ""
        set(value) = prefs.edit().putString("language", value).apply()

    var accessKey: String
        get()      = getEncryptedString("access_key")
        set(value) = putEncryptedString("access_key", value)

    var googleApiKey: String
        get()      = getEncryptedString("google_api_key")
        set(value) {
            val sanitized = value.trim().replace(Regex("[^a-zA-Z0-9._-]"), "")
            putEncryptedString("google_api_key", sanitized, commit = true)
        }

    @Deprecated("Unified under googleApiKey in Phase 6")
    var llamaVisionApiKey: String
        get()      = googleApiKey
        set(value) {
            if (value.isNotBlank()) {
                googleApiKey = value
            }
        }

    var toolScreenReader: Boolean
        get() = prefs.getBoolean("tool_screen_reader", true)
        set(value) = prefs.edit().putBoolean("tool_screen_reader", value).apply()

    var openWeatherApiKey: String
        get() = getEncryptedString("openweather_api_key")
        set(value) = putEncryptedString("openweather_api_key", value)

    var weatherCity: String
        get() = prefs.getString("weather_city", "Ahmedabad,IN") ?: "Ahmedabad,IN"
        set(value) = prefs.edit().putString("weather_city", value).apply()

    var callControlEnabled: Boolean
        get() = prefs.getBoolean("call_control_enabled", true)
        set(value) = prefs.edit().putBoolean("call_control_enabled", value).apply()

    var isDrivingModeActive: Boolean
        get() = prefs.getBoolean("driving_mode_active", false)
        set(value) = prefs.edit().putBoolean("driving_mode_active", value).apply()

    var drivingModeMissedCalls: String
        get() = prefs.getString("driving_mode_missed_calls", "[]") ?: "[]"
        set(value) = prefs.edit().putString("driving_mode_missed_calls", value).apply()

    var drivingModeAutoReply: Boolean
        get() = false // Disabled: no auto-reply for Play Store notification policy compliance
        set(value) { prefs.edit().putBoolean("driving_mode_auto_reply", false).apply() }

    var drivingModeCustomMessage: String
        get() = prefs.getString("driving_mode_custom_msg", "") ?: ""
        set(value) = prefs.edit().putString("driving_mode_custom_msg", value).apply()

    var whatsAppAwayAutoReply: Boolean
        get() = false // Disabled: no auto-reply for Play Store notification policy compliance
        set(value) { prefs.edit().putBoolean("whatsapp_away_auto_reply", false).apply() }

    var whatsAppAwayCustomMessage: String
        get() = prefs.getString("whatsapp_away_custom_msg", "") ?: ""
        set(value) = prefs.edit().putString("whatsapp_away_custom_msg", value).apply()

    var pendingWhatsAppAutoReplies: String
        get() = prefs.getString("pending_whatsapp_auto_replies", "[]") ?: "[]"
        set(value) { prefs.edit().putString("pending_whatsapp_auto_replies", value).commit() }

    // ── Tool Permissions ──────────────────────────────────

    var toolDrivingMode: Boolean
        get() = prefs.getBoolean("tool_driving_mode", false)
        set(value) = prefs.edit().putBoolean("tool_driving_mode", value).apply()

    // Off by default until the user reviews the full-screen Notification Access disclosure & agrees
    var toolCallAnnounce: Boolean
        get() = prefs.getBoolean("tool_call_announce", false)
        set(value) = prefs.edit().putBoolean("tool_call_announce", value).apply()

    var toolNotifications: Boolean
        get() = prefs.getBoolean("tool_notifications", false)
        set(value) = prefs.edit().putBoolean("tool_notifications", value).apply()

    /** Explicit consent granted on full-screen Notification Access prominent disclosure */
    var notificationConsentGranted: Boolean
        get() = prefs.getBoolean("notification_consent_granted", false)
        set(value) = prefs.edit().putBoolean("notification_consent_granted", value).apply()

    var notificationConsentTimestampMs: Long
        get() = prefs.getLong("notification_consent_timestamp_ms", 0L)
        set(value) = prefs.edit().putLong("notification_consent_timestamp_ms", value).apply()

    /** Explicit consent granted on full-screen Call Log prominent disclosure */
    var callLogConsentGranted: Boolean
        get() = prefs.getBoolean("call_log_consent_granted", false)
        set(value) = prefs.edit().putBoolean("call_log_consent_granted", value).apply()

    var callLogConsentTimestampMs: Long
        get() = prefs.getLong("call_log_consent_timestamp_ms", 0L)
        set(value) = prefs.edit().putLong("call_log_consent_timestamp_ms", value).apply()

    /** Explicit consent granted on full-screen Gallery / Photos prominent disclosure */
    var galleryConsentGranted: Boolean
        get() = prefs.getBoolean("gallery_consent_granted", false)
        set(value) = prefs.edit().putBoolean("gallery_consent_granted", value).apply()

    var galleryConsentTimestampMs: Long
        get() = prefs.getLong("gallery_consent_timestamp_ms", 0L)
        set(value) = prefs.edit().putLong("gallery_consent_timestamp_ms", value).apply()

    /**
     * Separate opt-in for sending message BODY text to Google Gemini to read aloud.
     * OFF by default — only caller/sender name and app name are sent when false.
     */
    var readMessageTextAloud: Boolean
        get() = prefs.getBoolean("read_message_text_aloud", false)
        set(value) = prefs.edit().putBoolean("read_message_text_aloud", value).apply()

    var toolCamera: Boolean
        get() = prefs.getBoolean("tool_camera", true)
        set(value) = prefs.edit().putBoolean("tool_camera", value).apply()

    var toolFlashlight: Boolean
        get() = prefs.getBoolean("tool_flashlight", true)
        set(value) = prefs.edit().putBoolean("tool_flashlight", value).apply()

    var toolWhatsApp: Boolean
        get() = prefs.getBoolean("tool_whatsapp", true)
        set(value) = prefs.edit().putBoolean("tool_whatsapp", value).apply()

    var toolSMS: Boolean
        get() = prefs.getBoolean("tool_sms", true)
        set(value) = prefs.edit().putBoolean("tool_sms", true).apply()

    var toolMaps: Boolean
        get() = prefs.getBoolean("tool_maps", true)
        set(value) = prefs.edit().putBoolean("tool_maps", value).apply()

    var toolYouTube: Boolean
        get() = prefs.getBoolean("tool_youtube", true)
        set(value) = prefs.edit().putBoolean("tool_youtube", value).apply()

    var toolVolumeControl: Boolean
        get() = prefs.getBoolean("tool_volume", true)
        set(value) = prefs.edit().putBoolean("tool_volume", value).apply()

    var toolBrightnessControl: Boolean
        get() = prefs.getBoolean("tool_brightness", true)
        set(value) = prefs.edit().putBoolean("tool_brightness", value).apply()

    var toolNetworkToggles: Boolean
        get() = prefs.getBoolean("tool_network", true)
        set(value) = prefs.edit().putBoolean("tool_network", value).apply()

    var toolReminders: Boolean
        get() = prefs.getBoolean("tool_reminders", true)
        set(value) = prefs.edit().putBoolean("tool_reminders", value).apply()

    var toolSpotify: Boolean
        get() = prefs.getBoolean("tool_spotify", true)
        set(value) = prefs.edit().putBoolean("tool_spotify", value).apply()

    var toolPhoneCalls: Boolean
        get() = prefs.getBoolean("tool_phone_calls", true)
        set(value) = prefs.edit().putBoolean("tool_phone_calls", value).apply()

    var toolSystemInfo: Boolean
        get() = prefs.getBoolean("tool_system_info", true)
        set(value) = prefs.edit().putBoolean("tool_system_info", true).apply()

    var toolWeather: Boolean
        get() = prefs.getBoolean("tool_weather", true)
        set(value) = prefs.edit().putBoolean("tool_weather", value).apply()

    var toolLocation: Boolean
        get() = prefs.getBoolean("tool_location", true)
        set(value) = prefs.edit().putBoolean("tool_location", value).apply()

    var toolAppLauncher: Boolean
        get() = prefs.getBoolean("tool_app_launcher", true)
        set(value) = prefs.edit().putBoolean("tool_app_launcher", value).apply()

    var toolNews: Boolean
        get() = prefs.getBoolean("tool_news", true)
        set(value) = prefs.edit().putBoolean("tool_news", value).apply()

    var toolSearch: Boolean
        get() = prefs.getBoolean("tool_search", true)
        set(value) = prefs.edit().putBoolean("tool_search", value).apply()

    var maxActiveTimeout: Int
        get() = prefs.getInt("max_active_timeout", 15)
        set(value) = prefs.edit().putInt("max_active_timeout", value).apply()

    var offlineTtsSpeed: Float
        get() = prefs.getFloat("offline_tts_speed", 1.02f)
        set(value) = prefs.edit().putFloat("offline_tts_speed", value.coerceIn(0.6f, 1.6f)).apply()

    var lastCapturedPhotoUri: String
        get() = prefs.getString("last_captured_photo_uri", "") ?: ""
        set(value) = prefs.edit().putString("last_captured_photo_uri", value).apply()

    // ══════════════════════════════════════════════════════
    // FAVORITE CONTACTS — JSON storage
    // ══════════════════════════════════════════════════════

    data class FavoriteContact(
        val name: String,
        val number: String,
        val label: String = ""
    )

    fun getFavoriteContacts(): List<FavoriteContact> {
        val json = prefs.getString("favorite_contacts", "[]") ?: "[]"
        val list = mutableListOf<FavoriteContact>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    FavoriteContact(
                        name = obj.getString("name"),
                        number = obj.getString("number"),
                        label = obj.optString("label", "")
                    )
                )
            }
        } catch (e: Exception) {
            Log.e("AppPreferences", "getFavoriteContacts error: ${e.message}")
        }
        return list
    }

    fun saveFavoriteContacts(contacts: List<FavoriteContact>) {
        try {
            val arr = JSONArray()
            contacts.forEach { c ->
                val obj = JSONObject().apply {
                    put("name", c.name)
                    put("number", c.number)
                    put("label", c.label)
                }
                arr.put(obj)
            }
            prefs.edit().putString("favorite_contacts", arr.toString()).apply()
        } catch (e: Exception) {
            Log.e("AppPreferences", "saveFavoriteContacts error: ${e.message}")
        }
    }

    fun addFavoriteContact(contact: FavoriteContact) {
        val current = getFavoriteContacts().toMutableList()
        // Duplicate check
        if (current.none { it.number == contact.number }) {
            current.add(contact)
            saveFavoriteContacts(current)
        }
    }

    fun removeFavoriteContact(number: String) {
        val current = getFavoriteContacts().toMutableList()
        current.removeAll { it.number == number }
        saveFavoriteContacts(current)
    }

    fun isFavorite(number: String): Boolean {
        return getFavoriteContacts().any { it.number == number }
    }

    // ══════════════════════════════════════════════════════
    // EMERGENCY CONTACTS
    // ══════════════════════════════════════════════════════

    fun getEmergencyContacts(): List<FavoriteContact> {
        val json = prefs.getString("emergency_contacts", "[]") ?: "[]"
        val list = mutableListOf<FavoriteContact>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    FavoriteContact(
                        name = obj.getString("name"),
                        number = obj.getString("number"),
                        label = obj.optString("label", "Emergency")
                    )
                )
            }
        } catch (e: Exception) {
            Log.e("AppPreferences", "getEmergencyContacts error: ${e.message}")
        }
        return list
    }

    fun saveEmergencyContacts(contacts: List<FavoriteContact>) {
        try {
            val arr = JSONArray()
            contacts.forEach { c ->
                val obj = JSONObject().apply {
                    put("name", c.name)
                    put("number", c.number)
                    put("label", c.label)
                }
                arr.put(obj)
            }
            prefs.edit().putString("emergency_contacts", arr.toString()).apply()
        } catch (e: Exception) {
            Log.e("AppPreferences", "saveEmergencyContacts error: ${e.message}")
        }
    }

    fun addEmergencyContact(contact: FavoriteContact) {
        val current = getEmergencyContacts().toMutableList()
        if (current.none { it.number == contact.number }) {
            current.add(contact)
            saveEmergencyContacts(current)
        }
    }

    fun removeEmergencyContact(number: String) {
        val current = getEmergencyContacts().toMutableList()
        current.removeAll { it.number == number }
        saveEmergencyContacts(current)
    }

    // ── Backup location storage ───────────────────────────

    var lastSavedLatitude: String
        get() = prefs.getString("last_saved_latitude", "") ?: ""
        set(value) = prefs.edit().putString("last_saved_latitude", value).apply()

    var lastSavedLongitude: String
        get() = prefs.getString("last_saved_longitude", "") ?: ""
        set(value) = prefs.edit().putString("last_saved_longitude", value).apply()

    var lastSavedLocationTime: Long
        get() = prefs.getLong("last_saved_location_time", 0L)
        set(value) = prefs.edit().putLong("last_saved_location_time", value).apply()

    var lastIntruderDescription: String
        get() = prefs.getString("last_intruder_description", "") ?: ""
        set(value) = prefs.edit().putString("last_intruder_description", value).apply()

    fun getMemories(): List<String> {
        val json = prefs.getString("user_memories", "[]") ?: "[]"
        val list = mutableListOf<String>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                list.add(arr.getString(i))
            }
        } catch (e: Exception) {
            Log.e("AppPreferences", "getMemories error: ${e.message}")
        }
        return list
    }

    fun saveMemories(memories: List<String>) {
        try {
            val arr = JSONArray()
            memories.forEach { arr.put(it) }
            prefs.edit().putString("user_memories", arr.toString()).apply()
        } catch (e: Exception) {
            Log.e("AppPreferences", "saveMemories error: ${e.message}")
        }
    }

    fun addMemory(memory: String) {
        val current = getMemories().toMutableList()
        if (!current.contains(memory)) {
            current.add(memory)
            saveMemories(current)
        }
    }

    fun clearMemories() {
        prefs.edit().remove("user_memories").apply()
    }

    var screenAwarenessEnabled: Boolean
        get() = prefs.getBoolean("screen_awareness_enabled", false)
        set(value) = prefs.edit().putBoolean("screen_awareness_enabled", value).apply()

    var screenMonitorQuality: Int
        get() = prefs.getInt("screen_monitor_quality", 80)
        set(value) = prefs.edit().putInt("screen_monitor_quality", value).apply()

    var selectedDisplayId: Int
        get() = prefs.getInt("selected_display_id", 0)
        set(value) = prefs.edit().putInt("selected_display_id", value).apply()

    var adaptiveSamplingEnabled: Boolean
        get() = prefs.getBoolean("adaptive_sampling_enabled", true)
        set(value) = prefs.edit().putBoolean("adaptive_sampling_enabled", value).apply()

    var findMyDeviceEnabled: Boolean
        get() = prefs.getBoolean("find_my_device_enabled", true)
        set(value) = prefs.edit().putBoolean("find_my_device_enabled", value).apply()

    var findMyDeviceCustomPhrase: String
        get() = prefs.getString("find_my_device_custom_phrase", "") ?: ""
        set(value) = prefs.edit().putString("find_my_device_custom_phrase", value.trim()).apply()

    // ══════════════════════════════════════════════════════
    // CUSTOM WAKE WORD TRAINING & PROACTIVE IDLE CHAT
    // ══════════════════════════════════════════════════════

    var isWakeWordTrained: Boolean
        get() = prefs.getBoolean("is_wake_word_trained", false)
        set(value) = prefs.edit().putBoolean("is_wake_word_trained", value).apply()

    var isProactiveIdleChatEnabled: Boolean
        get() = prefs.getBoolean("proactive_idle_chat_enabled", true)
        set(value) = prefs.edit().putBoolean("proactive_idle_chat_enabled", value).apply()

    // ══════════════════════════════════════════════════════
    // DUAL-ENGINE VOICE AUTHENTICATION (Vosk + Sherpa CAM++)
    // ══════════════════════════════════════════════════════

    var isVoiceAuthEnabled: Boolean
        get() = prefs.getBoolean("voice_auth_enabled", false)
        set(value) = prefs.edit().putBoolean("voice_auth_enabled", value).apply()

    var isVoiceAuthEnrolled: Boolean
        get() = prefs.getBoolean("voice_auth_enrolled", false)
        set(value) = prefs.edit().putBoolean("voice_auth_enrolled", value).apply()

    /** STRICT | BALANCED | RELAXED */
    var voiceAuthSensitivity: String
        get() = prefs.getString("voice_auth_sensitivity", "BALANCED") ?: "BALANCED"
        set(value) = prefs.edit().putString("voice_auth_sensitivity", value).apply()

    /** Enforce "Hello Max" / "Hello Nova" (multi-word greeting + name) for stronger voiceprint & anti-false-wake */
    var requireHelloWakePhrase: Boolean
        get() = prefs.getBoolean("require_hello_wake_phrase", false)
        set(value) = prefs.edit().putBoolean("require_hello_wake_phrase", value).apply()

    var voiceAuthSampleCount: Int
        get() = prefs.getInt("voice_auth_sample_count", 0)
        set(value) = prefs.edit().putInt("voice_auth_sample_count", value).apply()

    // ══════════════════════════════════════════════════════
    // AI CALL SCREENING ADD-ON (30 unknown calls/mo, 45s cap)
    // ══════════════════════════════════════════════════════

    // Disabled (default false) for Google Play review submission
    var isCallScreeningAddonActive: Boolean
        get() = prefs.getBoolean("call_screening_addon_active", false)
        set(value) = prefs.edit().putBoolean("call_screening_addon_active", value).apply()

    var isCallScreeningEnabled: Boolean
        get() = prefs.getBoolean("call_screening_enabled", false)
        set(value) = prefs.edit().putBoolean("call_screening_enabled", value).apply()

    var callScreeningCallsLimit: Int
        get() = prefs.getInt("call_screening_calls_limit", 30)
        set(value) = prefs.edit().putInt("call_screening_calls_limit", value).apply()

    var callScreeningCallsUsed: Int
        get() = prefs.getInt("call_screening_calls_used", 0)
        set(value) = prefs.edit().putInt("call_screening_calls_used", value).apply()

    var callScreeningVirtualNumber: String
        get() = prefs.getString("call_screening_virtual_number", "") ?: ""
        set(value) = prefs.edit().putString("call_screening_virtual_number", value).apply()

    var callScreeningHistoryJson: String
        get() = prefs.getString("call_screening_history_json", "[]") ?: "[]"
        set(value) = prefs.edit().putString("call_screening_history_json", value).apply()

    fun getCustomWakeWords(): List<String> {
        val json = prefs.getString("custom_wake_words", "[\"max\"]") ?: "[\"max\"]"
        val list = mutableListOf<String>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val w = arr.getString(i).trim().lowercase()
                if (w.isNotBlank() && !list.contains(w)) {
                    list.add(w)
                }
            }
        } catch (e: Exception) {
            Log.e("AppPreferences", "getCustomWakeWords error: ${e.message}")
        }
        if (!list.contains("max")) {
            list.add(0, "max")
        }
        return list
    }

    fun saveCustomWakeWords(words: List<String>) {
        try {
            val arr = JSONArray()
            val set = linkedSetOf<String>()
            set.add("max")
            words.forEach {
                val clean = it.trim().lowercase()
                if (clean.isNotBlank()) set.add(clean)
            }
            set.forEach { arr.put(it) }
            prefs.edit().putString("custom_wake_words", arr.toString()).apply()
        } catch (e: Exception) {
            Log.e("AppPreferences", "saveCustomWakeWords error: ${e.message}")
        }
    }

    fun addCustomWakeWord(word: String) {
        val current = getCustomWakeWords().toMutableList()
        val clean = word.trim().lowercase()
        if (clean.isNotBlank() && !current.contains(clean)) {
            current.add(clean)
            saveCustomWakeWords(current)
        }
    }

    // ══════════════════════════════════════════════════════
    // PLAY STORE AUTH & 1-YEAR SUBSCRIPTION
    // ══════════════════════════════════════════════════════

    var isLoggedIn: Boolean
        get() = prefs.getBoolean("auth_is_logged_in", false)
        set(value) = prefs.edit().putBoolean("auth_is_logged_in", value).apply()

    var userUid: String
        get() = prefs.getString("auth_user_uid", "") ?: ""
        set(value) = prefs.edit().putString("auth_user_uid", value).apply()

    var userEmail: String
        get() = getEncryptedString("auth_user_email")
        set(value) = putEncryptedString("auth_user_email", value)

    var userPhone: String
        get() = getEncryptedString("profile_user_phone")
        set(value) = putEncryptedString("profile_user_phone", value)

    var userPhotoPath: String
        get() = prefs.getString("profile_user_photo_path", "") ?: ""
        set(value) = prefs.edit().putString("profile_user_photo_path", value).apply()

    var authProvider: String
        get() = prefs.getString("auth_provider", "") ?: ""
        set(value) = prefs.edit().putString("auth_provider", value).apply()

    var userPhotoUrl: String
        get() = prefs.getString("auth_user_photo_url", "") ?: ""
        set(value) = prefs.edit().putString("auth_user_photo_url", value).apply()

    var isSubscribed: Boolean
        get() = prefs.getBoolean("sub_is_active", false)
        set(value) = prefs.edit().putBoolean("sub_is_active", value).apply()

    var subscriptionExpiryMs: Long
        get() = prefs.getLong("sub_expiry_ms", 0L)
        set(value) = prefs.edit().putLong("sub_expiry_ms", value).apply()

    var activePlanId: String
        get() = prefs.getString("sub_active_plan_id", "") ?: ""
        set(value) = prefs.edit().putString("sub_active_plan_id", value).apply()

    var activePlanName: String
        get() = prefs.getString("sub_active_plan_name", "") ?: ""
        set(value) = prefs.edit().putString("sub_active_plan_name", value).apply()

    var hasSelectedInitialPlan: Boolean
        get() = prefs.getBoolean("sub_has_selected_initial_plan", false)
        set(value) = prefs.edit().putBoolean("sub_has_selected_initial_plan", value).apply()

    var lastPaymentId: String
        get() = prefs.getString("sub_last_payment_id", "") ?: ""
        set(value) = prefs.edit().putString("sub_last_payment_id", value).apply()

    var freeCreditsDate: String
        get() = prefs.getString("free_credits_date", "") ?: ""
        set(value) = prefs.edit().putString("free_credits_date", value).apply()

    var freeCreditsUsed: Int
        get() = prefs.getInt("free_credits_used", 0)
        set(value) = prefs.edit().putInt("free_credits_used", value.coerceAtLeast(0)).apply()

    var freeTalkSecondsUsed: Int
        get() = prefs.getInt("free_talk_seconds_used", 0)
        set(value) = prefs.edit().putInt("free_talk_seconds_used", value.coerceAtLeast(0)).apply()

    var serverSessionToken: String
        get() = getEncryptedString("server_session_token")
        set(value) = putEncryptedString("server_session_token", value)

    var lastSyncedAppVersion: String
        get() = prefs.getString("last_synced_app_version", "") ?: ""
        set(value) = prefs.edit().putString("last_synced_app_version", value).apply()

    var lastSyncedAppVersionCode: Long
        get() = prefs.getLong("last_synced_app_version_code", -1L)
        set(value) = prefs.edit().putLong("last_synced_app_version_code", value).apply()

    var freeCreditsLimit: Int
        get() = prefs.getInt("free_credits_limit", 100).coerceAtLeast(1)
        set(value) = prefs.edit().putInt("free_credits_limit", value.coerceAtLeast(1)).apply()

    /** Active assistant persona: "max" (default) or "nova" (MAX plan only) */
    var activeAssistantPersona: String
        get() = prefs.getString("active_assistant_persona", "max") ?: "max"
        set(value) {
            val normalized = if (value.equals("nova", ignoreCase = true)) "nova" else "max"
            prefs.edit().putString("active_assistant_persona", normalized).apply()
        }

    val isNovaActive: Boolean
        get() = activeAssistantPersona.equals("nova", ignoreCase = true) &&
            hasActiveSubscription() &&
            PlanTier.fromId(activePlanId) == PlanTier.MAX

    var expiredPlanNoticePending: Boolean
        get() = prefs.getBoolean("sub_expired_notice_pending", false)
        set(value) = prefs.edit().putBoolean("sub_expired_notice_pending", value).apply()

    var expiredPreviousPlanName: String
        get() = prefs.getString("sub_expired_prev_plan_name", "") ?: ""
        set(value) = prefs.edit().putString("sub_expired_prev_plan_name", value).apply()

    var lastShownExpiredAtMs: Long
        get() = prefs.getLong("sub_last_shown_expired_at", 0L)
        set(value) = prefs.edit().putLong("sub_last_shown_expired_at", value).apply()

    var hideNovaMaxActivatedPopup: Boolean
        get() = prefs.getBoolean("hide_nova_max_activated_popup", false)
        set(value) = prefs.edit().putBoolean("hide_nova_max_activated_popup", value).apply()

    /** Explicit user consent for AccessibilityService API prominent disclosure. Off by default. */
    var accessibilityConsentGranted: Boolean
        get() = prefs.getBoolean("accessibility_consent_granted", false)
        set(value) = prefs.edit().putBoolean("accessibility_consent_granted", value).apply()

    var accessibilityConsentTimestampMs: Long
        get() = prefs.getLong("accessibility_consent_ts", 0L)
        set(value) = prefs.edit().putLong("accessibility_consent_ts", value).apply()

    /** Explicit user consent for sending voice, camera, screen, and memory context to Google Gemini APIs. */
    var aiDataConsentGranted: Boolean
        get() = prefs.getBoolean("ai_data_consent_granted", false)
        set(value) = prefs.edit().putBoolean("ai_data_consent_granted", value).apply()

    /** Reviewer login flag (from server snapshot; never bypasses disclosure or offer visibility). */
    var isReviewerAccount: Boolean
        get() = prefs.getBoolean("is_reviewer_account", false)
        set(value) = prefs.edit().putBoolean("is_reviewer_account", value).apply()

    /** Optional user-facing preferences (off by default for Play compliance). */
    var overlayFeatureOptIn: Boolean
        get() = prefs.getBoolean("overlay_feature_opt_in", false)
        set(value) = prefs.edit().putBoolean("overlay_feature_opt_in", value).apply()

    fun hasActiveSubscription(): Boolean {
        if (!isSubscribed) return false
        val expiry = subscriptionExpiryMs
        return expiry == 0L || expiry > System.currentTimeMillis()
    }

    fun clearAuthSession() {
        prefs.edit()
            .putBoolean("auth_is_logged_in", false)
            .remove("auth_user_uid")
            .remove("account_name")
            .remove("auth_user_email")
            .remove("user_phone")
            .remove("profile_user_photo_path")
            .remove("auth_provider")
            .remove("auth_user_photo_url")
            .remove("onboarding_owner_uid")
            .putBoolean("onboarding_completed", false)
            .putBoolean("is_wake_word_trained", false)
            .remove("user_name")
            .remove("profile_full_name")
            .remove("language")
            .remove("access_key")
            .remove("google_api_key")
            .remove("openweather_api_key")
            .remove("weather_city")
            .remove("favorite_contacts")
            .remove("emergency_contacts")
            .putBoolean("sub_is_active", false)
            .remove("sub_expiry_ms")
            .remove("sub_active_plan_id")
            .remove("sub_active_plan_name")
            .putBoolean("sub_has_selected_initial_plan", false)
            .remove("sub_last_payment_id")
            .remove("free_credits_date")
            .remove("free_credits_used")
            .remove("free_talk_seconds_used")
            .remove("free_credits_limit")
            .remove("server_session_token")
            .remove("last_synced_app_version")
            .remove("last_synced_app_version_code")
            .remove("active_assistant_persona")
            .remove("sub_expired_notice_pending")
            .remove("sub_expired_prev_plan_name")
            .remove("sub_last_shown_expired_at")
            .putBoolean("service_enabled", false)
            .apply()
        clearOnboardingCache()
    }

    // ══════════════════════════════════════════════════════
    // LOOK-AWAY PRIVACY SHIELD (ON-DEVICE FACE DETECTION)
    // ══════════════════════════════════════════════════════

    var privacyShieldEnabled: Boolean
        get() = prefs.getBoolean("privacy_shield_enabled", false)
        set(value) = prefs.edit().putBoolean("privacy_shield_enabled", value).apply()

    var privacyShieldSensitivity: String
        get() = prefs.getString("privacy_shield_sensitivity", "MEDIUM") ?: "MEDIUM"
        set(value) = prefs.edit().putString("privacy_shield_sensitivity", value).apply()

    // ══════════════════════════════════════════════════════
    // NOTIFICATION READING MODE & PROACTIVE IDLE REMINDERS
    // ══════════════════════════════════════════════════════

    /** "heading" = read only app name & title, "all" = read title + inner message body */
    var notificationReadMode: String
        get() = prefs.getString("notification_read_mode", "heading") ?: "heading"
        set(value) = prefs.edit().putString("notification_read_mode", value).apply()

    var lastUserTalkMs: Long
        get() = prefs.getLong("last_user_talk_ms", 0L)
        set(value) = prefs.edit().putLong("last_user_talk_ms", value).apply()

    var proactiveNotifDate: String
        get() = prefs.getString("proactive_notif_date", "") ?: ""
        set(value) = prefs.edit().putString("proactive_notif_date", value).apply()

    var proactiveNotifCount: Int
        get() = prefs.getInt("proactive_notif_count", 0)
        set(value) = prefs.edit().putInt("proactive_notif_count", value).apply()

    var proactiveNotifLastSentMs: Long
        get() = prefs.getLong("proactive_notif_last_sent_ms", 0L)
        set(value) = prefs.edit().putLong("proactive_notif_last_sent_ms", value).apply()
}