package com.max.assistant

import android.util.Log
import com.max.assistant.entity.EntityDisambiguationStore
import com.max.assistant.entity.HybridMatcher

/**
 * ═══════════════════════════════════════════════════════════════════════
 * FAST INTENT ROUTER — DETERMINISTIC LOCAL PATH (STRUCTURED)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Bypasses cloud LLM round trips for deterministic on-device commands
 * using structured [IntentClassifier] and [ContextualIntentResolver].
 *
 * Latency: < 5ms intent matching -> Immediate execution in ToolHandler.
 * High Confidence only: Falls back cleanly to Gemini Live for conversational queries.
 */
object FastIntentRouter {
    private const val TAG = "FastIntentRouter"

    data class RouteResult(
        val matched: Boolean,
        val toolTag: String? = null,
        val cleanToolName: String? = null,
        val fastAckText: String? = null,
        val isLocalOnly: Boolean = true,
        val intent: UserIntent? = null
    )

    private val UNMATCHED = RouteResult(matched = false)

    /**
     * Attempts to classify a user utterance into a deterministic local tool command.
     */
    fun matchFastIntent(speech: String, callName: String = "Boss"): RouteResult {
        val trimmed = speech.trim()
        if (trimmed.isEmpty() || trimmed.length < 2) return UNMATCHED

        // Follow-up disambiguation routing: resolve against preserved candidates before any fresh intent/search
        val pending = EntityDisambiguationStore.getActiveState()
        if (pending != null) {
            val isFollowUp = HybridMatcher.isCancelUtterance(trimmed) ||
                HybridMatcher.parseOrdinalIndex(trimmed, pending.candidates.size) != null ||
                EntityDisambiguationStore.matchesPendingCandidate(trimmed) ||
                HybridMatcher.stripNegationPrefix(trimmed).first
            if (isFollowUp) {
                val target = "select_contact:$trimmed"
                Log.i(TAG, "⚡ [PENDING_DISAMBIG_ROUTE] routing '$trimmed' -> '$target'")
                return RouteResult(
                    matched = true,
                    toolTag = "[TOOL:$target]",
                    cleanToolName = target,
                    fastAckText = "",
                    isLocalOnly = true,
                    intent = UserIntent(
                        type = IntentType.COMMUNICATION_CALL,
                        confidence = 0.96f,
                        rawUtterance = trimmed,
                        matchedTarget = target
                    )
                )
            }
        }

        val initialIntent = IntentClassifier.classify(trimmed)
        val resolvedIntent = ContextualIntentResolver.resolve(initialIntent)

        // If intent has low confidence or requires Gemini, skip fast router
        if (resolvedIntent.fallbackToGemini || resolvedIntent.confidenceLevel == ConfidenceLevel.LOW || resolvedIntent.requiresClarification) {
            return UNMATCHED
        }

        val target = resolvedIntent.matchedTarget
        if (target != null && resolvedIntent.confidenceLevel == ConfidenceLevel.HIGH) {
            val ack = buildFastAckText(resolvedIntent, callName)
            val toolTag = "[TOOL:$target]"
            Log.i(TAG, "⚡ [FAST_ROUTE_MATCHED] type=${resolvedIntent.type} target='$target' conf=${resolvedIntent.confidence}")
            return RouteResult(
                matched = true,
                toolTag = toolTag,
                cleanToolName = target,
                fastAckText = ack,
                isLocalOnly = isLocalExecutionSafe(resolvedIntent.type),
                intent = resolvedIntent
            )
        }

        return UNMATCHED
    }

