package com.max.assistant

import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * SCROLL COMMAND DATA MODELS & INTENT PARSER (PHASE 5)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Provides a structured intent representation for voice-directed scrolling:
 * • Direction: NEXT, PREVIOUS, UP, DOWN
 * • Mode: AUTO, SHORT_FORM_FEED (Reels/Shorts), NORMAL_PAGE, CAROUSEL
 * • Speed: NORMAL, SLOW, FAST
 * • Count: Single (1) or Continuous (2..20)
 */

enum class ScrollDirection {
    NEXT,
    PREVIOUS,
    UP,
    DOWN
}

enum class ScrollMode {
    NORMAL,
    REEL,
    SHORTS,
    PAGE,
    LIST,
    CAROUSEL,
    AUTO
}

enum class ScrollSpeed {
    NORMAL,
    SLOW,
    FAST
}

data class SafeRegion(
    val minXPercent: Float = 0.35f,
    val maxXPercent: Float = 0.65f,
    val minYPercent: Float = 0.15f,
    val maxYPercent: Float = 0.85f
)

data class ScrollProfile(
    val packageName: String,
    val mode: ScrollMode,
    val defaultDurationMs: Long = 280L,
    val settlingDelayMs: Long = 400L,
    val safeRegion: SafeRegion = SafeRegion(),
    val swipeDistanceRatio: Float = 0.55f
)

data class ScrollCommand(
    val direction: ScrollDirection,
    val mode: ScrollMode = ScrollMode.AUTO,
    val count: Int = 1,
    val speed: ScrollSpeed = ScrollSpeed.NORMAL,
    val isContinuous: Boolean = count > 1
)

object ScrollCommandParser {
    private const val TAG = "ScrollCommandParser"

    private val NUMBER_WORDS = mapOf(
        "ek" to 1, "one" to 1, "1" to 1,
        "do" to 2, "two" to 2, "2" to 2,
        "teen" to 3, "three" to 3, "3" to 3,
        "char" to 4, "chaar" to 4, "four" to 4, "4" to 4,
        "paanch" to 5, "panch" to 5, "five" to 5, "5" to 5,
        "chhe" to 6, "che" to 6, "six" to 6, "6" to 6,
        "saat" to 7, "seven" to 7, "7" to 7,
        "aath" to 8, "eight" to 8, "8" to 8,
        "nau" to 9, "nine" to 9, "9" to 9,
        "das" to 10, "dus" to 10, "ten" to 10, "10" to 10
    )

