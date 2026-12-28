package com.max.assistant

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InAppNavCommand(
    val id: Long = System.nanoTime(),
    val tabIndex: Int,
    val settingsPageKey: String? = null,
    val profileAction: String? = null,
    val openSubscription: Boolean = false,
    val openGeminiKeySheet: Boolean = false,
    val openPrivacyShieldTest: Boolean = false,
    val openAccessibilityDisclosure: Boolean = false,
    val toggleKey: String? = null,
    val toggleValue: Boolean? = null,
    val languageValue: String? = null,
    val label: String
)

enum class InAppDestination(
    val key: String,
    val label: String,
    val tabIndex: Int,
    val settingsPageKey: String? = null,
    val profileAction: String? = null,
    val openSubscription: Boolean = false,
    val openGeminiKeySheet: Boolean = false,
    val openPrivacyShieldTest: Boolean = false,
    val openAccessibilityDisclosure: Boolean = false,
    val aliases: List<String>
) {
    HOME(
        key = "home",
        label = "Home",
        tabIndex = 0,
        aliases = listOf("home", "main", "dashboard", "orb", "home_screen", "homescreen")
    ),
    CHAT(
        key = "chat",
        label = "Chat & History",
        tabIndex = 1,
        aliases = listOf("chat", "history", "conversation", "messages", "chat_history", "purani baat")
    ),
    SETTINGS(
        key = "settings",
        label = "Settings",
        tabIndex = 2,
        aliases = listOf("settings", "setting", "app_settings")
    ),
    PROFILE(
        key = "profile",
        label = "Profile",
        tabIndex = 3,
        aliases = listOf("profile", "account", "my_account")
    ),
    PROFILE_HELP(
        key = "help",
        label = "Help & Support",
        tabIndex = 3,
        profileAction = "HELP",
        aliases = listOf("help", "support", "help_request", "feedback", "app_feedback", "issue", "complaint")
    ),
    PROFILE_FAQ(
        key = "faq",
        label = "FAQs & Quick Guide",
        tabIndex = 3,
        profileAction = "FAQ",
        aliases = listOf("faq", "faqs", "quick_guide", "guide", "questions")
    ),
    PROFILE_ABOUT(
        key = "about",
        label = "About Vash AI",
        tabIndex = 3,
        profileAction = "ABOUT",
        aliases = listOf("about", "about_us", "about_vash", "about_max")
    ),
    PROFILE_SECURITY(
        key = "security",
        label = "Account & Device Protection",
        tabIndex = 3,
        profileAction = "SECURITY",
        aliases = listOf("security", "device_protection", "account_protection", "device_lock")
    ),
    PROFILE_EDIT_NAME(
        key = "edit_name",
        label = "Edit Profile Name",
        tabIndex = 3,
        profileAction = "EDIT_NAME",
        aliases = listOf("edit_name", "change_name", "rename_profile", "update_name")
    ),
    PROFILE_LOGOUT(
        key = "logout",
        label = "Sign Out",
        tabIndex = 3,
        profileAction = "LOGOUT",
        aliases = listOf("logout", "sign_out", "signout", "log_out")
    ),
    PROFILE_RESTORE(
        key = "restore_purchase",
        label = "Restore Purchase",
        tabIndex = 3,
        profileAction = "RESTORE",
        aliases = listOf("restore_purchase", "restore", "sync_plan", "sync_subscription")
    ),
    PROFILE_PRIVACY_POLICY(
        key = "privacy_policy",
        label = "Privacy Policy",
        tabIndex = 3,
        profileAction = "PRIVACY_POLICY",
        aliases = listOf("privacy_policy", "policy")
    ),
    PROFILE_TERMS(
        key = "terms",
        label = "Terms of Service",
        tabIndex = 3,
        profileAction = "TERMS",
        aliases = listOf("terms", "terms_of_service", "tos")
    ),
    SUBSCRIPTION(
        key = "subscription",
        label = "Plans & Subscription",
        tabIndex = 3,
        openSubscription = true,
        aliases = listOf("subscription", "plan", "plans", "upgrade", "pricing", "pro", "max_plan", "basic_plan", "standard_plan", "billing")
    ),
    GEMINI_API(
        key = "gemini_api",
        label = "Gemini API Key",
        tabIndex = 2,
        settingsPageKey = "GEMINI_API",
        openGeminiKeySheet = true,
        aliases = listOf("gemini_api", "gemini", "api_key", "apikey", "api", "key", "ai_studio", "token")
    ),
    VOICE(
        key = "voice",
        label = "Voice & Wake Word Settings",
        tabIndex = 2,
        settingsPageKey = "VOICE",
        aliases = listOf("voice", "mic", "wake_word", "wakeword", "training", "voice_lock", "voice_auth", "persona", "proactive")
    ),
    LANGUAGE(
        key = "language",
        label = "Language & Name Settings",
        tabIndex = 2,
        settingsPageKey = "LANGUAGE",
        aliases = listOf("language", "lang", "bhasha", "hindi", "hinglish", "english", "name", "call_name", "nickname")
    ),
    SOS_CONTACTS(
        key = "sos",
        label = "SOS & Emergency Contacts",
        tabIndex = 2,
        settingsPageKey = "SOS_CONTACTS",
        aliases = listOf("sos", "emergency", "sos_contacts", "emergency_contacts", "help_max", "safety")
    ),
    FIND_MY_DEVICE(
        key = "find_my_device",
        label = "Find My Device Settings",
        tabIndex = 2,
        settingsPageKey = "FIND_MY_DEVICE",
        aliases = listOf("find_my_device", "find_phone", "lost_phone", "anti_theft", "location_alert")
    ),
    SCREEN_AWARENESS(
        key = "screen_awareness",
        label = "Screen Awareness & Privacy Shield",
        tabIndex = 2,
        settingsPageKey = "SCREEN_AWARENESS",
        aliases = listOf("screen_awareness", "privacy_shield", "privacy", "shield", "screen_vision", "monitor", "look_away")
    ),
    PRIVACY_SHIELD_TEST(
        key = "privacy_shield_test",
        label = "Privacy Shield Test Screen",
        tabIndex = 2,
        settingsPageKey = "SCREEN_AWARENESS",
        openPrivacyShieldTest = true,
        aliases = listOf("privacy_shield_test", "shield_test", "test_privacy_shield", "test_shield")
    ),
    TOOLS_BEHAVIOR(
        key = "tools_behavior",
        label = "Tools & Behavior Settings",
        tabIndex = 2,
        settingsPageKey = "TOOLS_BEHAVIOR",
        aliases = listOf("tools_behavior", "tools", "behavior", "timeout", "call_control", "driving", "driving_mode", "sms_auto_reply", "auto_reply", "whatsapp_auto_reply", "whatsapp_away", "whatsapp_setting", "camera_setting")
    ),
    PHONE_CONTROL(
        key = "phone_control",
        label = "Phone Control & Permissions",
        tabIndex = 2,
        settingsPageKey = "PHONE_CONTROL",
        aliases = listOf("phone_control", "permissions", "permission", "controls", "overlay", "notification_access")
    ),
    ACCESSIBILITY(
        key = "accessibility",
        label = "Accessibility Service Setup",
        tabIndex = 2,
        settingsPageKey = "PHONE_CONTROL",
        openAccessibilityDisclosure = true,
        aliases = listOf("accessibility", "accessibility_service", "accessibility_settings", "disclosure")
    ),
    API_INTELLIGENCE(
        key = "api_intelligence",
        label = "API & Intelligence Settings",
        tabIndex = 2,
        settingsPageKey = "API_INTELLIGENCE",
        aliases = listOf("api_intelligence", "intelligence", "reset_data", "clear_data", "delete_account")
    );

    companion object {
        fun resolve(raw: String): InAppDestination? {
            val clean = raw.lowercase()
                .replace(Regex("[^a-z0-9_\\s]"), " ")
                .replace(Regex("\\s+"), "_")
                .trim()
            val cleanSpaced = clean.replace("_", " ")
            if (clean.isBlank()) return null

            // Exact key or alias match first
            entries.firstOrNull { d ->
                d.key == clean || d.aliases.any { it == clean || it == cleanSpaced }
            }?.let { return it }

            // Partial / keyword match
            return entries.firstOrNull { d ->
                d.aliases.any { alias ->
                    val a = alias.replace("_", " ")
                    cleanSpaced.contains(a) || a.contains(cleanSpaced)
                }
            }
        }
    }
}

