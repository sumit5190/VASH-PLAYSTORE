package com.max.assistant

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Manages 2-Way Live Interpreter Mode using Gemini.
 * Allows real-time bidirectional translation between two languages
 * (e.g., Hindi <-> English, Hindi <-> Spanish) inside the live voice session.
 */
object InterpreterManager {

    private const val TAG = "InterpreterManager"
    private const val MODEL = "gemini-4-live"

    @Volatile var isActive: Boolean = false
        private set
    @Volatile var sourceLanguage: String = "Hindi"
        private set
    @Volatile var targetLanguage: String = "English"
        private set

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    fun start(lang1: String = "Hindi", lang2: String = "English"): String {
        val clean1 = normalizeLanguageName(lang1.ifBlank { "Hindi" })
        val clean2 = normalizeLanguageName(lang2.ifBlank { "English" })
        sourceLanguage = clean1
        targetLanguage = if (clean1.equals(clean2, ignoreCase = true)) "English" else clean2
        isActive = true
        Log.i(TAG, "🌐 2-Way Interpreter STARTED: $sourceLanguage <-> $targetLanguage")
        return "[SYSTEM] 2-WAY LIVE INTERPRETER ACTIVATED ($sourceLanguage <-> $targetLanguage). " +
                "Confirm briefly in one short line, then from the NEXT turn onwards act purely as a 2-way live interpreter: " +
                "when someone speaks in $sourceLanguage, speak ONLY the natural $targetLanguage translation; " +
                "when someone speaks in $targetLanguage, speak ONLY the natural $sourceLanguage translation. " +
                "No extra filler or explanation."
    }

    fun stop(): String {
        val wasActive = isActive
        isActive = false
        Log.i(TAG, "🛑 2-Way Interpreter STOPPED")
        return if (wasActive) {
            "[SYSTEM] 2-WAY LIVE INTERPRETER DEACTIVATED. Return to normal Max assistant mode and confirm briefly."
        } else {
            "Interpreter mode pehle se hi band hai Boss!"
        }
    }

    fun reset() {
        isActive = false
    }

    fun buildActiveInstruction(): String {
        if (!isActive) return ""
        return """
            
            🌐 [ACTIVE MODE: 2-WAY LIVE INTERPRETER ($sourceLanguage <-> $targetLanguage)]
            You are currently acting as a real-time 2-way voice interpreter between $sourceLanguage and $targetLanguage.
            - If the speaker speaks in $sourceLanguage (or Hinglish), immediately speak ONLY the natural translation in $targetLanguage.
            - If the speaker speaks in $targetLanguage, immediately speak ONLY the natural translation in $sourceLanguage.
            - Do NOT add greetings, commentary, or "Here is the translation". Speak ONLY the translated words.
            - Only exit if the user says "stop interpreter", "interpreter band karo", or "normal mode", in which case emit [TOOL:interpreter_off].
        """.trimIndent()
    }

    /**
     * One-shot high-quality translation via Gemini Flash (with Google Translate fallback).
     */
    suspend fun translateWithGemini(
        context: Context,
        text: String,
        targetLang: String
    ): String = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        val cleanTarget = normalizeLanguageName(targetLang.ifBlank { "English" })
        if (cleanText.isEmpty()) return@withContext "Kya translate karna hai batao Boss!"

        val apiKey = AppPreferences.getInstance(context).googleApiKey.trim()
        if (apiKey.isNotBlank()) {
            try {
                val prompt = "Translate the following text naturally into $cleanTarget. Output ONLY the translated text without quotes or extra explanation:\n$cleanText"
                val translated = GeminiLiveClient.sendTurn(
                    apiKey = apiKey,
                    userText = prompt,
                    timeoutMs = 15_000L
                ).trim()
                if (translated.isNotBlank()) {
                    return@withContext translated
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini Live translate fallback to TranslationManager: ${e.message}")
            }
        }

        val code = TranslationManager.getLanguageCode(cleanTarget)
        return@withContext TranslationManager.translate(cleanText, sourceLang = "auto", targetLang = code)
    }

    fun normalizeLanguageName(raw: String): String {
        val lower = raw.trim().lowercase()
        return when {
            lower.contains("hindi") || lower == "hi" -> "Hindi"
            lower.contains("english") || lower == "en" -> "English"
            lower.contains("spanish") || lower == "es" -> "Spanish"
            lower.contains("french") || lower == "fr" -> "French"
            lower.contains("german") || lower == "de" -> "German"
            lower.contains("japanese") || lower == "ja" -> "Japanese"
            lower.contains("chinese") || lower == "zh" -> "Chinese"
            lower.contains("arabic") || lower == "ar" -> "Arabic"
            lower.contains("russian") || lower == "ru" -> "Russian"
            lower.contains("korean") || lower == "ko" -> "Korean"
            lower.contains("marathi") || lower == "mr" -> "Marathi"
            lower.contains("gujarati") || lower == "gu" -> "Gujarati"
            lower.contains("bengali") || lower == "bn" -> "Bengali"
            lower.contains("tamil") || lower == "ta" -> "Tamil"
            lower.contains("telugu") || lower == "te" -> "Telugu"
            lower.contains("kannada") || lower == "kn" -> "Kannada"
            lower.contains("malayalam") || lower == "ml" -> "Malayalam"
            lower.contains("punjabi") || lower == "pa" -> "Punjabi"
            lower.contains("portuguese") || lower == "pt" -> "Portuguese"
            lower.contains("italian") || lower == "it" -> "Italian"
            else -> raw.trim().replaceFirstChar { it.uppercase() }
        }
    }
}
