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
 * ═══════════════════════════════════════════════════════════════════════
 * TEXT COMMAND MANAGER — TYPED CHAT COMMAND PROCESSOR FOR MAX
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Allows users to type commands in History Chat without speaking.
 * Strict activation rule: Every command must begin with "max"
 * (e.g. "max open youtube", "max torch on", "max call Rahul").
 */
object TextCommandManager {
    private const val TAG = "TextCommandManager"
    private const val GEMINI_MODEL = "gemini-4-live"

    /**
     * Checks if the text begins with the activation keyword "max" (or "hello max", "hey max").
     * Returns Pair(isActivated, remainingCommandText)
     */
    fun isMaxActivated(text: String): Pair<Boolean, String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Pair(false, "")

        val lower = trimmed.lowercase()
        val prefixes = listOf("hello max", "hey max", "max")

        for (prefix in prefixes) {
            if (lower == prefix) {
                return Pair(true, "")
            }
            if (lower.startsWith("$prefix ") ||
                lower.startsWith("$prefix,") ||
                lower.startsWith("$prefix:") ||
                lower.startsWith("$prefix-")
            ) {
                val remainder = trimmed.substring(prefix.length)
                    .trimStart(' ', ',', ':', '-')
                    .trim()
                return Pair(true, remainder)
            }
        }
        return Pair(false, "")
    }

    /**
     * Direct Gemini 4 Live chat turn for the History/Chat UI:
     * - Bypasses offline routers & OfflineTTS so every message goes live to Gemini 4
     * - Executes any `[TOOL:...]` tags returned by Gemini and replies in text
     */
    suspend fun processChatMessage(
        rawInput: String,
        context: Context,
        prefs: AppPreferences,
        db: DatabaseHelper
    ): String = withContext(Dispatchers.IO) {
        val callName = prefs.callName.trim().ifBlank { "Boss" }
        val userLang = prefs.language.ifBlank { "Hinglish" }
        val isHinglish = userLang.isBlank() || userLang.equals("Hinglish", ignoreCase = true) || userLang.equals("Hindi", ignoreCase = true)
        val trimmed = rawInput.trim()

        if (SubscriptionManager.isFreeCreditExhausted(context)) {
            val dailyLimit = SubscriptionManager.getFreeCreditsLimit(context)
            return@withContext if (isHinglish) {
                "Credit limit reached ($dailyLimit/$dailyLimit). Come after 24 hrs — credits daily night 12 baje reset ho jaate hain! Please upgrade kar lo, mujhe bhi aapse baatein karne ka mann hai."
            } else {
                "Credit limit reached ($dailyLimit/$dailyLimit). Come after 24 hrs — credits reset daily at 12:00 AM midnight, or upgrade anytime to remove Vash's daily credit cap (own Gemini API key limits apply)."
            }
        }

        if (trimmed.isEmpty()) return@withContext ""

        if (prefs.googleApiKey.isBlank()) {
            return@withContext if (isHinglish) {
                "$callName, please Settings mein apni Gemini API key add karo."
            } else {
                "$callName, please add your Gemini API key in Settings first."
            }
        }

        try {
            val reply = queryGemini(trimmed, context, prefs, db)
            if (reply.isNotBlank()) return@withContext reply
            return@withContext if (isHinglish) {
                "$callName, Gemini se response nahi mila. Ek baar phir try karo."
            } else {
                "$callName, didn't get a response from Gemini. Please try again."
            }
        } catch (e: java.io.IOException) {
            Log.e(TAG, "Gemini chat network error: ${e.message}", e)
            return@withContext if (isHinglish) {
                "$callName, internet connection check karo — live chat ke liye internet chahiye."
            } else {
                "$callName, please check your internet connection for live Gemini chat."
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gemini chat error: ${e.message}", e)
            return@withContext if (isHinglish) {
                "$callName, Gemini se connect karne mein problem aayi: ${e.message}"
            } else {
                "$callName, couldn't reach Gemini: ${e.message}"
            }
        }
    }

    /**
     * Executes the typed text command.
     */
    suspend fun processCommand(
        rawInput: String,
        context: Context,
        prefs: AppPreferences,
        db: DatabaseHelper
    ): String = withContext(Dispatchers.IO) {
        val callName = prefs.callName.trim().ifBlank { "Boss" }
        val userLang = prefs.language.ifBlank { "Hinglish" }
        val isHinglish = userLang.isBlank() || userLang.equals("Hinglish", ignoreCase = true) || userLang.equals("Hindi", ignoreCase = true)

        val (isActivated, extractedCommand) = isMaxActivated(rawInput)
        val command = if (isActivated) extractedCommand else rawInput.trim()

        if (SubscriptionManager.isFreeCreditExhausted(context)) {
            val dailyLimit = SubscriptionManager.getFreeCreditsLimit(context)
            val limitMsg = if (isHinglish) {
                "Credit limit reached ($dailyLimit/$dailyLimit). Come after 24 hrs — credits daily night 12 baje reset ho jaate hain! Please upgrade kar lo, mujhe bhi aapse baatein karne ka mann hai."
            } else {
                "Credit limit reached ($dailyLimit/$dailyLimit). Come after 24 hrs — credits reset daily at 12:00 AM midnight, or upgrade anytime to remove Vash's daily credit cap (own Gemini API key limits apply)."
            }
            return@withContext limitMsg
        }

        // 1. If user just typed "max" without a command
        if (command.isBlank()) {
            val greeting = if (isHinglish) {
                "Ji $callName, boliye kya kaam karna hai?"
            } else {
                "Yes $callName, how can I help you?"
            }
            OfflineTTS.speak(context, greeting)
            return@withContext greeting
        }

        Log.i(TAG, "🚀 Processing activated text command: '$command'")

        // 3. Fast Intent Router (Deterministic local device action)
        try {
            val fastRoute = FastIntentRouter.matchFastIntent(command, callName)
            if (fastRoute.matched && fastRoute.cleanToolName != null) {
                Log.i(TAG, "⚡ Fast intent matched: ${fastRoute.cleanToolName}")
                val toolRes = ToolHandler.executeTool(fastRoute.cleanToolName, context)
                val rawResult = toolRes.errorMessage?.takeIf { !toolRes.isSuccess } ?: toolRes.rawResult
                val clean = if (rawResult.isNotBlank()) {
                    SpokenResponseFormatter.cleanForDisplay(rawResult, prefs.userName)
                } else {
                    fastRoute.fastAckText ?: "Ho gaya $callName!"
                }
                if (clean.isNotBlank()) {
                    OfflineTTS.speak(context, clean)
                }
                return@withContext clean
            }
        } catch (e: Exception) {
            Log.w(TAG, "FastIntentRouter error: ${e.message}")
        }

        // 4. Intent Classifier & Contextual Intent Resolver
        try {
            val intent = IntentClassifier.classify(command)
            val resolved = ContextualIntentResolver.resolve(intent)
            if (resolved.matchedTarget != null && !resolved.fallbackToGemini) {
                Log.i(TAG, "⚡ IntentClassifier matched target: ${resolved.matchedTarget}")
                val toolRes = ToolHandler.executeTool(resolved.matchedTarget, context)
                val rawResult = toolRes.errorMessage?.takeIf { !toolRes.isSuccess } ?: toolRes.rawResult
                val clean = if (rawResult.isNotBlank()) {
                    SpokenResponseFormatter.cleanForDisplay(rawResult, prefs.userName)
                } else {
                    "Ho gaya $callName!"
                }
                if (clean.isNotBlank()) {
                    OfflineTTS.speak(context, clean)
                }
                return@withContext clean
            }
        } catch (e: Exception) {
            Log.w(TAG, "IntentClassifier error: ${e.message}")
        }

        // 5. Offline Tool Extraction
        try {
            val offlineTool = GeminiLiveSession.extractToolFromSpeech(command)
            if (offlineTool != null) {
                Log.i(TAG, "⚡ Offline tool extracted: $offlineTool")
                val toolRes = ToolHandler.executeTool(offlineTool, context)
                val rawResult = toolRes.errorMessage?.takeIf { !toolRes.isSuccess } ?: toolRes.rawResult
                val clean = if (rawResult.isNotBlank()) {
                    SpokenResponseFormatter.cleanForDisplay(rawResult, prefs.userName)
                } else {
                    "Ho gaya $callName!"
                }
                if (clean.isNotBlank()) {
                    OfflineTTS.speak(context, clean)
                }
                return@withContext clean
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline tool extraction error: ${e.message}")
        }

        // 6. Direct App Launch Check ("open/kholo/launch <app>")
        try {
            val lowerCommand = command.lowercase().trim()
            val openPrefixes = listOf("open ", "launch ", "kholo ", "start ")
            for (p in openPrefixes) {
                if (lowerCommand.startsWith(p)) {
                    val appQuery = command.substring(p.length).trim()
                    if (appQuery.isNotBlank()) {
                        val rawResult = ToolHandler.handle("open_app:$appQuery", context)
                        val displayResult = rawResult.removePrefix("[PLAN_LOCKED]").trim()
                        if (displayResult.isNotBlank() && !displayResult.contains("nahi", ignoreCase = true) && !displayResult.contains("failed", ignoreCase = true)) {
                            val clean = SpokenResponseFormatter.cleanForDisplay(displayResult, prefs.userName)
                            OfflineTTS.speak(context, clean)
                            return@withContext clean
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AppLaunch check error: ${e.message}")
        }

        // 7. Gemini Online Processing (LLM reasoning / conversational queries / tool calling)
        if (prefs.googleApiKey.isNotBlank()) {
            try {
                val geminiReply = queryGemini(command, context, prefs, db)
                if (geminiReply.isNotBlank()) {
                    OfflineTTS.speak(context, geminiReply)
                    return@withContext geminiReply
                }
            } catch (e: java.io.IOException) {
                Log.e(TAG, "Gemini network error: ${e.message}", e)
                val netMsg = if (isHinglish) {
                    "$callName, internet connection nahi hai. Device commands (jaise open youtube, torch on) offline bhi chalenge."
                } else {
                    "$callName, no internet connection. Device commands (like open youtube, torch on) still work offline."
                }
                OfflineTTS.speak(context, netMsg)
                return@withContext netMsg
            } catch (e: Exception) {
                Log.e(TAG, "Gemini REST error: ${e.message}", e)
            }
        }

        // 8. Fallback
        val fallback = if (isHinglish) {
            "$callName, is command ke liye internet connection chahiye ya command samajh nahi aayi."
        } else {
            "$callName, an internet connection is required for this request or the command was not understood."
        }
        OfflineTTS.speak(context, fallback)
        return@withContext fallback
    }

    /**
     * Calls Gemini 4 Live via BidiGenerateContent WebSocket to answer
     * conversational queries or trigger tools (no REST generateContent).
     */
    private suspend fun queryGemini(
        command: String,
        context: Context,
        prefs: AppPreferences,
        db: DatabaseHelper
    ): String = withContext(Dispatchers.IO) {
        val apiKey = prefs.googleApiKey.trim()
        if (apiKey.isBlank()) return@withContext ""

        val callName = prefs.callName.trim().ifBlank { "Boss" }
        val userLang = prefs.language.ifBlank { "Hinglish" }

        val systemPrompt = PromptBuilder.buildSystemPrompt(
            context = context,
            dbHistory = db.getRecentMessages(12),
            sessionTurns = emptyList(),
            userName = callName,
            lang = userLang,
            userMemories = (prefs.getMemories() + db.getAllMemories()).distinct()
        )

        val rawResponse = GeminiLiveClient.sendTurn(
            apiKey = apiKey,
            userText = command,
            systemPrompt = systemPrompt,
            timeoutMs = 25_000L
        ).trim()
        if (rawResponse.isBlank()) return@withContext ""

        // Check if Gemini suggested one or more tool tags like [TOOL:flashlight_on] [TOOL:wifi_off]
        val toolRegex = Regex("\\[\\s*[tT][oO][oO][lL]\\s*[:=-]\\s*([^\\]]+)\\s*\\]")
        val toolMatches = toolRegex.findAll(rawResponse).map { it.groupValues[1].trim() }.filter { it.isNotBlank() }.toList()
        val cleanedToolTag = rawResponse.replace(toolRegex, "").trim()

        if (toolMatches.isNotEmpty()) {
            Log.i(TAG, "🛠 Gemini suggested tools in chat: $toolMatches")
            val executedResults = mutableListOf<String>()
            var needsGeminiSummary = false

            for (tool in toolMatches) {
                val toolRes = ToolHandler.executeTool(tool, context)
                val rawRes = (toolRes.errorMessage?.takeIf { !toolRes.isSuccess } ?: toolRes.rawResult).trim()
                if (rawRes.isNotBlank()) {
                    executedResults.add(rawRes)
                    val lowerTool = tool.lowercase()
                    if (rawRes.startsWith("[SYSTEM]") ||
                        rawRes.startsWith("[MULTI_CONTACT]") ||
                        lowerTool.startsWith("analyze_") ||
                        lowerTool.startsWith("selfie_analyze") ||
                        lowerTool == "photo_analyze" ||
                        lowerTool == "read_screen" ||
                        lowerTool.startsWith("read_app") ||
                        lowerTool.startsWith("search") ||
                        lowerTool.startsWith("live_info") ||
                        lowerTool.startsWith("get_weather") ||
                        lowerTool.startsWith("news")
                    ) {
                        needsGeminiSummary = true
                    }
                }
            }

            val combinedRaw = executedResults.joinToString("\n").trim()

            // Feed tool outputs (including Vision/Screen/Camera/Search/Weather/Multi-contact) back to Gemini
            // so chat produces the same natural, complete response as voice mode.
            if (needsGeminiSummary && combinedRaw.isNotBlank() && !combinedRaw.startsWith("[PLAN_LOCKED]")) {
                try {
                    val followUpPrompt = """
                        User asked: "$command"
                        Tool outputs:
                        $combinedRaw

                        Reply naturally, accurately, and concisely in $userLang based strictly on the tool outputs above. Do NOT output any [TOOL:...] tags.
                    """.trimIndent()
                    val summaryRaw = GeminiLiveClient.sendTurn(
                        apiKey = apiKey,
                        userText = followUpPrompt,
                        systemPrompt = systemPrompt,
                        timeoutMs = 25_000L
                    ).trim()
                    val cleanSummary = SpokenResponseFormatter.cleanForDisplay(
                        summaryRaw.replace(toolRegex, "").trim(),
                        prefs.userName
                    )
                    if (cleanSummary.isNotBlank()) {
                        SubscriptionManager.recordSpokenCredits(context, spokenText = cleanSummary)
                        return@withContext cleanSummary
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Chat follow-up summary failed, returning direct tool output: ${e.message}")
                }
            }

            if (combinedRaw.isNotBlank()) {
                val cleanedResult = combinedRaw
                    .replace(Regex("\\[PLAN_LOCKED\\]\\s*"), "")
                    .replace(Regex("\\[SYSTEM\\]\\s*"), "")
                    .replace(Regex("\\[MULTI_CONTACT\\]\\s*"), "")
                    .trim()
                val res = SpokenResponseFormatter.cleanForDisplay(cleanedResult, prefs.userName)
                SubscriptionManager.recordSpokenCredits(context, spokenText = res)
                return@withContext res
            }

            if (cleanedToolTag.isNotBlank()) {
                val res = SpokenResponseFormatter.cleanForDisplay(cleanedToolTag, prefs.userName)
                SubscriptionManager.recordSpokenCredits(context, spokenText = res)
                return@withContext res
            }

            val doneText = if (userLang.equals("english", ignoreCase = true)) {
                "Done, $callName!"
            } else {
                "Ho gaya $callName!"
            }
            return@withContext doneText
        }

        // Clean the text response (remove tool tags, formatting)
        val finalReply = SpokenResponseFormatter.cleanForDisplay(cleanedToolTag, prefs.userName)
        SubscriptionManager.recordSpokenCredits(context, spokenText = finalReply)
        return@withContext finalReply
    }
}