/**
 * Single-source-of-truth in-app voice navigator for Vash AI.
 * Lets Max/Nova explain where any feature lives AND jump directly to any tab,
 * Settings sub-page, or modal sheet on voice command.
 */
object InAppNavigator {

    private val _pendingTabCommand = MutableStateFlow<InAppNavCommand?>(null)
    val pendingTabCommand: StateFlow<InAppNavCommand?> = _pendingTabCommand.asStateFlow()

    private val _pendingSettingsCommand = MutableStateFlow<InAppNavCommand?>(null)
    val pendingSettingsCommand: StateFlow<InAppNavCommand?> = _pendingSettingsCommand.asStateFlow()

    private val _pendingProfileCommand = MutableStateFlow<InAppNavCommand?>(null)
    val pendingProfileCommand: StateFlow<InAppNavCommand?> = _pendingProfileCommand.asStateFlow()

    fun consumeTabCommand(id: Long) {
        if (_pendingTabCommand.value?.id == id) {
            _pendingTabCommand.value = null
        }
    }

    fun consumeSettingsCommand(id: Long) {
        if (_pendingSettingsCommand.value?.id == id) {
            _pendingSettingsCommand.value = null
        }
    }

    fun consumeProfileCommand(id: Long) {
        if (_pendingProfileCommand.value?.id == id) {
            _pendingProfileCommand.value = null
        }
    }

