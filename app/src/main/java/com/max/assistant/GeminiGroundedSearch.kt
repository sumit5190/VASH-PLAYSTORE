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
 * Uses Gemini API's built-in Google Search Grounding (`google_search` tool)
 * to fetch live, real-time answers (cricket scores, stock/gold prices,
 * train/flight status, current events) using the user's Gemini API key.
 */
object GeminiGroundedSearch {

    private const val TAG = "GeminiGroundedSearch"
    private const val MODEL = "gemini-4-live"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun query(context: Context, userQuery: String): String = withContext(Dispatchers.IO) {
        val cleanQuery = userQuery.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext "Kya jaanna hai batao Boss!"
        }

        val prefs = AppPreferences.getInstance(context)
        val apiKey = prefs.googleApiKey.trim()
        if (apiKey.isBlank()) {
            return@withContext "Gemini API key set nahi hai Boss! Settings mein API key daalein."
        }

        val prompt = """
Answer the user's live information query concisely in natural spoken Hinglish (Latin script, 2-3 short sentences max, no markdown, no bullet points).
Use Google Search grounding for up-to-date facts, scores, prices, or news.
Query: $cleanQuery
        """.trimIndent()

        return@withContext try {
            val answer = GeminiLiveClient.sendTurn(
                apiKey = apiKey,
                userText = prompt,
                useGoogleSearch = true,
                timeoutMs = 20_000L
            ).trim()
            if (answer.isNotEmpty()) {
                Log.d(TAG, "✅ Grounded live answer: $answer")
                answer
            } else {
                "Live result nahi mila Boss."
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Grounded search error: ${e.message}", e)
            "Live info laane mein error aaya Boss: ${e.message}"
        }
    }
}
