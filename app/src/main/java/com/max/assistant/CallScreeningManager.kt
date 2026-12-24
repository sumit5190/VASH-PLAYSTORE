package com.max.assistant

import android.content.Context
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ScreenedCallSummary(
    val id: String,
    val callerName: String,
    val callerNumber: String,
    val reason: String,
    val decision: String, // "RING" or "REJECT"
    val replyToCaller: String,
    val summary: String,
    val durationSec: Int,
    val timestampMs: Long,
    val isSimulated: Boolean = false
) {
    val isRing: Boolean get() = decision.equals("RING", ignoreCase = true)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("callerName", callerName)
        put("callerNumber", callerNumber)
        put("reason", reason)
        put("decision", decision)
        put("replyToCaller", replyToCaller)
        put("summary", summary)
        put("durationSec", durationSec)
        put("timestampMs", timestampMs)
        put("isSimulated", isSimulated)
    }

    companion object {
        fun fromJson(obj: JSONObject): ScreenedCallSummary? {
            return try {
                ScreenedCallSummary(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    callerName = obj.optString("callerName", "Unknown"),
                    callerNumber = obj.optString("callerNumber", "Unknown"),
                    reason = obj.optString("reason", ""),
                    decision = obj.optString("decision", "REJECT"),
                    replyToCaller = obj.optString("replyToCaller", ""),
                    summary = obj.optString("summary", ""),
                    durationSec = obj.optInt("durationSec", 25),
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                    isSimulated = obj.optBoolean("isSimulated", false)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Manages the optional AI Call Screening Add-on (₹199/mo · 30 unknown calls · 45s cap).
 *
 * Uses Gemini API (with instant rule-based fallback if offline/no key) to evaluate
 * an unknown caller's name and reason and return RING (genuine) or REJECT (spam/robocall).
 */
object CallScreeningManager {
    private const val TAG = "CallScreeningManager"
    // Master kill-switch: keep false while paused/excluded from Google Play review
    const val FEATURE_ENABLED_FOR_RELEASE = false
    const val ADDON_PRICE_INR = 199
    const val ADDON_MONTHLY_CALLS = 30
    const val MAX_SCREENING_SECONDS = 45
    private const val MAX_HISTORY_ITEMS = 50

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .build()

    // Ultra-fast client for checking screened caller info during live incoming ring
    private val fastClient = OkHttpClient.Builder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(1800, TimeUnit.MILLISECONDS)
        .build()

    private const val AUDIO_DIR = "call_screening_audio"
    private const val RING_CONTEXT_TTL_MS = 90_000L

    @Volatile
    private var pendingRingContext: ScreenedCallSummary? = null

    private var savedAudioPlayer: MediaPlayer? = null

    // Anti-loop guard: track recently forwarded unknown numbers (90s cooldown)
    private val recentlyForwarded = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val DEFAULT_EXOTEL_VIRTUAL_LAST10 = "7948502669"

    private val _history = MutableStateFlow<List<ScreenedCallSummary>>(emptyList())
    val history: StateFlow<List<ScreenedCallSummary>> = _history.asStateFlow()

    @Volatile
    private var loaded = false

    fun loadHistory(context: Context): List<ScreenedCallSummary> {
        val prefs = AppPreferences(context.applicationContext)
        val parsed = mutableListOf<ScreenedCallSummary>()
        try {
            val arr = JSONArray(prefs.callScreeningHistoryJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                ScreenedCallSummary.fromJson(obj)?.let { parsed.add(it) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse call screening history: ${e.message}")
        }
        _history.value = parsed
        loaded = true
        return parsed
    }

    fun getHistory(context: Context): List<ScreenedCallSummary> {
        if (!loaded) loadHistory(context)
        return _history.value
    }

    fun saveSummary(context: Context, entry: ScreenedCallSummary) {
        val prefs = AppPreferences(context.applicationContext)
        if (!loaded) loadHistory(context)
        val updated = (listOf(entry) + _history.value).take(MAX_HISTORY_ITEMS)
        _history.value = updated
        val arr = JSONArray()
        updated.forEach { arr.put(it.toJson()) }
        prefs.callScreeningHistoryJson = arr.toString()
        if (!entry.isSimulated) {
            prefs.callScreeningCallsUsed = (prefs.callScreeningCallsUsed + 1)
                .coerceAtMost(prefs.callScreeningCallsLimit)
        }
        if (entry.isRing) {
            pendingRingContext = entry
        }
        saveAnnouncementAudioLocally(context, entry)
    }

    /**
     * Returns a fresh screened RING context (local cache first, then fast 1.8s server check).
     * If offline or unreachable, returns null immediately so the phone rings normally with zero delay!
     */
    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeLast10(raw: String?): String {
        val digits = raw.orEmpty().filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else digits
    }

    fun isVirtualScreeningNumber(context: Context, incomingNumber: String?): Boolean {
        val inLast10 = normalizeLast10(incomingNumber)
        if (inLast10.length < 10) return false
        val prefs = AppPreferences(context.applicationContext)
        val configured = normalizeLast10(prefs.callScreeningVirtualNumber).ifBlank { DEFAULT_EXOTEL_VIRTUAL_LAST10 }
        return inLast10 == configured || inLast10 == DEFAULT_EXOTEL_VIRTUAL_LAST10
    }

    /**
     * Decides whether an incoming unknown call should be silently busy-forwarded (*67*<ExoPhone>#)
     * so REAL Max (Gemini Live) screens the caller before ringing the owner.
     *
     * Always returns FALSE (direct normal ring!) when:
     *  - Add-on or toggle is disabled
     *  - Caller is a saved contact
     *  - Caller is our own Exotel virtual number calling back after screening
     *  - Internet is OFF (never miss a call while offline!)
     *  - Monthly screening quota is exhausted
     *  - Number was already forwarded within the last 90 seconds (anti-loop!)
     */
    fun shouldDivertUnknownCallToMax(
        context: Context,
        incomingNumber: String,
        isSavedContact: Boolean
    ): Boolean {
        if (!FEATURE_ENABLED_FOR_RELEASE) return false
        if (isSavedContact) return false
        val prefs = AppPreferences(context.applicationContext)
        if (!prefs.isCallScreeningAddonActive || !prefs.isCallScreeningEnabled) return false
        val inLast10 = normalizeLast10(incomingNumber)
        if (inLast10.length < 10) return false
        if (isVirtualScreeningNumber(context, incomingNumber)) return false
        if (prefs.callScreeningCallsUsed >= prefs.callScreeningCallsLimit) return false
        if (!isNetworkAvailable(context)) {
            Log.i(TAG, "📶 Offline — skipping AI call screening, ringing directly")
            return false
        }
        val now = System.currentTimeMillis()
        val lastFwd = recentlyForwarded[inLast10] ?: 0L
        if (now - lastFwd < RING_CONTEXT_TTL_MS) {
            Log.i(TAG, "🔁 Anti-loop: $inLast10 was already diverted recently — ringing directly")
            return false
        }
        recentlyForwarded[inLast10] = now
        return true
    }

    fun getFreshLocalRingContext(): ScreenedCallSummary? {
        val ctx = pendingRingContext ?: return null
        val age = System.currentTimeMillis() - ctx.timestampMs
        return if (age in 0..RING_CONTEXT_TTL_MS) ctx else {
            pendingRingContext = null
            null
        }
    }

    suspend fun fetchLatestRingContext(context: Context): ScreenedCallSummary? = withContext(Dispatchers.IO) {
        if (!FEATURE_ENABLED_FOR_RELEASE) return@withContext null
        getFreshLocalRingContext()?.let { return@withContext it }
        val prefs = AppPreferences(context.applicationContext)
        if (!prefs.isCallScreeningAddonActive || !prefs.isCallScreeningEnabled) return@withContext null
        val uid = prefs.userUid.ifBlank { "default" }
        return@withContext try {
            val base = AppConfig.SERVER_BASE_URL.trimEnd('/')
            val url = "$base/api/playstore/call-screening/latest-ring?uid=${URLEncoder.encode(uid, "UTF-8")}"
            val req = Request.Builder().url(url).get().build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.optBoolean("hasPendingRing", false)) return@withContext null
                val ringObj = json.optJSONObject("ring") ?: return@withContext null
                val entry = ScreenedCallSummary.fromJson(ringObj) ?: return@withContext null
                pendingRingContext = entry
                saveSummary(context.applicationContext, entry)
                entry
            }
        } catch (_: Exception) {
            // Offline / unreachable -> fail open to normal direct ring!
            null
        }
    }

    fun consumeRingContext() {
        pendingRingContext = null
    }

    /**
     * Saves the spoken Max screening reply/summary to local storage so it can play offline anytime.
     */
    fun saveAnnouncementAudioLocally(context: Context, entry: ScreenedCallSummary) {
        val appCtx = context.applicationContext
        val dir = File(appCtx.filesDir, AUDIO_DIR).apply { mkdirs() }
        val outFile = File(dir, "${entry.id}.wav")
        if (outFile.exists()) return
        try {
            var ttsRef: TextToSpeech? = null
            ttsRef = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        ttsRef?.language = Locale("hi", "IN")
                        val spoken = "${entry.callerName}. ${entry.reason}. ${entry.replyToCaller}"
                        ttsRef?.synthesizeToFile(spoken, null, outFile, entry.id)
                    } catch (e: Exception) {
                        Log.w(TAG, "synthesizeToFile failed: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline audio save skipped: ${e.message}")
        }
    }

    fun playSavedAnnouncement(context: Context, entry: ScreenedCallSummary) {
        val appCtx = context.applicationContext
        val audioFile = File(File(appCtx.filesDir, AUDIO_DIR), "${entry.id}.wav")
        if (audioFile.exists() && audioFile.length() > 1000L) {
            try {
                savedAudioPlayer?.release()
                savedAudioPlayer = MediaPlayer().apply {
                    setDataSource(audioFile.absolutePath)
                    prepare()
                    start()
                }
                return
            } catch (e: Exception) {
                Log.w(TAG, "Saved wav playback failed, falling back to OfflineTTS: ${e.message}")
            }
        }
        // Fallback to instant OfflineTTS
        val spoken = "${entry.callerName}. ${entry.reason}. ${entry.replyToCaller}"
        OfflineTTS.speak(appCtx, spoken)
    }

    suspend fun syncServerConfig(context: Context): String = withContext(Dispatchers.IO) {
        if (!FEATURE_ENABLED_FOR_RELEASE) return@withContext ""
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        return@withContext try {
            val base = AppConfig.SERVER_BASE_URL.trimEnd('/')
            val req = Request.Builder().url("$base/api/playstore/call-screening/config").get().build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext prefs.callScreeningVirtualNumber
                val json = JSONObject(resp.body?.string().orEmpty())
                val vnum = json.optString("virtualNumber", "").trim()
                if (vnum.isNotBlank()) {
                    prefs.callScreeningVirtualNumber = vnum
                }
                vnum
            }
        } catch (_: Exception) {
            prefs.callScreeningVirtualNumber
        }
    }

    /**
     * Registers the owner's real SIM number with the backend so ONE shared Exotel virtual number
     * dynamically routes forwarded calls to the right user's phone & Firebase UID.
     */
    suspend fun registerOwnerPhone(context: Context, phone: String, enabled: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        val uid = prefs.userUid.trim()
        val cleanDigits = phone.filter { it.isDigit() }
        if (uid.isBlank() || cleanDigits.length < 10) return@withContext false
        return@withContext try {
            val base = AppConfig.SERVER_BASE_URL.trimEnd('/')
            val payload = JSONObject().apply {
                put("uid", uid)
                put("phone", cleanDigits.takeLast(10))
                put("user_name", prefs.fullName.ifBlank { prefs.userName }.ifBlank { "Boss" })
                put("enabled", enabled)
            }
            val req = Request.Builder()
                .url("$base/api/playstore/call-screening/register-phone")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp -> resp.isSuccessful }
        } catch (e: Exception) {
            Log.w(TAG, "registerOwnerPhone failed: ${e.message}")
            false
        }
    }

    fun clearHistory(context: Context) {
        val prefs = AppPreferences(context.applicationContext)
        _history.value = emptyList()
        prefs.callScreeningHistoryJson = "[]"
        loaded = true
    }

    fun remainingCalls(context: Context): Int {
        val prefs = AppPreferences(context.applicationContext)
        return (prefs.callScreeningCallsLimit - prefs.callScreeningCallsUsed).coerceAtLeast(0)
    }

    fun buildGreeting(userName: String): String {
        val cleanName = userName.trim().ifBlank { "the user" }
        return "Hello, main $cleanName ki AI assistant Max bol rahi hoon. Kripya apna naam aur kis kaam se call kiya hai batayein."
    }

    /**
     * Evaluates an unknown caller's response using Gemini AI (strict 45s decision logic).
     * Falls back seamlessly to smart on-device classification if no API key or network error.
     */
    suspend fun evaluateCaller(
        context: Context,
        callerNumber: String,
        callerUtterance: String,
        durationSec: Int = 28,
        isSimulated: Boolean = true
    ): ScreenedCallSummary = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        val apiKey = prefs.googleApiKey.trim()
        val cappedDuration = durationSec.coerceIn(5, MAX_SCREENING_SECONDS)

        val aiResult = if (apiKey.length >= 10) {
            evaluateWithGemini(apiKey, prefs.fullName.ifBlank { prefs.userName }, callerUtterance)
        } else {
            null
        } ?: evaluateLocally(callerUtterance)

        val entry = ScreenedCallSummary(
            id = UUID.randomUUID().toString(),
            callerName = aiResult.callerName,
            callerNumber = callerNumber.ifBlank { "+91 98XXXXXX10" },
            reason = aiResult.reason,
            decision = aiResult.decision,
            replyToCaller = aiResult.replyToCaller,
            summary = aiResult.summary,
            durationSec = cappedDuration,
            timestampMs = System.currentTimeMillis(),
            isSimulated = isSimulated
        )
        saveSummary(appCtx, entry)
        entry
    }

    private data class ScreeningDecision(
        val decision: String,
        val callerName: String,
        val reason: String,
        val replyToCaller: String,
        val summary: String
    )

    private fun evaluateWithGemini(
        apiKey: String,
        userName: String,
        callerUtterance: String
    ): ScreeningDecision? {
        return try {
            val prompt = """
You are Max, a sharp AI call-screening assistant answering an unknown phone call for ${userName.ifBlank { "Boss" }}.
Your strict job is to decide within 45 seconds: RING (real important caller) or REJECT (spam, sales, loan, credit card, insurance, robocall, scam, silent/unclear).

Caller said: "$callerUtterance"

Respond ONLY with valid JSON (no markdown fences):
{
  "decision": "RING" or "REJECT",
  "callerName": "short name or Unknown",
  "reason": "short reason in 5-10 words",
  "replyToCaller": "short polite Hinglish line (max 18 words) to say before ringing or disconnecting",
  "summary": "1 crisp line summary for the owner's call history"
}
""".trimIndent()

            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().apply {
                        put("text", prompt)
                    }))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.1)
                    put("maxOutputTokens", 220)
                    put("responseMimeType", "application/json")
                })
            }

            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Gemini screen HTTP ${resp.code}")
                    return null
                }
                val rawBody = resp.body?.string().orEmpty()
                val root = JSONObject(rawBody)
                val text = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text", "")
                    .orEmpty()
                    .trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()

                if (text.isBlank()) return null
                val parsed = JSONObject(text)
                val rawDecision = parsed.optString("decision", "REJECT").uppercase()
                val decision = if (rawDecision == "RING") "RING" else "REJECT"
                ScreeningDecision(
                    decision = decision,
                    callerName = parsed.optString("callerName", "Unknown").ifBlank { "Unknown" },
                    reason = parsed.optString("reason", "Unknown call").ifBlank { "Unknown call" },
                    replyToCaller = parsed.optString(
                        "replyToCaller",
                        if (decision == "RING") "Ek second, main call connect kar rahi hoon." else "Dhanyawaad, abhi interest nahi hai."
                    ),
                    summary = parsed.optString("summary", "Screened call: $decision")
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gemini call screening fallback: ${e.message}")
            null
        }
    }

    private fun evaluateLocally(callerUtterance: String): ScreeningDecision {
        val text = callerUtterance.lowercase().trim()
        if (text.length < 4) {
            return ScreeningDecision(
                decision = "REJECT",
                callerName = "Silent / Bot",
                reason = "No clear name or reason provided",
                replyToCaller = "Koi jawab nahi mila, call disconnect kar rahi hoon.",
                summary = "Rejected silent or automated robocall."
            )
        }

        val spamKeywords = listOf(
            "loan", "credit card", "insurance", "offer", "policy", "personal loan",
            "emi", "bank offer", "scheme", "lottery", "win", "discount", "trading",
            "crypto", "telemarket", "sales", "investment", "pre-approved", "pre approved",
            "kyc", "account block", "otp", "press 1", "dabaayein", "cashback"
        )
        val genuineKeywords = listOf(
            "delivery", "swiggy", "zomato", "amazon", "flipkart", "blinkit", "zepto",
            "courier", "parcel", "gate", "bahar", "friend", "dost", "bhai", "mummy",
            "papa", "urgent", "emergency", "hospital", "doctor", "office", "meeting",
            "interview", "cab", "uber", "ola", "rapido"
        )

        val isSpam = spamKeywords.any { text.contains(it) }
        val isGenuine = genuineKeywords.any { text.contains(it) }

        return if (isSpam && !isGenuine) {
            ScreeningDecision(
                decision = "REJECT",
                callerName = "Spam / Sales",
                reason = "Promotional or spam call detected",
                replyToCaller = "Dhanyawaad, unhe is offer me interest nahi hai. Goodbye.",
                summary = "Spam call blocked automatically: \"${callerUtterance.take(70)}\""
            )
        } else if (isGenuine || text.split(" ").size >= 4) {
            ScreeningDecision(
                decision = "RING",
                callerName = "Caller",
                reason = callerUtterance.take(60),
                replyToCaller = "Ek second rukiye, main abhi call connect kar rahi hoon.",
                summary = "Genuine call forwarded to ring: \"${callerUtterance.take(70)}\""
            )
        } else {
            ScreeningDecision(
                decision = "REJECT",
                callerName = "Unknown",
                reason = "Reason unclear within 45s",
                replyToCaller = "Naam aur kaam clear nahi hua, call cut kar rahi hoon.",
                summary = "Rejected unclear call: \"${callerUtterance.take(70)}\""
            )
        }
    }
}
