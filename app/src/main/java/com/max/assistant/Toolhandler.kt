package com.max.assistant

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresPermission
import com.max.assistant.entity.EntityCandidate
import com.max.assistant.entity.EntityDisambiguationStore
import com.max.assistant.entity.HybridMatcher
import com.max.assistant.entity.ResolutionIntent
import com.max.assistant.entity.ResolutionOutcome

import java.util.Locale
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CompletableDeferred
import android.provider.Settings
import android.os.Build
import android.telephony.TelephonyManager
import org.json.JSONObject
import org.json.JSONArray


/**
 * ═══════════════════════════════════════════════════════════════════════
 * TOOL HANDLER - CLEAN & PROFESSIONAL RESPONSES
 * ═══════════════════════════════════════════════════════════════════════
 *
 * ✅ Clean responses: "WiFi on kar diya Boss!"
 * ✅ Consistent format: "[Action] kar diya Boss!"
 * ✅ Professional & clear
 */
object ToolHandler {

    private const val TAG = "ToolHandler"

    enum class PendingActionType {
        NONE, CALL, WHATSAPP_MSG, WHATSAPP_CALL, WHATSAPP_VIDEO, SMS
    }

    var flashlightManager: FlashlightManager? = null
    private var cameraControlManager: CameraControlManager? = null
    private var devicePolicyManager: DevicePolicyManager? = null
    private var adminComponent: ComponentName? = null

    // Stateful contact resolution
    private var pendingAction: PendingActionType = PendingActionType.NONE
    private var pendingContacts: List<ContactManager.Contact>? = null
    private var pendingMessage: String? = null

    // Legacy fields kept for backward compatibility (not used)
    private var pendingWhatsAppContacts: List<ContactManager.Contact>? = null
    private var pendingWhatsAppMessage: String? = null
    private var pendingCallContacts: List<ContactManager.Contact>? = null

    private fun clearPendingState() {
        pendingAction = PendingActionType.NONE
        pendingContacts = null
        pendingMessage = null
        pendingWhatsAppContacts = null
        pendingWhatsAppMessage = null
        pendingCallContacts = null
        EntityDisambiguationStore.clear("toolhandler_reset")
        Log.d(TAG, "🔄 Pending contact resolution state cleared")
    }

    private fun formatEntityCandidatesForSpeech(candidates: List<EntityCandidate>): String {
        val nameGroups = candidates.groupBy { it.rawDisplayName.lowercase() }
        return candidates.take(10).mapIndexed { idx, c ->
            val group = nameGroups[c.rawDisplayName.lowercase()] ?: emptyList()
            val labelSuffix = if (group.size > 1) {
                val digits = c.primaryValue.replace(Regex("[^0-9]"), "").takeLast(4)
                if (c.secondaryLabel.isNotBlank() && group.map { it.secondaryLabel.lowercase() }.distinct().size == group.size) {
                    " (${c.secondaryLabel})"
                } else if (digits.length == 4) {
                    " (${digits.chunked(1).joinToString(" ")})"
                } else ""
            } else ""
            "${idx + 1}. ${c.rawDisplayName}$labelSuffix"
        }.joinToString(", ")
    }

    fun resolvePendingContact(contacts: List<ContactManager.Contact>, query: String): ContactManager.Contact? {
        val lower = query.lowercase().trim()
        if (lower.isEmpty() || contacts.isEmpty()) return null

        // 1. Index selection (English/Hindi/Hinglish)
        val index = when {
            lower.contains("first") || lower.contains("1st") || lower.contains("number 1") || lower.contains("pehla") || lower.contains("pahla") || lower == "1" || lower == "one" || lower.contains("ek number") -> 0
            lower.contains("second") || lower.contains("2nd") || lower.contains("number 2") || lower.contains("dusra") || lower.contains("doosra") || lower == "2" || lower == "two" || lower.contains("do number") -> 1
            lower.contains("third") || lower.contains("3rd") || lower.contains("number 3") || lower.contains("teesra") || lower.contains("tisra") || lower == "3" || lower == "three" || lower.contains("teen number") -> 2
            lower.contains("fourth") || lower.contains("4th") || lower.contains("number 4") || lower.contains("chautha") || lower == "4" || lower == "four" -> 3
            lower.contains("fifth") || lower.contains("5th") || lower.contains("number 5") || lower.contains("panchwa") || lower == "5" || lower == "five" -> 4
            else -> -1
        }
        if (index in contacts.indices) {
            return contacts[index]
        }

        // 2. Phone label selection (e.g. "mobile", "work", "home", "office")
        val labels = listOf("mobile", "work", "home", "office", "personal", "other")
        val matchedLabel = labels.find { lower.contains(it) }
        if (matchedLabel != null) {
            val match = contacts.find { it.label.lowercase().contains(matchedLabel) }
            if (match != null) return match
        }

        // 3. Last 4 digits selection
        val digits = lower.replace(Regex("[^0-9]"), "")
        if (digits.length >= 4) {
            val suffix = digits.takeLast(4)
            val match = contacts.find { it.number.replace(Regex("[^0-9]"), "").endsWith(suffix) }
            if (match != null) return match
        }

        // 4. Exact name match
        val exactMatch = contacts.find { it.name.trim().equals(lower, ignoreCase = true) }
        if (exactMatch != null) return exactMatch

        // 5. Word/Surname exact match (e.g. "Chaudhary" matches "Jayesh Chaudhary")
        val wordMatches = contacts.filter { contact ->
            contact.name.lowercase().split(Regex("\\s+")).any { part ->
                part.length > 2 && (part == lower || lower.split(Regex("\\s+")).contains(part))
            }
        }
        if (wordMatches.size == 1) return wordMatches[0]

        // 6. Longest matching name or best containment
        val scoredMatches = contacts.mapNotNull { contact ->
            val cName = contact.name.lowercase()
            var score = 0
            if (cName == lower) score += 100
            if (cName.startsWith(lower)) score += 50
            if (cName.contains(lower)) score += 30
            if (lower.contains(cName)) score += 20
            if (score > 0) contact to (score + contact.name.length) else null
        }

        return scoredMatches.maxByOrNull { it.second }?.first
    }

    fun initialize(context: Context) {
        if (flashlightManager == null) {
            flashlightManager = FlashlightManager(context.applicationContext)
        }
        if (cameraControlManager == null) {
            cameraControlManager = CameraControlManager(context.applicationContext)
        }
        initDeviceAdmin(context.applicationContext)
        AppLaunchManager.init(context)
    }

    fun initDeviceAdmin(context: Context) {
        devicePolicyManager = context.getSystemService(Context.DEVICE_POLICY_SERVICE)
                as DevicePolicyManager
        adminComponent = ComponentName(context, MJDeviceAdminReceiver::class.java)
    }

    fun isCallTool(tool: String): Boolean {
        val t = tool.lowercase().trim()
        return t.startsWith("call:") || t.startsWith("call ") ||
                t.startsWith("call_speaker:") || t.startsWith("call_speaker ") ||
                t.startsWith("phone_call:") || t.startsWith("phone_call ") ||
                t.startsWith("dial:") || t.startsWith("dial ") ||
                t.startsWith("make_call:") || t.startsWith("make_call ") ||
                t.startsWith("select_contact:") ||
                // Call accept synonyms
                t == "call_accept" || t == "receive_call" || t == "call_receive" ||
                t == "answer_call" || t == "accept_call" || t == "pick_call" ||
                t == "uthao" || t == "utha_lo" || t == "pickup" || t == "uthana" ||
                // Call reject / end synonyms
                t == "call_reject" || t == "reject_call" || t == "decline_call" ||
                t == "cut_call" || t == "end_call" || t == "hangup" || t == "hang_up" ||
                t == "mat_uthao" || t == "kaat_de" || t == "kat_do" || t == "reject" ||
                t == "disconnect_call" || t == "call_end" || t == "phone_kaato" || t == "disconnect" ||
                // Speaker & Mute controls
                t.startsWith("speaker") || t.startsWith("loudspeaker") ||
                t == "speaker_on" || t == "speaker_phone_on" || t == "loudspeaker_on" || t == "speakerphone_on" ||
                t == "speaker_off" || t == "speaker_phone_off" || t == "loudspeaker_off" || t == "speakerphone_off" ||
                t == "mute" || t == "unmute" || t == "mute_call" || t == "unmute_call"
    }

    /**
     * Tools that place a call or end/reject a call — after these succeed,
     * the assistant session and overlay UI should close immediately.
     */
    fun isCallPlacementOrEndTool(tool: String): Boolean {
        val t = tool.lowercase().trim()
        return t.startsWith("call:") || t.startsWith("call ") ||
                t.startsWith("call_speaker:") || t.startsWith("call_speaker ") ||
                t.startsWith("phone_call:") || t.startsWith("phone_call ") ||
                t.startsWith("dial:") || t.startsWith("dial ") ||
                t.startsWith("make_call:") || t.startsWith("make_call ") ||
                t.startsWith("select_contact:") ||
                t.startsWith("pick_contact:") ||
                t.startsWith("choose_contact:") ||
                t.startsWith("whatsapp_call:") ||
                t.startsWith("whatsapp_video:") ||
                t.startsWith("whatsapp_call_select:") ||
                t.startsWith("whatsapp_video_select:") ||
                t == "call_reject" || t == "reject_call" || t == "decline_call" ||
                t == "cut_call" || t == "end_call" || t == "hangup" || t == "hang_up" ||
                t == "mat_uthao" || t == "kaat_de" || t == "kat_do" || t == "reject" ||
                t == "disconnect_call" || t == "call_end" || t == "phone_kaato" || t == "disconnect"
    }

    fun canRunOnLockScreen(tool: String): Boolean {
        val t = tool.lowercase().trim()

        // 1. Calling & call controls ALWAYS work on lock screen
        if (isCallTool(t)) return true

        // 2. Any feature strictly requiring Accessibility UI automation cannot run on lock screen
        if (requiresAccessibility(tool)) return false

        // 3. Opening arbitrary 3rd party apps or activities cannot display behind keyguard
        if (t.startsWith("open_app:") || t.startsWith("open_app ") ||
            t == "open_selfie" || t == "show_intruder" || t == "photo_dikhaye" ||
            t == "search_image_google" || t == "google_search_image" ||
            t.startsWith("maps_show:") || t.startsWith("maps_search:") || t.startsWith("maps_nearby:") || t.startsWith("nearby:") ||
            isNetworkToggle(tool)) {
            return false
        }

        // 4. Live screen capture/screen monitor requires phone to be unlocked
        if (t == "analyze_screen" || t.startsWith("analyze_screen:") ||
            t == "screen_summary" || t.startsWith("screen_summary:") ||
            t == "get_current_screen_frame" || t.contains("screen_monitor")) {
            return false
        }

        // 5. All other tools (Volume, Brightness, Flashlight, Alarms, Timers, Reminders, SMS,
        // System Info, Battery, Time, Date, Music/Spotify media playback, Weather, Location speech,
        // News, Web Search answers, Camera capture/video in background, Emergency SOS, Anti-theft,
        // Persistent Memory, Driving Mode, Screen Off, etc.) do NOT need accessibility and CAN RUN ON LOCK SCREEN!
        return true
    }

    fun requiresAccessibility(tool: String): Boolean {
        val t = tool.lowercase().trim()
        return t == "read_screen" || t == "screen_read" || t == "screen_batao" ||
               t.startsWith("read_app:") ||
               t == "go_back" || t == "back" || t == "back_karo" || t == "back_jao" ||
               t == "piche_jao" || t == "peeche_jao" || t == "navigate_back" ||
               t.startsWith("go_back:") || t.startsWith("back:") ||
               t == "open_notifications" || t == "show_notifications" || t == "notification_panel" ||
               t == "notifications" || t == "notification" || t == "open_notification" ||
               t == "show_notification" || t == "notification_shade" || t == "pull_notifications" ||
               t == "notification_dikhao" || t == "quick_settings" || t == "control_center" ||
               t == "open_quick_settings" ||
               t == "clear_recent_apps" || t == "clear_recents" || t == "close_all_apps" ||
               t == "close_recent_apps" || t == "clear_background_apps" ||
               t == "phone_off_confirm" || t == "power_menu" || t == "power_dialog" ||
               t.startsWith("click:") ||
               t.startsWith("tap:") ||
               t.startsWith("type:") ||
               t.startsWith("paste:") ||
               t == "clear_text" ||
               t.contains("scroll") || t.contains("reel") ||
               t.startsWith("whatsapp:") || t.startsWith("whatsapp_business:") || t.startsWith("whatsapp_select:") ||
               t.startsWith("whatsapp_open_chat:") || t.startsWith("whatsapp_open:") || t.startsWith("whatsapp_group:") ||
               t.startsWith("open_whatsapp_chat:") ||
               t == "whatsapp_voice_call_current" || t == "whatsapp_video_call_current" ||
               t == "whatsapp_open_profile" || t == "swipe_left" || t == "swipe_right" ||
               t.startsWith("whatsapp_call:") || t.startsWith("whatsapp_video:") ||
               t.startsWith("whatsapp_call_select:") || t.startsWith("whatsapp_video_select:") ||
               t == "youtube_like" || t == "yt_like" || t.startsWith("youtube:like") || t == "like_video" ||
               t == "youtube_subscribe" || t == "yt_subscribe" || t.startsWith("youtube:subscribe") || t == "subscribe_channel" ||
               t == "youtube_cc" || t == "yt_cc" || t.startsWith("youtube:cc") || t.contains("captions") ||
               t.startsWith("youtube:") || t.startsWith("yt:") ||
               t.startsWith("rapido_book:") || t.startsWith("rapido:") || t.startsWith("rapido_") ||
               t.startsWith("amazon_search:") || t.startsWith("amazon:") || t.startsWith("amazon_") ||
               t == "amazon_next" || t == "amazon_prev" || t == "amazon_order" || t == "amazon_cart" ||
               t == "amazon_detail" || t == "amazon_scroll"
    }

    fun getActivePlanTier(context: Context): PlanTier {
        val prefs = AppPreferences(context)
        if (!prefs.hasActiveSubscription() && !SubscriptionManager.isSubscribed.value) {
            return PlanTier.FREE
        }
        val fromPrefs = PlanTier.fromId(prefs.activePlanId)
        if (fromPrefs.isPaid) return fromPrefs
        val fromFlow = SubscriptionManager.activePlan.value
        return if (fromFlow.isPaid) fromFlow else PlanTier.STANDARD
    }

    /**
     * Free Plan: Torch / Flashlight, Screenshot, Web Search, and Phone Calling.
     */
    fun isFreeTierTool(tool: String): Boolean {
        val t = tool.lowercase().trim()
        return t == "flashlight_on" ||
                t == "flashlight_off" ||
                t == "flashlight_toggle" ||
                t == "torch_on" ||
                t == "torch_off" ||
                t == "torch_toggle" ||
                t == "take_screenshot" ||
                t == "screenshot" ||
                t == "ss" ||
                t.startsWith("search:") ||
                t.startsWith("google:") ||
                t.startsWith("google_search:") ||
                t.startsWith("web_search:") ||
                t.startsWith("gemini_search:") ||
                t.startsWith("khojo:") ||
                t == "search_image_google" ||
                t == "google_search_image" ||
                t.startsWith("call:") ||
                t.startsWith("call ") ||
                t.startsWith("call_speaker:") ||
                t.startsWith("call_speaker ") ||
                t.startsWith("phone_call:") ||
                t.startsWith("phone_call ") ||
                t.startsWith("dial:") ||
                t.startsWith("dial ") ||
                t.startsWith("make_call:") ||
                t.startsWith("make_call ") ||
                t.startsWith("select_contact:") ||
                t.startsWith("pick_contact:") ||
                t.startsWith("choose_contact:")
    }

    /**
     * Basic Plan (basic_89): No daily Vash credit cap + core phone, apps & media tools (own Gemini key required).
     */
    fun isBasicTierTool(tool: String): Boolean {
        if (isFreeTierTool(tool)) return true
        val t = tool.lowercase().trim()
        return t.startsWith("open_app:") ||
                t == "go_home" ||
                t == "go_back" ||
                t.startsWith("go_back:") ||
                t == "open_notifications" ||
                t == "show_notifications" ||
                t == "notification_panel" ||
                t == "notifications" ||
                t == "notification" ||
                t == "open_notification" ||
                t == "notification_shade" ||
                t == "notification_dikhao" ||
                t == "quick_settings" ||
                t == "control_center" ||
                t == "clear_recent_apps" ||
                t == "clear_recents" ||
                t == "close_all_apps" ||
                t == "close_recent_apps" ||
                t == "clear_background_apps" ||
                t == "take_screenshot" ||
                t == "screenshot" ||
                t == "ss" ||
                t.startsWith("volume_") ||
                t == "get_volume" ||
                t.startsWith("brightness_") ||
                t == "get_brightness" ||
                t == "silent_mode" ||
                t == "vibrate_mode" ||
                t == "normal_mode" ||
                isNetworkToggle(t) ||
                t.startsWith("call:") ||
                t.startsWith("call ") ||
                t.startsWith("call_speaker:") ||
                t.startsWith("call_speaker ") ||
                t.startsWith("select_contact:") ||
                t == "call_accept" ||
                t == "call_reject" ||
                t == "speaker_on" ||
                t == "speaker_off" ||
                t.startsWith("sms:") ||
                t.startsWith("sms_select:") ||
                t.startsWith("whatsapp:") ||
                t.startsWith("whatsapp_business:") ||
                t.startsWith("whatsapp_open_chat:") ||
                t.startsWith("whatsapp_open:") ||
                t.startsWith("whatsapp_group:") ||
                t.startsWith("open_whatsapp_chat:") ||
                t == "whatsapp_voice_call_current" ||
                t == "whatsapp_video_call_current" ||
                t == "whatsapp_open_profile" ||
                t == "swipe_left" ||
                t == "swipe_right" ||
                t.startsWith("whatsapp_call:") ||
                t.startsWith("whatsapp_video:") ||
                t.startsWith("whatsapp_select:") ||
                t.startsWith("whatsapp_call_select:") ||
                t.startsWith("whatsapp_video_select:") ||
                t.startsWith("spotify_") ||
                t.startsWith("youtube") ||
                t == "get_weather" ||
                t.startsWith("get_weather:") ||
                t == "get_location" ||
                t.startsWith("reminder:") ||
                t.startsWith("set_reminder:") ||
                t.startsWith("set_alarm:") ||
                t == "news" ||
                t.startsWith("news:") ||
                t.startsWith("type:") ||
                t.startsWith("paste:") ||
                t == "clear_text" ||
                t.startsWith("scroll_") ||
                t == "next_reel" ||
                t == "previous_reel"
    }

    fun isToolAllowedForPlan(tool: String, plan: PlanTier): Boolean {
        val t = tool.lowercase().trim()
        if (t.startsWith("switch_assistant:") ||
            t.startsWith("switch_persona:") ||
            t.startsWith("navigate_app:") ||
            t.startsWith("open_section:") ||
            t.startsWith("goto_app:") ||
            t.startsWith("app_toggle:") ||
            t.startsWith("set_language:") ||
            t.startsWith("change_language:") ||
            t.startsWith("app_language:")
        ) return true
        return when (plan) {
            PlanTier.STANDARD, PlanTier.MAX -> true
            PlanTier.BASIC -> isBasicTierTool(tool)
            PlanTier.FREE -> isFreeTierTool(tool)
        }
    }