    private fun buildFastAckText(intent: UserIntent, callName: String = "Boss"): String {
        val nick = callName.trim().ifBlank { "Boss" }
        return when (intent.type) {
            IntentType.DEVICE_FLASHLIGHT_ON -> "Flashlight on kar rahi hoon..."
            IntentType.DEVICE_FLASHLIGHT_OFF -> "Flashlight off kar rahi hoon..."
            IntentType.DEVICE_FLASHLIGHT_TOGGLE -> "Flashlight toggle kar rahi hoon..."
            IntentType.DEVICE_VOLUME_SET -> "Volume set kar rahi hoon..."
            IntentType.DEVICE_VOLUME_UP -> "Volume badha rahi hoon..."
            IntentType.DEVICE_VOLUME_DOWN -> "Volume kam kar rahi hoon..."
            IntentType.DEVICE_VOLUME_MAX -> "Volume full kar rahi hoon..."
            IntentType.DEVICE_VOLUME_MUTE -> "Mute kar rahi hoon..."
            IntentType.DEVICE_VOLUME_UNMUTE -> "Unmute kar rahi hoon..."
            IntentType.DEVICE_BRIGHTNESS_SET -> "Brightness set kar rahi hoon..."
            IntentType.DEVICE_BRIGHTNESS_UP -> "Brightness badha rahi hoon..."
            IntentType.DEVICE_BRIGHTNESS_DOWN -> "Brightness kam kar rahi hoon..."
            IntentType.DEVICE_BRIGHTNESS_MAX -> "Full brightness kar rahi hoon..."
            IntentType.SYSTEM_GET_TIME -> "Time check kar rahi hoon..."
            IntentType.SYSTEM_GET_DATE -> "Date check kar rahi hoon..."
            IntentType.SYSTEM_GET_DAY -> "Day check kar rahi hoon..."
            IntentType.SYSTEM_GET_BATTERY -> "Battery check kar rahi hoon..."
            IntentType.APP_OPEN -> {
                val app = intent.parameters["appName"]?.toString() ?: "App"
                "$app khol rahi hoon..."
            }
            IntentType.MEDIA_PAUSE -> "Music pause kar rahi hoon..."
            IntentType.MEDIA_NEXT -> "Agla gaana chala rahi hoon..."
            IntentType.MEDIA_PREVIOUS -> "Pichla gaana chala rahi hoon..."
            IntentType.DEVICE_TOUCH_GUARD_ON -> "Touch guard on kar rahi hoon..."
            IntentType.DEVICE_TOUCH_GUARD_OFF -> "Touch guard off kar rahi hoon..."
            IntentType.DEVICE_DRIVING_MODE_ON -> "Driving mode on kar rahi hoon..."
            IntentType.DEVICE_DRIVING_MODE_OFF -> "Driving mode off kar rahi hoon..."
            IntentType.DEVICE_FIND_MY_DEVICE_ON -> "Find my device mode on kar rahi hoon..."
            IntentType.DEVICE_FIND_MY_DEVICE_OFF -> "Find my device mode off kar rahi hoon..."
            IntentType.GO_HOME -> when (intent.matchedTarget) {
                "open_notifications" -> "Notification panel khol rahi hoon..."
                "quick_settings" -> "Quick Settings khol rahi hoon..."
                "clear_recent_apps" -> "Recent apps clear kar rahi hoon..."
                "go_back" -> "Back kar rahi hoon..."
                else -> "Home screen khol rahi hoon..."
            }
            IntentType.SCROLL_STOP -> "Scroll rok rahi hoon..."
            IntentType.SCROLL_ACTION -> {
                val count = (intent.parameters["count"] as? Int) ?: 1
                if (count > 1) "$count baar scroll kar rahi hoon..." else "Scroll kar rahi hoon..."
            }
            IntentType.STOP_SCREEN_MONITOR -> "Screen monitor band kar rahi hoon..."
            IntentType.STOP_CAMERA_WATCH -> "Camera observation band kar rahi hoon..."
            IntentType.CALL_ACCEPT -> "Call utha kar speaker on kar rahi hoon..."
            IntentType.CALL_REJECT -> "Call cut kar rahi hoon..."
            IntentType.SPEAKER_ON -> "Speaker on kar rahi hoon..."
            IntentType.SPEAKER_OFF -> "Speaker band kar rahi hoon..."
            IntentType.COMMUNICATION_CALL -> {
                val name = intent.parameters["name"]?.toString() ?: ""
                val isSpeaker = intent.parameters["speaker"] == "true" || intent.matchedTarget?.startsWith("call_speaker") == true
                if (isSpeaker) {
                    if (name.isNotBlank()) "$name ko speaker par call laga rahi hoon..." else "Speaker par call laga rahi hoon..."
                } else {
                    if (name.isNotBlank()) "$name ko call laga rahi hoon..." else "Call laga rahi hoon..."
                }
            }
            IntentType.COMMUNICATION_WHATSAPP_MSG -> {
                val name = intent.parameters["name"]?.toString() ?: ""
                if (name.isNotBlank()) "$name ko WhatsApp par message bhej rahi hoon..." else "WhatsApp par message bhej rahi hoon..."
            }
            IntentType.COMMUNICATION_WHATSAPP_BUSINESS_MSG -> {
                val name = intent.parameters["name"]?.toString() ?: ""
                if (name.isNotBlank()) "$name ko WhatsApp Business par message bhej rahi hoon..." else "WhatsApp Business par message bhej rahi hoon..."
            }
            IntentType.MAPS_NAV -> {
                val place = intent.parameters["place"]?.toString() ?: intent.parameters["destination"]?.toString() ?: ""
                val isChange = intent.parameters["isChange"] == true
                if (isChange) {
                    if (place.isNotBlank()) "Location change karke $place ke directions khol rahi hoon..." else "Nayi location ka rasta laga rahi hoon..."
                } else {
                    if (place.isNotBlank()) "$place ke directions Google Maps par khol rahi hoon..." else "Google Maps par rasta laga rahi hoon..."
                }
            }
            IntentType.WEB_SEARCH -> {
                val q = intent.parameters["query"]?.toString() ?: ""
                if (q.isNotBlank()) "Google pe '$q' search kar rahi hoon..." else "Google search kar rahi hoon..."
            }
            IntentType.RAPIDO_BOOK_RIDE -> {
                val dest = intent.parameters["destination"]?.toString() ?: ""
                val veh = intent.parameters["vehicleLabel"]?.toString() ?: "ride"
                if (dest.isNotBlank()) "Rapido par $dest ke liye $veh book kar rahi hoon $nick..." else "Rapido par ride book kar rahi hoon $nick..."
            }
            IntentType.AMAZON_SEARCH -> {
                val q = intent.parameters["query"]?.toString() ?: ""
                if (q.isNotBlank()) "Amazon par '$q' search kar rahi hoon $nick..." else "Amazon open karke search kar rahi hoon $nick..."
            }
            IntentType.AMAZON_ACTION -> {
                val act = intent.parameters["action"]?.toString() ?: ""
                when (act) {
                    "order", "buy" -> "Amazon par Buy Now execute kar rahi hoon $nick..."
                    "cart" -> "Cart mein add kar rahi hoon $nick..."
                    "next" -> "Agla product dikha rahi hoon $nick..."
                    "prev" -> "Pichla product dikha rahi hoon $nick..."
                    "detail" -> "Product details check kar rahi hoon $nick..."
                    else -> "Amazon par dekh rahi hoon $nick..."
                }
            }
            IntentType.INTERPRETER_ON -> {
                val l1 = intent.parameters["lang1"]?.toString() ?: "Hindi"
                val l2 = intent.parameters["lang2"]?.toString() ?: "English"
                "$l1 aur $l2 interpreter mode on kar rahi hoon $nick..."
            }
            IntentType.INTERPRETER_OFF -> "Interpreter mode band kar rahi hoon $nick..."
            else -> "Ji $nick..."
        }
    }