    private fun bringMainActivityToFront(context: Context) {
        val currentPkg = try {
            MJAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }
        if (currentPkg == context.packageName) {
            return
        }
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            context.startActivity(intent)
        }
    }

    fun navigate(context: Context, rawDestination: String): InAppDestination? {
        val dest = InAppDestination.resolve(rawDestination) ?: return null
        val cmd = InAppNavCommand(
            tabIndex = dest.tabIndex,
            settingsPageKey = dest.settingsPageKey,
            profileAction = dest.profileAction,
            openSubscription = dest.openSubscription,
            openGeminiKeySheet = dest.openGeminiKeySheet,
            openPrivacyShieldTest = dest.openPrivacyShieldTest,
            openAccessibilityDisclosure = dest.openAccessibilityDisclosure,
            label = dest.label
        )
        _pendingTabCommand.value = cmd
        if (dest.settingsPageKey != null || dest.openGeminiKeySheet ||
            dest.openPrivacyShieldTest || dest.openAccessibilityDisclosure
        ) {
            _pendingSettingsCommand.value = cmd
        }
        if (dest.profileAction != null) {
            _pendingProfileCommand.value = cmd
        }

        // Bring existing Vash AI MainActivity to front cleanly without creating a second window
        bringMainActivityToFront(context)
        return dest
    }

    fun navigateAndToggle(context: Context, rawToggle: String, enabled: Boolean): InAppDestination? {
        val clean = rawToggle.lowercase()
            .replace(Regex("[^a-z0-9_\\s]"), " ")
            .replace(Regex("\\s+"), "_")
            .trim()
        val (canonicalKey, dest) = when {
            clean.contains("privacy") || clean.contains("shield") ->
                "privacy_shield" to InAppDestination.SCREEN_AWARENESS
            clean.contains("adaptive") || clean.contains("sampling") ->
                "adaptive_sampling" to InAppDestination.SCREEN_AWARENESS
            clean.contains("screen_awareness") || clean.contains("awareness") || clean.contains("vision_monitor") ->
                "screen_awareness" to InAppDestination.SCREEN_AWARENESS
            clean.contains("whatsapp_auto") || clean.contains("whatsapp_away") || clean.contains("away_reply") ->
                "whatsapp_auto_reply" to InAppDestination.TOOLS_BEHAVIOR
            clean.contains("sms_auto") || clean.contains("auto_reply") || clean.contains("driving_auto") || clean.contains("sms_reply") ->
                "sms_auto_reply" to InAppDestination.TOOLS_BEHAVIOR
            clean.contains("driving") ->
                "driving_mode" to InAppDestination.TOOLS_BEHAVIOR
            clean.contains("find") || clean.contains("lost") ->
                "find_my_device" to InAppDestination.FIND_MY_DEVICE
            clean.contains("call_announce") || clean.contains("announce") ->
                "call_announce" to InAppDestination.TOOLS_BEHAVIOR
            clean.contains("call_control") || clean.contains("call_answer") ->
                "call_control" to InAppDestination.TOOLS_BEHAVIOR
            else -> return null
        }

        val cmd = InAppNavCommand(
            tabIndex = dest.tabIndex,
            settingsPageKey = dest.settingsPageKey,
            toggleKey = canonicalKey,
            toggleValue = enabled,
            label = dest.label
        )
        _pendingTabCommand.value = cmd
        _pendingSettingsCommand.value = cmd

        bringMainActivityToFront(context)
        return dest
    }

    /**
     * Resolves a spoken language name (English, native script, or common typos like "hindo"/"angrezi")
     * against INDIAN_LANGUAGES, persists it immediately, and visibly navigates to Settings -> Language
     * so the UI reflects the change right in front of the user.
     */
    fun navigateAndSetLanguage(context: Context, rawLanguage: String): String? {
        val clean = rawLanguage.trim()
        if (clean.isBlank()) return null
        val lower = clean.lowercase()

        val matched = when {
            lower == "hindo" || lower == "hinde" || lower == "shudh hindi" || lower == "sudh hindi" ->
                INDIAN_LANGUAGES.firstOrNull { it.name.equals("Hindi", ignoreCase = true) }
            lower == "angrezi" || lower == "angreji" || lower == "eng" ->
                INDIAN_LANGUAGES.firstOrNull { it.name.equals("English", ignoreCase = true) }
            lower == "hing" || lower == "hindi english" || lower == "hindi-english" ->
                INDIAN_LANGUAGES.firstOrNull { it.name.equals("Hinglish", ignoreCase = true) }
            else ->
                INDIAN_LANGUAGES.firstOrNull {
                    it.name.equals(clean, ignoreCase = true) ||
                        it.nativeName.equals(clean, ignoreCase = true)
                } ?: INDIAN_LANGUAGES.firstOrNull {
                    lower.contains(it.name.lowercase()) ||
                        it.name.lowercase().startsWith(lower) ||
                        it.nativeName.lowercase().contains(lower)
                }
        } ?: return null

        val langName = matched.name
        val prefs = AppPreferences(context)
        prefs.language = langName
        runCatching { OnboardingSyncManager.saveFullUserDetailsBackground(context) }

        val dest = InAppDestination.LANGUAGE
        val cmd = InAppNavCommand(
            tabIndex = dest.tabIndex,
            settingsPageKey = dest.settingsPageKey,
            languageValue = langName,
            label = dest.label
        )
        _pendingTabCommand.value = cmd
        _pendingSettingsCommand.value = cmd

        bringMainActivityToFront(context)
        return langName
    }

    /**
     * Compact, accurate map of Vash AI injected into PromptBuilder so Max & Nova
     * know where every feature/setting lives and can guide OR navigate there.
     */
    const val APP_MAP_FOR_PROMPT = """
        [VASH AI IN-APP MAP — Use when user asks "kaha hai?" OR says "waha le chalo / kholo / on-off karo"]
        - To navigate directly inside Vash AI, emit: [TOOL:navigate_app:DESTINATION_KEY]
        - To change Vash AI's app language visibly & immediately (e.g. "language Hindi kar do", "change language to English", "Hinglish mein baat karo"), emit:
          [TOOL:set_language:LANGUAGE_NAME] (e.g. Hindi, English, Hinglish, Marathi, Bhojpuri, Gujarati, Tamil, Telugu, Bengali, Punjabi, Urdu, etc.)
        - To VISIBLY navigate to a Settings page AND flip a toggle right in front of the user (ONLY when user explicitly asks to turn it on/off), emit:
          [TOOL:app_toggle:TOGGLE_KEY:on] or [TOOL:app_toggle:TOGGLE_KEY:off]
        - Toggle keys: privacy_shield, screen_awareness, adaptive_sampling, find_my_device, driving_mode, sms_auto_reply, whatsapp_auto_reply, call_control, call_announce
        - Destinations:
          • home: Home screen (Arc Reactor, Tap to Talk, Quick Actions, Weather, Storage, RAM)
          • chat: Chat & History tab (text chat & past conversations)
          • settings: Settings main page (search bar & all categories)
          • profile: Profile tab (main account overview)
          • help: Profile -> Send a Help Request / Feedback dialog
          • faq: Profile -> FAQs & Quick Guide dialog
          • about: Profile -> About Vash AI & Max dialog
          • security: Profile -> Account & Device Protection dialog
          • edit_name: Profile -> Edit Profile Name dialog
          • logout: Profile -> Sign Out confirmation dialog
          • restore_purchase: Profile -> Restore Purchase sync
          • privacy_policy: Profile -> Privacy Policy webpage
          • terms: Profile -> Terms of Service webpage
          • subscription: Upgrade / Plans & Subscription modal (Free ₹0, Basic ₹59, Standard ₹149, Max ₹239)
          • gemini_api: Settings -> Gemini API Key (add/update API key sheet)
          • voice: Settings -> Voice (Mic, Wake Word Training, Voice Lock Auth, Max/Nova persona, Proactive nudges)
          • language: Settings -> Language (Hinglish/Hindi/English/regional, Name, Call Name)
          • sos: Settings -> SOS & Contacts (Emergency SOS, Help Max trigger, Emergency Contacts)
          • find_my_device: Settings -> Find My Device (lost phone alert, GPS/SMS/speaker)
          • screen_awareness: Settings -> Screen Awareness (Vision monitor & Privacy Shield toggle/sensitivity)
          • privacy_shield_test: Settings -> Screen Awareness -> Privacy Shield Test Screen
          • tools_behavior: Settings -> Tools & Behavior (call control, timeout, WhatsApp/SMS/Camera/Maps/YouTube toggles)
          • phone_control: Settings -> Phone Control (device controls & permissions shortcuts)
          • accessibility: Settings -> Phone Control -> Accessibility Service setup & disclosure
          • api_intelligence: Settings -> API & Intelligence (account info, reset/clear data, delete account)
        - If user asks "kaha hai?" / "kaha se karu?" / "mujhe change karna hai" (wants to change a setting themselves): DO emit [TOOL:navigate_app:KEY] so Vash AI opens smoothly right to that exact setting, do NOT flip/change it yourself, and tell them warmly "Ye raha woh setting, yaha se aap aaram se kar sakte ho!"
        - If user says "kholo / le chalo / dikhao / open / go to": emit [TOOL:navigate_app:KEY].
        - If user explicitly asks to change language: ALWAYS emit [TOOL:set_language:LANGUAGE_NAME] so language switches immediately AND Settings -> Language updates visibly!
        - If user explicitly asks to turn ON/OFF an in-app switch ("privacy shield on karo", "screen awareness band karo", "call announce off karo"): ALWAYS emit [TOOL:app_toggle:TOGGLE_KEY:on|off] so the app navigates visibly to that page and flips the switch!
    """
}
