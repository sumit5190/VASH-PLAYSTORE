package com.max.assistant

/**
 * ═══════════════════════════════════════════════════════════════════════
 * STRUCTURED INTENT MODEL — INTENT UNDERSTANDING & COMMAND ROUTING
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Provides a strongly typed, deterministic representation of user intents
 * decoupled from low-level tool execution:
 * USER SPEECH ➔ INTENT CLASSIFICATION ➔ STRUCTURED INTENT ➔ TASK ORCHESTRATOR ➔ TOOL
 */

enum class IntentType {
    // ── Device & Hardware Controls ──
    DEVICE_FLASHLIGHT_ON,
    DEVICE_FLASHLIGHT_OFF,
    DEVICE_FLASHLIGHT_TOGGLE,
    DEVICE_VOLUME_SET,
    DEVICE_VOLUME_UP,
    DEVICE_VOLUME_DOWN,
    DEVICE_VOLUME_MAX,
    DEVICE_VOLUME_MUTE,
    DEVICE_VOLUME_UNMUTE,
    DEVICE_BRIGHTNESS_SET,
    DEVICE_BRIGHTNESS_UP,
    DEVICE_BRIGHTNESS_DOWN,
    DEVICE_BRIGHTNESS_MAX,
    DEVICE_WIFI_ON,
    DEVICE_WIFI_OFF,
    DEVICE_BLUETOOTH_TOGGLE,
    DEVICE_HOTSPOT_ON,
    DEVICE_HOTSPOT_OFF,
    DEVICE_DATA_ON,
    DEVICE_DATA_OFF,
    DEVICE_AIRPLANE_ON,
    DEVICE_AIRPLANE_OFF,
    DEVICE_SCREEN_LOCK,
    DEVICE_TOUCH_GUARD_ON,
    DEVICE_TOUCH_GUARD_OFF,
    DEVICE_DRIVING_MODE_ON,
    DEVICE_DRIVING_MODE_OFF,
    DEVICE_FIND_MY_DEVICE_ON,
    DEVICE_FIND_MY_DEVICE_OFF,
    GO_HOME,

    // ── System Status & Info ──
    SYSTEM_GET_TIME,
    SYSTEM_GET_DATE,
    SYSTEM_GET_DAY,
    SYSTEM_GET_BATTERY,

    // ── App Lifecycle ──
    APP_OPEN,
    APP_CLOSE,

    // ── Media Controls ──
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,

    // ── Communications ──
    COMMUNICATION_CALL,
    COMMUNICATION_WHATSAPP_CALL,
    COMMUNICATION_WHATSAPP_VIDEO,
    COMMUNICATION_WHATSAPP_MSG,
    COMMUNICATION_WHATSAPP_BUSINESS_MSG,
    COMMUNICATION_SMS,
    CALL_ACCEPT,
    CALL_REJECT,
    SPEAKER_ON,
    SPEAKER_OFF,
    EMERGENCY_SOS,

    // ── Vision & Screen Analysis ──
    VISION_CAMERA_REAR,       // "camera mein kya hai", "samne kya hai", "what is in front of me"
    VISION_CAMERA_FRONT,      // "main kaisa lag raha hoon", "mera look kaisa hai", "take a selfie"
    VISION_CAMERA_OPEN,       // "camera kholo", "open camera app"
    SCREEN_ANALYSIS,          // "screen pe kya hai", "screen analyze karo" (Gemini Multimodal Vision)
    SCREEN_READ,              // "screen padho", "read text on screen" (OCR / Accessibility)
    SCREEN_MONITOR_UI,        // "screen dikhao", "show screen overlay"
    STOP_SCREEN_MONITOR,
    STOP_CAMERA_WATCH,

    // ── Smart Navigation & Scrolling ──
    SCROLL_ACTION,            // Context-aware scroll (NORMAL, REEL, SHORTS, PAGE, LIST)
    SCROLL_STOP,
    MAPS_NAV,
    RAPIDO_BOOK_RIDE,         // "rapido pe ride book karo", "rapido se auto/bike book karo"
    AMAZON_SEARCH,            // "amazon pe search karo", "amazon se shoes dikhao"
    AMAZON_ACTION,            // "dusra dikhao", "order karo", "cart me dalo" on Amazon

    // ── Search, Weather, Reminders, Interpreter ──
    WEB_SEARCH,
    WEATHER_QUERY,
    REMINDER_SET,
    INTERPRETER_ON,
    INTERPRETER_OFF,

    // ── Conversational & Contextual ──
    CONTEXTUAL_FOLLOW_UP,     // Pronouns, "next", "chalao", "aur batao" needing context resolution
    CONVERSATIONAL_QA,        // General knowledge, open-ended question for Gemini
    CLARIFICATION_REQUEST,    // When confidence is low or command has multiple interpretations
    CANCELLATION,             // "stop", "rehne do", "cancel"
    CONFIRMATION,             // "haan", "yes", "sahi hai"
    UNKNOWN
}

enum class ConfidenceLevel {
    HIGH,     // >= 0.85: Deterministic execution immediately
    MEDIUM,   // 0.60..0.84: Needs context fusion (foreground app, active task)
    LOW       // < 0.60: Requires clarification from user
}

data class UserIntent(
    val type: IntentType,
    val confidence: Float,
    val parameters: Map<String, Any?> = emptyMap(),
    val requiresClarification: Boolean = false,
    val clarificationPrompt: String? = null,
    val rawUtterance: String = "",
    val matchedTarget: String? = null,
    val fallbackToGemini: Boolean = false
) {
    val confidenceLevel: ConfidenceLevel
        get() = when {
            confidence >= 0.85f -> ConfidenceLevel.HIGH
            confidence >= 0.60f -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }
}