    fun isNetworkToggle(tool: String): Boolean {
        val t = tool.lowercase().trim()
        return t.startsWith("wifi") || t.startsWith("bluetooth") || t.startsWith("hotspot") ||
               t.startsWith("airplane") || t.startsWith("flight_mode") || t.startsWith("data_") ||
               t.startsWith("mobile_data") || t.startsWith("toggle_network") || t.startsWith("net:") ||
               t.startsWith("network_toggle") || t.startsWith("internet") || t.startsWith("net_")
    }

    fun openNetworkSettingsDirectly(context: Context, tool: String) {
        val t = tool.lowercase().trim()
        val intent = when {
            t.contains("wifi") -> Intent(Settings.ACTION_WIFI_SETTINGS)
            t.contains("bluetooth") || t.contains("bt") -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            t.contains("hotspot") || t.contains("tether") -> {
                Intent("android.settings.TETHER_SETTINGS")
            }
            t.contains("data") || t.contains("mobile") || t.contains("internet") || t.contains("net") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIRELESS_SETTINGS)
                }
            }
            t.contains("airplane") || t.contains("flight") -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            else -> Intent(Settings.ACTION_SETTINGS)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (ex: Exception) {}
        }
    }

    fun speakIfDisconnected(context: Context, msg: String) {
        // No-op: offline TTS disabled
    }

    private fun isWifiEnabled(context: Context): Boolean {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            wifiManager?.isWifiEnabled ?: false
        } catch (e: Exception) {
            false
        }
    }

    @RequiresPermission(Manifest.permission.READ_PHONE_STATE)
    private fun isMobileDataEnabled(context: Context): Boolean {
        return try {
            val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            telephonyManager?.isDataEnabled ?: false
        } catch (e: Exception) {
            false
        }
    }

    private fun isBluetoothEnabled(): Boolean {
        return try {
            android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.isEnabled ?: false
        } catch (e: Exception) {
            false
        }
    }

    private fun isHotspotEnabled(context: Context): Boolean {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            val method = wifiManager?.javaClass?.getDeclaredMethod("getWifiApState")
            val state = method?.invoke(wifiManager) as? Int
            state == 13 // 13 is WIFI_AP_STATE_ENABLED
        } catch (e: Exception) {
            false
        }
    }

    private fun isAirplaneModeEnabled(context: Context): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Executes a tool with structured lifecycle evaluation and returns an authoritative [ToolResult].
     */
    fun resolveToolTimeoutMs(toolName: String): Long {
        val t = toolName.lowercase().trim()
        return when {
            // Heavy multi-step UI automation (app launch + popups + search/booking/sending)
            t.startsWith("rapido") || t.startsWith("amazon") || t.startsWith("whatsapp") ||
                t.startsWith("youtube") || t.startsWith("yt_") || t.startsWith("yt:") ||
                t.startsWith("spotify") -> 45_000L

            // Medium UI, camera/vision, network, maps, or call flows
            t.startsWith("sms") || t.startsWith("call") || t.startsWith("open_app") ||
                t.startsWith("maps") || t.contains("weather") || t.contains("news") ||
                t.startsWith("search") || t.startsWith("google") || t.startsWith("analyze_") ||
                t.contains("photo") || t.contains("selfie") || t.contains("video") ||
                t.startsWith("qr_pay") || t.startsWith("click") || t.startsWith("type") ||
                t.startsWith("smart_scroll") || t.startsWith("scroll_") ||
                t.startsWith("read_screen") || t.startsWith("read_app") ||
                isNetworkToggle(t) -> 22_000L

            // Fast deterministic device/system controls
            else -> 10_000L
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun executeTool(toolName: String, context: Context): ToolResult {
        val taskId = TaskCancellationManager.activeTaskId ?: ""
        if (TaskCancellationManager.isCancelled(taskId)) {
            return ToolResult.cancelled(toolName)
        }

        return try {
            var rawResult: String? = null
            var attempts = 0
            val isUiAutomation = toolName.startsWith("whatsapp") || toolName.startsWith("sms") ||
                    toolName.startsWith("call") || toolName.startsWith("open_app") || toolName.startsWith("rapido") ||
                    toolName.startsWith("amazon") || toolName.startsWith("youtube") || toolName.startsWith("yt_") ||
                    toolName.startsWith("yt:") || toolName.startsWith("maps") || toolName.startsWith("spotify") ||
                    toolName.startsWith("instagram") || toolName.startsWith("click") || toolName.startsWith("type") ||
                    toolName.startsWith("smart_scroll") || toolName.startsWith("qr_pay")
            val maxAttempts = if (isUiAutomation) 1 else 2
            val timeoutMs = resolveToolTimeoutMs(toolName)

            val timeoutMsg = "Ye kaam time par complete nahi ho paya (timeout) Boss, kripya dobara try karein."
            while (attempts < maxAttempts && !TaskCancellationManager.isCancelled(taskId)) {
                attempts++
                rawResult = kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                    handle(toolName, context)
                } ?: timeoutMsg

                val isTransientFailure = rawResult == timeoutMsg ||
                        rawResult.contains("internet check karo", ignoreCase = true) ||
                        rawResult.contains("timeout", ignoreCase = true)

                if (!isTransientFailure || attempts >= maxAttempts) {
                    break
                }
                delay(200)
            }

            if (TaskCancellationManager.isCancelled(taskId)) {
                return ToolResult.cancelled(toolName)
            }

            val finalOutput = rawResult ?: "Ye kaam fail ho gaya Boss."
            evaluateResult(toolName, finalOutput, isTimeout = finalOutput == timeoutMsg)
        } catch (e: Exception) {
            Log.e(TAG, "Tool execution exception for '$toolName': ${e.message}", e)
            ToolResult.failed(toolName, e.message ?: "Unknown error", errorMessage = e.message)
        }
    }

    /**
     * Evaluates a raw string or JSON tool return into a structured [ToolResult].
     */
    fun evaluateResult(
        toolName: String,
        rawResult: String,
        isTimeout: Boolean = false,
        isCancelled: Boolean = false
    ): ToolResult {
        if (isCancelled) {
            return ToolResult.cancelled(toolName, rawResult)
        }
        if (isTimeout || rawResult == "Tool execution timed out." || rawResult.contains("timed out", ignoreCase = true) || rawResult.contains("(timeout)", ignoreCase = true)) {
            return ToolResult.timeout(toolName, rawResult)
        }

        val trimmed = rawResult.trim()

        // 1. JSON result (e.g. from AppLaunchManager)
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                val json = JSONObject(trimmed)
                val success = json.optBoolean("success", true)
                val reason = json.optString("reason", "")
                val appName = json.optString("appName", json.optString("requestedName", ""))
                return if (success) {
                    ToolResult.success(
                        toolName = toolName,
                        rawResult = trimmed,
                        userMessage = if (appName.isNotBlank()) "$appName open kar diya" else "Ho gaya",
                        isVerified = true
                    )
                } else {
                    val errorMsg = when (reason) {
                        "ambiguous" -> "Multiple matching apps found"
                        "Application not found" -> "App phone mein install nahi hai ya nahi mili"
                        else -> reason.ifBlank { "Action failed" }
                    }
                    ToolResult.failed(
                        toolName = toolName,
                        rawResult = trimmed,
                        errorMessage = errorMsg
                    )
                }
            } catch (e: Exception) {
                // Fallthrough to string checks
            }
        }

        // 2. Plan-locked gate results (must ALWAYS fail so voice/UI never stays silent)
        if (trimmed.startsWith("[PLAN_LOCKED]")) {
            val cleanMsg = trimmed.removePrefix("[PLAN_LOCKED]").trim()
            return ToolResult.failed(
                toolName = toolName,
                rawResult = trimmed,
                errorMessage = cleanMsg
            )
        }

        // 3. Disambiguation results (e.g. [MULTI_...])
        if (trimmed.startsWith("[MULTI_CONTACT]") ||
            trimmed.startsWith("[MULTI_WHATSAPP_CONTACT]") ||
            trimmed.startsWith("[MULTI_WHATSAPP_CALL]") ||
            trimmed.startsWith("[MULTI_WHATSAPP_VIDEO]") ||
            trimmed.startsWith("[MULTI_SMS_CONTACT]")
        ) {
            return ToolResult.partial(
                toolName = toolName,
                rawResult = trimmed,
                userMessage = trimmed,
                errorMessage = null
            )
        }

        // 3. Explicit Failure Indicators
        val isFail = trimmed.isBlank() ||
                trimmed.contains("nahi ho paya", ignoreCase = true) ||
                trimmed.contains("nahi ho payi", ignoreCase = true) ||
                trimmed.contains("nahi ja paya", ignoreCase = true) ||
                trimmed.contains("nahi ja payi", ignoreCase = true) ||
                trimmed.contains("nahi ban payi", ignoreCase = true) ||
                trimmed.contains("nahi khul", ignoreCase = true) ||
                trimmed.contains("fail", ignoreCase = true) ||
                trimmed.contains("error", ignoreCase = true) ||
                trimmed.contains("nahi mili", ignoreCase = true) ||
                trimmed.contains("nahi mila", ignoreCase = true) ||
                trimmed.contains("nahi hua", ignoreCase = true) ||
                trimmed.contains("nahi kar", ignoreCase = true) ||
                trimmed.contains("nahi chala", ignoreCase = true) ||
                trimmed.contains("nahi aaya", ignoreCase = true) ||
                trimmed.contains("samajh nahi", ignoreCase = true) ||
                trimmed.contains("install nahi", ignoreCase = true) ||
                trimmed.contains("not installed", ignoreCase = true) ||
                trimmed.contains("disabled", ignoreCase = true) ||
                trimmed.contains("denied", ignoreCase = true) ||
                trimmed.contains("invalid", ignoreCase = true) ||
                trimmed.contains("missing", ignoreCase = true) ||
                trimmed.contains("internet check", ignoreCase = true) ||
                trimmed.contains("network", ignoreCase = true) ||
                trimmed.contains("accessibility", ignoreCase = true) ||
                trimmed.contains("problem", ignoreCase = true) ||
                trimmed.contains("off hai", ignoreCase = true) ||
                trimmed.contains("settings mein off", ignoreCase = true) ||
                trimmed.contains("permission", ignoreCase = true) ||
                trimmed.contains("locked hai", ignoreCase = true) ||
                trimmed.contains("not available", ignoreCase = true) ||
                trimmed.contains("unavailable", ignoreCase = true)

        if (isFail) {
            return ToolResult.failed(
                toolName = toolName,
                rawResult = trimmed,
                errorMessage = trimmed
            )
        }

        // 4. Default Success with verified execution
        return ToolResult.success(
            toolName = toolName,
            rawResult = trimmed,
            userMessage = trimmed,
            isVerified = true
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun handle(toolName: String, context: Context): String {
        val taskId = TaskCancellationManager.activeTaskId ?: ""
        val tool = toolName.trim().lowercase()
        Log.d(TAG, "🔧 Tool: '$tool'")

        // Auto-clear pending contact state for non-communication/non-selection tools
        val isSelectionOrCommTool = tool.startsWith("select_contact:") ||
                tool.startsWith("whatsapp_select:") ||
                tool.startsWith("whatsapp_call_select:") ||
                tool.startsWith("whatsapp_video_select:") ||
                tool.startsWith("sms_select:") ||
                tool.startsWith("call_speaker:") ||
                tool.startsWith("call_speaker ") ||
                tool.startsWith("call:") ||
                tool.startsWith("call ") ||
                tool.startsWith("whatsapp:") ||
                tool.startsWith("whatsapp_business:") ||
                tool.startsWith("whatsapp_call:") ||
                tool.startsWith("whatsapp_video:") ||
                tool.startsWith("sms:")
        if (!isSelectionOrCommTool) {
            clearPendingState()
        }

        val prefs = AppPreferences(context)
        val userLang = prefs.language.ifBlank { "Hinglish" }
        val callName = prefs.callName

        // ══════════════════════════════════════════════════════════════
        // 0A. PLAY RELEASE DISABLED AUTOMATIONS
        // Amazon ordering, Rapido booking, UPI/QR payment, and Power Menu
        // automation are disabled in this Play Store release.
        // ══════════════════════════════════════════════════════════════
        if (tool.startsWith("amazon") || tool.startsWith("rapido") ||
            tool == "qr_pay" || tool.startsWith("qr_pay:") ||
            tool == "phone_off" || tool == "phone_off_confirm" ||
            tool == "switch_off" || tool == "power_off" || tool == "shutdown" ||
            tool == "power_menu" || tool == "power_dialog" ||
            tool == "screen_off" || tool == "lock_screen"
        ) {
            return "$callName, yeh automation feature is Play Store release mein disabled hai. Kripya woh kaam manually karein."
        }

        // ══════════════════════════════════════════════════════════════
        // 0B. MANDATORY ON-SCREEN CONFIRMATION FOR SENSITIVE ACTIONS
        // (Send, Delete, Call) — never execute without explicit tap!
        // ══════════════════════════════════════════════════════════════
        val confirmPrompt: Triple<String, String, String>? = when {
            tool.startsWith("whatsapp:") || tool.startsWith("whatsapp_business:") -> {
                val payload = toolName.substringAfter(":")
                val parts = payload.split(":", limit = 2)
                val target = parts.getOrNull(0)?.trim().orEmpty().ifBlank { "current open chat" }
                val msg = parts.getOrNull(1)?.trim().orEmpty()
                Triple("Confirm Send Message", "Send on WhatsApp to \"$target\":\n\"$msg\"", "Send")
            }
            tool == "clear_memories" -> {
                Triple("Confirm Delete Memories", "Delete all saved local memories on this device?", "Delete")
            }
            tool.startsWith("forget_memory:") -> {
                val fact = toolName.substringAfter(":").trim()
                Triple("Confirm Delete Memory", "Remove saved memory: \"$fact\"?", "Delete")
            }
            else -> null
        }

        if (confirmPrompt != null) {
            val (cTitle, cDetails, cLabel) = confirmPrompt
            val userConfirmed = ActionConfirmationManager.requestConfirmation(
                context = context,
                title = cTitle,
                details = cDetails,
                confirmLabel = cLabel,
                cancelLabel = "Cancel"
            )
            if (!userConfirmed) {
                return "Action cancelled by user."
            }
        }

        // ══════════════════════════════════════════════════════════════
        // 0C. AI DATA CONSENT GATE (screen/camera/vision sent to Gemini)
        // ══════════════════════════════════════════════════════════════
        val needsGeminiDataConsent = tool == "analyze_screen" || tool.startsWith("analyze_screen:") ||
            tool == "screen_summary" || tool.startsWith("screen_summary:") ||
            tool == "read_screen" || tool == "screen_read" || tool == "screen_batao" ||
            tool.startsWith("read_app:") || tool.startsWith("analyze_scene") ||
            tool.startsWith("selfie_analyze") || tool == "photo_analyze" ||
            tool == "analyze_last_photo" ||
            tool.startsWith("find_photos:") || tool.startsWith("smart_gallery:") ||
            tool.startsWith("gallery_search:") || tool.startsWith("photo_album:")
        if (needsGeminiDataConsent && !prefs.aiDataConsentGranted) {
            return "Please accept the AI Data Processing Consent in Vash AI before sending screen or camera data to Google Gemini."
        }

        // ══════════════════════════════════════════════════════════════
        // 0. PLAY STORE PLAN-TIER GATE (Free / Basic / Standard / Max)
        // ══════════════════════════════════════════════════════════════
        val activePlan = getActivePlanTier(context)
        if (!isToolAllowedForPlan(tool, activePlan)) {
            Log.d(TAG, "🔒 Tool '$tool' locked for plan ${activePlan.title}.")
            val rawMsg = if (activePlan == PlanTier.BASIC) {
                "$callName, yeh feature abhi Basic Plan mein locked hai. Standard Plan mein sab active smart features unlock ho jaate hain — Camera/Screen AI, Translate, Maps aur local memory (aapki apni Gemini API key use hoti hai). Upgrade karne ke liye Plans page khol doon?"
            } else {
                "$callName, yeh feature Free Plan mein available nahi hai — Free mein Torch, Screenshot, Web Search aur Phone Calls milte hain. Basic Plan mein Vash ka daily credit cap hat jata hai aur WhatsApp, apps, call controls, alarms aur media controls unlock ho jaate hain; Standard mein sab active AI tools milte hain (apni Gemini API key lagti hai). Plans page khol doon?"
            }
            val finalMsg = if (userLang.lowercase() == "hinglish" || userLang.lowercase() == "hindi") {
                rawMsg
            } else {
                try {
                    TranslationManager.translateToUserLanguage(rawMsg, userLang)
                } catch (e: Exception) {
                    if (activePlan == PlanTier.BASIC) {
                        "$callName, this feature is locked on the Basic Plan. Upgrading to Standard unlocks all active features including Camera & Screen AI, Translate, Maps, and local memory (uses your own Gemini API key). Shall I open the Plans page for you?"
                    } else {
                        "$callName, this feature isn't included in the Free Plan — Free covers Torch, Screenshot, Web Search, and Phone Calls. Basic removes Vash's daily credit cap and unlocks WhatsApp, apps, call controls, alarms, and media controls; Standard unlocks all active AI tools (uses your own Gemini API key). Want me to open the Plans page?"
                    }
                }
            }
            return "[PLAN_LOCKED] $finalMsg"
        }

        // ══════════════════════════════════════════════════════════════
        // 1. SCREEN LOCK CHECK
        // If phone is locked and tool cannot run on lock screen -> block & inform
        // ══════════════════════════════════════════════════════════════
        if (MJAccessibilityService.isPhoneLocked(context) && !canRunOnLockScreen(tool)) {
            val rawMsg = "$callName, aapka screen locked hai! Is kaam ke liye pehle phone unlock karein."
            Log.d(TAG, "🔒 Screen is locked. Tool '$tool' cannot run on lock screen.")
            return if (userLang.lowercase() == "hinglish" || userLang.lowercase() == "hindi") {
                rawMsg
            } else {
                try {
                     TranslationManager.translateToUserLanguage(rawMsg, userLang)
                } catch (e: Exception) {
                    rawMsg
                }
            }
        }

        // ══════════════════════════════════════════════════════════════
        // 2. ACCESSIBILITY SERVICE CHECK
        // If tool requires accessibility service & it is OFF -> inform
        // ══════════════════════════════════════════════════════════════
        if (requiresAccessibility(tool) && MJAccessibilityService.instance == null) {
            Log.d(TAG, "⚠️ Tool '$tool' requires Accessibility Service, but it is OFF.")
            MJAccessibilityService.openAccessibilitySettings(context)
            val rawMsg = "$callName, accessibility service abhi off hai. Maine disclosure screen open kar di hai — 'Agree & Continue' tap karke Settings se Vash AI Voice Assistant ON kar dein."
            val finalMsg = if (userLang.lowercase() == "hinglish" || userLang.lowercase() == "hindi") {
                rawMsg
            } else {
                try {
                    TranslationManager.translateToUserLanguage(rawMsg, userLang)
                } catch (e: Exception) {
                    rawMsg
                }
            }
            speakIfDisconnected(context, finalMsg)
            return finalMsg
        }



        // ══════════════════════════════════════════════════════════════
        // CAMERA - SPECIAL HANDLING WITH CALLBACK
        // ══════════════════════════════════════════════════════════════



        // ══════════════════════════════════════════════════════════════
        // EXECUTE TOOL & GET CLEAN RESPONSE
        // ══════════════════════════════════════════════════════════════

        val hinglishResponse = when {

            tool.startsWith("select_contact:") -> {
                val rawSelection = toolName.substringAfter(":").trim()
                val selection = ActiveContextManager.resolveReferent(rawSelection) ?: rawSelection
                selectPendingContact(context, selection)
            }

            // ══════════════════════════════════════════════════════════
            // CALL ACCEPT / REJECT
            // ══════════════════════════════════════════════════════════

            tool == "call_accept" || tool == "receive_call" || tool == "call_receive" ||
                    tool == "answer_call" || tool == "accept_call" || tool == "pick_call" ||
                    tool == "uthao" || tool == "utha_lo" || tool == "pickup" -> {
                val callName = prefs.callName
                Log.d(TAG, "📞 Accepting call and enabling speakerphone")
                val ok = CallAnswerManager.acceptCall(context, enableSpeaker = true)
                if (ok) "Call utha kar speaker par daal diya $callName!" else "Call receive nahi ho payi $callName!"
            }

            tool == "call_reject" || tool == "reject_call" || tool == "decline_call" ||
                    tool == "cut_call" || tool == "end_call" || tool == "hangup" || tool == "hang_up" ||
                    tool == "mat_uthao" || tool == "kaat_de" || tool == "kat_do" || tool == "reject" ||
                    tool == "disconnect_call" || tool == "phone_kaato" || tool == "call_end" || tool == "disconnect" -> {
                val callName = prefs.callName
                Log.d(TAG, "📵 Rejecting call")
                val ok = CallAnswerManager.rejectCall(context)
                if (ok) "Call cut kar diya $callName!" else "Call reject nahi ho payi $callName!"
            }

            tool == "speaker_on" || tool == "speaker_phone_on" || tool == "loudspeaker_on" || tool == "speaker" || tool == "speakerphone_on" -> {
                val callName = prefs.callName
                val ok = CallAnswerManager.enableSpeakerphone(context)
                if (ok) "Speaker on kar diya $callName!" else "Speaker on nahi ho paya $callName!"
            }

            tool == "speaker_off" || tool == "speaker_phone_off" || tool == "loudspeaker_off" || tool == "speakerphone_off" -> {
                val callName = prefs.callName
                val ok = CallAnswerManager.disableSpeakerphone(context)
                if (ok) "Speaker band kar diya $callName!" else "Speaker band nahi ho paya $callName!"
            }

            tool == "read_screen" || tool == "screen_read" || tool == "screen_batao" -> {
                if (!prefs.toolScreenReader) {
                    "Screen reader settings mein off hai Boss!"
                } else {
                    // Just return the screen text
                    // MAX's normal Gemini conversation will summarize it
                    ScreenReader.readScreen(context)
                }
            }

            tool.startsWith("read_app:") -> {
                if (!prefs.toolScreenReader) {
                    "Screen reader settings mein off hai Boss!"
                } else {
                    val appName = toolName.substringAfter(":").trim()
                    ScreenReader.readAppScreen(context, appName)
                }
            }

            tool.startsWith("click:") -> {
                if (!prefs.toolScreenReader) {
                    "Screen reader settings mein off hai Boss!"
                } else {
                    val targetText = toolName.substringAfter(":").trim()
                    if (targetText.isEmpty()) {
                        "Kya click karna hai Boss?"
                    } else {
                        val clicked = ScreenReader.smartClickText(context, targetText)
                        if (clicked) {
                            CoroutineScope(Dispatchers.Default).launch {
                                delay(400)
                                MJAccessibilityService.instance?.captureScreen { bmp ->
                                    if (bmp != null) {
                                        val pkg = MJAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString() ?: ""
                                        CurrentVisualContext.updateScreenFrame(bmp, packageName = pkg)
                                        bmp.recycle()
                                    }
                                }
                            }
                            "'$targetText' par click kar diya Boss!"
                        } else {
                            "Boss, '$targetText' screen pe nahi mila ya click nahi ho paya!"
                        }
                    }
                }
            }

            tool.startsWith("type:") -> {
                if (!prefs.toolAutoType) {
                    "Auto typing settings mein off hai Boss!"
                } else {
                    val text = toolName.substringAfterIgnoreCase("type:").trim()

                    if (text.isEmpty()) {
                        "Kya type karun Boss?"
                    } else {
                        val deferred = CompletableDeferred<String>()
                        AutoTyper.typeText(context, text, usePaste = false) { success, message ->
                            deferred.complete(message)
                        }
                        deferred.await()
                    }
                }
            }

            tool.startsWith("paste:") -> {
                if (!prefs.toolAutoType) {
                    "Auto typing settings mein off hai Boss!"
                } else {
                    val text = toolName.substringAfterIgnoreCase("paste:").trim()

                    if (text.isEmpty()) {
                        "Kya paste karun Boss?"
                    } else {
                        val deferred = CompletableDeferred<String>()
                        AutoTyper.typeText(context, text, usePaste = true) { success, message ->
                            deferred.complete(message)
                        }
                        deferred.await()
                    }
                }
            }

            tool == "clear_text" -> {
                if (!prefs.toolAutoType) {
                    "Auto typing settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    AutoTyper.clearTextField { success ->
                        val msg = if (success) "Text clear kar diya Boss!" else "Text clear nahi ho saka Boss!"
                        deferred.complete(msg)
                    }
                    deferred.await()
                }
            }

            tool == "start_screen_monitor" -> {
                val service = WakeWordService.activeInstance
                if (service != null) {
                    service.startScreenMonitor()
                    "Screen monitor chalu kar diya hai Boss!"
                } else {
                    "WakeWord Service running nahi hai Boss!"
                }
            }

            tool == "stop_screen_monitor" -> {
                val service = WakeWordService.activeInstance
                if (service != null) {
                    service.stopScreenMonitor()
                    "Screen monitor band kar diya hai Boss!"
                } else {
                    "WakeWord Service running nahi hai Boss!"
                }
            }

            tool == "pause_screen_monitor" -> {
                val service = WakeWordService.activeInstance
                if (service != null) {
                    service.pauseScreenMonitor()
                    "Screen monitor pause kar diya hai Boss!"
                } else {
                    "WakeWord Service running nahi hai Boss!"
                }
            }

            tool == "resume_screen_monitor" -> {
                val service = WakeWordService.activeInstance
                if (service != null) {
                    service.resumeScreenMonitor()
                    "Screen monitor resume kar diya hai Boss!"
                } else {
                    "WakeWord Service running nahi hai Boss!"
                }
            }

            tool == "get_current_screen_frame" -> {
                "Screen frames live session mein automatically stream ho rahe hain Boss!"
            }

            tool == "get_screen_state" -> {
                "Screen monitor state is ${WakeWordService.screenMonitorState.value} Boss!"
            }

            tool == "get_selected_display" -> {
                "Selected Display ID is ${prefs.selectedDisplayId} Boss!"
            }

            tool.startsWith("set_screen_monitor_display:") -> {
                val displayId = toolName.substringAfter("set_screen_monitor_display:").trim().toIntOrNull() ?: 0
                prefs.selectedDisplayId = displayId
                "Display ID set to $displayId Boss!"
            }

            tool.startsWith("set_screen_monitor_quality:") -> {
                val quality = toolName.substringAfter("set_screen_monitor_quality:").trim().toIntOrNull() ?: 80
                prefs.screenMonitorQuality = quality.coerceIn(10, 100)
                "Screen quality set to $quality% Boss!"
            }

            tool == "start_camera_watch" || tool == "camera_watch" -> {
                VisionContextManager.startCameraWatching(context)
                "Camera observation chalu kar diya hai Boss!"
            }

            tool == "stop_camera_watch" || tool == "stop_watching" -> {
                VisionContextManager.stopAllWatching()
                "Visual observation band kar diya hai Boss!"
            }

            tool == "analyze_screen" || tool.startsWith("analyze_screen:") || tool == "screen_summary" || tool.startsWith("screen_summary:") -> {
                if (MJAccessibilityService.isPhoneLocked(context)) {
                    "Phone unlock karo Boss! Phone lock hai, screen nahi dekh sakti."
                } else {
                    val service = MJAccessibilityService.instance
                    val wakeService = WakeWordService.activeInstance
                    if (service == null) {
                        MJAccessibilityService.openAccessibilitySettings(context)
                        "Boss, screen dekhne ke liye pehle Accessibility disclosure review aur accept karein."
                    } else {
                        val question = if (toolName.contains(":")) toolName.substringAfter(":").trim() else ""
                        val deferred = CompletableDeferred<String>()

                        // Clear any cached previous frame so stale screen data is never reused
                        CurrentVisualContext.clear()

                        service.captureScreen { bitmap ->
                            if (bitmap != null && CameraVisionManager.isValidNonBlackBitmap(bitmap)) {
                                // Read app package & visible text at the exact moment of this fresh capture
                                val currentPkg = try { service.rootInActiveWindow?.packageName?.toString() ?: "" } catch (_: Exception) { "" }
                                val visibleText = try { service.getVisibleScreenTextSummary(800) } catch (_: Exception) { "" }
                                val captureTime = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.getDefault()).format(java.util.Date())

                                val vf = CurrentVisualContext.updateScreenFrame(bitmap, packageName = currentPkg, quality = 75)
                                // Downscale to max 1024px so the fresh live screenshot always transfers fast & reliably
                                val maxDim = 1024
                                val scaledBmp = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                                    val ratio = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
                                    val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
                                    val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                                    android.graphics.Bitmap.createScaledBitmap(bitmap, w, h, true)
                                } else bitmap
                                val outStream = java.io.ByteArrayOutputStream()
                                scaledBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, outStream)
                                val base64 = android.util.Base64.encodeToString(outStream.toByteArray(), android.util.Base64.NO_WRAP)
                                if (scaledBmp !== bitmap) scaledBmp.recycle()
                                bitmap.recycle()

                                if (wakeService != null && wakeService.isGeminiActive() && base64.isNotBlank() && vf?.isValid != false) {
                                    // Attach brand-new screenshot atomically inline with the prompt (never relies on old video buffer)
                                    wakeService.attachFreshScreenImage(base64)
                                    Log.i(TAG, "📸 Fresh live screen captured at $captureTime (app='$currentPkg', b64=${base64.length})")

                                    val pkgHint = if (currentPkg.isNotBlank()) " [Active App: $currentPkg]" else ""
                                    val textHint = if (visibleText.isNotBlank()) " [Visible Screen Elements: $visibleText]" else ""
                                    val prompt = if (question.isNotEmpty()) {
                                        "[SYSTEM] FRESH LIVE SCREEN CAPTURE (captured at $captureTime). IGNORE all earlier screenshots and old screen data from previous turns — answer ONLY from the brand-new image attached RIGHT HERE in this message.$pkgHint$textHint Answer $callName's question: '$question' based on what is currently visible on this phone screen in natural spoken Hinglish."
                                    } else {
                                        "[SYSTEM] FRESH LIVE SCREEN CAPTURE (captured at $captureTime). IGNORE all earlier screenshots and old screen data from previous turns — describe ONLY the brand-new image attached RIGHT HERE in this message.$pkgHint$textHint Give a detailed and lively spoken breakdown of what is currently open and visible on the screen in natural Hinglish."
                                    }
                                    deferred.complete(prompt)
                                } else {
                                    deferred.complete("Screen frame capture ho gaya hai $callName.")
                                }
                            } else {
                                bitmap?.recycle()
                                deferred.complete("Screen capture nahi ho paya Boss! Kripya dobara try karein.")
                            }
                        }
                        deferred.await()
                    }
                }
            }

            tool == "analyze_scene" || tool.startsWith("analyze_scene:") ||
            tool == "selfie_analyze_scene" || tool.startsWith("selfie_analyze_scene:") ||
            tool == "what_is_this" || tool.startsWith("what_is_this:") ||
            tool == "describe_scene" || tool.startsWith("describe_scene:") ||
            tool == "photo_analyze" || tool.startsWith("photo_analyze:") ||
            tool == "selfie_analyze" || tool.startsWith("selfie_analyze:") -> {
                val prefix = when {
                    tool.startsWith("analyze_scene:") -> "analyze_scene:"
                    tool.startsWith("selfie_analyze_scene:") -> "selfie_analyze_scene:"
                    tool.startsWith("what_is_this:") -> "what_is_this:"
                    tool.startsWith("describe_scene:") -> "describe_scene:"
                    tool.startsWith("photo_analyze:") -> "photo_analyze:"
                    tool.startsWith("selfie_analyze:") -> "selfie_analyze:"
                    else -> ":"
                }
                val question = if (toolName.contains(":")) toolName.substringAfterIgnoreCase(prefix).trim() else ""
                val qLower = question.lowercase()
                val isFront = when {
                    tool == "selfie_analyze_scene" || tool.startsWith("selfie_analyze_scene:") ||
                    tool == "selfie_analyze" || tool.startsWith("selfie_analyze:") ||
                    tool.contains("selfie") -> true

                    qLower.contains("back camera") || qLower.contains("rear camera") ||
                    qLower.contains("piche ka camera") || qLower.contains("peeche ka camera") ||
                    qLower.contains("piche ke camera") || qLower.contains("peeche ke camera") ||
                    qLower.contains("back cam") || qLower.contains("rear cam") -> false

                    qLower.contains("front camera") || qLower.contains("selfie") ||
                    qLower.contains("front cam") -> true

                    (qLower.contains("main kaisa lag raha") || qLower.contains("main kaisi lag rahi") ||
                     qLower.contains("mera look") || qLower.contains("how do i look") ||
                     qLower.contains("mujhe dekh") || qLower.contains("look at me") ||
                     qLower.contains("meri shakal") || qLower.contains("my face") || qLower.contains("mera chehra")) &&
                    !(qLower.contains("bag") || qLower.contains("room") || qLower.contains("saman") || qLower.contains("object") || qLower.contains("ye") || qLower.contains("yeh") || qLower.contains("this") || qLower.contains("back")) -> true

                    else -> false
                }

                val deferred = CompletableDeferred<String>()
                val wakeService = WakeWordService.activeInstance

                CameraVisionManager.captureCameraBitmap(context, useFrontCamera = isFront, onCaptured = { bmp ->
                    if (!CameraVisionManager.isValidNonBlackBitmap(bmp)) {
                        bmp.recycle()
                        deferred.complete("Camera se valid photo capture nahi ho paayi (black frame). Kripya dobara try karein.")
                        return@captureCameraBitmap
                    }

                    val source = if (isFront) CurrentVisualContext.VisualSource.FRONT_CAMERA else CurrentVisualContext.VisualSource.REAR_CAMERA
                    val vf = CurrentVisualContext.updateCameraFrame(source, bmp)
                    val base64 = vf?.base64Jpeg
                    bmp.recycle()

                    if (wakeService != null && wakeService.isGeminiActive() && !base64.isNullOrBlank()) {
                        wakeService.sendScreenFrameDirectly(base64)
                        val prompt = if (isFront) {
                            if (question.isNotEmpty()) "[SYSTEM] Real front-camera photo sent to your live stream. Answer $callName's query: '$question' in natural spoken Hinglish."
                            else "[SYSTEM] Real front-camera photo sent to your live stream. Provide a detailed breakdown of $callName's appearance, outfit, and vibe in natural spoken Hinglish."
                        } else {
                            if (question.isNotEmpty()) "[SYSTEM] Real rear-camera photo sent to your live stream. Answer $callName's query: '$question' in natural spoken Hinglish."
                            else "[SYSTEM] Real rear-camera photo sent to your live stream. Provide a lively visual description of what is visible in front of the camera in natural spoken Hinglish."
                        }
                        deferred.complete(prompt)
                    } else {
                        deferred.complete("Photo capture ho gayi Boss.")
                    }
                }, onFail = { err ->
                    deferred.complete("Camera open nahi ho paya: $err")
                })
                deferred.await()
            }

            tool == "search_image_google" || tool == "google_search_image" -> {
                if (!prefs.toolCamera) {
                    "Camera aur gallery control settings mein off hai Boss!"
                } else {
                    try {
                        val intent = Intent(context, ImageSearchActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        "Gallery open kar rahi hoon Boss! Photo select karein."
                    } catch (e: Exception) {
                        Log.e(TAG, "Error starting ImageSearchActivity: ${e.message}")
                        "Gallery Activity open nahi ho payi Boss!"
                    }
                }
            }

            tool.startsWith("find_photos:") || tool.startsWith("smart_gallery:") ||
                tool.startsWith("gallery_search:") || tool.startsWith("photo_album:") -> {
                if (!prefs.galleryConsentGranted) {
                    "$callName, pehle Settings → Permissions → Photos / Smart Gallery Access mein disclosure accept karke Photos permission allow karo."
                } else {
                    val query = toolName.substringAfter(":").trim()
                    SmartGalleryManager.findAndCreateAlbum(context, query)
                }
            }

            tool == "analyze_last_photo" || tool.startsWith("analyze_last_photo:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val uriStr = prefs.lastCapturedPhotoUri
                    val question = if (toolName.contains(":")) toolName.substringAfterIgnoreCase("analyze_last_photo:").trim() else ""

                    if (uriStr.isBlank()) {
                        "Pehle koi photo nahi li gayi hai Boss!"
                    } else {
                        val deferred = CompletableDeferred<String>()
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val uri = Uri.parse(uriStr)
                                val bitmap = if (uri.scheme == "file") {
                                    val file = java.io.File(uri.path ?: "")
                                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                                } else {
                                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                                        BitmapFactory.decodeStream(inputStream)
                                    }
                                }
                                if (bitmap != null) {
                                    CameraVisionManager.analyzeBitmap(
                                        context = context,
                                        bitmap = bitmap,
                                        question = question,
                                        onResult = { result ->
                                            deferred.complete(result)
                                        },
                                        onError = { err ->
                                            deferred.complete("Camera analysis failed: $err")
                                        }
                                    )
                                } else {
                                    deferred.complete("Pichli photo load nahi ho payi Boss!")
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Error loading last photo: ${e.message}")
                                deferred.complete("Pichli photo load nahi ho payi Boss!")
                            }
                        }
                        deferred.await()
                    }
                }
            }

            tool == "photo_analyze" || tool.startsWith("photo_analyze:") ||
                    tool == "selfie_analyze" || tool.startsWith("selfie_analyze:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val facing = if (tool.startsWith("selfie_analyze"))
                        CameraManager.CAMERA_FACING_FRONT
                    else
                        CameraManager.CAMERA_FACING_BACK

                    val question = if (toolName.contains(":")) toolName.substringAfterIgnoreCase("photo_analyze:").substringAfterIgnoreCase("selfie_analyze:").trim() else ""
                    val deferred = CompletableDeferred<String>()

                    CameraManager.takePhotoAndAnalyze(context, facing, question) { success, result ->
                        deferred.complete(result)
                    }

                    deferred.await()
                }
            }

            tool == "take_photo" || tool == "click_photo" || tool == "photo" || tool == "selfie" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val facing = if (tool == "selfie")
                        CameraManager.CAMERA_FACING_FRONT
                    else
                        CameraManager.CAMERA_FACING_BACK

                    val deferred = CompletableDeferred<String>()
                    CameraManager.takePhoto(context, facing) { success, result ->
                        deferred.complete(result)
                    }

                    deferred.await()
                }
            }

            tool == "qr_pay" || tool.startsWith("qr_pay:") -> {
                val hasCamPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.CAMERA
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasCamPerm) {
                    "Camera permission nahi hai Boss! Settings mein Camera permission allow karo."
                } else {
                    val argStr = if (tool.startsWith("qr_pay:")) tool.substringAfter("qr_pay:").trim() else ""
                    val parts = argStr.split(":", limit = 2)
                    val cleanAmount = parts.getOrNull(0)?.replace(Regex("[^0-9.]"), "") ?: ""
                    val requestedApp = parts.getOrNull(1)?.trim() ?: ""
                    val scanIntent = Intent(context, QrPayScannerActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra(QrPayScannerActivity.EXTRA_AMOUNT, cleanAmount)
                        putExtra(QrPayScannerActivity.EXTRA_APP, requestedApp)
                    }
                    context.startActivity(scanIntent)
                    val appNote = if (requestedApp.isNotBlank()) requestedApp else "Google Pay"
                    if (cleanAmount.isNotBlank()) {
                        "Back camera se QR scanner khol diya hai Boss! QR scan hote hi ₹$cleanAmount ke saath $appNote khul jayega, bas PIN daalna hoga."
                    } else {
                        "Back camera se QR scanner khol diya hai Boss! QR scan hote hi $appNote khul jayega."
                    }
                }
            }

            tool == "call_reject" || tool == "reject_call" || tool == "decline_call" ||
                    tool == "cut_call" || tool == "end_call" || tool == "hangup" ||
                    tool == "hang_up" || tool == "mat_uthao" || tool == "kaat_de" ||
                    tool == "reject" -> {
                if (!prefs.toolCallAnnounce) {
                    "Call control settings mein off hai Boss!"
                } else if (!prefs.callControlEnabled) {
                    "Call reject control off hai Boss! Settings mein on karo."
                } else {
                    Log.d(TAG, "📵 Rejecting call")
                    val ok = CallAnswerManager.rejectCall(context)
                    if (ok) "Call reject kar diya Boss!" else "Call reject nahi ho payi Boss!"
                }
            }

            // ══════════════════════════════════════════════════════════
            // HOME
            // ══════════════════════════════════════════════════════════

            tool == "go_home" -> {
                goToHome(context)
                "Home screen khol diya Boss!"
            }

            // open_app prefix is now handled in the main app launcher block below

            tool == "driving_mode_on" -> {
                if (!prefs.toolDrivingMode) {
                    "Driving Mode control settings mein off hai Boss!"
                } else {
                    prefs.isDrivingModeActive = true
                    prefs.drivingModeMissedCalls = "[]"
                    InAppNavigator.navigateAndToggle(context, "driving_mode", true)
                    "Driving Mode on kar diya hai Boss. Ab incoming calls reject karke auto SMS reply bheja jayega."
                }
            }

            tool == "driving_mode_off" -> {
                if (!prefs.toolDrivingMode) {
                    "Driving Mode control settings mein off hai Boss!"
                } else if (prefs.isDrivingModeActive) {
                    prefs.isDrivingModeActive = false
                    val missedCallsLog = prefs.drivingModeMissedCalls
                    prefs.drivingModeMissedCalls = "[]"
                    InAppNavigator.navigateAndToggle(context, "driving_mode", false)
                    val summary = buildDrivingModeSummary(context, missedCallsLog)
                    "Driving Mode off kar diya hai Boss. $summary"
                } else {
                    InAppNavigator.navigateAndToggle(context, "driving_mode", false)
                    "Driving Mode already off tha Boss!"
                }
            }

            tool == "find_my_device_on" -> {
                prefs.findMyDeviceEnabled = true
                InAppNavigator.navigateAndToggle(context, "find_my_device", true)
                val callName = prefs.callName
                "Find My Device mode on kar diya hai $callName. Ab emergency messages aane par live location, battery status aur automatic call back activate rahega."
            }

            tool == "find_my_device_off" -> {
                prefs.findMyDeviceEnabled = false
                InAppNavigator.navigateAndToggle(context, "find_my_device", false)
                val callName = prefs.callName
                "Find My Device mode off kar diya hai $callName."
            }

            // ══════════════════════════════════════════════════════════
            // FLASHLIGHT
            // ══════════════════════════════════════════════════════════

            tool == "flashlight_on" || tool == "flashlight_off" || tool == "flashlight_toggle" -> {
                if (!prefs.toolFlashlight) {
                    "Flashlight control settings mein off hai Boss!"
                } else {
                    if (flashlightManager == null) flashlightManager = FlashlightManager(context.applicationContext)
                    val fm = flashlightManager
                    when (tool) {
                        "flashlight_on" -> {
                            if (fm?.turnOn() == true) "Flashlight on kar diya Boss!"
                            else "Flashlight on nahi ho paya Boss!"
                        }
                        "flashlight_off" -> {
                            if (fm?.turnOff() == true) "Flashlight off kar diya Boss!"
                            else "Flashlight off nahi ho paya Boss!"
                        }
                        else -> {
                            if (fm?.toggle() == true) "Flashlight on kar diya Boss!"
                            else "Flashlight off kar diya Boss!"
                        }
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // CAMERA — OPEN / FLIP / SHUTTER
            // ══════════════════════════════════════════════════════════

            tool == "open_camera" || tool == "camera_open" || tool == "camera" ||
                    tool == "open_back_camera" || tool == "back_camera" ||
                    tool == "rear_camera" || tool == "open_rear_camera" ||
                    tool == "piche_ka_camera" || tool == "peeche_ka_camera" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val liveCam = NovaCameraActivity.activeInstance
                    if (liveCam != null) {
                        val ok = liveCam.switchCamera(androidx.camera.core.CameraSelector.LENS_FACING_BACK)
                        if (ok) "Back camera kar diya Boss!" else "Back camera nahi kar paya Boss!"
                    } else {
                        CameraManager.openCamera(context, CameraManager.CAMERA_FACING_BACK)
                        "Back camera khol diya Boss!"
                    }
                }
            }

            tool == "open_front_camera" || tool == "front_camera" ||
                    tool == "open_selfie_camera" || tool == "selfie_camera" ||
                    tool == "aage_ka_camera" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val liveCam = NovaCameraActivity.activeInstance
                    if (liveCam != null) {
                        val ok = liveCam.switchCamera(androidx.camera.core.CameraSelector.LENS_FACING_FRONT)
                        if (ok) "Front camera kar diya Boss!" else "Front camera nahi kar paya Boss!"
                    } else {
                        CameraManager.openCamera(context, CameraManager.CAMERA_FACING_FRONT)
                        "Front camera khol diya Boss!"
                    }
                }
            }

            tool == "flip_camera" || tool == "camera_flip" || tool == "switch_camera" || tool == "camera_switch" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val liveCam = NovaCameraActivity.activeInstance
                    val switched = if (liveCam != null) {
                        liveCam.switchCamera()
                    } else {
                        cameraControlManager != null && runCatching { cameraControlManager?.switchCamera(); true }.getOrDefault(false)
                    }
                    if (switched) "Camera flip kar diya Boss!" else "Camera switch nahi kar paya Boss!"
                }
            }

            tool == "click_shutter" || tool == "shutter" || tool == "just_click" || tool == "click_now" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    cameraControlManager?.clickShutter()
                    "Shutter click kar diya Boss!"
                }
            }

            // ══════════════════════════════════════════════════════════
            // SYSTEM INFO
            // ══════════════════════════════════════════════════════════


            tool == "get_time" || tool == "time" || tool == "time_batao" -> {
                if (!prefs.toolSystemInfo) {
                    "System info settings mein off hai Boss!"
                } else {
                    val time = SystemInfoTools.getTime()
                    "Abhi time $time hai Boss!"
                }
            }

            tool == "get_date" || tool == "date" || tool == "date_batao" || tool == "aaj_kya_hai" -> {
                if (!prefs.toolSystemInfo) {
                    "System info settings mein off hai Boss!"
                } else {
                    val date = SystemInfoTools.getDate()
                    "Aaj $date hai Boss!"
                }
            }

            tool == "get_day" || tool == "day" || tool == "day_batao" || tool == "aaj_kaun_sa_din" -> {
                if (!prefs.toolSystemInfo) {
                    "System info settings mein off hai Boss!"
                } else {
                    val day = SystemInfoTools.getDay()
                    "Aaj $day hai Boss!"
                }
            }

            tool == "get_battery" || tool == "battery" || tool == "battery_batao" || tool == "kitni_battery" -> {
                if (!prefs.toolSystemInfo) {
                    "System info settings mein off hai Boss!"
                } else {
                    val percent = SystemInfoTools.getBatteryPercentage(context)
                    val charging = SystemInfoTools.isCharging(context)
                    if (percent >= 0) {
                        val chargingStr = if (charging) ", aur charging chal rahi hai" else ""
                        "Battery $percent percent hai Boss$chargingStr!"
                    } else "Battery info nahi mil rahi Boss!"
                }
            }

            tool == "get_datetime" || tool == "time_date" || tool == "datetime" -> {
                if (!prefs.toolSystemInfo) {
                    "System info settings mein off hai Boss!"
                } else {
                    val time = SystemInfoTools.getTime()
                    val date = SystemInfoTools.getDate()
                    val day = SystemInfoTools.getDay()
                    "Boss, abhi $day hai, $date, aur time $time hai!"
                }
            }

            // ══════════════════════════════════════════════════════════
            // VOLUME
            // ══════════════════════════════════════════════════════════

            tool == "volume_up" || tool.startsWith("volume_up:") || tool == "increase_volume" || tool == "awaz_badhao" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.volumeUp(context)
            }

            tool == "volume_down" || tool.startsWith("volume_down:") || tool == "decrease_volume" || tool == "awaz_kam" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.volumeDown(context)
            }

            tool == "volume_max" || tool == "full_volume" || tool == "volume_full" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.setMaxVolume(context)
            }

            tool == "volume_mute" || tool == "mute" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.mute(context)
            }

            tool == "volume_unmute" || tool == "unmute" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.unmute(context)
            }

            tool == "silent_mode" || tool == "phone_silent" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.setSilentMode(context)
            }

            tool == "vibrate_mode" || tool == "phone_vibrate" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.setVibrateMode(context)
            }

            tool == "normal_mode" || tool == "phone_normal" || tool == "sound_on" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.setNormalMode(context)
            }

            tool == "get_volume" || tool == "volume_status" || tool == "volume_kitna" -> {
                if (!prefs.toolVolumeControl) "Volume control settings mein off hai Boss!"
                else VolumeManager.getVolumeStatus(context)
            }

            tool.startsWith("volume_set:") || tool.startsWith("volume:") -> {
                if (!prefs.toolVolumeControl) {
                    "Volume control settings mein off hai Boss!"
                } else {
                    val percent = toolName.substringAfter(":").trim().toIntOrNull() ?: 50
                    VolumeManager.setVolume(context, percent)
                }
            }

            // ══════════════════════════════════════════════════════════
            // BRIGHTNESS
            // ══════════════════════════════════════════════════════════

            tool == "brightness_up" -> {
                if (!prefs.toolBrightnessControl) "Brightness control settings mein off hai Boss!"
                else BrightnessManager.brightnessUp(context)
            }

            tool.startsWith("photo_countdown:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val seconds = toolName.substringAfterIgnoreCase("photo_countdown:").trim().toIntOrNull() ?: 3
                    val deferred = CompletableDeferred<String>()
                    CameraManager.takePhotoWithCountdown(context, seconds) { success, result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool.startsWith("selfie_countdown:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val seconds = toolName.substringAfterIgnoreCase("selfie_countdown:").trim().toIntOrNull() ?: 3
                    val deferred = CompletableDeferred<String>()
                    CameraManager.takePhotoWithCountdown(context, seconds, CameraManager.CAMERA_FACING_FRONT) { success, result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            // ══════════════════════════════════════════════════════════
            // VIDEO RECORDING (back + selfie + countdown + manual)
            // ══════════════════════════════════════════════════════════

            tool.startsWith("video_record:") || tool.startsWith("video:") || tool.startsWith("selfie_video:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val prefix = when {
                        tool.startsWith("video_record:") -> "video_record:"
                        tool.startsWith("video:") -> "video:"
                        else -> "selfie_video:"
                    }
                    val seconds = toolName.substringAfterIgnoreCase(prefix).trim().toIntOrNull() ?: 15
                    val facing = if (tool.startsWith("selfie_video:")) CameraManager.CAMERA_FACING_FRONT else CameraManager.CAMERA_FACING_BACK
                    val deferred = CompletableDeferred<String>()
                    CameraManager.recordVideo(context, seconds, facing) { success, result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool.startsWith("video_countdown:") || tool.startsWith("selfie_video_countdown:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val prefix = if (tool.startsWith("video_countdown:")) "video_countdown:" else "selfie_video_countdown:"
                    val parts = toolName.substringAfterIgnoreCase(prefix).split(":")
                    val countdownSeconds = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 3
                    val durationSeconds = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 15
                    val facing = if (tool.startsWith("selfie_video_countdown:")) CameraManager.CAMERA_FACING_FRONT else CameraManager.CAMERA_FACING_BACK
                    val deferred = CompletableDeferred<String>()
                    CameraManager.recordVideoWithCountdown(context, countdownSeconds, durationSeconds, facing) { success, result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "record_video_manual" || tool == "video_manual" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    CameraManager.recordVideoManual(context, CameraManager.CAMERA_FACING_BACK) { success, result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "record_selfie_video_manual" || tool == "selfie_video_manual" -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    CameraManager.recordVideoManual(context, CameraManager.CAMERA_FACING_FRONT) { success, result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "brightness_down" -> {
                if (!prefs.toolBrightnessControl) "Brightness control settings mein off hai Boss!"
                else BrightnessManager.brightnessDown(context)
            }

            tool == "brightness_max" || tool == "full_brightness" -> {
                if (!prefs.toolBrightnessControl) "Brightness control settings mein off hai Boss!"
                else BrightnessManager.setMaxBrightness(context)
            }

            tool == "brightness_min" || tool == "brightness_low" -> {
                if (!prefs.toolBrightnessControl) "Brightness control settings mein off hai Boss!"
                else BrightnessManager.setMinBrightness(context)
            }

            tool == "brightness_auto" || tool == "auto_brightness" -> {
                if (!prefs.toolBrightnessControl) "Brightness control settings mein off hai Boss!"
                else BrightnessManager.setAutoMode(context)
            }

            tool == "get_brightness" || tool == "brightness_kitni" -> {
                if (!prefs.toolBrightnessControl) "Brightness control settings mein off hai Boss!"
                else BrightnessManager.getBrightnessStatus(context)
            }

            tool.startsWith("brightness_set:") || tool.startsWith("brightness:") -> {
                if (!prefs.toolBrightnessControl) {
                    "Brightness control settings mein off hai Boss!"
                } else {
                    val raw = toolName.substringAfter(":").replace("%", "").trim()
                    val percent = raw.toIntOrNull()?.coerceIn(1, 100) ?: 50
                    BrightnessManager.setBrightness(context, percent)
                }
            }

            // ══════════════════════════════════════════════════════════
            // REMINDER / ALARM
            // ══════════════════════════════════════════════════════════

            tool.startsWith("reminder:") || tool.startsWith("set_reminder:") ||
                    tool.startsWith("alarm:") || tool.startsWith("set_alarm:") -> {
                if (!prefs.toolReminders) {
                    "Reminders settings mein off hai Boss!"
                } else {
                    val isExplicitAlarm = tool.startsWith("alarm:") || tool.startsWith("set_alarm:")
                    val rawPayload = when {
                        tool.startsWith("reminder:") -> toolName.substringAfter("reminder:")
                        tool.startsWith("set_reminder:") -> toolName.substringAfter("set_reminder:")
                        tool.startsWith("alarm:") -> toolName.substringAfter("alarm:")
                        else -> toolName.substringAfter("set_alarm:")
                    }.trim()

                    val defaultMsg = if (isExplicitAlarm) "Alarm" else "Reminder Boss!"
                    // Do not split on ':' inside a time like "07:30", "7:30 AM", or "07:30:00"
                    val timeWithColonMatch = Regex(
                        """^(\d{1,2}:\d{2}(?::\d{2})?(?:\s*(?:am|pm|a\.m\.|p\.m\.|baje))?)\s*(?::\s*(.+))?$""",
                        RegexOption.IGNORE_CASE
                    ).find(rawPayload)

                    if (timeWithColonMatch != null) {
                        val timeStr = timeWithColonMatch.groupValues[1].trim()
                        val message = timeWithColonMatch.groupValues[2].trim().ifBlank { defaultMsg }
                        ReminderManager.setReminder(context, timeStr, message, isAlarm = isExplicitAlarm)
                    } else {
                        val colonIdx = rawPayload.indexOf(":")
                        if (colonIdx == -1) {
                            ReminderManager.setReminder(context, rawPayload, defaultMsg, isAlarm = isExplicitAlarm)
                        } else {
                            val timeStr = rawPayload.substring(0, colonIdx).trim()
                            val message = rawPayload.substring(colonIdx + 1).trim().ifBlank { defaultMsg }
                            ReminderManager.setReminder(context, timeStr, message, isAlarm = isExplicitAlarm)
                        }
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // HOME SCREEN & LOCK / POWER
            // ══════════════════════════════════════════════════════════

            tool == "go_home" || tool == "home" || tool == "home_screen" || tool == "home_screen_dikhao" || tool == "home_screen_kholo" || tool == "home_jao" || tool == "desktop" -> {
                goToHome(context)
                "Home screen par aa gaye Boss!"
            }

            tool == "go_back" || tool == "back" || tool == "back_karo" || tool == "back_jao" ||
                    tool == "piche_jao" || tool == "peeche_jao" || tool == "navigate_back" ||
                    tool.startsWith("go_back:") || tool.startsWith("back:") -> {
                val count = if (tool.contains(":")) {
                    toolName.substringAfter(":").trim().toIntOrNull()?.coerceIn(1, 5) ?: 1
                } else 1
                val ok = performBackAction(context, count)
                if (ok) {
                    if (count > 1) "$count baar back kar diya Boss!" else "Back kar diya Boss!"
                } else {
                    "Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke ON kar dein."
                }
            }

            tool == "open_notifications" || tool == "show_notifications" || tool == "notification_panel" ||
                    tool == "notifications" || tool == "notification" || tool == "open_notification" ||
                    tool == "show_notification" || tool == "notification_shade" || tool == "pull_notifications" ||
                    tool == "notification_dikhao" -> {
                val service = MJAccessibilityService.instance
                if (service == null) {
                    MJAccessibilityService.openAccessibilitySettings(context)
                    "Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke ON kar dein."
                } else {
                    var ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                    if (!ok) {
                        val dm = service.resources.displayMetrics
                        ok = service.performSwipe(dm.widthPixels / 2f, 10f, dm.widthPixels / 2f, dm.heightPixels * 0.55f, 280L)
                    }
                    if (ok) "Notification panel khol diya Boss!" else "Notification panel open nahi ho paya Boss."
                }
            }

            tool == "quick_settings" || tool == "control_center" || tool == "open_quick_settings" -> {
                val service = MJAccessibilityService.instance
                if (service == null) {
                    MJAccessibilityService.openAccessibilitySettings(context)
                    "Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke ON kar dein."
                } else {
                    var ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                    if (!ok) {
                        val dm = service.resources.displayMetrics
                        ok = service.performSwipe(dm.widthPixels * 0.78f, 10f, dm.widthPixels * 0.78f, dm.heightPixels * 0.55f, 280L)
                    }
                    if (ok) "Quick Settings khol diya Boss!" else "Quick Settings open nahi ho paya Boss."
                }
            }

            tool == "clear_recent_apps" || tool == "clear_recents" || tool == "close_all_apps" ||
                    tool == "close_recent_apps" || tool == "clear_background_apps" -> {
                val ok = performClearRecentApps(context)
                if (ok) "Saare recent apps clear kar diye Boss!" else "Recent apps ka Clear All button nahi mila Boss."
            }

            tool == "take_screenshot" || tool == "screenshot" || tool == "ss" ||
                    tool == "take_ss" || tool == "capture_screen" || tool == "screen_shot" -> {
                val ok = performTakeScreenshot(context)
                if (ok) "Screenshot le liya Boss!" else "Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke ON kar dein."
            }

            tool == "screen_off" || tool == "lock_screen" -> {
                lockOrPowerOff(context)
            }

            tool == "phone_off" || tool == "switch_off" || tool == "power_off" || tool == "shutdown" -> {
                "CONFIRM_REQUIRED: Kya main phone switch off karne ke liye Power Menu khol doon $callName? Confirm karne ke liye 'haan' boliye."
            }

            tool == "phone_off_confirm" || tool == "power_menu" || tool == "power_dialog" -> {
                val service = MJAccessibilityService.instance
                if (service == null) {
                    MJAccessibilityService.openAccessibilitySettings(context)
                    "Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke ON kar dein."
                } else {
                    val ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
                    if (ok) {
                        "Power menu khol diya $callName! Yahan se Power Off par tap kar dijiye."
                    } else {
                        "Power menu open nahi ho paya $callName."
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // SPOTIFY
            // ══════════════════════════════════════════════════════════

            tool == "spotify_play" || tool.startsWith("spotify_play:") -> {
                if (!prefs.toolSpotify) {
                    "Spotify control settings mein off hai Boss!"
                } else {
                    val songName = if (tool.contains(":")) toolName.substringAfterIgnoreCase("spotify_play:").trim() else ""
                    if (songName.isNotBlank()) {
                        val deferred = CompletableDeferred<String>()
                        SpotifyManager.playSong(context, songName, taskId) { success, msg ->
                            deferred.complete(msg)
                        }
                        deferred.await()
                    } else {
                        val deferred = CompletableDeferred<String>()
                        SpotifyManager.resumeCurrentSong(context, taskId) { success, msg ->
                            deferred.complete(msg)
                        }
                        deferred.await()
                    }
                }
            }

            tool == "spotify_pause" || tool == "spotify_stop" || tool == "pause_music" || tool == "music_pause" ||
                    tool == "stop_music" || tool == "music_stop" || tool == "song_stop" ||
                    tool == "pause_song" || tool == "gaana_band" || tool == "gaana_roko" || tool == "stop" -> {
                val ok = SpotifyManager.sendMediaControl(context, "pause")
                if (ok) "Music pause kar diya Boss!" else "Music pause nahi ho paya Boss!"
            }

            tool == "music_play" || tool == "play_music" || tool == "resume_music" || tool == "music_resume" ||
                    tool == "resume_song" || tool == "gaana_chalao" -> {
                val ok = SpotifyManager.sendMediaControl(context, "play")
                if (ok) "Music play kar diya Boss!" else "Music play nahi ho paya Boss!"
            }

            tool == "spotify_next" || tool == "next_song" || tool == "skip_song" ||
                    tool == "next_music" || tool == "music_next" || tool == "song_next" || tool == "agla_gaana" -> {
                val ok = SpotifyManager.sendMediaControl(context, "next")
                if (ok) "Next song laga diya Boss!" else "Next song nahi ho paya Boss!"
            }

            tool == "spotify_previous" || tool == "spotify_back" || tool == "previous_song" ||
                    tool == "last_song" || tool == "back_song" || tool == "back_music" ||
                    tool == "music_back" || tool == "music_previous" || tool == "song_back" ||
                    tool == "song_previous" || tool == "pichla_gaana" -> {
                val ok = SpotifyManager.sendMediaControl(context, "previous")
                if (ok) "Previous song laga diya Boss!" else "Previous song nahi ho paya Boss!"
            }

            tool == "spotify_toggle" || tool == "play_pause" || tool == "toggle_music" -> {
                val ok = SpotifyManager.sendMediaControl(context, "togglepause")
                if (ok) "Music play/pause toggle kar diya Boss!" else "Music control nahi ho paya Boss!"
            }

            // ══════════════════════════════════════════════════════════
            // NETWORK TOGGLES - CLEAN RESPONSES
            // ══════════════════════════════════════════════════════════

            tool == "wifi_on" || tool == "wifi_off" || tool == "wifi_toggle" -> {
                if (!prefs.toolNetworkToggles) {
                    "Network toggles settings mein off hai Boss!"
                } else if (MJAccessibilityService.instance == null) {
                    openNetworkSettingsDirectly(context, tool)
                    "Boss, accessibility service off hai sir, use turn ON karo nahi to ye work nahi ho payega."
                } else {
                    val desired = when (tool) {
                        "wifi_on" -> true
                        "wifi_off" -> false
                        else -> null
                    }
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var success = false
                    NetworkToggleManager.toggleWifi(context, desiredState = desired) { result ->
                        success = result
                        latch.countDown()
                    }
                    latch.await(11000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (success) {
                        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                        val actualOn = wifiMgr?.isWifiEnabled
                        when {
                            desired == true && actualOn == false -> "WiFi on karne ki koshish ki par abhi off dikh raha hai Boss, ek baar settings check karein."
                            desired == false && actualOn == true -> "WiFi off karne ki koshish ki par abhi on dikh raha hai Boss, ek baar settings check karein."
                            desired == true -> "WiFi on kar diya Boss!"
                            desired == false -> "WiFi off kar diya Boss!"
                            else -> "WiFi toggle kar diya Boss!"
                        }
                    } else {
                        openNetworkSettingsDirectly(context, tool)
                        "WiFi toggle nahi ho paya Boss!"
                    }
                }
            }

            tool == "data_on" || tool == "mobile_data_on" || tool == "internet_on" || tool == "net_on" ||
            tool == "data_off" || tool == "mobile_data_off" || tool == "data_toggle" || tool == "internet_off" || tool == "net_off" -> {
                if (!prefs.toolNetworkToggles) {
                    "Network toggles settings mein off hai Boss!"
                } else if (MJAccessibilityService.instance == null) {
                    openNetworkSettingsDirectly(context, tool)
                    "Boss, accessibility service off hai sir, use turn ON karo nahi to ye work nahi ho payega."
                } else {
                    val desired = when {
                        tool.endsWith("_on") -> true
                        tool.endsWith("_off") -> false
                        else -> null
                    }
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var success = false
                    NetworkToggleManager.toggleMobileData(context, desiredState = desired) { result ->
                        success = result
                        latch.countDown()
                    }
                    latch.await(11000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (success) {
                        when (desired) {
                            true -> "Mobile data on kar diya Boss!"
                            false -> "Mobile data off kar diya Boss!"
                            null -> "Mobile data toggle kar diya Boss!"
                        }
                    } else {
                        openNetworkSettingsDirectly(context, tool)
                        "Mobile data toggle nahi ho paya Boss!"
                    }
                }
            }

            tool == "bluetooth_toggle" || tool == "bluetooth" || tool == "bluetooth_on" || tool == "bluetooth_off" -> {
                if (!prefs.toolNetworkToggles) {
                    "Network toggles settings mein off hai Boss!"
                } else if (MJAccessibilityService.instance == null) {
                    openNetworkSettingsDirectly(context, tool)
                    "Boss, accessibility service off hai sir, use turn ON karo nahi to ye work nahi ho payega."
                } else {
                    val desired = when (tool) {
                        "bluetooth_on" -> true
                        "bluetooth_off" -> false
                        else -> null
                    }
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var success = false
                    NetworkToggleManager.toggleBluetooth(context, desiredState = desired) { result ->
                        success = result
                        latch.countDown()
                    }
                    latch.await(11000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (success) {
                        val btActualOn = try {
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                                androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
                                bm?.adapter?.isEnabled
                            } else null
                        } catch (_: Exception) { null }
                        when {
                            desired == true && btActualOn == false -> "Bluetooth on karne ki koshish ki par abhi off dikh raha hai Boss, ek baar check karein."
                            desired == false && btActualOn == true -> "Bluetooth off karne ki koshish ki par abhi on dikh raha hai Boss, ek baar check karein."
                            desired == true -> "Bluetooth on kar diya Boss!"
                            desired == false -> "Bluetooth off kar diya Boss!"
                            else -> "Bluetooth toggle kar diya Boss!"
                        }
                    } else {
                        openNetworkSettingsDirectly(context, tool)
                        "Bluetooth toggle nahi ho paya Boss!"
                    }
                }
            }

            tool == "hotspot_on" || tool == "hotspot_toggle" || tool == "hotspot" || tool == "hotspot_off" -> {
                if (!prefs.toolNetworkToggles) {
                    "Network toggles settings mein off hai Boss!"
                } else if (MJAccessibilityService.instance == null) {
                    openNetworkSettingsDirectly(context, tool)
                    "Boss, accessibility service off hai sir, use turn ON karo nahi to ye work nahi ho payega."
                } else {
                    val desired = when (tool) {
                        "hotspot_on" -> true
                        "hotspot_off" -> false
                        else -> null
                    }
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var success = false
                    NetworkToggleManager.toggleHotspot(context, desiredState = desired) { result ->
                        success = result
                        latch.countDown()
                    }
                    latch.await(11000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (success) {
                        when (desired) {
                            true -> "Hotspot on kar diya Boss!"
                            false -> "Hotspot off kar diya Boss!"
                            null -> "Hotspot toggle kar diya Boss!"
                        }
                    } else {
                        openNetworkSettingsDirectly(context, tool)
                        "Hotspot toggle nahi ho paya Boss!"
                    }
                }
            }

            tool == "airplane_on" || tool == "flight_mode_on" || tool == "airplane_toggle" || tool == "airplane_off" || tool == "flight_mode_off" -> {
                if (!prefs.toolNetworkToggles) {
                    "Network toggles settings mein off hai Boss!"
                } else if (MJAccessibilityService.instance == null) {
                    openNetworkSettingsDirectly(context, tool)
                    "Boss, accessibility service off hai sir, use turn ON karo nahi to ye work nahi ho payega."
                } else {
                    val desired = when {
                        tool.endsWith("_on") -> true
                        tool.endsWith("_off") -> false
                        else -> null
                    }
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var success = false
                    NetworkToggleManager.toggleAirplaneMode(context, desiredState = desired) { result ->
                        success = result
                        latch.countDown()
                    }
                    latch.await(11000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (success) {
                        when (desired) {
                            true -> "Airplane mode on kar diya Boss!"
                            false -> "Airplane mode off kar diya Boss!"
                            null -> "Airplane mode toggle kar diya Boss!"
                        }
                    } else {
                        openNetworkSettingsDirectly(context, tool)
                        "Airplane mode toggle nahi ho paya Boss!"
                    }
                }
            }

            tool.startsWith("toggle_network:") || tool.startsWith("net:") -> {
                if (!prefs.toolNetworkToggles) {
                    "Network toggles settings mein off hai Boss!"
                } else if (MJAccessibilityService.instance == null) {
                    openNetworkSettingsDirectly(context, tool)
                    "Boss, accessibility service off hai sir, use turn ON karo nahi to ye work nahi ho payega."
                } else {
                    val query = toolName.substringAfter(":").trim()
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var success = false
                    NetworkToggleManager.toggle(context, query) { result ->
                        success = result
                        latch.countDown()
                    }
                    latch.await(11000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (success) {
                        "Network toggle kar diya Boss!"
                    } else {
                        openNetworkSettingsDirectly(context, tool)
                        "Network toggle nahi ho paya Boss!"
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // WEATHER
            // ══════════════════════════════════════════════════════════

            tool == "get_weather" || tool.startsWith("get_weather:") ||
                    tool == "weather" || tool.startsWith("weather:") ||
                    tool == "mausam" || tool == "mausam_batao" ||
                    tool == "weather_here" || tool == "yahan_mausam" || tool == "current_weather" -> {
                if (!prefs.toolWeather) {
                    "Weather info settings mein off hai Boss!"
                } else {
                    val arg = if (tool.contains(":")) tool.substringAfter(":").trim() else ""
                    val daysAhead = when {
                        arg.contains("kal") || arg.contains("tomorrow") -> 1
                        arg.contains("parso") || arg.contains("day after") -> 2
                        else -> arg.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 15) ?: 0
                    }
                    val deferred = CompletableDeferred<String>()
                    WeatherManager.getCurrentLocationWeather(context, daysAhead = daysAhead) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            // ══════════════════════════════════════════════════════════
            // CAMERA VISION ANALYSIS
            // ══════════════════════════════════════════════════════════

            tool == "analyze_scene" || tool.startsWith("analyze_scene:") ||
                    tool == "selfie_analyze_scene" || tool.startsWith("selfie_analyze_scene:") ||
                    tool == "describe_scene" || tool.startsWith("describe_scene:") ||
                    tool == "photo_analyze" || tool.startsWith("photo_analyze:") ||
                    tool == "selfie_analyze" || tool.startsWith("selfie_analyze:") ||
                    tool == "what_is_this" || tool.startsWith("what_is_this:") -> {
                if (!prefs.toolCamera) {
                    "Camera control settings mein off hai Boss!"
                } else {
                    val prefix = when {
                        tool.startsWith("analyze_scene:") -> "analyze_scene:"
                        tool.startsWith("selfie_analyze_scene:") -> "selfie_analyze_scene:"
                        tool.startsWith("describe_scene:") -> "describe_scene:"
                        tool.startsWith("photo_analyze:") -> "photo_analyze:"
                        tool.startsWith("selfie_analyze:") -> "selfie_analyze:"
                        else -> "what_is_this:"
                    }
                    val question = if (toolName.contains(":")) toolName.substringAfterIgnoreCase(prefix).trim() else ""
                    val qLower = question.lowercase()
                    val useFrontCamera = when {
                        tool == "selfie_analyze_scene" || tool.startsWith("selfie_analyze_scene:") ||
                        tool == "selfie_analyze" || tool.startsWith("selfie_analyze:") ||
                        tool.contains("selfie") -> true

                        qLower.contains("back camera") || qLower.contains("rear camera") ||
                        qLower.contains("piche ka camera") || qLower.contains("peeche ka camera") ||
                        qLower.contains("piche ke camera") || qLower.contains("peeche ke camera") ||
                        qLower.contains("back cam") || qLower.contains("rear cam") -> false

                        qLower.contains("front camera") || qLower.contains("selfie") ||
                        qLower.contains("front cam") -> true

                        (qLower.contains("main kaisa lag raha") || qLower.contains("main kaisi lag rahi") ||
                         qLower.contains("mera look") || qLower.contains("how do i look") ||
                         qLower.contains("mujhe dekh") || qLower.contains("look at me") ||
                         qLower.contains("meri shakal") || qLower.contains("my face") || qLower.contains("mera chehra")) &&
                        !(qLower.contains("bag") || qLower.contains("room") || qLower.contains("saman") || qLower.contains("object") || qLower.contains("ye") || qLower.contains("yeh") || qLower.contains("this") || qLower.contains("back")) -> true

                        else -> false
                    }
                    val deferred = CompletableDeferred<String>()
                    CameraVisionManager.analyzeScene(context, question, useFrontCamera = useFrontCamera,
                        onResult = { result ->
                            deferred.complete(result)
                        },
                        onError = { err ->
                            deferred.complete("Camera analysis failed: $err")
                        }
                    )
                    deferred.await()
                }
            }

            // ══════════════════════════════════════════════════════════
            // LOCATION
            // ══════════════════════════════════════════════════════════

            tool == "get_location" || tool == "location" || tool == "meri_location" ||
                    tool == "location_batao" || tool == "main_kahan_hun" -> {
                if (!prefs.toolLocation) {
                    "Location access settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    WeatherManager.getFreshLocation(context) { loc ->
                        val result = if (loc == null) {
                            "Location nahi mili Boss! GPS on karke Google Maps kholo."
                        } else {
                            try {
                                val geocoder = Geocoder(context, Locale.getDefault())
                                val addresses = geocoder.getFromLocation(loc.latitude, loc.longitude, 1)
                                if (!addresses.isNullOrEmpty()) {
                                    val addr = addresses[0]
                                    val area = addr.subLocality ?: ""
                                    val city = addr.locality ?: addr.adminArea ?: ""
                                    val state = addr.adminArea ?: ""
                                    when {
                                        area.isNotEmpty() && city.isNotEmpty() ->
                                            "Aap abhi $area, $city, $state mein hain Boss!"
                                        city.isNotEmpty() ->
                                            "Aap abhi $city, $state mein hain Boss!"
                                        else ->
                                            "Aap yahan hain Boss: ${loc.latitude}, ${loc.longitude}"
                                    }
                                } else {
                                    "Aap yahan hain Boss: ${loc.latitude}, ${loc.longitude}"
                                }
                            } catch (e: Exception) {
                                "Aap yahan hain Boss: ${loc.latitude}, ${loc.longitude}"
                            }
                        }
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            // ══════════════════════════════════════════════════════════
            // EMERGENCY SOS
            // ══════════════════════════════════════════════════════════

            tool == "emergency_sos" || tool.startsWith("emergency_sos:") -> {
                val query = if (tool.contains(":")) toolName.substringAfter("emergency_sos:").trim() else ""
                EmergencySOSManager.triggerSOS(context, query)
            }

            // ══════════════════════════════════════════════════════════
            // ANTI THEFT / TOUCH GUARD
            // ══════════════════════════════════════════════════════════

            tool == "touch_guard_on" || tool == "touch_guard:on" || tool == "anti_theft_on" -> {
                AntiTheftManager.enable(context)
            }

            tool == "touch_guard_off" || tool == "touch_guard:off" || tool == "anti_theft_off" -> {
                AntiTheftManager.disable()
            }

            tool == "open_selfie" || tool == "show_intruder" || tool == "photo_dikhaye" -> {
                val file = java.io.File(context.cacheDir, "intruder_selfie.jpg")
                if (file.exists()) {
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "image/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        "Intruder ki photo khol rahi hoon Boss!"
                    } catch (e: Exception) {
                        "Photo kholne mein error aayi Boss: ${e.message}"
                    }
                } else {
                    "Abhi tak koi photo click nahi hui hai Boss!"
                }
            }

            // ══════════════════════════════════════════════════════════
            // SMS
            // ══════════════════════════════════════════════════════════

            tool.startsWith("sms:") || tool.startsWith("sms_select:") -> {
                if (!prefs.toolSMS) {
                    "SMS feature settings mein off hai Boss!"
                } else when {
                    tool.startsWith("sms:") -> {
                        val payload = toolName.substringAfter("sms:")
                        val colonIdx = payload.indexOf(":")
                        if (colonIdx == -1) {
                            "Contact aur message dono batao Boss!"
                        } else {
                            val rawContact = payload.substring(0, colonIdx).trim()
                            val contactName = ActiveContextManager.resolveReferent(rawContact) ?: rawContact
                            val message = payload.substring(colonIdx + 1).trim()
                            handleSms(context, contactName, message)
                        }
                    }
                    else -> {
                        val rawSelected = toolName.substringAfter("sms_select:").trim()
                        val selectedName = ActiveContextManager.resolveReferent(rawSelected) ?: rawSelected
                        selectPendingContact(context, selectedName)
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // MAPS
            // ══════════════════════════════════════════════════════════

            tool.startsWith("maps_nav:") || tool.startsWith("maps_show:") ||
                    tool.startsWith("maps_search:") || tool.startsWith("maps_nearby:") ||
                    tool.startsWith("nearby:") -> {
                if (!prefs.toolMaps) {
                    "Maps feature settings mein off hai Boss!"
                } else when {
                    tool.startsWith("maps_nav:") -> {
                        val query = toolName.substringAfterIgnoreCase("maps_nav:").trim()
                        MapsManager.navigateToLive(context, query)
                    }
                    tool.startsWith("maps_show:") -> {
                        val query = toolName.substringAfterIgnoreCase("maps_show:").trim()
                        MapsManager.navigateToLive(context, query)
                    }
                    tool.startsWith("maps_search:") -> {
                        val query = toolName.substringAfterIgnoreCase("maps_search:").trim()
                        MapsManager.searchPlaces(context, query)
                        "Places search kar rahi hoon Boss!"
                    }
                    else -> {
                        val query = if (tool.startsWith("nearby:"))
                            toolName.substringAfterIgnoreCase("nearby:").trim()
                        else
                            toolName.substringAfterIgnoreCase("maps_nearby:").trim()

                        val deferred = CompletableDeferred<String>()
                        PlacesManager.searchNearby(context, query) { result ->
                            if (result.contains("location nahi mili", ignoreCase = true)) {
                                Handler(Looper.getMainLooper()).post {
                                    MapsManager.searchNearby(context, query)
                                }
                            }
                            deferred.complete(result)
                        }
                        deferred.await()
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // RAPIDO RIDE BOOKING
            // ══════════════════════════════════════════════════════════

            tool.startsWith("rapido_book:") || tool.startsWith("rapido:") -> {
                val fullQuery = if (tool.startsWith("rapido_book:")) {
                    toolName.substringAfterIgnoreCase("rapido_book:").trim()
                } else {
                    toolName.substringAfterIgnoreCase("rapido:").trim()
                }

                val parts = fullQuery.split(":")
                val destination = parts.getOrNull(0)?.trim() ?: ""
                val vehicle = parts.getOrNull(1)?.trim() ?: ""

                RapidoManager.bookRide(
                    context = context,
                    rawDestination = destination,
                    requestedVehicleStr = vehicle,
                    taskId = taskId
                )
            }

            // ══════════════════════════════════════════════════════════
            // AMAZON SHOPPING & SEARCH AUTOMATION
            // ══════════════════════════════════════════════════════════

            tool.startsWith("amazon_search:") || tool.startsWith("amazon:") || tool.startsWith("amazon_find:") -> {
                val query = if (tool.startsWith("amazon_search:")) {
                    toolName.substringAfterIgnoreCase("amazon_search:").trim()
                } else if (tool.startsWith("amazon_find:")) {
                    toolName.substringAfterIgnoreCase("amazon_find:").trim()
                } else {
                    toolName.substringAfterIgnoreCase("amazon:").trim()
                }
                AmazonManager.searchAndReadProduct(
                    context = context,
                    rawQuery = query,
                    taskId = taskId
                )
            }

            tool == "amazon_next" || tool == "amazon_next_product" || tool == "amazon_dusra" || tool == "amazon_agla" -> {
                AmazonManager.nextProduct(context = context, taskId = taskId)
            }

            tool == "amazon_prev" || tool == "amazon_prev_product" || tool == "amazon_pichla" -> {
                AmazonManager.previousProduct(context = context, taskId = taskId)
            }

            tool == "amazon_detail" || tool == "amazon_details" || tool == "amazon_open" || tool == "amazon_kholo" -> {
                AmazonManager.openProductDetails(context = context, taskId = taskId)
            }

            tool == "amazon_cart" || tool == "amazon_add_to_cart" || tool == "amazon_cart_add" -> {
                AmazonManager.addToCart(context = context, taskId = taskId)
            }

            tool == "amazon_order" || tool == "amazon_buy" || tool == "amazon_buy_now" || tool == "amazon_kharido" -> {
                AmazonManager.buyNow(context = context, taskId = taskId)
            }

            tool == "amazon_scroll_down" || tool == "amazon_scroll" || tool == "amazon_neeche" -> {
                AmazonManager.scrollAmazon(context = context, forward = true, taskId = taskId)
            }

            tool == "amazon_scroll_up" || tool == "amazon_upar" -> {
                AmazonManager.scrollAmazon(context = context, forward = false, taskId = taskId)
            }

            tool == "amazon_more" || tool == "amazon_show_more" || tool == "amazon_aur_dikhao" -> {
                AmazonManager.showMoreProducts(context = context, taskId = taskId)
            }

            tool.startsWith("amazon_select:") -> {
                val selector = toolName.substringAfterIgnoreCase("amazon_select:").trim()
                AmazonManager.selectProduct(context = context, selector = selector, taskId = taskId)
            }

            tool.startsWith("amazon_size:") || tool.startsWith("amazon_color:") || tool.startsWith("amazon_variant:") -> {
                val variant = toolName.substringAfter(":").trim()
                AmazonManager.selectVariant(context = context, variant = variant, taskId = taskId)
            }

            tool == "amazon_review" || tool.startsWith("amazon_review:") -> {
                val q = if (tool.startsWith("amazon_review:")) toolName.substringAfterIgnoreCase("amazon_review:").trim() else ""
                AmazonManager.reviewProduct(context = context, question = q, taskId = taskId)
            }

            tool == "amazon_suggest" || tool.startsWith("amazon_suggest:") || tool == "amazon_compare" || tool == "amazon_best" -> {
                val pref = if (tool.startsWith("amazon_suggest:")) toolName.substringAfterIgnoreCase("amazon_suggest:").trim() else ""
                AmazonManager.suggestBestProduct(context = context, preference = pref, taskId = taskId)
            }

            tool == "amazon_open_cart" || tool == "amazon_view_cart" -> {
                AmazonManager.openCart(context = context)
            }

            tool == "amazon_orders" -> {
                AmazonManager.openOrders(context = context)
            }

            tool == "amazon_back" -> {
                AmazonManager.goBack(context = context)
            }

            // ══════════════════════════════════════════════════════════
            // WHATSAPP
            // ══════════════════════════════════════════════════════════

            tool == "whatsapp_voice_call_current" -> {
                val ok = WhatsAppManager.clickCallInCurrentChat(context, isVideo = false)
                if (ok) "WhatsApp voice call laga diya Boss!" else "Active WhatsApp chat mein voice call button nahi mila Boss."
            }

            tool == "whatsapp_video_call_current" -> {
                val ok = WhatsAppManager.clickCallInCurrentChat(context, isVideo = true)
                if (ok) "WhatsApp video call laga diya Boss!" else "Active WhatsApp chat mein video call button nahi mila Boss."
            }

            tool == "whatsapp_open_profile" -> {
                val ok = WhatsAppManager.openProfileInCurrentChat(context)
                if (ok) "Profile open kar diya Boss!" else "Active WhatsApp chat ka profile header nahi mila Boss."
            }

            tool == "swipe_left" -> {
                val svc = MJAccessibilityService.instance
                if (svc == null) {
                    MJAccessibilityService.openAccessibilitySettings(context)
                    "Accessibility service off hai Boss! Maine disclosure open kar diya hai."
                } else {
                    val dm = svc.resources.displayMetrics
                    val ok = svc.performSwipe(dm.widthPixels * 0.85f, dm.heightPixels * 0.5f, dm.widthPixels * 0.15f, dm.heightPixels * 0.5f, 220L)
                    if (ok) "Left swipe kar diya Boss!" else "Left swipe nahi ho paya Boss."
                }
            }

            tool == "swipe_right" -> {
                val svc = MJAccessibilityService.instance
                if (svc == null) {
                    MJAccessibilityService.openAccessibilitySettings(context)
                    "Accessibility service off hai Boss! Maine disclosure open kar diya hai."
                } else {
                    val dm = svc.resources.displayMetrics
                    val ok = svc.performSwipe(dm.widthPixels * 0.15f, dm.heightPixels * 0.5f, dm.widthPixels * 0.85f, dm.heightPixels * 0.5f, 220L)
                    if (ok) "Right swipe kar diya Boss!" else "Right swipe nahi ho paya Boss."
                }
            }

            tool.startsWith("whatsapp_open_chat:") || tool.startsWith("whatsapp_open:") ||
                    tool.startsWith("whatsapp_group:") || tool.startsWith("open_whatsapp_chat:") -> {
                if (!prefs.toolWhatsApp) {
                    "WhatsApp feature settings mein off hai Boss!"
                } else {
                    val targetName = toolName.substringAfter(":").trim()
                    if (targetName.isBlank()) {
                        "Kaunsi chat ya group open karna hai Boss?"
                    } else {
                        val deferred = CompletableDeferred<String>()
                        WhatsAppManager.openChat(context, targetName, taskId, isBusiness = false) { res ->
                            when (res) {
                                is WhatsAppManager.WhatsAppResult.Success -> deferred.complete("WhatsApp par '${res.name}' open kar diya Boss!")
                                is WhatsAppManager.WhatsAppResult.Error -> deferred.complete(res.reason)
                                else -> deferred.complete("WhatsApp par '$targetName' nahi mila Boss.")
                            }
                        }
                        deferred.await()
                    }
                }
            }

            tool.startsWith("whatsapp:") || tool.startsWith("whatsapp_business:") || tool.startsWith("whatsapp_select:") ||
                    tool.startsWith("whatsapp_call:") || tool.startsWith("whatsapp_video:") ||
                    tool.startsWith("whatsapp_call_select:") || tool.startsWith("whatsapp_video_select:") -> {
                if (!prefs.toolWhatsApp) {
                    val appName = if (tool.startsWith("whatsapp_business:")) "WhatsApp Business" else "WhatsApp"
                    "$appName feature settings mein off hai Boss!"
                } else when {
                    tool.startsWith("whatsapp_business:") -> {
                        val payload = toolName.substringAfterIgnoreCase("whatsapp_business:")
                        val colonIdx = payload.indexOf(":")
                        if (colonIdx == -1) {
                            val message = payload.trim()
                            handleWhatsApp(context, "", message, isBusiness = true)
                        } else {
                            val rawContact = payload.substring(0, colonIdx).trim()
                            val contactName = if (rawContact.isEmpty()) "" else (ActiveContextManager.resolveReferent(rawContact) ?: rawContact)
                            val message = payload.substring(colonIdx + 1).trim()
                            handleWhatsApp(context, contactName, message, isBusiness = true)
                        }
                    }
                    tool.startsWith("whatsapp:") -> {
                        val payload = toolName.substringAfterIgnoreCase("whatsapp:")
                        val colonIdx = payload.indexOf(":")
                        if (colonIdx == -1) {
                            val message = payload.trim()
                            handleWhatsApp(context, "", message, isBusiness = false)
                        } else {
                            val rawContact = payload.substring(0, colonIdx).trim()
                            val contactName = if (rawContact.isEmpty()) "" else (ActiveContextManager.resolveReferent(rawContact) ?: rawContact)
                            val message = payload.substring(colonIdx + 1).trim()
                            handleWhatsApp(context, contactName, message, isBusiness = false)
                        }
                    }
                    tool.startsWith("whatsapp_select:") -> {
                        val rawSelected = toolName.substringAfterIgnoreCase("whatsapp_select:").trim()
                        val selectedName = ActiveContextManager.resolveReferent(rawSelected) ?: rawSelected
                        selectPendingContact(context, selectedName)
                    }
                    tool.startsWith("whatsapp_call:") -> {
                        val rawContact = toolName.substringAfterIgnoreCase("whatsapp_call:").trim()
                        val contactName = ActiveContextManager.resolveReferent(rawContact) ?: rawContact
                        handleWhatsAppCall(context, contactName, isVideo = false)
                    }
                    tool.startsWith("whatsapp_video:") -> {
                        val rawContact = toolName.substringAfterIgnoreCase("whatsapp_video:").trim()
                        val contactName = ActiveContextManager.resolveReferent(rawContact) ?: rawContact
                        handleWhatsAppCall(context, contactName, isVideo = true)
                    }
                    tool.startsWith("whatsapp_call_select:") -> {
                        val rawSelected = toolName.substringAfterIgnoreCase("whatsapp_call_select:").trim()
                        val selectedName = ActiveContextManager.resolveReferent(rawSelected) ?: rawSelected
                        selectPendingContact(context, selectedName)
                    }
                    else -> {
                        val rawSelected = toolName.substringAfterIgnoreCase("whatsapp_video_select:").trim()
                        val selectedName = ActiveContextManager.resolveReferent(rawSelected) ?: rawSelected
                        selectPendingContact(context, selectedName)
                    }
                }
            }

            // ══════════════════════════════════════════════════════════
            // APPS / CALLS
            // ══════════════════════════════════════════════════════════

            tool.startsWith("open_app:") || tool.startsWith("open_app ") -> {
                if (!prefs.toolAppLauncher) {
                    "App launcher settings mein off hai Boss!"
                } else {
                    val rawAppName = if (tool.startsWith("open_app:"))
                        toolName.substringAfter(":").trim()
                    else
                        tool.substringAfter("open_app ").trim()
                    val appName = ActiveContextManager.resolveReferent(rawAppName) ?: rawAppName
                    AppLaunchManager.launchApp(context, appName)
                }
            }

            tool.startsWith("call_speaker:") || tool.startsWith("call_speaker ") ||
                    tool.startsWith("call:") || tool.startsWith("call ") ||
                    tool.startsWith("phone_call:") || tool.startsWith("phone_call ") ||
                    tool.startsWith("dial:") || tool.startsWith("dial ") ||
                    tool.startsWith("make_call:") || tool.startsWith("make_call ") -> {
                if (!prefs.toolPhoneCalls) {
                    "Phone calls settings mein off hai Boss!"
                } else {
                    val isSpeaker = tool.startsWith("call_speaker:") ||
                            tool.startsWith("call_speaker ") ||
                            tool.contains(":speaker", ignoreCase = true) ||
                            tool.endsWith(" speaker", ignoreCase = true) ||
                            tool.contains("on speaker", ignoreCase = true) ||
                            tool.contains("pe speaker", ignoreCase = true) ||
                            tool.contains("par speaker", ignoreCase = true) ||
                            tool.contains("speaker pe", ignoreCase = true) ||
                            tool.contains("speaker par", ignoreCase = true)

                    val cleanTarget = toolName
                        .replace(Regex("^(?:call_speaker:|call_speaker\\s+|call:|call\\s+|phone_call:|phone_call\\s+|dial:|dial\\s+|make_call:|make_call\\s+)", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("(?::speaker|\\s+on\\s+speaker|\\s+speaker|\\s+pe\\s+speaker|\\s+speaker\\s+pe|\\s+par\\s+speaker|\\s+speaker\\s+par)$", RegexOption.IGNORE_CASE), "")
                        .trim()

                    val name = ActiveContextManager.resolveReferent(cleanTarget) ?: cleanTarget
                    handleCall(context, name, withSpeaker = isSpeaker)
                }
            }

            // ══════════════════════════════════════════════════════════
            // YOUTUBE
            // ══════════════════════════════════════════════════════════

            tool == "youtube_pause" || tool == "yt_pause" || tool == "youtube:pause" || tool == "yt:pause" -> {
                if (!prefs.toolYouTube) {
                    "YouTube feature settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    YouTubeManager.playOrPauseVideo(context, "pause", taskId) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "youtube_play" || tool == "youtube_resume" || tool == "yt_play" || tool == "yt_resume" ||
                    tool == "youtube:play" || tool == "youtube:resume" || tool == "yt:play" || tool == "yt:resume" -> {
                if (!prefs.toolYouTube) {
                    "YouTube feature settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    YouTubeManager.playOrPauseVideo(context, "play", taskId) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "youtube_like" || tool == "yt_like" || tool == "youtube:like" || tool == "yt:like" || tool == "like_video" -> {
                if (!prefs.toolYouTube) {
                    "YouTube feature settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    YouTubeManager.likeVideo(taskId) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "youtube_subscribe" || tool == "yt_subscribe" || tool == "youtube:subscribe" || tool == "yt:subscribe" || tool == "subscribe_channel" -> {
                if (!prefs.toolYouTube) {
                    "YouTube feature settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    YouTubeManager.subscribeChannel(taskId) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool == "youtube_cc" || tool == "yt_cc" || tool == "youtube:cc" || tool == "yt:cc" || tool == "youtube_captions" || tool == "yt_captions" -> {
                if (!prefs.toolYouTube) {
                    "YouTube feature settings mein off hai Boss!"
                } else {
                    val deferred = CompletableDeferred<String>()
                    YouTubeManager.toggleCaptions(taskId) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            tool.startsWith("youtube:") || tool.startsWith("yt:") -> {
                if (!prefs.toolYouTube) {
                    "YouTube feature settings mein off hai Boss!"
                } else {
                    val query = if (tool.startsWith("yt:"))
                        toolName.substringAfterIgnoreCase("yt:").trim()
                    else
                        toolName.substringAfterIgnoreCase("youtube:").trim()

                    val deferred = CompletableDeferred<String>()
                    YouTubeManager.searchAndPlay(context, query, taskId) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            // ══════════════════════════════════════════════════════════
            // NEWS
            // ══════════════════════════════════════════════════════════

            tool == "get_news" || tool == "news" || tool == "news_batao" ||
                    tool == "khabar" || tool == "khabar_batao" || tool == "aaj_ki_khabar" ||
                    tool == "top_news" || tool == "headlines" ||
                    tool.startsWith("news:") || tool.startsWith("khabar:") -> {

                if (!prefs.toolNews) {
                    "News feature settings mein off hai Boss!"
                } else {
                    val category = when {
                        tool.startsWith("news:") -> toolName.substringAfterIgnoreCase("news:").trim()
                        tool.startsWith("khabar:") -> toolName.substringAfterIgnoreCase("khabar:").trim()
                        else -> "india"
                    }.ifBlank { "india" }

                    val deferred = CompletableDeferred<String>()
                    NewsManager.getNews(category = category, topN = 5, multiSource = true) { result ->
                        deferred.complete(result)
                    }
                    deferred.await()
                }
            }

            // ══════════════════════════════════════════════════════════
            // LIVE INFO (GEMINI GOOGLE SEARCH GROUNDING) & INTERPRETER
            // ══════════════════════════════════════════════════════════

            tool.startsWith("live_info:") || tool.startsWith("ask_google:") -> {
                val q = if (tool.startsWith("live_info:")) {
                    toolName.substringAfter("live_info:").trim()
                } else {
                    toolName.substringAfter("ask_google:").trim()
                }
                GeminiGroundedSearch.query(context, q)
            }

            tool == "interpreter_on" || tool.startsWith("interpreter_on:") ||
                    tool.startsWith("interpreter:") || tool.startsWith("translate_mode:") -> {
                val payload = when {
                    tool.startsWith("interpreter_on:") -> toolName.substringAfter("interpreter_on:")
                    tool.startsWith("interpreter:") -> toolName.substringAfter("interpreter:")
                    tool.startsWith("translate_mode:") -> toolName.substringAfter("translate_mode:")
                    else -> ""
                }.trim()
                val parts = payload.split(":").map { it.trim() }.filter { it.isNotEmpty() }
                val lang1 = parts.getOrNull(0) ?: "Hindi"
                val lang2 = parts.getOrNull(1) ?: "English"
                InterpreterManager.start(lang1, lang2)
            }

            tool == "interpreter_off" || tool == "stop_interpreter" || tool == "exit_interpreter" -> {
                InterpreterManager.stop()
            }

            tool.startsWith("translate:") -> {
                val payload = toolName.substringAfter("translate:").trim()
                val colonIdx = payload.indexOf(":")
                if (colonIdx == -1) {
                    InterpreterManager.translateWithGemini(context, payload, "English")
                } else {
                    val targetLang = payload.substring(0, colonIdx).trim()
                    val textToTranslate = payload.substring(colonIdx + 1).trim()
                    InterpreterManager.translateWithGemini(context, textToTranslate, targetLang)
                }
            }

            // ══════════════════════════════════════════════════════════
            // GOOGLE SEARCH
            // ══════════════════════════════════════════════════════════

            tool.startsWith("search:") || tool.startsWith("google:") ||
                    tool.startsWith("google_search:") || tool.startsWith("khojo:") ||
                    tool == "search" || tool == "google" -> {
                if (!prefs.toolSearch) {
                    "Search feature settings mein off hai Boss!"
                } else {
                    val rawQuery = when {
                        tool.startsWith("search:") -> toolName.substringAfter("search:").trim()
                        tool.startsWith("google:") -> toolName.substringAfter("google:").trim()
                        tool.startsWith("google_search:") -> toolName.substringAfter("google_search:").trim()
                        tool.startsWith("khojo:") -> toolName.substringAfter("khojo:").trim()
                        else -> ""
                    }

                    if (rawQuery.isBlank()) {
                        "Kya search karna hai batao Boss!"
                    } else {
                        // Transliterate Devanagari script to Latin characters without altering user words
                        val cleanQuery = if (rawQuery.any { it in '\u0900'..'\u097F' }) {
                            HindiTransliterator.manualTransliterate(rawQuery)
                        } else {
                            rawQuery
                        }
                        val ok = GoogleSearchManager.search(context, cleanQuery)
                        if (ok) "Google pe '$cleanQuery' search kar diya Boss!"
                        else "Browser nahi khul raha Boss! Internet check karo."
                    }
                }
            }

            // ══════════════════════════════════════════════════════════════════════
            // SMART SCROLL & REELS NAVIGATION (PHASE 5)
            // ══════════════════════════════════════════════════════════════════════

            tool.startsWith("smart_scroll:") || tool == "smart_scroll" -> {
                val cmd = ScrollCommandParser.fromToolString(toolName)
                val result = SmartScrollEngine.executeCommand(cmd, context)
                result.spokenResponse
            }

            tool == "smart_scroll_stop" || tool == "scroll_stop" || tool == "stop_scroll" -> {
                SmartScrollEngine.stopActiveScroll()
                "Scroll rok diya Boss!"
            }

            // ── Single Step Forward / Next Reel ──
            tool == "next_reel" || tool == "agli_reel" || tool == "scroll_down" || tool == "scroll" ||
                    tool == "neeche" || tool == "neeche_jao" ||
                    tool == "next" || tool == "age" -> {
                val isExplicitReel = tool.contains("reel") || tool.contains("short")
                val cmd = ScrollCommand(
                    direction = ScrollDirection.NEXT,
                    mode = if (isExplicitReel) ScrollMode.REEL else ScrollMode.AUTO,
                    count = 1
                )
                val result = SmartScrollEngine.executeCommand(cmd, context)
                result.spokenResponse
            }

            // ── Single Step Backward / Previous Reel ──
            tool == "previous_reel" || tool == "pichli_reel" || tool == "prev_reel" ||
                    tool == "scroll_up" || tool == "upar" ||
                    tool == "upar_jao" || tool == "wapas" || tool == "peeche" -> {
                val isExplicitReel = tool.contains("reel") || tool.contains("short")
                val cmd = ScrollCommand(
                    direction = ScrollDirection.PREVIOUS,
                    mode = if (isExplicitReel) ScrollMode.REEL else ScrollMode.AUTO,
                    count = 1
                )
                val result = SmartScrollEngine.executeCommand(cmd, context)
                result.spokenResponse
            }

            // ── Multi-Step / Continuous Scrolling ──
            tool.startsWith("scroll_down:") -> {
                val times = toolName.substringAfter(":").trim().toIntOrNull()?.coerceIn(1, 20) ?: 1
                val cmd = ScrollCommand(
                    direction = ScrollDirection.NEXT,
                    count = times,
                    isContinuous = times > 1
                )
                val result = SmartScrollEngine.executeCommand(cmd, context)
                result.spokenResponse
            }

            tool.startsWith("scroll_up:") -> {
                val times = toolName.substringAfter(":").trim().toIntOrNull()?.coerceIn(1, 20) ?: 1
                val cmd = ScrollCommand(
                    direction = ScrollDirection.PREVIOUS,
                    count = times,
                    isContinuous = times > 1
                )
                val result = SmartScrollEngine.executeCommand(cmd, context)
                result.spokenResponse
            }

            // ── Bilkul bottom tak ──
            tool == "scroll_bottom" || tool == "end_tak" ||
                    tool == "bilkul_neeche" || tool == "page_end" -> {
                ScrollManager.scrollToBottom(context) { ok ->
                    Handler(Looper.getMainLooper()).post {
                        val msg = if (ok) "Page ke end tak aa gaye Boss!"
                        else "Scroll nahi ho paya Boss!"
                        WakeWordService.activeInstance?.injectReminderMessage(msg)
                    }
                }
                "Page ke end tak ja rahi hoon Boss!"
            }

            // ── Bilkul top tak ──
            tool == "scroll_top" || tool == "top_tak" ||
                    tool == "bilkul_upar" || tool == "page_start" -> {
                ScrollManager.scrollToTop(context) { ok ->
                    Handler(Looper.getMainLooper()).post {
                        val msg = if (ok) "Page ke top tak aa gaye Boss!"
                        else "Scroll nahi ho paya Boss!"
                        WakeWordService.activeInstance?.injectReminderMessage(msg)
                    }
                }
                "Page ke top tak ja rahi hoon Boss!"
            }


            // ══════════════════════════════════════════════════════════
            // PERSISTENT MEMORY (PHASE 2 UPGRADE)
            // ══════════════════════════════════════════════════════════

            tool.startsWith("set_language:") || tool.startsWith("change_language:") || tool.startsWith("app_language:") -> {
                val rawLang = toolName.substringAfter(":").trim()
                val applied = InAppNavigator.navigateAndSetLanguage(context, rawLang)
                if (applied != null) {
                    "${prefs.callName}, language turant $applied kar di hai aur Settings mein Language page khol diya hai. Ab main $applied mein baat karungi!"
                } else {
                    InAppNavigator.navigate(context, "language")
                    "${prefs.callName}, '$rawLang' language nahi mili — maine Language settings khol di hai, yaha se aap apni pasand ki language choose kar sakte ho."
                }
            }

            tool.startsWith("app_toggle:") -> {
                val parts = toolName.substringAfter("app_toggle:").split(":")
                val toggleKey = parts.getOrNull(0)?.trim().orEmpty()
                val rawState = parts.getOrNull(1)?.trim()?.lowercase().orEmpty()
                val enable = rawState in setOf("on", "true", "1", "enable", "enabled", "start", "chalu")
                val dest = InAppNavigator.navigateAndToggle(context, toggleKey, enable)
                if (dest != null) {
                    val stateWord = if (enable) "on" else "off"
                    "${prefs.callName}, ${dest.label} khol kar $stateWord kar diya."
                } else {
                    "${prefs.callName}, '$toggleKey' toggle app mein nahi mila."
                }
            }

            tool.startsWith("navigate_app:") || tool.startsWith("open_section:") || tool.startsWith("goto_app:") -> {
                val target = toolName.substringAfter(":").trim()
                val dest = InAppNavigator.navigate(context, target)
                if (dest != null) {
                    "${prefs.callName}, ${dest.label} khol rahi hoon."
                } else {
                    "${prefs.callName}, '$target' naam ka page app mein nahi mila. Aap Home, Chat, Settings, Profile, Privacy Shield, Gemini API Key, Voice, Language, SOS ya Plans khol sakte ho."
                }
            }

            tool.startsWith("switch_assistant:") || tool.startsWith("switch_persona:") -> {
                val rawTarget = if (tool.startsWith("switch_assistant:")) {
                    tool.substringAfter("switch_assistant:").trim()
                } else {
                    tool.substringAfter("switch_persona:").trim()
                }
                val target = if (rawTarget.contains("nova", ignoreCase = true)) "nova" else "max"
                if (target == "nova" && SubscriptionManager.activePlan.value != PlanTier.MAX) {
                    "${prefs.callName}, Nova sirf MAX Plan (239/mo) mein unlock hota hai. Profile ya Settings se MAX Plan upgrade karein."
                } else {
                    prefs.activeAssistantPersona = target
                    WakeWordService.activeInstance?.switchAssistantPersona(target, speakHandoff = true)
                    if (target == "nova") {
                        "Max off ho gayi hai, ab Nova activate ho raha hai."
                    } else {
                        "Nova off ho gaya hai, ab Max activate ho rahi hai."
                    }
                }
            }

            tool.startsWith("save_memory:") || tool.startsWith("remember:") || tool.startsWith("keep_in_mind:") -> {
                val fact = when {
                    tool.startsWith("save_memory:") -> toolName.substringAfter("save_memory:").trim()
                    tool.startsWith("remember:") -> toolName.substringAfter("remember:").trim()
                    else -> toolName.substringAfter("keep_in_mind:").trim()
                }
                if (fact.isNotEmpty()) {
                    try {
                        MemoryManager.initialize(context)
                        MemoryManager.rememberExplicitFact(fact)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error saving memory in MemoryManager: ${e.message}")
                    }
                    prefs.addMemory(fact)
                    "Yaad rakh liya Boss: $fact"
                } else {
                    "Kya yaad rakhna hai Boss?"
                }
            }

            tool.startsWith("forget_memory:") || tool.startsWith("forget:") ||
                    tool.startsWith("delete_memory:") || tool.startsWith("dont_use_memory:") -> {
                val target = when {
                    tool.startsWith("forget_memory:") -> toolName.substringAfter("forget_memory:").trim()
                    tool.startsWith("forget:") -> toolName.substringAfter("forget:").trim()
                    tool.startsWith("delete_memory:") -> toolName.substringAfter("delete_memory:").trim()
                    else -> toolName.substringAfter("dont_use_memory:").trim()
                }
                if (target.isNotEmpty()) {
                    try {
                        MemoryManager.initialize(context)
                        val forgotten = MemoryManager.forgetMatchingFact(target)
                        if (forgotten) {
                            "Bhool gayi Boss, '$target' ab use nahi karungi."
                        } else {
                            "Boss, '$target' se related koi memory nahi mili."
                        }
                    } catch (e: Exception) {
                        "Bhool gayi Boss!"
                    }
                } else {
                    "Kya bhoolna hai Boss?"
                }
            }

            tool == "clear_memories" || tool == "clear_memory" || tool == "forget_all" -> {
                try {
                    MemoryManager.initialize(context)
                    MemoryManager.clearAllMemories()
                } catch (e: Exception) {
                    Log.e(TAG, "Error clearing memories in MemoryManager: ${e.message}")
                }
                prefs.clearMemories()
                "Sab yaaddaasht clear kar di Boss!"
            }

            // ══════════════════════════════════════════════════════════
            // FALLBACK
            // ══════════════════════════════════════════════════════════

            else -> {
                if (!prefs.toolAppLauncher) {
                    "Samajh nahi aaya Boss: $tool"
                } else {
                    val jsonStr = AppLaunchManager.launchApp(context, tool)
                    try {
                        val json = org.json.JSONObject(jsonStr)
                        if (json.optBoolean("success", false)) {
                            val resolvedAppName = json.optString("resolvedAppName")
                            "$resolvedAppName khol diya Boss!"
                        } else {
                            "Samajh nahi aaya Boss: $tool"
                        }
                    } catch (e: Exception) {
                        "Samajh nahi aaya Boss: $tool"
                    }
                }
            }
        }

        // Track tool execution in active context
        try {
            ActiveContextManager.updateFromToolExecution(toolName, hinglishResponse)
        } catch (e: Exception) {
            // Context tracking is non-fatal
        }

        // ══════════════════════════════════════════════════════════
        // TRANSLATE TO USER'S LANGUAGE
        // ══════════════════════════════════════════════════════════

        return translateResponse(hinglishResponse, userLang, prefs.callName)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HELPER FUNCTIONS
    // ══════════════════════════════════════════════════════════════════════════

    private suspend fun translateResponse(response: String, userLang: String, callName: String = "Boss"): String {
        var text = response
        if (!callName.equals("Boss", ignoreCase = true) && callName.isNotBlank()) {
            text = text.replace(Regex("(?i)\\bBoss\\b"), callName)
        }
        val isNova = WakeWordService.activeInstance?.isNovaActiveNow() == true
        val sanitized = if (isNova) text else FeminineGrammarEnforcer.enforceFemininePersona(text)
        return if (userLang.lowercase() == "hinglish" || userLang.lowercase() == "hindi") {
            sanitized
        } else {
            try {
                TranslationManager.translateToUserLanguage(sanitized, userLang)
            } catch (e: Exception) {
                Log.e(TAG, "❌ Translation failed: ${e.message}")
                sanitized
            }
        }
    }

    private fun handleSms(context: Context, contactName: String, message: String): String {
        if (pendingAction == PendingActionType.SMS && pendingContacts != null) {
            val match = resolvePendingContact(pendingContacts!!, contactName)
            if (match != null) {
                val number = match.number
                val name = match.name
                clearPendingState()
                val opened = MJSmsManager.openSmsComposer(context, number, message)
                return if (opened) "$name ke liye SMS open kar diya Boss!" else "SMS app open nahi ho saka Boss!"
            }
        }

        val result = MJSmsManager.sendSms(context, contactName, message)
        return when (result) {
            is MJSmsManager.SmsResult.Success -> {
                clearPendingState()
                "${result.name} ke liye SMS open kar diya Boss!"
            }
            is MJSmsManager.SmsResult.MultipleContacts -> {
                pendingAction = PendingActionType.SMS
                pendingContacts = result.contacts
                pendingMessage = message
                EntityDisambiguationStore.startPending(
                    originalQuery = contactName,
                    intent = ResolutionIntent.SMS,
                    candidates = ContactManager.toEntityCandidates(result.contacts),
                    extraPayload = message
                )
                val names = ContactManager.formatContactsForSpeech(result.contacts)
                "[MULTI_SMS_CONTACT] $names"
            }
            is MJSmsManager.SmsResult.NotFound -> {
                clearPendingState()
                "'$contactName' contacts mein nahi mila Boss!"
            }
            is MJSmsManager.SmsResult.Error -> {
                clearPendingState()
                "SMS nahi bheja ja saka Boss!"
            }
        }
    }

    private suspend fun handleWhatsAppCall(context: Context, contactName: String, isVideo: Boolean): String {
        val expectedAction = if (isVideo) PendingActionType.WHATSAPP_VIDEO else PendingActionType.WHATSAPP_CALL
        if (pendingAction == expectedAction && pendingContacts != null) {
            val match = resolvePendingContact(pendingContacts!!, contactName)
            if (match != null) {
                val number = match.number
                val name = match.name
                clearPendingState()
                val taskId = TaskCancellationManager.activeTaskId ?: ""
                val deferred = CompletableDeferred<String>()
                val type = if (isVideo) "video call" else "voice call"
                if (isVideo) {
                    WhatsAppManager.videoCallToNumber(context, number, taskId) { success, msg ->
                        val outcome = if (success) "$name ko WhatsApp $type kar diya Boss!" else "WhatsApp $type nahi ho payi Boss: $msg"
                        deferred.complete(outcome)
                    }
                } else {
                    WhatsAppManager.voiceCallToNumber(context, number, taskId) { success, msg ->
                        val outcome = if (success) "$name ko WhatsApp $type kar diya Boss!" else "WhatsApp $type nahi ho payi Boss: $msg"
                        deferred.complete(outcome)
                    }
                }
                return deferred.await()
            }
        }

        val taskId = TaskCancellationManager.activeTaskId ?: ""
        val type = if (isVideo) "video call" else "voice call"
        val deferred = CompletableDeferred<String>()
        if (isVideo) {
            WhatsAppManager.videoCall(context, contactName, taskId) { result ->
                val outcome = when (result) {
                    is WhatsAppManager.WhatsAppResult.Success -> {
                        clearPendingState()
                        "${result.name} ko WhatsApp $type kar diya Boss!"
                    }
                    is WhatsAppManager.WhatsAppResult.Error -> {
                        clearPendingState()
                        "WhatsApp $type nahi ho payi Boss: ${result.reason}"
                    }
                    else -> {
                        clearPendingState()
                        "WhatsApp $type error aa gayi Boss!"
                    }
                }
                deferred.complete(outcome)
            }
        } else {
            WhatsAppManager.voiceCall(context, contactName, taskId) { result ->
                val outcome = when (result) {
                    is WhatsAppManager.WhatsAppResult.Success -> {
                        clearPendingState()
                        "${result.name} ko WhatsApp $type kar diya Boss!"
                    }
                    is WhatsAppManager.WhatsAppResult.Error -> {
                        clearPendingState()
                        "WhatsApp $type nahi ho payi Boss: ${result.reason}"
                    }
                    else -> {
                        clearPendingState()
                        "WhatsApp $type error aa gayi Boss!"
                    }
                }
                deferred.complete(outcome)
            }
        }
        return deferred.await()
    }

    private suspend fun handleWhatsApp(
        context: Context,
        contactName: String,
        message: String,
        isBusiness: Boolean = false
    ): String {
        clearPendingState()
        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"
        val taskId = TaskCancellationManager.activeTaskId ?: ""
        val deferred = CompletableDeferred<String>()
        WhatsAppManager.sendMessage(context, contactName, message, taskId, isBusiness = isBusiness) { result ->
            val outcome = when (result) {
                is WhatsAppManager.WhatsAppResult.Success -> {
                    if (result.name.isNotBlank()) "${result.name} ko $appName message bhej diya Boss!" else "$appName message bhej diya Boss!"
                }
                is WhatsAppManager.WhatsAppResult.Error -> {
                    "$appName message nahi ja paya Boss: ${result.reason}"
                }
                else -> {
                    if (contactName.isNotBlank()) "$contactName ko $appName message bhej diya Boss!" else "$appName message bhej diya Boss!"
                }
            }
            deferred.complete(outcome)
        }
        return deferred.await()
    }

    private fun handleCall(context: Context, contactName: String, withSpeaker: Boolean = false): String {
        val speakerSuffix = if (withSpeaker) " speaker par" else ""
        val pronounSet = setOf("him", "her", "usko", "usse", "unhe", "isko", "ise", "is person", "this person", "is bande", "is bande ko", "is person ko")
        if (contactName.isBlank() || pronounSet.contains(contactName.lowercase().trim())) {
            clearPendingState()
            return "Kisko call karna hai Boss? Naam bataiye."
        }

        // 1. Check active disambiguation state FIRST — never initiate a new DB search for follow-ups
        val activeState = EntityDisambiguationStore.getActiveState()
        if (activeState != null &&
            (activeState.intent == ResolutionIntent.CALL || activeState.intent == ResolutionIntent.CALL_SPEAKER)
        ) {
            val isFollowUp = EntityDisambiguationStore.matchesPendingCandidate(contactName) ||
                HybridMatcher.isCancelUtterance(contactName) ||
                HybridMatcher.stripNegationPrefix(contactName).first

            if (isFollowUp) {
                val shouldSpeaker = withSpeaker ||
                    activeState.intent == ResolutionIntent.CALL_SPEAKER ||
                    activeState.extraPayload == "speaker"
                return when (val outcome = EntityDisambiguationStore.resolveFollowUp(contactName)) {
                    is ResolutionOutcome.Resolved -> {
                        clearPendingState()
                        val ok = ContactManager.makeCall(context, outcome.candidate.primaryValue, enableSpeaker = shouldSpeaker)
                        val suff = if (shouldSpeaker) " speaker par" else ""
                        if (ok) "${outcome.candidate.rawDisplayName} ko$suff call kar diya Boss!"
                        else "Call nahi lag paya Boss — CALL_PHONE permission ya dialer check karo."
                    }
                    is ResolutionOutcome.Ambiguous -> {
                        "[MULTI_CONTACT] Ye options milte-julte hain: ${formatEntityCandidatesForSpeech(outcome.candidates)}. Kaunsa call karun Boss?"
                    }
                    is ResolutionOutcome.NoMatch -> {
                        "[MULTI_CONTACT] '$contactName' list mein match nahi hua Boss. Inmein se kaunsa call karun: ${formatEntityCandidatesForSpeech(outcome.candidates)}?"
                    }
                    is ResolutionOutcome.Cancelled -> {
                        clearPendingState()
                        "Theek hai Boss, call cancel kar diya."
                    }
                    is ResolutionOutcome.ExpiredOrEmpty -> {
                        clearPendingState()
                        "Pending list expire ho gayi Boss, dubara bataiye kisko call karun."
                    }
                }
            } else {
                // User explicitly switched to a different contact ("Call Rahul" while "Harsh" was pending)
                clearPendingState()
            }
        }

        // 2. Direct phone number check (e.g. "9876543210" or "+919876543210")
        val cleanNumber = contactName.replace(Regex("[^0-9+]"), "")
        if (cleanNumber.length >= 7 && (contactName.all { it.isDigit() || it == '+' || it == ' ' || it == '-' })) {
            clearPendingState()
            val ok = ContactManager.makeCall(context, cleanNumber, enableSpeaker = withSpeaker)
            return if (ok) "$contactName ko$speakerSuffix call kar diya Boss!" else "Call nahi lag paya Boss — CALL_PHONE permission ya dialer check karo."
        }

        // 3. Broad hybrid discovery against ContactsContract
        val contacts = ContactManager.searchContacts(context, contactName)
        return when {
            contacts.isEmpty() -> {
                clearPendingState()
                "'$contactName' contacts mein nahi mila Boss!"
            }
            contacts.size == 1 -> {
                clearPendingState()
                val ok = ContactManager.makeCall(context, contacts[0].number, enableSpeaker = withSpeaker)
                if (ok) "${contacts[0].rawName} ko$speakerSuffix call kar diya Boss!" else "Call nahi lag paya Boss — CALL_PHONE permission ya dialer check karo."
            }
            else -> {
                // Preserve ALL retrieved candidates in EntityDisambiguationStore; never auto-dial on ambiguity
                pendingAction = PendingActionType.CALL
                pendingContacts = contacts
                pendingMessage = if (withSpeaker) "speaker" else null
                EntityDisambiguationStore.startPending(
                    originalQuery = contactName,
                    intent = if (withSpeaker) ResolutionIntent.CALL_SPEAKER else ResolutionIntent.CALL,
                    candidates = ContactManager.toEntityCandidates(contacts),
                    extraPayload = if (withSpeaker) "speaker" else null
                )
                "[MULTI_CONTACT] '$contactName' se ${contacts.size} matching contacts mile hain: ${ContactManager.formatContactsForSpeech(contacts)}. Kisko call lagau Boss?"
            }
        }
    }

    private suspend fun selectPendingContact(context: Context, selectedName: String): String {
        val activeState = EntityDisambiguationStore.getActiveState()
        if (activeState != null) {
            return when (val outcome = EntityDisambiguationStore.resolveFollowUp(selectedName)) {
                is ResolutionOutcome.Cancelled -> {
                    clearPendingState()
                    "Theek hai Boss, cancel kar diya."
                }
                is ResolutionOutcome.ExpiredOrEmpty -> {
                    clearPendingState()
                    "Koi active contact list nahi hai Boss!"
                }
                is ResolutionOutcome.NoMatch -> {
                    "[MULTI_CONTACT] '$selectedName' list mein match nahi hua Boss. Inmein se kaunsa chahiye: ${formatEntityCandidatesForSpeech(outcome.candidates)}?"
                }
                is ResolutionOutcome.Ambiguous -> {
                    "[MULTI_CONTACT] Do ya zyada options milte-julte hain: ${formatEntityCandidatesForSpeech(outcome.candidates)}. Kaunsa wala?"
                }
                is ResolutionOutcome.Resolved -> {
                    val chosen = outcome.candidate
                    val payload = activeState.extraPayload
                    val intent = activeState.intent
                    clearPendingState()
                    when (intent) {
                        ResolutionIntent.CALL, ResolutionIntent.CALL_SPEAKER -> {
                            val withSpeaker = intent == ResolutionIntent.CALL_SPEAKER || payload == "speaker"
                            val ok = ContactManager.makeCall(context, chosen.primaryValue, enableSpeaker = withSpeaker)
                            val speakerSuffix = if (withSpeaker) " speaker par" else ""
                            if (ok) "${chosen.rawDisplayName} ko$speakerSuffix call kar diya Boss!"
                            else "Call nahi lag paya Boss — CALL_PHONE permission ya dialer check karo."
                        }
                        ResolutionIntent.WHATSAPP_MSG -> {
                            val message = payload ?: return "Message missing hai Boss!"
                            val taskId = TaskCancellationManager.activeTaskId ?: ""
                            val deferred = CompletableDeferred<String>()
                            WhatsAppManager.sendMessageToNumber(context, chosen.rawDisplayName, chosen.primaryValue, message, taskId) { success, resultMsg ->
                                val res = if (success) "${chosen.rawDisplayName} ko WhatsApp message bhej diya Boss!" else "WhatsApp message nahi ja paya Boss: $resultMsg"
                                deferred.complete(res)
                            }
                            deferred.await()
                        }
                        ResolutionIntent.WHATSAPP_CALL -> {
                            val taskId = TaskCancellationManager.activeTaskId ?: ""
                            val deferred = CompletableDeferred<String>()
                            WhatsAppManager.voiceCallToNumber(context, chosen.primaryValue, taskId) { success, resultMsg ->
                                val res = if (success) "${chosen.rawDisplayName} ko WhatsApp voice call kar diya Boss!" else "WhatsApp voice call nahi ho payi Boss: $resultMsg"
                                deferred.complete(res)
                            }
                            deferred.await()
                        }
                        ResolutionIntent.WHATSAPP_VIDEO -> {
                            val taskId = TaskCancellationManager.activeTaskId ?: ""
                            val deferred = CompletableDeferred<String>()
                            WhatsAppManager.videoCallToNumber(context, chosen.primaryValue, taskId) { success, resultMsg ->
                                val res = if (success) "${chosen.rawDisplayName} ko WhatsApp video call kar diya Boss!" else "WhatsApp video call nahi ho payi Boss: $resultMsg"
                                deferred.complete(res)
                            }
                            deferred.await()
                        }
                        ResolutionIntent.SMS -> {
                            val message = payload ?: return "Message missing hai Boss!"
                            val opened = MJSmsManager.openSmsComposer(context, chosen.primaryValue, message)
                            if (opened) "${chosen.rawDisplayName} ke liye SMS open kar diya Boss!" else "SMS app open nahi ho saka Boss!"
                        }
                        else -> "'${chosen.rawDisplayName}' select ho gaya Boss!"
                    }
                }
            }
        }

        val action = pendingAction
        val contacts = pendingContacts
        val msg = pendingMessage

        if (action == PendingActionType.NONE || contacts == null) {
            return "Koi pending contact nahi hai Boss!"
        }

        val match = resolvePendingContact(contacts, selectedName) ?: return "'$selectedName' matching contact nahi mila Boss!"

        clearPendingState()

        return when (action) {
            PendingActionType.CALL -> {
                val withSpeaker = msg == "speaker"
                val ok = ContactManager.makeCall(context, match.number, enableSpeaker = withSpeaker)
                val speakerSuffix = if (withSpeaker) " speaker par" else ""
                if (ok) "${match.name} ko$speakerSuffix call kar diya Boss!" else "Call nahi lag paya Boss — CALL_PHONE permission ya dialer check karo."
            }
            PendingActionType.WHATSAPP_MSG -> {
                val message = msg ?: return "Message missing hai Boss!"
                val taskId = TaskCancellationManager.activeTaskId ?: ""
                val deferred = CompletableDeferred<String>()
                WhatsAppManager.sendMessageToNumber(context, match.name, match.number, message, taskId) { success, resultMsg ->
                    val outcome = if (success) "${match.name} ko WhatsApp message bhej diya Boss!" else "WhatsApp message nahi ja paya Boss: $resultMsg"
                    deferred.complete(outcome)
                }
                deferred.await()
            }
            PendingActionType.WHATSAPP_CALL -> {
                val taskId = TaskCancellationManager.activeTaskId ?: ""
                val deferred = CompletableDeferred<String>()
                WhatsAppManager.voiceCallToNumber(context, match.number, taskId) { success, resultMsg ->
                    val outcome = if (success) "${match.name} ko WhatsApp voice call kar diya Boss!" else "WhatsApp voice call nahi ho payi Boss: $resultMsg"
                    deferred.complete(outcome)
                }
                deferred.await()
            }
            PendingActionType.WHATSAPP_VIDEO -> {
                val taskId = TaskCancellationManager.activeTaskId ?: ""
                val deferred = CompletableDeferred<String>()
                WhatsAppManager.videoCallToNumber(context, match.number, taskId) { success, resultMsg ->
                    val outcome = if (success) "${match.name} ko WhatsApp video call kar diya Boss!" else "WhatsApp video call nahi ho payi Boss: $resultMsg"
                    deferred.complete(outcome)
                }
                deferred.await()
            }
            PendingActionType.SMS -> {
                val message = msg ?: return "Message missing hai Boss!"
                val opened = MJSmsManager.openSmsComposer(context, match.number, message)
                if (opened) "${match.name} ke liye SMS open kar diya Boss!" else "SMS app open nahi ho saka Boss!"
            }
            else -> "Koi pending action nahi mila Boss!"
        }
    }


    private fun goToHome(context: Context) {
        MJAccessibilityService.instance?.let {
            it.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return
        }
        context.startActivity(Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        })
    }

    private suspend fun performBackAction(context: Context, count: Int = 1): Boolean {
        val service = MJAccessibilityService.instance
        if (service == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            return false
        }
        var anyOk = false
        for (i in 0 until count) {
            val ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            if (ok) anyOk = true
            if (i < count - 1) delay(280L)
        }
        return anyOk
    }

    private suspend fun performClearRecentApps(context: Context): Boolean {
        val service = MJAccessibilityService.instance
        if (service == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            return false
        }

        val openedRecents = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        if (!openedRecents) return false
        delay(650L)

        val clearIds = listOf(
            "com.android.launcher3:id/clear_all",
            "com.google.android.apps.nexuslauncher:id/clear_all",
            "com.sec.android.app.launcher:id/clear_all",
            "com.sec.android.app.launcher:id/button_clear_all",
            "com.miui.home:id/clearAnimView",
            "com.miui.home:id/btn_clear",
            "com.oplus.launcher:id/btn_clear",
            "com.oppo.launcher:id/btn_clear",
            "com.oneplus.launcher:id/clear_all_button",
            "com.bbk.launcher2:id/clear_all",
            "com.vivo.launcher:id/clear_all",
            "com.nothing.launcher:id/clear_all"
        )
        val clearKeywords = listOf(
            "clear all", "close all", "clear recent", "dismiss all",
            "sab band", "सभी बंद", "सब हटाएं", "साफ़ करें"
        )

        fun tryFindAndClickClear(root: android.view.accessibility.AccessibilityNodeInfo): Boolean {
            // 1. Known launcher view IDs
            for (id in clearIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                for (n in nodes) {
                    if (n.isVisibleToUser) {
                        var clicked = n.isClickable && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        if (!clicked) {
                            val r = android.graphics.Rect()
                            n.getBoundsInScreen(r)
                            if (r.width() > 0 && r.height() > 0) {
                                clicked = service.performTapGesture(r.centerX().toFloat(), r.centerY().toFloat())
                            }
                        }
                        nodes.forEach { it.recycle() }
                        if (clicked) return true
                    }
                }
                nodes.forEach { it.recycle() }
            }

            // 2. Text / contentDescription match
            for (kw in clearKeywords) {
                val nodes = root.findAccessibilityNodeInfosByText(kw)
                for (n in nodes) {
                    if (n.isVisibleToUser) {
                        var clicked = n.isClickable && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        if (!clicked) {
                            var p = n.parent
                            var depth = 0
                            while (p != null && depth < 3 && !clicked) {
                                if (p.isClickable) clicked = p.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                                val next = p.parent
                                p.recycle()
                                p = next
                                depth++
                            }
                            p?.recycle()
                        }
                        if (!clicked) {
                            val r = android.graphics.Rect()
                            n.getBoundsInScreen(r)
                            if (r.width() > 0 && r.height() > 0) {
                                clicked = service.performTapGesture(r.centerX().toFloat(), r.centerY().toFloat())
                            }
                        }
                        nodes.forEach { it.recycle() }
                        if (clicked) return true
                    }
                }
                nodes.forEach { it.recycle() }
            }

            // 3. Fallback: exact "Clear" / "Close" button label
            fun findExactClearButton(node: android.view.accessibility.AccessibilityNodeInfo): Boolean {
                val t = node.text?.toString()?.trim()?.lowercase() ?: ""
                val d = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
                if (node.isVisibleToUser && (t == "clear all" || t == "close all" || t == "clear" || d == "clear all" || d == "close all")) {
                    val ok = node.isClickable && node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    if (ok) return true
                    val r = android.graphics.Rect()
                    node.getBoundsInScreen(r)
                    if (r.width() > 0 && r.height() > 0) {
                        return service.performTapGesture(r.centerX().toFloat(), r.centerY().toFloat())
                    }
                }
                for (i in 0 until node.childCount) {
                    val c = node.getChild(i) ?: continue
                    val hit = findExactClearButton(c)
                    c.recycle()
                    if (hit) return true
                }
                return false
            }
            return findExactClearButton(root)
        }

        // First attempt directly after Recents opens
        for (attempt in 0..3) {
            val root = service.rootInActiveWindow
            if (root != null) {
                val cleared = tryFindAndClickClear(root)
                root.recycle()
                if (cleared) return true
            }
            // On Pixel/AOSP launchers, "Clear all" sits at the far left of the horizontal carousel
            if (attempt == 1 || attempt == 2) {
                val dm = service.resources.displayMetrics
                service.performSwipe(dm.widthPixels * 0.15f, dm.heightPixels * 0.48f, dm.widthPixels * 0.90f, dm.heightPixels * 0.48f, 220L)
            }
            delay(450L)
        }
        return false
    }

    private fun performTakeScreenshot(context: Context): Boolean {
        val service = MJAccessibilityService.instance
        if (service == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            return false
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    private fun lockOrPowerOff(context: Context): String {
        // Device Admin & power menu automation disabled for Google Play compliance.
        return "Screen lock / power menu automation is release mein disabled hai. Kripya device power button use karein."
    }

    private fun buildDrivingModeSummary(context: Context, logJson: String): String {
        try {
            val jsonArray = org.json.JSONArray(logJson)
            if (jsonArray.length() == 0) {
                return "Driving ke dauraan koi calls nahi aaye."
            }
            
            val summary = java.lang.StringBuilder("Driving ke dauraan ye calls aaye the: ")
            val callsList = mutableListOf<String>()
            for (i in 0 until jsonArray.length()) {
                val item = jsonArray.getJSONObject(i)
                val name = item.optString("name")
                val number = item.optString("number")
                val count = item.optInt("count")
                val displayName = if (name.isNotBlank() && name != number) name else number
                callsList.add("$displayName se $count baar")
            }
            summary.append(callsList.joinToString(", "))
            summary.append(" call aaya tha.")
            return summary.toString()
        } catch (e: Exception) {
            return "Missed calls summary parse nahi ho payi."
        }
    }

    private fun String.substringAfterIgnoreCase(delimiter: String): String {
        val index = this.indexOf(delimiter, ignoreCase = true)
        return if (index == -1) "" else this.substring(index + delimiter.length)
    }
}