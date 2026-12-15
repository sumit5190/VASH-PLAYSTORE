package com.max.assistant

import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * SPEECH NORMALIZER & CODE-SWITCHING HANDLER (PHASE 4)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Normalizes user speech for intent understanding:
 * 1. Handles Hindi / Hinglish / English mixed vocabulary & code-switching.
 * 2. Normalizes phonetic transcription errors while preserving exact entity identities.
 * 3. Classifies conversational intent types: NEW_TASK, CONTINUATION, CORRECTION, CANCELLATION, CLARIFICATION.
 * 4. Generates natural entity disambiguation prompts for multi-matches.
 */
enum class IntentCategory {
    NEW_TASK,
    CONTINUATION,
    CORRECTION,
    CANCELLATION,
    CONFIRMATION,
    CASUAL
}

object SpeechNormalizer {
    private const val TAG = "SpeechNormalizer"

    enum class IntentType {
        NEW_TASK,
        CONTINUATION_FOLLOW_UP,
        TASK_CORRECTION,
        CANCELLATION,
        CONFIRMATION_OR_CHOICE,
        CASUAL_CONVERSATION
    }

    private val CANCELLATION_PHRASES = setOf(
        "stop", "cancel", "leave it", "never mind", "nevermind",
        "rehne do", "rehne de", "chhodo", "chhod do", "chodo", "chhod de",
        "band karo", "rok do", "ruko", "abort", "halt",
        "don't do that", "dont do that", "don't do it", "dont do it",
        "nahi ruk", "nahi chahiye", "nahi karna", "mat karo"
    )

    private val CORRECTION_PREFIXES = listOf(
        "no ", "nahi ", "not that", "na ", "wait no", "ruko ", "actually ",
        "no i meant", "nahi mera matlab", "i meant ", "nahi nahi "
    )

    private val CONTINUATION_STARTERS = listOf(
        "tomorrow", "kal", "and ", "aur ", "what about", "aur kal", "second wala",
        "dusra wala", "first one", "pehla wala", "next", "agla", "waha", "there"
    )

    /**
     * Classifies the conversational intent category of incoming speech.
     */
    fun classifyIntent(speech: String, hasActiveTask: Boolean = false): IntentCategory {
        val type = classifyIntentType(speech, hasActiveTask)
        return when (type) {
            IntentType.NEW_TASK -> IntentCategory.NEW_TASK
            IntentType.CONTINUATION_FOLLOW_UP -> IntentCategory.CONTINUATION
            IntentType.TASK_CORRECTION -> IntentCategory.CORRECTION
            IntentType.CANCELLATION -> IntentCategory.CANCELLATION
            IntentType.CONFIRMATION_OR_CHOICE -> IntentCategory.CONFIRMATION
            IntentType.CASUAL_CONVERSATION -> IntentCategory.CASUAL
        }
    }

    /**
     * Classifies the conversational intent type of incoming user speech in context of active task.
     */
    fun classifyIntentType(speech: String, hasActiveTask: Boolean): IntentType {
        val lower = speech.lowercase().trim()

        if (lower.isEmpty()) return IntentType.CASUAL_CONVERSATION

        // 1. Cancellation
        if (CANCELLATION_PHRASES.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }) {
            return IntentType.CANCELLATION
        }

        // 2. Correction to current active task
        if (hasActiveTask && CORRECTION_PREFIXES.any { lower.startsWith(it) }) {
            return IntentType.TASK_CORRECTION
        }

        // 3. Short continuation or follow-up fragment
        if (hasActiveTask) {
            val words = lower.split(" ").filter { it.isNotBlank() }
            val isShortFragment = words.size <= 3
            val isContinuationWord = CONTINUATION_STARTERS.any { lower.startsWith(it) || lower == it }

            if (isShortFragment || isContinuationWord) {
                return IntentType.CONTINUATION_FOLLOW_UP
            }
        }

        // 4. Selection / Choice / Confirmation
        if (hasActiveTask && (lower == "haan" || lower == "yes" || lower == "ha" || lower == "nahi" || lower == "no" ||
                    lower.contains("wala") || lower.contains("number"))) {
            return IntentType.CONFIRMATION_OR_CHOICE
        }

        return IntentType.NEW_TASK
    }

    /**
     * Normalizes Hindi/Hinglish phonetic and colloquial variants for internal understanding
     * while preserving quoted strings and names.
     */
    fun normalizeSpokenText(speech: String): String {
        var text = speech.trim()

        // Common STT Hinglish contractions & variations
        val replacements = mapOf(
            Regex("(?i)\\bkhol\\s*do\\b") to "kholo",
            Regex("(?i)\\bkholdo\\b") to "kholo",
            Regex("(?i)\\bchala\\s*do\\b") to "chalao",
            Regex("(?i)\\bbaja\\s*do\\b") to "bajao",
            Regex("(?i)\\bband\\s*kar\\s*do\\b") to "band karo",
            Regex("(?i)\\blaga\\s*do\\b") to "lagao",
            Regex("(?i)\\bbata\\s*do\\b") to "batao",
            Regex("(?i)\\bdikha\\s*do\\b") to "dikhao",
            Regex("(?i)\\byaad\\s*dila\\s*dena\\b") to "remind kar dena",
            Regex("(?i)\\baawaz\\b") to "volume",
            Regex("(?i)\\bawaaz\\b") to "volume",
            Regex("(?i)\\broshni\\b") to "brightness",
            Regex("(?i)\\bbatti\\b") to "torch"
        )

        for ((regex, rep) in replacements) {
            text = text.replace(regex, rep)
        }

        return text
    }

    /**
     * Generates a natural, human-sounding entity disambiguation question.
     * Example: ["Rahul Sharma", "Rahul Patel"] ➔ "Rahul Sharma ya Rahul Patel?"
     */
    fun formatDisambiguationPrompt(candidates: List<String>, entityType: String = "contact"): String {
        if (candidates.isEmpty()) return "Kaun sa wala Boss?"
        if (candidates.size == 1) return candidates.first()

        val joined = if (candidates.size == 2) {
            "${candidates[0]} ya ${candidates[1]}"
        } else {
            val allButLast = candidates.dropLast(1).joinToString(", ")
            "$allButLast ya ${candidates.last()}"
        }

        return when (entityType) {
            "app" -> "Multiple apps mile: $joined. Kaun sa app kholun?"
            "contact" -> "$joined — kisko call karun Boss?"
            "whatsapp" -> "$joined — kisko WhatsApp message bheju?"
            else -> "$joined — kaun sa wala?"
        }
    }
}
