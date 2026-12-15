package com.max.assistant

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object TranslationManager {

    private const val TAG = "TranslationManager"

    // Circuit breaker for HTTP 429 (Too Many Requests)
    @Volatile
    private var rateLimitedUntil = 0L

    /**
     * Translate text asynchronously using Google Translate free API.
     * Guaranteed to never block, never hang, and fail-fast to original text on any error or 429.
     */
    suspend fun translate(
        text: String,
        sourceLang: String = "auto",
        targetLang: String = "en"
    ): String = withContext(Dispatchers.IO) {

        if (text.isBlank()) return@withContext text
        if (sourceLang.equals(targetLang, ignoreCase = true)) return@withContext text

        // Circuit breaker: skip network if recently rate limited
        if (System.currentTimeMillis() < rateLimitedUntil) {
            return@withContext text
        }

        try {
            val result = attemptTranslation(text, sourceLang, targetLang)
            if (!result.isNullOrBlank()) {
                return@withContext result
            }
        } catch (e: Exception) {
            Log.w(TAG, "Translation error: ${e.message}")
        }

        return@withContext text
    }

    private fun attemptTranslation(text: String, sourceLang: String, targetLang: String): String? {
        try {
            val encodedText = URLEncoder.encode(text, "UTF-8")
            val urlString = "https://translate.googleapis.com/translate_a/single" +
                    "?client=gtx" +
                    "&sl=$sourceLang" +
                    "&tl=$targetLang" +
                    "&dt=t" +
                    "&q=$encodedText"

            val url = URL(urlString)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3000
                readTimeout = 3000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                setRequestProperty("Accept", "*/*")
            }

            val responseCode = connection.responseCode

            if (responseCode == HttpURLConnection.HTTP_OK) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val translatedText = extractTranslatedText(response)
                if (translatedText.isNotBlank()) {
                    return translatedText
                }
            } else if (responseCode == 429) {
                // Rate limited: activate 60s cooldown to prevent spamming
                rateLimitedUntil = System.currentTimeMillis() + 60_000L
                Log.w(TAG, "Translation HTTP 429 received. Silently cooling down for 60s.")
            } else {
                Log.w(TAG, "Translation HTTP $responseCode")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Translation attempt exception: ${e.message}")
        }

        return null
    }

    /**
     * Extract translated text from Google Translate JSON response
     */
    private fun extractTranslatedText(jsonResponse: String): String {
        try {
            val startIdx = jsonResponse.indexOf("[[\"")
            if (startIdx == -1) return ""

            val afterStart = jsonResponse.substring(startIdx + 3)
            val endIdx = afterStart.indexOf("\",\"")
            if (endIdx == -1) return ""

            return afterStart.substring(0, endIdx)
                .replace("\\n", "\n")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        } catch (e: Exception) {
            return ""
        }
    }

    /**
     * Translate text to user's configured language
     */
    suspend fun translateToUserLanguage(text: String, userLanguage: String): String {
        if (text.isBlank()) return text
        val lang = userLanguage.lowercase().trim()
        if (lang == "english" || lang.isBlank() || lang == "hinglish" || lang == "hindi") {
            return text
        }
        val targetCode = getLanguageCode(userLanguage)
        return translate(text, sourceLang = "auto", targetLang = targetCode)
    }

    fun getLanguageCode(language: String): String {
        return when (language.lowercase().trim()) {
            "english" -> "en"
            "hindi" -> "hi"
            "hinglish" -> "hi"
            "marathi" -> "mr"
            "gujarati" -> "gu"
            "bengali" -> "bn"
            "tamil" -> "ta"
            "telugu" -> "te"
            "kannada" -> "kn"
            "malayalam" -> "ml"
            "punjabi" -> "pa"
            "spanish" -> "es"
            "french" -> "fr"
            "german" -> "de"
            "japanese" -> "ja"
            "chinese" -> "zh-CN"
            "russian" -> "ru"
            "arabic" -> "ar"
            "portuguese" -> "pt"
            "italian" -> "it"
            "korean" -> "ko"
            else -> "en"
        }
    }
}