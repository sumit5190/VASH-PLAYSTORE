package com.max.assistant

import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * SPOKEN RESPONSE FORMATTER & CONTENT FILTER (PHASE 4)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Pre-TTS Filter and Spoken Formatter:
 * 1. Strips Markdown formatting (asterisks, headers, bullets, links, code).
 * 2. Strips Tool Tags, JSON structures, URLs, and System Cues.
 * 3. Eliminates robotic filler & internal reasoning narration.
 * 4. Translates technical error codes into natural human speech.
 * 5. Ensures every response is optimized for listening.
 */
object SpokenResponseFormatter {
    private const val TAG = "SpokenFormatter"

    private val TOOL_TAG_REGEX = Regex("\\[\\s*[tT][oO][oO][lL]\\s*[:=-]\\s*([^\\]]+)\\]")
    private val SYSTEM_TAG_REGEX = Regex("\\[(SYSTEM|CONTEXT|REMINDER|CALL_INCOMING|MULTI_CONTACT|MULTI_WHATSAPP_CONTACT|MULTI_SMS_CONTACT|LIVE DEVICE STATUS)[^\\]]*\\]")
    private val MARKDOWN_BOLD_ITALIC = Regex("[*_]{1,3}(.*?)[*_]{1,3}")
    private val MARKDOWN_HEADERS = Regex("(?m)^#{1,6}\\s*")
    private val MARKDOWN_LINKS = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")
    private val MARKDOWN_BULLETS = Regex("(?m)^\\s*[-*+]\\s+")
    private val MARKDOWN_NUMBERED_LIST = Regex("(?m)^\\s*\\d+\\.\\s+")
    private val CODE_BLOCKS = Regex("```[\\s\\S]*?```|`[^`]+`")
    private val JSON_OBJECTS = Regex("\\{[^{}]*\\}")
    private val URL_REGEX = Regex("https?://\\S+")

    // Unnecessary robotic fillers to strip
    private val ROBOTIC_FILLERS = listOf(
        Regex("(?i)^(?:certainly|sure thing|sure|absolutely)[,!.]?\\s*(?:i will now proceed to|i will help you with|i am on it to)\\s*"),
        Regex("(?i)^(?:as an ai|as an ai voice assistant|as your assistant)[,!.]?\\s*"),
        Regex("(?i)^(?:i am analyzing your request|i am checking my memory|i need to determine which tool to use)[,!.]?\\s*"),
        Regex("(?i)^(?:i will now call the|i am executing the tool|calling the tool|tool calling|tool call)[,!.:]?\\s*"),
        Regex("(?i)\\b(?:tool calling|tool call|calling tool|executing tool|using tool)\\b\\s*[,!.:-]?\\s*")
    )

    /**
     * Formats raw LLM or system output into pure, natural spoken text for TTS.
     */
    fun formatForSpeech(rawText: String, customNickname: String? = null): String {
        if (rawText.isBlank()) return ""

        var text = rawText

        // 1. Strip Code Blocks & URLs
        text = text.replace(CODE_BLOCKS, "")
        text = text.replace(URL_REGEX, "")

        // 2. Strip Tool Tags & System Cues
        text = text.replace(TOOL_TAG_REGEX, "")
        text = text.replace(SYSTEM_TAG_REGEX, "")

        // 3. Strip JSON objects if present
        text = text.replace(JSON_OBJECTS, "")

        // 4. Strip Markdown syntax
        text = text.replace(MARKDOWN_LINKS, "$1")
        text = text.replace(MARKDOWN_BOLD_ITALIC, "$1")
        text = text.replace(MARKDOWN_HEADERS, "")
        text = text.replace(MARKDOWN_BULLETS, "")
        text = text.replace(MARKDOWN_NUMBERED_LIST, "")

        // 5. Remove Robotic Fillers
        for (filler in ROBOTIC_FILLERS) {
            text = text.replace(filler, "")
        }

        // 6. Translate technical errors into human-friendly spoken text
        text = translateTechnicalErrors(text, customNickname)

        // 7. Clean up whitespace and punctuation
        text = text.replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("[,:;]\\s*([.!])"), "$1")
            .trim()

        // 8. Replace Boss with custom nickname if set
        val nick = customNickname?.trim()
        if (!nick.isNullOrBlank() && !nick.equals("Boss", ignoreCase = true)) {
            text = text.replace(Regex("(?i)\\bBoss\\b"), nick)
        }

        // 9. Enforce strictly feminine Hindi/Hinglish self-references ONLY for MAX (never Nova!)
        val isNova = WakeWordService.activeInstance?.isNovaActiveNow() == true
        return if (isNova) text else FeminineGrammarEnforcer.enforceFemininePersona(text)
    }

    /**
     * Cleans text for UI bubble display while preserving basic readability.
     */
    fun cleanForDisplay(rawText: String, customNickname: String? = null): String {
        var cleaned = rawText
            .replace(TOOL_TAG_REGEX, "")
            .replace(SYSTEM_TAG_REGEX, "")
            .trim()

        val nick = customNickname?.trim()
        if (!nick.isNullOrBlank() && !nick.equals("Boss", ignoreCase = true)) {
            cleaned = cleaned.replace(Regex("(?i)\\bBoss\\b"), nick)
        }

        val isNova = WakeWordService.activeInstance?.isNovaActiveNow() == true
        return if (isNova) cleaned else FeminineGrammarEnforcer.enforceFemininePersona(cleaned)
    }

    /**
     * Translates technical error outputs into natural, respectful spoken phrasing.
     */
    fun formatHumanError(text: String, customNickname: String? = null): String {
        val translated = translateTechnicalErrors(text, customNickname)
        val nick = customNickname?.trim()
        if (!nick.isNullOrBlank() && !nick.equals("Boss", ignoreCase = true)) {
            return translated.replace(Regex("(?i)\\bBoss\\b"), nick)
        }
        return translated
    }

    private fun translateTechnicalErrors(text: String, customNickname: String? = null): String {
        val lower = text.lowercase().trim()
        val nick = customNickname?.trim()?.ifBlank { "Boss" } ?: "Boss"

        return when {
            lower.contains("tool_execution_failed") || lower.contains("tool execution failed") -> {
                "Kaam nahi ho paya $nick."
            }
            lower.contains("tool execution timed out") || lower.contains("timed out") -> {
                "Response aane mein time lag gaya $nick, ek baar phir boliye."
            }
            lower.contains("permission_denied") || lower.contains("permission missing") || lower.contains("permission chahiye") -> {
                "Is kaam ke liye zaroori permission missing hai $nick."
            }
            lower.contains("app not found") || lower.contains("app nahi mili") || lower.contains("app phone mein install nahi") -> {
                "Yeh app phone mein install nahi mili $nick."
            }
            lower.contains("internet check karo") || lower.contains("network error") || lower.contains("no internet") -> {
                "Internet connect nahi hai, isliye ye nahi ho pa raha."
            }
            lower.contains("contact nahi mila") || lower.contains("no contact found") -> {
                "Yeh contact phone book mein nahi mila $nick."
            }
            lower.contains("do not have a tool") || lower.contains("iska tool nahi") || lower.contains("tool nahi hai") -> {
                val isNova = WakeWordService.activeInstance?.isNovaActiveNow() == true
                "Ye feature abhi mere mein nahi hai $nick. Jaldi update aayega toh main ye ${if (isNova) "kar dunga" else "kar dungi"}!"
            }
            else -> text
        }
    }
}