    /**
     * Parses a spoken utterance into a structured ScrollCommand.
     */
    fun parse(utterance: String): ScrollCommand? {
        val lower = utterance.lowercase().trim()
        if (lower.isEmpty()) return null

        // Ignore song/music next/previous commands
        if (lower.contains("song") || lower.contains("gaana") || lower.contains("music") || lower.contains("track")) {
            return null
        }

        // Must contain explicit scroll, reel, short, swipe, or directional indicator
        val hasScrollKeywords = lower.contains("scroll") || lower.contains("reel") ||
                lower.contains("short") || lower.contains("feed") || lower.contains("page") ||
                lower.contains("list") || lower.contains("neeche") || lower.contains("niche") ||
                lower.contains("upar") || lower.contains("swipe")
        if (!hasScrollKeywords) {
            return null
        }

        // 1. Determine Speed
        val speed = when {
            lower.contains("slow") || lower.contains("dheeme") || lower.contains("thoda slow") -> ScrollSpeed.SLOW
            lower.contains("fast") || lower.contains("jaldi") || lower.contains("tez") || lower.contains("quick") -> ScrollSpeed.FAST
            else -> ScrollSpeed.NORMAL
        }

        // 2. Determine Count (Default is ALWAYS 1)
        var count = 1
        val digitMatch = Regex("(\\d{1,2})\\s*(?:reels?|shorts?|times?|baar|bar|pages?)?").find(lower)
        if (digitMatch != null) {
            val num = digitMatch.groupValues[1].toIntOrNull()
            if (num != null && num in 1..20) {
                count = num
            }
        } else {
            for ((word, num) in NUMBER_WORDS) {
                if (lower.contains("$word reel") || lower.contains("$word short") || lower.contains("$word baar") ||
                    lower.contains("$word bar") || lower.contains("$word time") ||
                    lower.startsWith("scroll $word") || lower.startsWith("next $word")) {
                    count = num
                    break
                }
            }
        }

        // 3. Determine Mode (ONLY explicit reel/short mentions trigger REEL/SHORTS mode)
        val isReelExplicit = lower.contains("reel") || lower.contains("reels") || lower.contains("tiktok")
        val isShortExplicit = lower.contains("short") || lower.contains("shorts")
        val mode = when {
            isReelExplicit -> ScrollMode.REEL
            isShortExplicit -> ScrollMode.SHORTS
            lower.contains("page") || lower.contains("web") -> ScrollMode.PAGE
            lower.contains("list") || lower.contains("chat") -> ScrollMode.LIST
            else -> ScrollMode.AUTO // Will resolve based on active screen context, defaulting to NORMAL
        }

        // 4. Determine Direction
        val direction = when {
            // Previous / Back / Up
            lower.contains("previous") || lower.contains("pichli") || lower.contains("pichla") ||
            lower.contains("back") || lower.contains("last one") || lower == "pehle wali" ||
            lower.contains("scroll up") || lower.contains("upar karo") || lower.contains("upar scroll") ||
            lower == "upar" -> ScrollDirection.PREVIOUS

            // Next / Down / Forward
            lower.contains("next") || lower.contains("agli") || lower.contains("agla") ||
            lower.contains("scroll down") || lower.contains("neeche karo") || lower.contains("niche karo") ||
            lower.contains("neeche scroll") || lower.contains("scroll") || lower == "chalao" -> ScrollDirection.NEXT

            else -> return null
        }

        val cmd = ScrollCommand(
            direction = direction,
            mode = mode,
            count = count,
            speed = speed,
            isContinuous = count > 1
        )

        Log.d(TAG, "Parsed ScrollCommand: $cmd from '$utterance'")
        return cmd
    }

    /**
     * Serializes a ScrollCommand into a tool arguments string: "direction:count:speed[:mode]"
     */
    fun toToolString(command: ScrollCommand): String {
        val dir = command.direction.name.lowercase()
        val spd = command.speed.name.lowercase()
        val md = command.mode.name.lowercase()
        return "smart_scroll:$dir:${command.count}:$spd:$md"
    }

    /**
     * Deserializes a tool argument string into a ScrollCommand.
     */
    fun fromToolString(toolClean: String): ScrollCommand {
        val parts = toolClean.removePrefix("smart_scroll:").removePrefix("smart_scroll").split(":")
        val dirStr = parts.getOrNull(0)?.trim()?.uppercase() ?: "NEXT"
        val count = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceIn(1, 20) ?: 1
        val spdStr = parts.getOrNull(2)?.trim()?.uppercase() ?: "NORMAL"
        val modeStr = parts.getOrNull(3)?.trim()?.uppercase() ?: "AUTO"

        val direction = when (dirStr) {
            "PREVIOUS", "UP", "BACK" -> ScrollDirection.PREVIOUS
            else -> ScrollDirection.NEXT
        }
        val speed = try { ScrollSpeed.valueOf(spdStr) } catch (e: Exception) { ScrollSpeed.NORMAL }
        val mode = when (modeStr) {
            "REEL", "SHORT_FORM_FEED" -> ScrollMode.REEL
            "SHORTS" -> ScrollMode.SHORTS
            "PAGE", "NORMAL_PAGE" -> ScrollMode.PAGE
            "LIST" -> ScrollMode.LIST
            "NORMAL" -> ScrollMode.NORMAL
            else -> ScrollMode.AUTO
        }

        return ScrollCommand(
            direction = direction,
            mode = mode,
            count = count,
            speed = speed,
            isContinuous = count > 1
        )
    }
}