    private fun isLocalExecutionSafe(type: IntentType): Boolean {
        return when (type) {
            IntentType.DEVICE_FLASHLIGHT_ON, IntentType.DEVICE_FLASHLIGHT_OFF, IntentType.DEVICE_FLASHLIGHT_TOGGLE,
            IntentType.DEVICE_VOLUME_SET, IntentType.DEVICE_VOLUME_UP, IntentType.DEVICE_VOLUME_DOWN,
            IntentType.DEVICE_VOLUME_MAX, IntentType.DEVICE_VOLUME_MUTE, IntentType.DEVICE_VOLUME_UNMUTE,
            IntentType.DEVICE_BRIGHTNESS_SET, IntentType.DEVICE_BRIGHTNESS_UP, IntentType.DEVICE_BRIGHTNESS_DOWN,
            IntentType.DEVICE_BRIGHTNESS_MAX, IntentType.DEVICE_WIFI_ON, IntentType.DEVICE_WIFI_OFF,
            IntentType.DEVICE_BLUETOOTH_TOGGLE, IntentType.DEVICE_HOTSPOT_ON, IntentType.DEVICE_HOTSPOT_OFF,
            IntentType.DEVICE_DATA_ON, IntentType.DEVICE_DATA_OFF, IntentType.DEVICE_AIRPLANE_ON,
            IntentType.DEVICE_AIRPLANE_OFF, IntentType.DEVICE_SCREEN_LOCK, IntentType.DEVICE_TOUCH_GUARD_ON,
            IntentType.DEVICE_TOUCH_GUARD_OFF, IntentType.DEVICE_DRIVING_MODE_ON, IntentType.DEVICE_DRIVING_MODE_OFF,
            IntentType.DEVICE_FIND_MY_DEVICE_ON, IntentType.DEVICE_FIND_MY_DEVICE_OFF,
            IntentType.GO_HOME, IntentType.SYSTEM_GET_TIME, IntentType.SYSTEM_GET_DATE,
            IntentType.SYSTEM_GET_DAY, IntentType.SYSTEM_GET_BATTERY, IntentType.APP_OPEN,
            IntentType.MEDIA_PAUSE, IntentType.MEDIA_NEXT, IntentType.MEDIA_PREVIOUS,
            IntentType.SCROLL_ACTION, IntentType.SCROLL_STOP, IntentType.STOP_SCREEN_MONITOR,
            IntentType.STOP_CAMERA_WATCH, IntentType.CALL_ACCEPT, IntentType.CALL_REJECT,
            IntentType.SPEAKER_ON, IntentType.SPEAKER_OFF, IntentType.COMMUNICATION_CALL,
            IntentType.RAPIDO_BOOK_RIDE, IntentType.AMAZON_SEARCH, IntentType.AMAZON_ACTION,
            IntentType.INTERPRETER_ON, IntentType.INTERPRETER_OFF -> true
            // MAPS_NAV and WEB_SEARCH require Google Cloud STT to guarantee full address/city fidelity (zero dropped words)
            else -> false
        }
    }
}
