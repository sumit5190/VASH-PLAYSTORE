package com.max.assistant

import android.content.Context
import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * CONTEXTUAL INTENT RESOLVER — MULTI-TURN CONTEXT & DISAMBIGUATION
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Resolves context-dependent follow-up commands, pronouns, and medium-confidence
 * utterances using:
 * • Current user utterance
 * • Foreground active package name
 * • ActiveContextManager (recent objective & entity referents)
 * • TaskOrchestrator active task history
 */
object ContextualIntentResolver {
    private const val TAG = "ContextualIntentResolver"

    fun resolve(
        classifiedIntent: UserIntent,
        context: Context? = null
    ): UserIntent {
        // High confidence deterministic intents proceed directly without modification
        if (classifiedIntent.confidenceLevel == ConfidenceLevel.HIGH &&
            classifiedIntent.type != IntentType.CONTEXTUAL_FOLLOW_UP
        ) {
            return classifiedIntent
        }

        val foregroundPkg = try {
            MJAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString() ?: ""
        } catch (e: Exception) {
            ""
        }
        val recentObjective = ActiveContextManager.activeObjective.ifEmpty {
            ActiveContextManager.lastCompletedTaskObjective
        }.lowercase()

        val rawLower = classifiedIntent.rawUtterance.lowercase().trim()

        Log.d(TAG, "🔍 [RESOLVING_INTENT] type=${classifiedIntent.type} conf=${classifiedIntent.confidence} fg='$foregroundPkg' recentObj='$recentObjective' raw='$rawLower'")

        // ── 1. Resolve Contextual Follow-ups ("next", "ab next karo", "agla", "pichla") ──
        if (classifiedIntent.type == IntentType.CONTEXTUAL_FOLLOW_UP ||
            rawLower == "next" || rawLower == "ab next karo" || rawLower == "next karo" ||
            rawLower == "agla" || rawLower == "agla karo" || rawLower == "agla chalao"
        ) {
            val isSpotifyContext = foregroundPkg.contains("spotify") || recentObjective.contains("spotify") || recentObjective.contains("gaana") || recentObjective.contains("music")
            val isYouTubeContext = foregroundPkg.contains("youtube") || recentObjective.contains("youtube") || foregroundPkg.contains("yt")
            val isInstagramContext = foregroundPkg.contains("instagram") || recentObjective.contains("instagram") || recentObjective.contains("reel")
            val isAmazonContext = foregroundPkg.contains("amazon") || recentObjective.contains("amazon")

            return when {
                isAmazonContext -> {
                    Log.i(TAG, "📦 [CONTEXT_FUSION] Follow-up 'next' resolved to Amazon Next Product")
                    UserIntent(
                        type = IntentType.AMAZON_ACTION,
                        confidence = 0.95f,
                        parameters = mapOf("action" to "next"),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "amazon_next"
                    )
                }
                isSpotifyContext -> {
                    Log.i(TAG, "🎵 [CONTEXT_FUSION] Follow-up 'next' resolved to Spotify Next Track")
                    UserIntent(
                        type = IntentType.MEDIA_NEXT,
                        confidence = 0.90f,
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "spotify_next"
                    )
                }
                isYouTubeContext -> {
                    Log.i(TAG, "📺 [CONTEXT_FUSION] Follow-up 'next' resolved to YouTube Next / Scroll")
                    UserIntent(
                        type = IntentType.SCROLL_ACTION,
                        confidence = 0.90f,
                        parameters = mapOf("direction" to "NEXT", "mode" to "AUTO", "count" to 1),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "smart_scroll:next"
                    )
                }
                isInstagramContext -> {
                    Log.i(TAG, "📸 [CONTEXT_FUSION] Follow-up 'next' resolved to Instagram Next Reel / Feed")
                    UserIntent(
                        type = IntentType.SCROLL_ACTION,
                        confidence = 0.90f,
                        parameters = mapOf("direction" to "NEXT", "mode" to "AUTO", "count" to 1),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "smart_scroll:next"
                    )
                }
                else -> {
                    // Fallback to safe context scroll or ask clarification if completely ambiguous
                    if (foregroundPkg.isNotEmpty() && !foregroundPkg.contains("launcher") && !foregroundPkg.contains("home")) {
                        UserIntent(
                            type = IntentType.SCROLL_ACTION,
                            confidence = 0.85f,
                            parameters = mapOf("direction" to "NEXT", "mode" to "AUTO", "count" to 1),
                            rawUtterance = classifiedIntent.rawUtterance,
                            matchedTarget = "smart_scroll:next"
                        )
                    } else {
                        UserIntent(
                            type = IntentType.CLARIFICATION_REQUEST,
                            confidence = 0.40f,
                            requiresClarification = true,
                            clarificationPrompt = "Aap agla gaana chalana chahte hain ya screen scroll karna chahte hain?",
                            rawUtterance = classifiedIntent.rawUtterance
                        )
                    }
                }
            }
        }

        // ── 1.1 Handle Amazon Context Follow-ups ("order karo", "cart me dalo", "dusra dikhao", "pichla", "detail") ──
        val isAmazonForeground = foregroundPkg.contains("amazon") || recentObjective.contains("amazon")
        if (isAmazonForeground) {
            when {
                rawLower.contains("order") || rawLower.contains("buy") || rawLower.contains("kharid") || rawLower.contains("manga") -> {
                    return UserIntent(
                        type = IntentType.AMAZON_ACTION,
                        confidence = 0.95f,
                        parameters = mapOf("action" to "order"),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "amazon_order"
                    )
                }
                rawLower.contains("cart") || rawLower.contains("dalo") || rawLower.contains("daal") || rawLower.contains("add") -> {
                    return UserIntent(
                        type = IntentType.AMAZON_ACTION,
                        confidence = 0.95f,
                        parameters = mapOf("action" to "cart"),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "amazon_cart"
                    )
                }
                rawLower.contains("dusra") || rawLower.contains("agla") || rawLower.contains("next") -> {
                    return UserIntent(
                        type = IntentType.AMAZON_ACTION,
                        confidence = 0.95f,
                        parameters = mapOf("action" to "next"),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "amazon_next"
                    )
                }
                rawLower.contains("pichla") || rawLower.contains("prev") || rawLower.contains("back") -> {
                    return UserIntent(
                        type = IntentType.AMAZON_ACTION,
                        confidence = 0.95f,
                        parameters = mapOf("action" to "prev"),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "amazon_prev"
                    )
                }
                rawLower.contains("detail") || rawLower.contains("open") || rawLower.contains("kholo") || rawLower.contains("batao") -> {
                    return UserIntent(
                        type = IntentType.AMAZON_ACTION,
                        confidence = 0.95f,
                        parameters = mapOf("action" to "detail"),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "amazon_detail"
                    )
                }
            }
        }

        // ── 2. Handle Navigation Context Follow-ups ("ab jaipur", "nahi manali", "change karke goa") ──
        val isRecentNav = MapsManager.isRecentNavigationActive() || foregroundPkg.contains("maps")
        if (isRecentNav && (classifiedIntent.type == IntentType.CONVERSATIONAL_QA || classifiedIntent.type == IntentType.CONTEXTUAL_FOLLOW_UP || classifiedIntent.type == IntentType.UNKNOWN)) {
            val navIntent = IntentClassifier.extractMapsNavIntent(rawLower, classifiedIntent.rawUtterance, IntentClassifier.tokenize(rawLower))
            if (navIntent != null) {
                return navIntent
            }
            // Check if user explicitly used destination change/direction cues
            val hasChangeCue = rawLower.startsWith("ab ") || rawLower.startsWith("nahi ") ||
                    rawLower.contains("change") || rawLower.contains("badal") ||
                    rawLower.contains("kisi aur") || rawLower.contains("kisi or") ||
                    rawLower.endsWith(" ka rasta") || rawLower.endsWith(" le chalo") ||
                    rawLower.endsWith(" ki location") || rawLower.endsWith(" ka location")

            if (hasChangeCue) {
                val candidatePlace = rawLower
                    .replace(Regex("^(?:ab|nahi|aur|and|wahan nahi|waha nahi|change|badal ke|kisi aur place|kisi or place)\\s+"), "")
                    .replace(Regex("\\s+(?:ka|ki|jana hai|jaana hai|chalo|dikhao|batao|ka rasta|rasta|ki location|location)$"), "")
                    .trim()
                val nonDestinations = setOf("yes", "haan", "no", "nahi", "stop", "cancel", "ok", "theek", "next", "back", "search", "google", "kholo", "open", "weather")
                if (candidatePlace.length in 2..30 && !candidatePlace.contains(" ") && !nonDestinations.contains(candidatePlace)) {
                    val formatted = candidatePlace.replaceFirstChar { it.uppercase() }
                    Log.i(TAG, "🗺 [CONTEXT_FUSION] Follow-up destination resolved: $formatted (previous: ${MapsManager.lastNavigatedPlace})")
                    return UserIntent(
                        type = IntentType.MAPS_NAV,
                        confidence = 0.95f,
                        parameters = mapOf("destination" to formatted, "place" to formatted, "isChange" to true),
                        rawUtterance = classifiedIntent.rawUtterance,
                        matchedTarget = "maps_nav:$formatted"
                    )
                }
            }
        }

        // ── 3. Handle Medium Confidence Media/Search Queries ───────────
        if (classifiedIntent.type == IntentType.MEDIA_PLAY) {
            return classifiedIntent.copy(confidence = 0.90f)
        }

        // ── 4. Handle Generic Conversational / Q&A ────────────────────
        return classifiedIntent
    }
}
