package com.max.assistant

import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * INTENT CLASSIFIER — ROBUST NATURAL LANGUAGE UNDERSTANDING
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Classifies Hindi, Hinglish, and English user utterances into structured [UserIntent]s.
 * • Strict whole-utterance semantic parsing (no naive single substring triggers).
 * • Word boundary and token matching.
 * • High confidence for clear deterministic commands, medium/low for ambiguous ones.
 */
object IntentClassifier {
    private const val TAG = "IntentClassifier"

    fun classify(speech: String): UserIntent {
        val trimmed = speech.trim()
        val lower = trimmed.lowercase()

        if (lower.isEmpty()) {
            return UserIntent(IntentType.UNKNOWN, confidence = 0.0f, rawUtterance = trimmed)
        }

        val tokens = tokenize(lower)

        // ── 0. SCROLL STOP & CANCELLATION ────────────────────────────
        val scrollStopPhrases = listOf("stop scroll", "scroll stop", "scroll roko", "scroll band karo", "scroll rok do", "reel roko")
        if (isExactOrCommand(lower, scrollStopPhrases)) {
            return UserIntent(
                type = IntentType.SCROLL_STOP,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "smart_scroll_stop"
            )
        }

        val cancellationPhrases = setOf(
            "stop", "cancel", "leave it", "never mind", "nevermind", "abort", "halt",
            "rehne do", "rehne de", "chhodo", "chhod do", "chodo", "chhod de",
            "band karo", "rok do", "ruko", "mat karo", "nahi karna"
        )
        if (cancellationPhrases.contains(lower) || (tokens.size <= 2 && cancellationPhrases.any { lower == it })) {
            return UserIntent(
                type = IntentType.CANCELLATION,
                confidence = 0.95f,
                rawUtterance = trimmed
            )
        }

        // ── 1. VISION & SCREEN ANALYSIS (DISAMBIGUATED) ───────────────
        // A. Screen Text Reading (OCR / Accessibility)
        val isScreenRead = containsAnyPhrase(lower, listOf(
            "screen padho", "screen read karo", "screen par kya likha", "screen pe kya likha",
            "read screen", "read the screen", "screen text padho", "screen par likha hua padho", "screen ka text"
        ))
        if (isScreenRead) {
            return UserIntent(
                type = IntentType.SCREEN_READ,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "read_screen"
            )
        }

        // B. Screen Visual Analysis (Multimodal Gemini) — Explicitly check screen mentions first
        val isScreenVisualAnalysis = containsAnyPhrase(lower, listOf(
            "screen pe kya", "screen par kya", "screen analyze", "screen analyze karo",
            "ye screen pe kya", "yeh screen pe kya", "screen par kya dikh raha", "analyze screen",
            "what is on my screen", "what is on screen", "screen dekho", "screen dekh ke batao",
            "what do you see on screen", "screen me kya chal raha", "phone ki screen"
        ))
        if (isScreenVisualAnalysis) {
            return UserIntent(
                type = IntentType.SCREEN_ANALYSIS,
                confidence = 0.95f,
                parameters = mapOf("question" to trimmed),
                rawUtterance = trimmed,
                matchedTarget = "analyze_screen:$trimmed"
            )
        }

        // C. Screen Show / Mirroring / Monitor UI ("screen dikhao")
        if (isExactOrCommand(lower, listOf("screen dikhao", "show screen", "display screen", "screen monitor dikhao"))) {
            return UserIntent(
                type = IntentType.SCREEN_MONITOR_UI,
                confidence = 0.90f,
                rawUtterance = trimmed,
                matchedTarget = "start_screen_monitor"
            )
        }

        // D. Continuous Camera Watch / Continuous Observation
        val isContinuousCameraWatch = containsAnyPhrase(lower, listOf(
            "camera on rakho aur dekhte raho", "camera chalu rakho aur dekhte raho",
            "jo saamne ho raha hai batate rehna", "jo samne ho raha hai batate rehna",
            "camera watch on", "keep watching camera", "camera dekhna shuru karo",
            "camera dekhte rehna", "start camera watch", "watch camera"
        ))
        if (isContinuousCameraWatch) {
            return UserIntent(
                type = IntentType.VISION_CAMERA_REAR,
                confidence = 0.95f,
                parameters = mapOf("continuous" to true),
                rawUtterance = trimmed,
                matchedTarget = "start_camera_watch"
            )
        }

        // E. Front Camera / Selfie / Outfit / Appearance ("mujhe dekh ke batao", "main kaisa lag raha hoon")
        val hasExplicitRear = containsAnyPhrase(lower, listOf(
            "back camera", "rear camera", "piche ka camera", "peeche ka camera",
            "piche ke camera", "peeche ke camera", "back cam", "rear cam"
        ))
        val isFrontCamera = !hasExplicitRear && containsAnyPhrase(lower, listOf(
            "main kaisa lag raha", "main kaisi lag rahi", "mera look kaisa",
            "mujhe dekh ke batao", "mujhe dekho", "mujhe dekhna", "mujhe dekh",
            "meri photo lo", "meri tasveer lo", "selfie lo", "take a selfie", "take selfie",
            "outfit kaisa", "meri dress kaisi", "meri shakal", "my look", "how do i look",
            "how am i looking", "look at me", "my outfit", "am i looking good", "chehra kaisa",
            "selfie analyze", "front camera", "selfie camera", "front cam"
        ))
        if (isFrontCamera) {
            return UserIntent(
                type = IntentType.VISION_CAMERA_FRONT,
                confidence = 0.95f,
                parameters = mapOf("camera" to "front", "question" to trimmed),
                rawUtterance = trimmed,
                matchedTarget = "selfie_analyze_scene:$trimmed"
            )
        }

        // F. Rear Camera / Real-World Observation ("ye dekho", "ye dekh ke batao", "samne kya hai", "camera se dekho", "dekhna zara", "what is this", "back camera mein dekh ke batao")
        val isRearCamera = hasExplicitRear || containsAnyPhrase(lower, listOf(
            "ye dekho", "yeh dekho", "ye dekh ke batao", "yeh dekh ke batao", "ye dekh", "yeh dekh",
            "isko dekho", "isko dekh ke batao", "isko dekh", "samne kya hai", "saamne kya hai",
            "samne kya dikh raha", "saamne kya dikh raha", "wahan kya hai", "waha kya hai",
            "ye kya hai", "yeh kya hai", "ye kya cheez hai", "yeh kya cheez hai",
            "camera se dekh ke batao", "camera se dekho", "camera se dekh",
            "camera mein dekh ke batao", "camera me dekh ke batao", "camera mein dekh k batao", "camera me dekh k batao",
            "camera mein dekh", "camera me dekh", "camera mein dekho", "camera me dekho",
            "camera mein kya", "camera me kya", "camera me kya dikh raha", "camera mein kya dikh raha",
            "dekhna zara", "dekho zara", "zara dekhna", "zara dekho",
            "what is in front", "what is in front of me", "look in front", "samne dekho", "saamne dekho",
            "what do you see", "what is this in front", "what is this", "look at this", "look at that",
            "tell me what this is", "describe what you see", "identify this", "check what is this"
        )) || (containsWord(tokens, "camera") && (containsAnyWord(tokens, listOf("dekho", "batao", "analyze", "see", "dekh", "bata", "kesa", "kaisa")) && !containsAnyWord(tokens, listOf("kholo", "open", "launch"))))

        if (isRearCamera) {
            return UserIntent(
                type = IntentType.VISION_CAMERA_REAR,
                confidence = 0.95f,
                parameters = mapOf("camera" to "rear", "question" to trimmed),
                rawUtterance = trimmed,
                matchedTarget = "analyze_scene:$trimmed"
            )
        }

        // G. Camera App Launching
        if (isExactOrCommand(lower, listOf("camera kholo", "camera open karo", "open camera", "launch camera", "start camera app"))) {
            return UserIntent(
                type = IntentType.VISION_CAMERA_OPEN,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "open_camera"
            )
        }

        // H. Screen / Camera Monitor Stop
        if (containsAnyPhrase(lower, listOf("screen dekhna band karo", "screen monitor off", "stop screen monitor", "stop screen watching"))) {
            return UserIntent(IntentType.STOP_SCREEN_MONITOR, confidence = 0.95f, rawUtterance = trimmed, matchedTarget = "stop_screen_monitor")
        }
        if (containsAnyPhrase(lower, listOf("camera dekhna band karo", "camera watch off", "stop camera watch", "stop camera observation"))) {
            return UserIntent(IntentType.STOP_CAMERA_WATCH, confidence = 0.95f, rawUtterance = trimmed, matchedTarget = "stop_camera_watch")
        }

        // ── 2. SMART SCROLLING & REELS (DISAMBIGUATED) ────────────────
        val scrollCmd = ScrollCommandParser.parse(lower)
        if (scrollCmd != null) {
            return UserIntent(
                type = IntentType.SCROLL_ACTION,
                confidence = 0.95f,
                parameters = mapOf(
                    "direction" to scrollCmd.direction.name,
                    "mode" to scrollCmd.mode.name,
                    "count" to scrollCmd.count,
                    "speed" to scrollCmd.speed.name
                ),
                rawUtterance = trimmed,
                matchedTarget = ScrollCommandParser.toToolString(scrollCmd)
            )
        }

        // ── 3. HARDWARE & DEVICE CONTROLS ─────────────────────────────
        // Flashlight (Only on whole word match, NOT "lightning" or "flight")
        if (hasWord(tokens, "torch") || hasWord(tokens, "flashlight") || hasPhrase(lower, "batti")) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "bujhao", "close", "disable"))
            val isOn = containsAnyWord(tokens, listOf("on", "chalu", "jalao", "enable", "start"))
            val isToggle = containsAnyWord(tokens, listOf("toggle", "badlo"))
            return when {
                isOff -> UserIntent(IntentType.DEVICE_FLASHLIGHT_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "flashlight_off")
                isOn -> UserIntent(IntentType.DEVICE_FLASHLIGHT_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "flashlight_on")
                isToggle -> UserIntent(IntentType.DEVICE_FLASHLIGHT_TOGGLE, 0.90f, rawUtterance = trimmed, matchedTarget = "flashlight_toggle")
                else -> UserIntent(IntentType.DEVICE_FLASHLIGHT_ON, 0.85f, rawUtterance = trimmed, matchedTarget = "flashlight_on")
            }
        }

        // Volume Controls
        val volumeMatch = Regex("(?:volume|aawaz|awaaz)\\s*(?:to|set)?\\s*(\\d{1,3})\\s*%?").find(lower)
        if (volumeMatch != null) {
            val pct = volumeMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 50
            return UserIntent(
                type = IntentType.DEVICE_VOLUME_SET,
                confidence = 0.95f,
                parameters = mapOf("percent" to pct),
                rawUtterance = trimmed,
                matchedTarget = "volume_set:$pct"
            )
        }
        if (hasAnyWord(tokens, listOf("volume", "aawaz", "awaaz"))) {
            when {
                containsAnyWord(tokens, listOf("up", "badhao", "tez", "increase", "plus")) ->
                    return UserIntent(IntentType.DEVICE_VOLUME_UP, 0.95f, rawUtterance = trimmed, matchedTarget = "volume_up")
                containsAnyWord(tokens, listOf("down", "kam", "dheeme", "decrease", "ghatao", "minus")) ->
                    return UserIntent(IntentType.DEVICE_VOLUME_DOWN, 0.95f, rawUtterance = trimmed, matchedTarget = "volume_down")
                containsAnyWord(tokens, listOf("max", "full", "pura", "maximum")) ->
                    return UserIntent(IntentType.DEVICE_VOLUME_MAX, 0.95f, rawUtterance = trimmed, matchedTarget = "volume_max")
                containsAnyWord(tokens, listOf("mute", "silent", "chup")) ->
                    return UserIntent(IntentType.DEVICE_VOLUME_MUTE, 0.95f, rawUtterance = trimmed, matchedTarget = "volume_mute")
                containsAnyWord(tokens, listOf("unmute", "normal", "sound")) ->
                    return UserIntent(IntentType.DEVICE_VOLUME_UNMUTE, 0.95f, rawUtterance = trimmed, matchedTarget = "volume_unmute")
            }
        }

        // Brightness Controls
        val brightnessMatch = Regex("(?:brightness|roshni)\\s*(?:to|set)?\\s*(\\d{1,3})\\s*%?").find(lower)
        if (brightnessMatch != null) {
            val pct = brightnessMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 50
            return UserIntent(
                type = IntentType.DEVICE_BRIGHTNESS_SET,
                confidence = 0.95f,
                parameters = mapOf("percent" to pct),
                rawUtterance = trimmed,
                matchedTarget = "brightness_set:$pct"
            )
        }
        if (hasAnyWord(tokens, listOf("brightness", "roshni"))) {
            when {
                containsAnyWord(tokens, listOf("up", "badhao", "tez", "increase")) ->
                    return UserIntent(IntentType.DEVICE_BRIGHTNESS_UP, 0.95f, rawUtterance = trimmed, matchedTarget = "brightness_up")
                containsAnyWord(tokens, listOf("down", "kam", "dheeme", "decrease")) ->
                    return UserIntent(IntentType.DEVICE_BRIGHTNESS_DOWN, 0.95f, rawUtterance = trimmed, matchedTarget = "brightness_down")
                containsAnyWord(tokens, listOf("max", "full", "pura")) ->
                    return UserIntent(IntentType.DEVICE_BRIGHTNESS_MAX, 0.95f, rawUtterance = trimmed, matchedTarget = "brightness_max")
            }
        }

        // Connectivity (Strict token matches: "wifi", "bluetooth", "hotspot", "airplane", "mobile data")
        if (hasAnyWord(tokens, listOf("wifi", "wi-fi"))) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable", "close"))
            return if (isOff) UserIntent(IntentType.DEVICE_WIFI_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "wifi_off")
            else UserIntent(IntentType.DEVICE_WIFI_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "wifi_on")
        }

        if (hasWord(tokens, "bluetooth") || (tokens.size <= 2 && hasWord(tokens, "bt"))) {
            return UserIntent(IntentType.DEVICE_BLUETOOTH_TOGGLE, 0.95f, rawUtterance = trimmed, matchedTarget = "bluetooth_toggle")
        }

        if (hasWord(tokens, "hotspot")) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable"))
            return if (isOff) UserIntent(IntentType.DEVICE_HOTSPOT_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "hotspot_off")
            else UserIntent(IntentType.DEVICE_HOTSPOT_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "hotspot_on")
        }

        if (containsAnyPhrase(lower, listOf("mobile data", "data on", "data chalu", "data band", "data off", "internet on", "internet off", "internet chalu", "internet band"))) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable"))
            return if (isOff) UserIntent(IntentType.DEVICE_DATA_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "data_off")
            else UserIntent(IntentType.DEVICE_DATA_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "data_on")
        }

        if (hasAnyWord(tokens, listOf("airplane", "aeroplane", "flight")) && containsAnyWord(tokens, listOf("mode", "on", "off", "chalu", "band"))) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable"))
            return if (isOff) UserIntent(IntentType.DEVICE_AIRPLANE_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "airplane_off")
            else UserIntent(IntentType.DEVICE_AIRPLANE_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "airplane_on")
        }

        // Security / Modes
        if (containsAnyPhrase(lower, listOf("touch guard", "anti theft", "touch security"))) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable", "hatao"))
            return if (isOff) UserIntent(IntentType.DEVICE_TOUCH_GUARD_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "touch_guard_off")
            else UserIntent(IntentType.DEVICE_TOUCH_GUARD_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "touch_guard_on")
        }

        if (containsAnyPhrase(lower, listOf("driving mode", "drive mode"))) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable", "hatao"))
            return if (isOff) UserIntent(IntentType.DEVICE_DRIVING_MODE_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "driving_mode_off")
            else UserIntent(IntentType.DEVICE_DRIVING_MODE_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "driving_mode_on")
        }

        if (containsAnyPhrase(lower, listOf("find my device", "find my phone", "find device"))) {
            val isOff = containsAnyWord(tokens, listOf("off", "band", "disable", "hatao"))
            return if (isOff) UserIntent(IntentType.DEVICE_FIND_MY_DEVICE_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "find_my_device_off")
            else UserIntent(IntentType.DEVICE_FIND_MY_DEVICE_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "find_my_device_on")
        }

        if (isExactOrCommand(lower, listOf("phone lock", "screen lock", "screen off", "lock phone", "phone lock karo", "screen lock karo"))) {
            return UserIntent(IntentType.DEVICE_SCREEN_LOCK, 0.95f, rawUtterance = trimmed, matchedTarget = "phone_off")
        }

        if (isExactOrCommand(lower, listOf("go home", "home screen", "home screen kholo", "home jao", "home par jao", "home le jao", "home dikhao"))) {
            return UserIntent(IntentType.GO_HOME, 0.95f, rawUtterance = trimmed, matchedTarget = "go_home")
        }

        if (containsAnyPhrase(lower, listOf(
                "notification panel", "notifications dikhao", "notification dikhao",
                "notification kholo", "notifications kholo", "open notification",
                "open notifications", "show notification", "show notifications",
                "pull down notification", "notification shade", "notification niche",
                "notification pannel", "noti panel"
            ))
        ) {
            return UserIntent(
                type = IntentType.GO_HOME,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "open_notifications"
            )
        }

        if (containsAnyPhrase(lower, listOf(
                "quick settings", "control center", "control centre",
                "quick setting kholo", "control center dikhao"
            ))
        ) {
            return UserIntent(
                type = IntentType.GO_HOME,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "quick_settings"
            )
        }

        if (containsAnyPhrase(lower, listOf(
                "clear recent apps", "clear recents", "clear all apps", "close all apps",
                "recent apps clear", "recent app clear", "recent apps band",
                "background apps clear", "background apps band", "saare apps band",
                "sabhi apps band", "sab app band", "all apps close", "clear background"
            ))
        ) {
            return UserIntent(
                type = IntentType.GO_HOME,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "clear_recent_apps"
            )
        }

        if (isExactOrCommand(lower, listOf(
                "go back", "back", "back karo", "back jao", "piche jao", "peeche jao", "wapas jao", "navigate back"
            ))
        ) {
            return UserIntent(
                type = IntentType.GO_HOME,
                confidence = 0.95f,
                rawUtterance = trimmed,
                matchedTarget = "go_back"
            )
        }

        // ── 4. SYSTEM STATUS & TIME / DATE / BATTERY ──────────────────
        if (isTimeQuery(tokens, lower)) {
            return UserIntent(IntentType.SYSTEM_GET_TIME, 0.95f, rawUtterance = trimmed, matchedTarget = "get_time")
        }
        if (isDateQuery(tokens, lower)) {
            return UserIntent(IntentType.SYSTEM_GET_DATE, 0.95f, rawUtterance = trimmed, matchedTarget = "get_date")
        }
        if (isDayQuery(tokens, lower)) {
            return UserIntent(IntentType.SYSTEM_GET_DAY, 0.95f, rawUtterance = trimmed, matchedTarget = "get_day")
        }
        if (isBatteryQuery(tokens, lower)) {
            return UserIntent(IntentType.SYSTEM_GET_BATTERY, 0.95f, rawUtterance = trimmed, matchedTarget = "get_battery")
        }

        // ── 5. COMMUNICATIONS (CALLS, WHATSAPP, SMS) ──────────────────
        // Call Accept
        val acceptPhrases = listOf(
            "call uthao", "phone utha lo", "phone uthao", "call accept", "accept call", "pick up", "answer call",
            "uthao", "utha lo", "utha le", "receive call", "call receive", "call receive karo", "speaker par uthao", "speaker pe uthao",
            "call utha ke speaker par daal do", "call utha kar speaker par daal do", "speaker par call uthao",
            "speaker pe call receive karo", "call uthao aur speaker on karo", "phone uthao speaker pe",
            "speaker par baat karo", "speaker pe baat karo", "haan utha lo", "ha utha lo", "haan call uthao",
            "haan", "ha", "accept", "receive", "pick", "le lo", "yes"
        )
        if (isExactOrCommand(lower, acceptPhrases) || lower in acceptPhrases) {
            return UserIntent(IntentType.CALL_ACCEPT, 0.95f, rawUtterance = trimmed, matchedTarget = "call_accept")
        }
        // Call Reject
        val rejectPhrases = listOf(
            "call cut karo", "call cut", "cut karo", "cut kar do", "cut krdo", "cut kr do", "call cut krdo", "call cut kr do", "cut",
            "call reject", "reject call", "reject kar do", "reject krdo", "reject",
            "phone cut karo", "phone cut krdo", "phone kaat do", "phone kat do", "call kat do", "kaat do", "kaat de", "phone cut",
            "call band karo", "call band krdo", "decline call", "decline", "mat uthao", "call mat uthao",
            "phone mat uthao", "nahi", "na", "nahi mat uthao", "chhod do",
            "call disconnect karo", "disconnect call", "disconnect the call", "hang up", "end call", "end the call", "no"
        )
        if (isExactOrCommand(lower, rejectPhrases) || lower in rejectPhrases) {
            return UserIntent(IntentType.CALL_REJECT, 0.95f, rawUtterance = trimmed, matchedTarget = "call_reject")
        }
        // Speakerphone Controls
        if (isExactOrCommand(lower, listOf(
                "speaker on karo", "speaker on", "speaker par dalo", "speaker pe dalo",
                "speaker pe karo", "loudspeaker on karo", "loudspeaker on", "speaker chalu karo",
                "call speaker par karo", "speaker mode on", "put on speaker", "turn on speaker",
                "speaker kholo"
            ))) {
            return UserIntent(IntentType.SPEAKER_ON, 0.95f, rawUtterance = trimmed, matchedTarget = "speaker_on")
        }
        if (isExactOrCommand(lower, listOf(
                "speaker off karo", "speaker off", "speaker band karo", "loudspeaker off",
                "turn off speaker", "speaker mode off"
            ))) {
            return UserIntent(IntentType.SPEAKER_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "speaker_off")
        }

        // 2-Way Live Interpreter Mode ON / OFF
        if (containsAnyPhrase(lower, listOf(
                "interpreter band", "interpreter off", "stop interpreter", "exit interpreter",
                "translate mode band", "translate mode off", "translation mode off",
                "normal mode mein", "normal mode on"
            ))) {
            return UserIntent(IntentType.INTERPRETER_OFF, 0.95f, rawUtterance = trimmed, matchedTarget = "interpreter_off")
        }

        if (containsAnyPhrase(lower, listOf(
                "interpreter mode", "interpreter on", "interpreter chalu", "interpreter start",
                "translate mode on", "translate mode chalu", "translation mode on", "live translate"
            ))) {
            val knownLangs = listOf(
                "hindi", "english", "spanish", "french", "german", "japanese", "chinese",
                "arabic", "russian", "korean", "marathi", "gujarati", "bengali",
                "tamil", "telugu", "kannada", "malayalam", "punjabi", "portuguese", "italian"
            )
            val detectedLangs = knownLangs.filter { hasWord(tokens, it) }
            val lang1 = detectedLangs.getOrNull(0)?.replaceFirstChar { it.uppercase() } ?: "Hindi"
            val lang2 = detectedLangs.getOrNull(1)?.replaceFirstChar { it.uppercase() }
                ?: if (lang1.equals("Hindi", ignoreCase = true)) "English" else "Hindi"
            return UserIntent(
                type = IntentType.INTERPRETER_ON,
                confidence = 0.95f,
                parameters = mapOf("lang1" to lang1, "lang2" to lang2),
                rawUtterance = trimmed,
                matchedTarget = "interpreter_on:$lang1:$lang2"
            )
        }

        // WhatsApp Video Call
        if (containsAnyPhrase(lower, listOf("whatsapp video call", "video call on whatsapp")) || (hasWord(tokens, "whatsapp") && containsAnyPhrase(lower, listOf("video call", "video")))) {
            val name = extractRecipientName(lower, listOf("whatsapp video call to", "whatsapp video call", "video call to", "video call"))
            if (name.isNotEmpty()) {
                return UserIntent(IntentType.COMMUNICATION_WHATSAPP_VIDEO, 0.90f, mapOf("name" to name), rawUtterance = trimmed, matchedTarget = "whatsapp_video:$name")
            }
        }

        // WhatsApp Voice Call
        if (hasWord(tokens, "whatsapp") && (hasAnyWord(tokens, listOf("call", "phone", "milao", "lagao")))) {
            val name = extractRecipientName(lower, listOf("whatsapp voice call to", "whatsapp call to", "whatsapp call", "whatsapp"))
            if (name.isNotEmpty()) {
                return UserIntent(IntentType.COMMUNICATION_WHATSAPP_CALL, 0.90f, mapOf("name" to name), rawUtterance = trimmed, matchedTarget = "whatsapp_call:$name")
            }
        }

        // Normal Phone Call
        if (hasAnyWord(tokens, listOf("call", "phone", "milao", "lagao")) && !hasWord(tokens, "whatsapp")) {
            val isCallCommand = containsAnyPhrase(lower, listOf("call to", "call lagao", "phone lagao", "call milao", "make a call to", "phone karo", "ko call")) ||
                    lower.startsWith("call ") || lower.startsWith("phone ")
            if (isCallCommand) {
                val name = extractRecipientName(lower, listOf("make a call to", "call to", "phone to", "call", "phone"))
                if (name.isNotEmpty() && !isNonContactTarget(name)) {
                    val withSpeaker = containsAnyPhrase(lower, listOf("speaker", "loudspeaker", "speakerphone", "handsfree"))
                    val cleanTargetName = name
                        .replace(Regex("(?:\\s+(?:aur|and|with)?\\s*(?:call\\s+)?(?:speaker|loudspeaker|speakerphone|handsfree)(?:\\s+(?:pe|par|on|khol kar|rakhna|daal do|dalo|karo))?)+$", RegexOption.IGNORE_CASE), "")
                        .trim()
                        .ifEmpty { name }

                    return if (withSpeaker) {
                        UserIntent(
                            type = IntentType.COMMUNICATION_CALL,
                            confidence = 0.95f,
                            parameters = mapOf("name" to cleanTargetName, "speaker" to "true"),
                            rawUtterance = trimmed,
                            matchedTarget = "call_speaker:$cleanTargetName"
                        )
                    } else {
                        UserIntent(
                            type = IntentType.COMMUNICATION_CALL,
                            confidence = 0.90f,
                            parameters = mapOf("name" to cleanTargetName),
                            rawUtterance = trimmed,
                            matchedTarget = "call:$cleanTargetName"
                        )
                    }
                }
            }
        }

        // WhatsApp Business Message
        val isBusinessWa = lower.contains("whatsapp business") || lower.contains("business whatsapp") ||
                lower.contains("whatsapp b ") || lower.contains("w4b") ||
                (hasWord(tokens, "business") && hasWord(tokens, "whatsapp"))
        if (isBusinessWa) {
            val waMsg = extractMessagePayload(lower, "whatsapp business")
                ?: extractMessagePayload(lower, "business whatsapp")
                ?: extractMessagePayload(lower, "whatsapp")
            if (waMsg != null) {
                return UserIntent(
                    type = IntentType.COMMUNICATION_WHATSAPP_BUSINESS_MSG,
                    confidence = 0.95f,
                    parameters = mapOf("name" to waMsg.first, "message" to waMsg.second),
                    rawUtterance = trimmed,
                    matchedTarget = "whatsapp_business:${waMsg.first}:${waMsg.second}"
                )
            }
        }

        // WhatsApp Message
        if (hasWord(tokens, "whatsapp")) {
            val waMsg = extractMessagePayload(lower, "whatsapp")
            if (waMsg != null) {
                return UserIntent(
                    type = IntentType.COMMUNICATION_WHATSAPP_MSG,
                    confidence = 0.90f,
                    parameters = mapOf("name" to waMsg.first, "message" to waMsg.second),
                    rawUtterance = trimmed,
                    matchedTarget = "whatsapp:${waMsg.first}:${waMsg.second}"
                )
            }
        }

        // SMS Message
        if (hasAnyWord(tokens, listOf("sms", "message", "text"))) {
            val smsMsg = extractMessagePayload(lower, "sms") ?: extractMessagePayload(lower, "message")
            if (smsMsg != null) {
                return UserIntent(
                    type = IntentType.COMMUNICATION_SMS,
                    confidence = 0.90f,
                    parameters = mapOf("name" to smsMsg.first, "message" to smsMsg.second),
                    rawUtterance = trimmed,
                    matchedTarget = "sms:${smsMsg.first}:${smsMsg.second}"
                )
            }
        }

        // Emergency SOS
        if (containsAnyWord(tokens, listOf("sos", "bachao")) || isExactOrCommand(lower, listOf("emergency", "emergency help", "send sos"))) {
            return UserIntent(IntentType.EMERGENCY_SOS, 0.95f, rawUtterance = trimmed, matchedTarget = "emergency_sos")
        }

        // ── 6. MEDIA PLAYBACK (SPOTIFY & YOUTUBE) ─────────────────────
        // Music Pause / Stop
        if (isExactOrCommand(lower, listOf("gaana roko", "music roko", "stop music", "pause music", "music pause", "gaana band karo", "song pause", "pause gaana"))) {
            return UserIntent(IntentType.MEDIA_PAUSE, 0.95f, rawUtterance = trimmed, matchedTarget = "spotify_pause")
        }
        if (isExactOrCommand(lower, listOf("next song", "agla gaana", "next track", "next music", "song change karo"))) {
            return UserIntent(IntentType.MEDIA_NEXT, 0.95f, rawUtterance = trimmed, matchedTarget = "spotify_next")
        }
        if (isExactOrCommand(lower, listOf("previous song", "pichla gaana", "prev track", "previous track"))) {
            return UserIntent(IntentType.MEDIA_PREVIOUS, 0.95f, rawUtterance = trimmed, matchedTarget = "spotify_previous")
        }

        // YouTube Play / Search
        if (hasWord(tokens, "youtube") || hasWord(tokens, "yt")) {
            val isPlay = containsAnyWord(tokens, listOf("chalao", "bajao", "play", "search", "dikhao")) || lower.contains("pe ") || lower.contains("par ")
            if (isPlay && !isExactOrCommand(lower, listOf("youtube kholo", "open youtube", "launch youtube"))) {
                val query = extractMediaSearchQuery(lower, listOf("youtube pe chalao", "youtube par chalao", "youtube pe", "youtube par", "youtube search", "youtube play", "youtube"))
                if (query.isNotEmpty()) {
                    return UserIntent(
                        type = IntentType.MEDIA_PLAY,
                        confidence = 0.92f,
                        parameters = mapOf("platform" to "youtube", "query" to query),
                        rawUtterance = trimmed,
                        matchedTarget = "youtube:$query"
                    )
                }
            }
        }

        // Spotify Play
        if (hasAnyWord(tokens, listOf("spotify", "gaana", "song", "music", "playlist", "gaane"))) {
            val isPlay = containsAnyWord(tokens, listOf("chalao", "bajao", "play", "search", "sunao")) || lower.contains("ke gaane")
            if (isPlay && !isExactOrCommand(lower, listOf("spotify kholo", "open spotify", "launch spotify"))) {
                val query = extractMediaSearchQuery(lower, listOf("spotify pe chalao", "spotify par chalao", "spotify pe", "spotify par", "play on spotify", "play", "spotify", "gaana chalao", "gaana bajao", "ke gaane chalao", "ke gaane", "chalao", "bajao", "sunao"))
                if (query.isNotEmpty()) {
                    return UserIntent(
                        type = IntentType.MEDIA_PLAY,
                        confidence = 0.92f,
                        parameters = mapOf("platform" to "spotify", "query" to query),
                        rawUtterance = trimmed,
                        matchedTarget = "spotify_play:$query"
                    )
                }
            }
        }

        // ── 7. APP LAUNCHING (OPEN APP) ───────────────────────────────
        val openAppIntent = extractAppOpenIntent(lower, trimmed, tokens)
        if (openAppIntent != null) {
            return openAppIntent
        }

        // ── 8. CONTEXTUAL FOLLOW-UP PRONOUNS & VERBS ──────────────────
        // e.g., "ab next karo", "agla chalao", "next", "aur aage", "waha le chalo"
        if (isContextualFollowUpPhrase(lower, tokens)) {
            return UserIntent(
                type = IntentType.CONTEXTUAL_FOLLOW_UP,
                confidence = 0.70f,
                parameters = mapOf("raw" to trimmed),
                rawUtterance = trimmed
            )
        }

        // ── 9. RAPIDO RIDE BOOKING (BIKE, AUTO, CAB) ───────────────────
        val rapidoIntent = extractRapidoIntent(lower, trimmed, tokens)
        if (rapidoIntent != null) {
            return rapidoIntent
        }

        // ── 9.1 MAPS NAVIGATION, DIRECTIONS & LOCATION SWITCHING ────────
        val mapsNavIntent = extractMapsNavIntent(lower, trimmed, tokens)
        if (mapsNavIntent != null) {
            return mapsNavIntent
        }

        // ── 9.2 AMAZON SHOPPING & SEARCH AUTOMATION ──────────────────────
        val amazonIntent = extractAmazonIntent(lower, trimmed, tokens)
        if (amazonIntent != null) {
            return amazonIntent
        }

        // ── 10. WEB SEARCH & WEATHER ────────────────────────────────────
        val searchIntent = extractWebSearchIntent(lower, trimmed, tokens)
        if (searchIntent != null) {
            return searchIntent
        }

        if (hasAnyWord(tokens, listOf("weather", "mausam", "temperature", "rain", "barish"))) {
            return UserIntent(IntentType.WEATHER_QUERY, 0.90f, rawUtterance = trimmed, matchedTarget = "get_weather")
        }

        // ── 11. DEFAULT / CONVERSATIONAL ──────────────────────────────
        return UserIntent(
            type = IntentType.CONVERSATIONAL_QA,
            confidence = 0.50f,
            rawUtterance = trimmed,
            fallbackToGemini = true
        )
    }

    fun extractWebSearchIntent(lower: String, raw: String, tokens: List<String>): UserIntent? {
        val searchKeywords = listOf("search", "google", "khojo", "dhundo", "dhoondo")
        if (!searchKeywords.any { lower.contains(it) }) return null

        // Avoid false positives like "open google", "google map", "google maps"
        if (lower.contains("google map") || lower.contains("google maps") || lower.startsWith("open google") || lower.startsWith("kholo google")) {
            return null
        }

        var query = lower.trim()

        // 1. Remove enclosing/prefix markers: "google pe", "google par", "chrome pe", "browser pe"
        val leadingRegexes = listOf(
            Regex("^(?:google pe search karo|google par search karo|google pe search kar do|google par search kar do|google pe search|google par search)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:google pe|google par|chrome pe|chrome par|browser pe|browser par)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:search on google for|search on google|search google for|google search for|google search)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:search karo|search kar do|search kijiye|search for|search)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:khojo|dhundo|dhoondo)\\s+", RegexOption.IGNORE_CASE)
        )
        for (r in leadingRegexes) {
            query = query.replace(r, "")
        }

        // 2. Remove trailing markers: "search karo", "search kare", "google pe search karo", "khojo", etc.
        val trailingRegexes = listOf(
            Regex("\\s+(?:google pe search karo|google par search karo|google pe search kare|google par search kare|google pe search kar do|google par search kar do|google pe search|google par search)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:google pe|google par|chrome pe|chrome par)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:search karo|search kare|search karein|search kar do|search kijiye|search kar|search kro|search kr do|search)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:khojo|dhundo|dhoondo)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:karo|kare|karein|kar do|kr do|kro|please)$", RegexOption.IGNORE_CASE)
        )
        for (r in trailingRegexes) {
            query = query.replace(r, "")
        }

        val cleanQuery = query.replace(Regex("[,!?.()]"), " ").replace(Regex("\\s+"), " ").trim()
        if (cleanQuery.length >= 2) {
            return UserIntent(
                type = IntentType.WEB_SEARCH,
                confidence = 0.95f,
                parameters = mapOf("query" to cleanQuery),
                rawUtterance = raw,
                matchedTarget = "search:$cleanQuery"
            )
        }
        return null
    }

    // ── Helper Utilities ─────────────────────────────────────────────

    fun tokenize(text: String): List<String> {
        return text.split(Regex("[^a-zA-Z0-9_\\-]+")).filter { it.isNotBlank() }
    }

    private fun hasWord(tokens: List<String>, word: String): Boolean = tokens.contains(word)
    private fun containsWord(tokens: List<String>, word: String): Boolean = tokens.contains(word)

    private fun hasAnyWord(tokens: List<String>, words: List<String>): Boolean = tokens.any { words.contains(it) }
    private fun containsAnyWord(tokens: List<String>, words: List<String>): Boolean = tokens.any { words.contains(it) }

    private fun containsAnyPhrase(text: String, phrases: List<String>): Boolean {
        return phrases.any { text.contains(it) }
    }

    private fun hasPhrase(text: String, phrase: String): Boolean {
        return text.contains(phrase)
    }

    private fun isExactOrCommand(text: String, options: List<String>): Boolean {
        return options.any { text == it || text == "$it karo" || text == "$it please" || text == "please $it" }
    }

    private fun hasScrollWords(tokens: List<String>): Boolean {
        return hasAnyWord(tokens, listOf("scroll", "reel", "reels", "shorts", "short"))
    }

    private fun isTimeQuery(tokens: List<String>, lower: String): Boolean {
        if (hasAnyWord(tokens, listOf("time", "samay", "baje"))) {
            return isExactOrCommand(lower, listOf("time kya hua", "what is the time", "what's the time", "time batao", "kitne baje hain", "current time", "time", "samay kya hua", "kitna baje hai"))
        }
        return false
    }

    private fun isDateQuery(tokens: List<String>, lower: String): Boolean {
        if (hasAnyWord(tokens, listOf("date", "taarikh", "tarikh"))) {
            return isExactOrCommand(lower, listOf("date kya hai", "what is today's date", "what's the date", "aaj ki date", "aaj konsi date hai", "date batao", "date", "tarikh kya hai", "aaj ki tarikh"))
        }
        return false
    }

    private fun isDayQuery(tokens: List<String>, lower: String): Boolean {
        if (hasAnyWord(tokens, listOf("day", "din"))) {
            return isExactOrCommand(lower, listOf("aaj kaun sa din hai", "aaj konsa din hai", "what day is today", "what day is it", "aaj ka din", "day kya hai", "konsa din hai"))
        }
        return false
    }

    private fun isBatteryQuery(tokens: List<String>, lower: String): Boolean {
        if (hasWord(tokens, "battery") || hasWord(tokens, "charging")) {
            return containsAnyPhrase(lower, listOf("battery kitni hai", "check battery", "battery percentage", "what's my battery", "battery batao", "battery", "battery level", "charge kitna hai"))
        }
        return false
    }

    private fun isContextualFollowUpPhrase(lower: String, tokens: List<String>): Boolean {
        val exactFollowUps = setOf("next", "next karo", "ab next", "ab next karo", "agla", "agla chalao", "aur aage", "next wala", "second wala", "pehla wala", "aur batao", "previous", "pichla")
        if (exactFollowUps.contains(lower)) return true
        if (tokens.size <= 3 && (tokens.firstOrNull() == "ab" || tokens.firstOrNull() == "and" || tokens.firstOrNull() == "aur")) {
            return true
        }
        return false
    }

    private fun extractRecipientName(lower: String, prefixes: List<String>): String {
        // Hinglish "Rahul ko call karo" or "Amit ko nahi Rahul ko call karo" -> extract "Rahul"
        if (lower.contains(" ko ")) {
            val beforeKo = lower.substringBeforeLast(" ko ").trim()
            val cleanName = beforeKo
                .replace(Regex("^(?:(?:hey|hello|hi|max|ok|okay|ab|abhi|nahi|no|instead|rather|please|can you|could you|ek kaam karo|sun|suno|bhai|yaar|boss|toh|aur|fir|phir)\\s+)+"), "")
                .trim()
            if (cleanName.isNotEmpty() && !isNonContactTarget(cleanName)) {
                return cleanName
            }
        }

        var temp = lower
        for (prefix in prefixes.sortedByDescending { it.length }) {
            if (temp.contains(prefix)) {
                temp = temp.substringAfter(prefix).trim()
                break
            }
        }
        temp = temp.replace(Regex("(?:\\s+(?:ko|call|lagao|milao|karo|please|dijiye))+$"), "").trim()
        return if (!isNonContactTarget(temp)) temp else ""
    }

    private fun extractMessagePayload(lower: String, channel: String): Pair<String, String>? {
        // Format 1: "Rahul Sharma ko WhatsApp karo main aa raha hoon" / "Papa ko WhatsApp pe karo..."
        val match1 = Regex("(?:^|\\s*)([\\p{L}0-9\\s]{1,35}?)\\s+ko\\s+$channel\\s*(?:pe|par|mein|me)?\\s*(?:message|msg|karo|bhejo|likho|send)?\\s+(.*)").find(lower)
        if (match1 != null) {
            val name = match1.groupValues[1].trim()
            val rawMsg = match1.groupValues[2].trim()
            val msg = cleanExtractedMessage(rawMsg)
            if (name.isNotEmpty() && msg.isNotEmpty() && !isNonContactTarget(name) && !msg.equals(name, ignoreCase = true)) {
                return Pair(name, msg)
            }
        }

        // Format 2: "WhatsApp pe Rahul Sharma ko message karo main aa raha hoon" / "WhatsApp Business par Rahul ko msg bhejo..."
        val match2 = Regex("$channel\\s*(?:pe|par|mein|me)?\\s+([\\p{L}0-9\\s]{1,35}?)\\s+ko\\s*(?:message|msg|karo|bhejo|likho|send)?\\s+(.*)").find(lower)
        if (match2 != null) {
            val name = match2.groupValues[1].trim()
            val rawMsg = match2.groupValues[2].trim()
            val msg = cleanExtractedMessage(rawMsg)
            if (name.isNotEmpty() && msg.isNotEmpty() && !isNonContactTarget(name) && !msg.equals(name, ignoreCase = true)) {
                return Pair(name, msg)
            }
        }

        // Format 3: "send WhatsApp to Rahul that I am coming"
        val match3 = Regex("(?:send\\s+)?$channel(?:\\s+message)?(?:\\s+to)?\\s+([\\p{L}0-9\\s]{1,35}?)\\s+(?:that|message|msg|karo|bhejo|saying)?\\s+(.*)").find(lower)
        if (match3 != null) {
            val name = match3.groupValues[1].trim()
            val rawMsg = match3.groupValues[2].trim()
            val msg = cleanExtractedMessage(rawMsg)
            if (name.isNotEmpty() && msg.isNotEmpty() && !isNonContactTarget(name) && !msg.equals(name, ignoreCase = true)) {
                return Pair(name, msg)
            }
        }

        // Format 4: Direct message WITHOUT contact name: "WhatsApp par message karo hello", "WhatsApp message bhejo hello"
        val match4 = Regex("(?:^|.*\\s+)$channel\\s*(?:pe|par|mein|me)?\\s*(?:par\\s+)?(?:message|msg|text)?\\s*(?:karo|bhejo|likho|send|bolo)?\\s+(.*)").find(lower)
        if (match4 != null) {
            val rawMsg = match4.groupValues[1].trim()
            val msg = cleanExtractedMessage(rawMsg)
            if (msg.isNotEmpty()) {
                return Pair("", msg)
            }
        }

        return null
    }

    private fun cleanExtractedMessage(raw: String): String {
        var msg = raw.trim()
        val removePrefixes = listOf(
            "message karo ", "message bhejo ", "msg karo ", "msg bhejo ",
            "karo ki ", "bhejo ki ", "bolo ki ", "karo ", "bhejo ", "send karo ",
            "likho ", "ki ", "that ", "bolo "
        )
        for (prefix in removePrefixes) {
            if (msg.startsWith(prefix, ignoreCase = true)) {
                msg = msg.substring(prefix.length).trim()
            }
        }
        return msg
    }

    private fun extractMediaSearchQuery(lower: String, prefixes: List<String>): String {
        var temp = lower
        for (prefix in prefixes.sortedByDescending { it.length }) {
            if (temp.contains(prefix)) {
                temp = temp.replace(prefix, "").trim()
            }
        }
        temp = temp
            .replace(Regex("(?:\\s+(?:karo|chalao|bajao|please|play|song|gaana|gaane|lagao))+$"), "")
            .replace(Regex("^(?:play|chalao|bajao|sunao)\\s+"), "")
            .trim()
        return temp
    }

    private fun extractAppOpenIntent(lower: String, raw: String, tokens: List<String>): UserIntent? {
        val openKeywords = listOf("open ", "launch ", "kholo ", "chalao ")
        for (prefix in openKeywords) {
            if (lower.startsWith(prefix) && lower.length > prefix.length + 1) {
                val appTarget = raw.substring(prefix.length).trim()
                    .replace(Regex("(?:\\s+(?:app|karo|please|khol do|dijiye))+$", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (isSafeAppTarget(appTarget)) {
                    return UserIntent(
                        type = IntentType.APP_OPEN,
                        confidence = 0.92f,
                        parameters = mapOf("appName" to appTarget),
                        rawUtterance = raw,
                        matchedTarget = "open_app:$appTarget"
                    )
                }
            }
        }

        if (lower.endsWith(" kholo") || lower.endsWith(" open karo") || lower.endsWith(" launch karo")) {
            val appTarget = raw
                .replace(Regex("(?:\\s+(?:kholo|open karo|launch karo|app kholo))+$", RegexOption.IGNORE_CASE), "")
                .trim()
            if (isSafeAppTarget(appTarget)) {
                return UserIntent(
                    type = IntentType.APP_OPEN,
                    confidence = 0.92f,
                    parameters = mapOf("appName" to appTarget),
                    rawUtterance = raw,
                    matchedTarget = "open_app:$appTarget"
                )
            }
        }
        return null
    }

    private fun isSafeAppTarget(target: String): Boolean {
        val lower = target.lowercase().trim()
        val nonApps = setOf(
            "wifi", "bluetooth", "hotspot", "airplane", "flashlight", "torch", "batti",
            "internet", "data", "volume", "brightness", "screen", "camera", "photo",
            "selfie", "music", "song", "gaana", "video", "calling", "call", "sms",
            "message", "home", "home screen", "desktop", "time", "date", "battery"
        )
        return lower.length in 2..30 && !nonApps.contains(lower) && !lower.contains(" ")
    }

    private fun isNonContactTarget(target: String): Boolean {
        val lower = target.lowercase().trim()
        val nonContacts = setOf(
            "wifi", "bluetooth", "hotspot", "torch", "flashlight", "camera", "screen",
            "volume", "brightness", "home", "settings", "music", "song", "video", "app",
            "lagao", "milao", "karo", "dijiye", "isko", "usko", "ise", "usse", "him", "her", "unhe"
        )
        return nonContacts.contains(lower)
    }

    fun extractMapsNavIntent(lower: String, raw: String, tokens: List<String>): UserIntent? {
        if (lower.contains("rapido") || lower.contains("रेपिडो") || lower.contains("रैपिडो") ||
            lower.contains("uber") || lower.contains("ola") || lower.contains("auto book") ||
            lower.contains("bike book") || lower.contains("cab book") || lower.contains("ride book") ||
            lower.contains("book auto") || lower.contains("book bike") || lower.contains("book cab") || lower.contains("book ride")
        ) {
            return null
        }

        val navKeywords = listOf(
            "rasta", "raasta", "direction", "directions", "route", "navigation", "navigate",
            "le chalo", "le chal", "kaise jaye", "kaise jayein", "kaise jaun", "kaise jana hai",
            "jana hai", "jaana hai", "map", "maps", "location"
        )
        val hasNavCue = navKeywords.any { lower.contains(it) }

        val changePhrases = listOf(
            "kisi aur place", "kisi or place", "kisi aur jagah", "kisi or jagah",
            "dusri jagah", "doosri jagah", "dusre place", "doosre place",
            "change karke", "change kar ke", "change karo", "change kar do", "change location",
            "badal karke", "badal kar ke", "badal ke", "badal do",
            "nahi ab", "nahi wahan nahi", "nahi waha nahi", "wahan nahi", "waha nahi"
        )
        val isExplicitChange = changePhrases.any { lower.contains(it) } ||
                (lower.startsWith("nahi ") && hasNavCue) ||
                (lower.startsWith("ab ") && hasNavCue) ||
                (lower.startsWith("change ") && (hasNavCue || tokens.size <= 5))

        if (!hasNavCue && !isExplicitChange) {
            return null
        }

        var dest = lower.trim()

        // 1. Remove leading command markers (from start only using ^)
        val leadingRegexes = listOf(
            Regex("^(?:kisi (?:aur|or) (?:place|jagah) (?:ka karna hai|ka|ki)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:(?:dusri|doosri|dusre|doosre) (?:place|jagah) (?:ka karna hai|ka|ki)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:location change (?:karke|kar ke|karo|kar do)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:change (?:karke|kar ke|karo|kar do|location to|place to|destination to|to)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:badal (?:karke|kar ke|ke|do)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:nahi ab|nahi wahan nahi|nahi waha nahi|wahan nahi|waha nahi|nahi|ab)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:google maps?|maps?) (?:pe|par)? (?:open karke|open kar ke|khol ke|kholo)?\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:navigate to|directions? to|route to|take me to|show directions? to|show route to|show way to)\\s+", RegexOption.IGNORE_CASE)
        )
        for (r in leadingRegexes) {
            dest = dest.replace(r, "")
        }

        // 2. Remove trailing command markers (from end only using $)
        val trailingRegexes = listOf(
            Regex("\\s+(?:google maps?|maps?)\\s*(?:pe|par)?\\s*(?:open karke|open kar ke|khol ke)?\\s*(?:direction|directions|rasta|raasta|route|location)?\\s*(?:batao|dikhao|kholo|chahiye|dekhna hai)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ki location|ka location|location)\\s*(?:google maps?|maps?)?\\s*(?:pe|par)?\\s*(?:open karke|open kar ke|khol ke)?\\s*(?:direction|directions|rasta|raasta)?\\s*(?:batao|dikhao)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka|ki|ke)?\\s*(?:rasta|raasta|direction|directions|route|location|navigation)\\s*(?:batao|dikhao|kholo|chahiye|dekhna hai|karo|kar do)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:le chalo|le chal|jana hai|jaana hai|kaise jaye|kaise jayein|kaise jaun|kaise jaate hain|chalo|chal)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka dikhao|ka batao|ka karo|ka kar do|dikhao|batao|kholo|open karo|please|karo|kar do)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka|ki|ke)$", RegexOption.IGNORE_CASE)
        )
        for (r in trailingRegexes) {
            dest = dest.replace(r, "")
        }

        val cleaned = dest.replace(Regex("[,!?.()]"), " ").replace(Regex("\\s+"), " ").trim()

        if (cleaned.length >= 2) {
            val formattedPlace = cleaned.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
            return UserIntent(
                type = IntentType.MAPS_NAV,
                confidence = 0.95f,
                parameters = mapOf(
                    "destination" to formattedPlace,
                    "place" to formattedPlace,
                    "isChange" to isExplicitChange
                ),
                rawUtterance = raw,
                matchedTarget = "maps_nav:$formattedPlace"
            )
        }

        // If user explicitly asked to change location/place but did not name the place yet
        if (isExplicitChange) {
            return UserIntent(
                type = IntentType.MAPS_NAV,
                confidence = 0.85f,
                parameters = mapOf("isChange" to true),
                requiresClarification = true,
                clarificationPrompt = "Aapko kahan jana hai Boss? Nayi jagah ka naam batayein!",
                rawUtterance = raw
            )
        }

        return null
    }

    fun extractRapidoIntent(lower: String, raw: String, tokens: List<String>): UserIntent? {
        val hasRapido = lower.contains("rapido") || lower.contains("रेपिडो") || lower.contains("रैपिडो")
        val isRideBooking = lower.contains("ride book") || lower.contains("auto book") || lower.contains("bike book") || lower.contains("cab book") ||
                lower.contains("book auto") || lower.contains("book bike") || lower.contains("book cab") || lower.contains("book ride") ||
                (hasRapido && (
                    lower.contains("book") || lower.contains("chahiye") || lower.contains("jana hai") ||
                    lower.contains("jaana hai") || lower.contains("le chalo") || lower.contains("bulao") ||
                    lower.contains("mangwa") || lower.contains("kar do") || lower.contains("kardo") ||
                    lower.contains("karo") || lower.contains("auto") || lower.contains("bike") ||
                    lower.contains("cab") || lower.contains("ride")
                ))

        if (!hasRapido && !isRideBooking) return null

        val vehicle = RapidoManager.parseVehicleType(lower)
        val destination = RapidoManager.cleanDestination(raw)

        val target = if (destination.isNotBlank() && !destination.equals("rapido", ignoreCase = true)) {
            "rapido_book:$destination:${vehicle.label.lowercase()}"
        } else {
            "rapido_book::${vehicle.label.lowercase()}"
        }

        return UserIntent(
            type = IntentType.RAPIDO_BOOK_RIDE,
            confidence = 0.95f,
            parameters = mapOf(
                "destination" to destination,
                "vehicle" to vehicle.label.lowercase(),
                "vehicleLabel" to vehicle.label
            ),
            rawUtterance = raw,
            matchedTarget = target
        )
    }

    fun extractAmazonIntent(lower: String, raw: String, tokens: List<String>): UserIntent? {
        val hasAmazon = lower.contains("amazon") || lower.contains("अमेज़न") || lower.contains("अमेजन")
        if (!hasAmazon) return null

        // Check for Amazon follow-up actions
        when {
            lower.contains("next") || lower.contains("dusra") || lower.contains("agla") -> {
                return UserIntent(
                    type = IntentType.AMAZON_ACTION,
                    confidence = 0.95f,
                    parameters = mapOf("action" to "next"),
                    rawUtterance = raw,
                    matchedTarget = "amazon_next"
                )
            }
            lower.contains("prev") || lower.contains("pichla") -> {
                return UserIntent(
                    type = IntentType.AMAZON_ACTION,
                    confidence = 0.95f,
                    parameters = mapOf("action" to "prev"),
                    rawUtterance = raw,
                    matchedTarget = "amazon_prev"
                )
            }
            lower.contains("cart") || lower.contains("add to cart") -> {
                return UserIntent(
                    type = IntentType.AMAZON_ACTION,
                    confidence = 0.95f,
                    parameters = mapOf("action" to "cart"),
                    rawUtterance = raw,
                    matchedTarget = "amazon_cart"
                )
            }
            lower.contains("order") || lower.contains("buy") || lower.contains("kharido") || lower.contains("kharidna") -> {
                return UserIntent(
                    type = IntentType.AMAZON_ACTION,
                    confidence = 0.95f,
                    parameters = mapOf("action" to "order"),
                    rawUtterance = raw,
                    matchedTarget = "amazon_order"
                )
            }
            lower.contains("detail") || lower.contains("open") || lower.contains("kholo") -> {
                return UserIntent(
                    type = IntentType.AMAZON_ACTION,
                    confidence = 0.95f,
                    parameters = mapOf("action" to "detail"),
                    rawUtterance = raw,
                    matchedTarget = "amazon_detail"
                )
            }
        }

        val query = AmazonManager.cleanSearchQuery(raw)
        val cleanTarget = if (query.isNotBlank() && !query.equals("amazon", ignoreCase = true)) {
            "amazon_search:$query"
        } else {
            "amazon_search:"
        }

        return UserIntent(
            type = IntentType.AMAZON_SEARCH,
            confidence = 0.95f,
            parameters = mapOf("query" to query),
            rawUtterance = raw,
            matchedTarget = cleanTarget
        )
    }
}
