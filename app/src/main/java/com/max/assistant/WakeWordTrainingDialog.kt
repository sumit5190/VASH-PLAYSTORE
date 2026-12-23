package com.max.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private object GeminiVoiceSpeaker {
    private const val TAG = "GeminiVoiceSpeaker"
    private const val GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/gemini-4-live:generateContent"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(18, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private var currentMediaPlayer: MediaPlayer? = null

    fun stop() {
        try {
            currentMediaPlayer?.stop()
            currentMediaPlayer?.release()
        } catch (_: Exception) {}
        currentMediaPlayer = null
        OfflineTTS.stop()
    }

    private fun pcmToWav(pcmData: ByteArray, sampleRate: Int = 24000, channels: Int = 1, bitsPerSample: Int = 16): ByteArray {
        val totalAudioLen = pcmData.size.toLong()
        val totalDataLen = totalAudioLen + 36
        val byteRate = (sampleRate * channels * bitsPerSample / 8).toLong()
        val header = ByteArray(44)

        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        header[16] = 16
        header[17] = 0
        header[18] = 0
        header[19] = 0
        header[20] = 1 // PCM
        header[21] = 0
        header[22] = channels.toByte()
        header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = (channels * bitsPerSample / 8).toByte()
        header[33] = 0
        header[34] = bitsPerSample.toByte()
        header[35] = 0
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xff).toByte()
        header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
        header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
        header[43] = ((totalAudioLen shr 24) and 0xff).toByte()

        return header + pcmData
    }

    suspend fun speak(
        context: Context,
        apiKey: String,
        text: String,
        onStart: (() -> Unit)? = null,
        onDone: () -> Unit
    ) {
        stop()
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            withContext(Dispatchers.Main) {
                onStart?.invoke()
                OfflineTTS.speak(context, text)
            }
            delay(2200L)
            withContext(Dispatchers.Main) {
                onDone()
            }
            return
        }

        withContext(Dispatchers.IO) {
            var playedWithGemini = false
            try {
                val jsonPayload = JSONObject().apply {
                    put("contents", JSONArray().apply {
                        put(JSONObject().apply {
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("text", "Speak directly in natural Hindi: $text")
                                })
                            })
                        })
                    })
                    put("generationConfig", JSONObject().apply {
                        put("responseModalities", JSONArray().apply {
                            put("AUDIO")
                        })
                        put("speechConfig", JSONObject().apply {
                            put("voiceConfig", JSONObject().apply {
                                put("prebuiltVoiceConfig", JSONObject().apply {
                                    put("voiceName", "Aoede")
                                })
                            })
                        })
                    })
                }

                val mediaType = "application/json; charset=utf-8".toMediaType()
                val body = jsonPayload.toString().toRequestBody(mediaType)
                val request = Request.Builder()
                    .url("$GEMINI_ENDPOINT?key=$cleanKey")
                    .post(body)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bodyStr = response.body?.string() ?: ""
                        val resJson = JSONObject(bodyStr)
                        val candidates = resJson.optJSONArray("candidates")
                        val firstCandidate = candidates?.optJSONObject(0)
                        val content = firstCandidate?.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        val part = parts?.optJSONObject(0)
                        val inlineData = part?.optJSONObject("inlineData") ?: part?.optJSONObject("inline_data")
                        val base64Data = inlineData?.optString("data", "") ?: ""

                        if (base64Data.isNotBlank()) {
                            val rawBytes = android.util.Base64.decode(base64Data, android.util.Base64.DEFAULT)
                            val wavBytes = if (rawBytes.size >= 4 &&
                                rawBytes[0] == 'R'.code.toByte() &&
                                rawBytes[1] == 'I'.code.toByte() &&
                                rawBytes[2] == 'F'.code.toByte() &&
                                rawBytes[3] == 'F'.code.toByte()
                            ) {
                                rawBytes
                            } else {
                                pcmToWav(rawBytes, sampleRate = 24000)
                            }

                            val tempFile = File.createTempFile("max_tts_", ".wav", context.cacheDir)
                            tempFile.writeBytes(wavBytes)

                            withContext(Dispatchers.Main) {
                                onStart?.invoke()
                                val mp = MediaPlayer().apply {
                                    setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                            .build()
                                    )
                                    setDataSource(tempFile.absolutePath)
                                    prepare()
                                    setOnCompletionListener {
                                        it.release()
                                        tempFile.delete()
                                        currentMediaPlayer = null
                                        onDone()
                                    }
                                    start()
                                }
                                currentMediaPlayer = mp
                            }
                            playedWithGemini = true
                        }
                    } else {
                        Log.w(TAG, "Gemini TTS HTTP fail: ${response.code} ${response.message}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gemini TTS error: ${e.message}")
            }

            if (!playedWithGemini) {
                withContext(Dispatchers.Main) {
                    onStart?.invoke()
                    OfflineTTS.speak(context, text)
                }
                delay(2200L)
                withContext(Dispatchers.Main) {
                    onDone()
                }
            }
        }
    }
}

private object TrainingTokens {
    val BgDeep = Color(0xFF090D16)
    val CardSurface = Color(0xFF131B2E)
    val InputSurface = Color(0xFF0C1220)
    val BorderCard = Color(0xFF334155).copy(alpha = 0.65f)
    val AccentPurple = Color(0xFFE2E8F0)
    val AccentIndigo = Color(0xFFD4AF37)
    val BrandGradient = listOf(Color(0xFFF3C64F), Color(0xFFD4AF37), Color(0xFFE2E8F0))
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val StateSuccess = Color(0xFF4ADE80)
}

/**
 * Calculates Levenshtein distance between two strings
 */
private fun levenshteinDistance(s1: String, s2: String): Int {
    val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
    for (i in 0..s1.length) dp[i][0] = i
    for (j in 0..s2.length) dp[0][j] = j

    for (i in 1..s1.length) {
        for (j in 1..s2.length) {
            val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
            dp[i][j] = minOf(
                dp[i - 1][j] + 1,
                dp[i][j - 1] + 1,
                dp[i - 1][j - 1] + cost
            )
        }
    }
    return dp[s1.length][s2.length]
}

/**
 * Checks if a word is phonetic or edit-distance close to "MAX" (starts with 'm', ~3 letters, ending in max-like sounds)
 */
private fun isMaxLike(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return false

    // 1. Hindi Devanagari variations ('मैक्स', 'माक्स', 'मॅक्स', 'मेक्स', 'मैक')
    val hindiDevanagariVariants = setOf("मैक्स", "माक्स", "मॅक्स", "मेक्स", "मैक", "मैक्सस")
    if (hindiDevanagariVariants.contains(trimmed)) return true
    if (trimmed.startsWith("म") && (trimmed.contains("क्स") || trimmed.contains("क") || trimmed.contains("स")) && trimmed.length in 2..6) {
        return true
    }

    // 2. English / Latin alphabet
    val clean = trimmed.lowercase().filter { it in 'a'..'z' }
    if (clean.isBlank()) return false

    val knownVariants = setOf(
        "max", "maxx", "maxxx", "mac", "mack", "macks", "macs",
        "mex", "mexx", "mak", "maks", "mag", "mags", "mix",
        "maax", "meks", "maqs", "mek", "mehs", "mask", "match", "matx"
    )
    if (knownVariants.contains(clean)) return true

    // Must start with 'm'
    if (!clean.startsWith("m")) return false

    // Length check: around 3 letters (3 to 4 characters)
    if (clean.length !in 3..4) return false

    // Ending phonetic sound for 'Max' (x, c, k, g, s, z, ch)
    val validEndings = listOf("x", "c", "k", "g", "s", "z", "ch")
    val endsWithMaxSound = validEndings.any { clean.endsWith(it) }

    // Distance to "max" must be <= 2 and must have a valid ending sound
    val dist = levenshteinDistance(clean, "max")
    return dist <= 2 && endsWithMaxSound
}

private fun normalizeMaxWord(word: String): String {
    val clean = word.lowercase().filter { it in 'a'..'z' }.trim()
    return if (clean.isNotBlank()) clean else word.trim()
}

private fun findMaxLikeWord(candidates: List<String>): String? {
    // 1. Check direct single tokens
    for (candidate in candidates) {
        val trimmed = candidate.trim()
        if (isMaxLike(trimmed)) {
            return normalizeMaxWord(trimmed)
        }
    }
    // 2. Check tokenized words (e.g. "hey max", "bolo max")
    for (candidate in candidates) {
        val tokens = candidate.split(Regex("\\s+"))
        for (token in tokens) {
            val trimmed = token.trim()
            if (isMaxLike(trimmed)) {
                return normalizeMaxWord(trimmed)
            }
        }
    }
    return null
}

/**
 * Returns localized prompt title and subtitle for step instructions
 */
private fun getStepPrompt(step: Int, language: String): Pair<String, String> {
    val lang = language.lowercase().trim()
    return when {
        lang == "hindi" -> {
            val title = when (step) {
                1 -> "बोलिए: 'MAX' (1st time)"
                2 -> "फिर से बोलिए: 'MAX' (2nd time)"
                else -> "आखिरी बार बोलिए: 'MAX' (3rd time)"
            }
            val subtitle = "कृपया 3 बार साफ आवाज में 'MAX' बोलें"
            title to subtitle
        }
        lang == "english" -> {
            val title = when (step) {
                1 -> "Say: 'MAX' (1st time)"
                2 -> "Say it again: 'MAX' (2nd time)"
                else -> "One last time: 'MAX' (3rd time)"
            }
            val subtitle = "Please say 'MAX' clearly 3 times"
            title to subtitle
        }
        else -> { // Hinglish / Default
            val title = when (step) {
                1 -> "Bolo: 'MAX' (1st time)"
                2 -> "Dobara bolo: 'MAX' (2nd time)"
                else -> "Aakhri baar bolo: 'MAX' (3rd time)"
            }
            val subtitle = "Aawaaz seekhne ke liye 3 baar 'MAX' bolein"
            title to subtitle
        }
    }
}

/**
 * ═══════════════════════════════════════════════════════════════════════
 * WAKE WORD VOICE CALIBRATION (Say "MAX" 3 Times)
 * ═══════════════════════════════════════════════════════════════════════
 * Records user's voice 3 times to capture their exact pronunciation & accent.
 * Silent prompt in user's selected language, live speech text display below,
 * validates MAX similarity, and auto-advances when 3 steps are complete!
 */
@Composable
fun WakeWordTrainingContent(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    onCompleted: (List<String>) -> Unit,
    onCancel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember { AppPreferences(context) }
    val scope = rememberCoroutineScope()

    var currentStep by remember { mutableStateOf(1) } // 1, 2, 3, or 4 (Done)
    val recordedWords = remember { mutableStateListOf<String>() }
    var isListening by remember { mutableStateOf(false) }
    var isModelSpeaking by remember { mutableStateOf(false) }
    var isRejected by remember { mutableStateOf(false) }
    var lastCapturedWord by remember { mutableStateOf("") }
    var rmsLevel by remember { mutableStateOf(0f) }
    var statusMessage by remember { mutableStateOf("Initializing...") }

    val hasMicPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    var permissionGranted by remember { mutableStateOf(hasMicPermission) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
    }

    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var isDialogActive by remember { mutableStateOf(true) }
    var consecutiveErrors by remember { mutableIntStateOf(0) }
    var retryJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun stopListeningSafe() {
        retryJob?.cancel()
        retryJob = null
        val old = speechRecognizer
        speechRecognizer = null
        isListening = false
        if (old != null) {
            try {
                old.cancel()
            } catch (_: Exception) {}
            try {
                old.destroy()
            } catch (_: Exception) {}
        }
    }

    fun finishTraining(words: List<String>) {
        val finalWords = words.toMutableList()
        if (!finalWords.contains("max")) {
            finalWords.add(0, "max")
        }
        if (!finalWords.contains("hello max")) {
            finalWords.add("hello max")
        }
        if (!finalWords.contains("hey max")) {
            finalWords.add("hey max")
        }
        prefs.saveCustomWakeWords(finalWords.distinct())
        prefs.isWakeWordTrained = true
        WakeWordService.activeInstance?.reloadWakeWordVocabulary()
        statusMessage = "Voice Successfully Calibrated!"

        scope.launch {
            delay(500L)
            onCompleted(finalWords)
        }
    }

    fun acceptMaxWordForStep(step: Int, detectedWord: String, allMatches: List<String>) {
        isRejected = false
        lastCapturedWord = detectedWord
        statusMessage = "Suna: '$detectedWord' ✓"

        for (match in allMatches) {
            val cleanFull = match.lowercase().trim().replace(Regex("[,!?.()]"), " ").replace(Regex("\\s+"), " ")
            if ((cleanFull.startsWith("hello ") || cleanFull.startsWith("hey ") || cleanFull.startsWith("ok ")) &&
                cleanFull.split(" ").any { isMaxLike(it) } &&
                !recordedWords.contains(cleanFull)
            ) {
                recordedWords.add(cleanFull)
            }
            val tokens = match.split(Regex("\\s+"))
            for (t in tokens) {
                if (isMaxLike(t)) {
                    val norm = normalizeMaxWord(t)
                    if (norm.isNotBlank() && !recordedWords.contains(norm)) {
                        recordedWords.add(norm)
                    }
                }
            }
        }
        if (!recordedWords.contains(detectedWord)) {
            recordedWords.add(detectedWord)
        }

        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        stopListeningSafe()

        scope.launch {
            delay(450L)
            if (!isDialogActive || currentStep != step) return@launch
            if (step < 3) {
                currentStep = step + 1
            } else {
                currentStep = 4 // Completed all 3!
                finishTraining(recordedWords)
            }
        }
    }

    fun startListeningOnly(step: Int) {
        if (!permissionGranted || !isDialogActive || currentStep != step || step > 3) return
        stopListeningSafe()

        val (title, _) = getStepPrompt(step, prefs.language)
        statusMessage = "$title..."
        isListening = true
        var stepAccepted = false

        try {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                Log.w("WakeWordTraining", "SpeechRecognizer not available on device")
                statusMessage = "Microphone not available"
                return
            }

            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (!isDialogActive || stepAccepted) return
                    consecutiveErrors = 0
                    isListening = true
                    val (readyTitle, _) = getStepPrompt(step, prefs.language)
                    statusMessage = "$readyTitle ($step/3)"
                }

                override fun onBeginningOfSpeech() {
                    if (!stepAccepted) {
                        statusMessage = "Aawaaz detect hui..."
                    }
                }

                override fun onRmsChanged(rmsdB: Float) {
                    rmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                    if (!stepAccepted) {
                        statusMessage = "Sun liya! Check ho raha hai..."
                    }
                }

                override fun onError(error: Int) {
                    isListening = false
                    if (!isDialogActive || stepAccepted || currentStep != step) return
                    Log.d("WakeWordTraining", "SpeechRecognizer error: $error (step=$step)")

                    consecutiveErrors++
                    statusMessage = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic permission allow karein"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT -> "Mic tayyar ho raha hai, 'MAX' bolein..."
                        else -> "Aapki aawaaz nahi suni. Dobara bolein: 'MAX'"
                    }

                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || consecutiveErrors >= 8) {
                        stopListeningSafe()
                        statusMessage = "Mic par tap karke 'MAX' bolein"
                        return
                    }

                    val retryDelay = when (error) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1100L
                        SpeechRecognizer.ERROR_CLIENT -> 700L
                        else -> 800L
                    }
                    retryJob?.cancel()
                    retryJob = scope.launch {
                        delay(retryDelay)
                        if (isDialogActive && currentStep == step && !isModelSpeaking && !stepAccepted) {
                            startListeningOnly(step)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    if (!isDialogActive || stepAccepted || currentStep != step) return

                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val validMatches = matches?.filter { it.isNotBlank() } ?: emptyList()

                    if (validMatches.isEmpty()) {
                        statusMessage = "Kuch sunai nahi diya. Kripya bolein: 'MAX'"
                        retryJob?.cancel()
                        retryJob = scope.launch {
                            delay(750L)
                            if (isDialogActive && currentStep == step && !stepAccepted) {
                                startListeningOnly(step)
                            }
                        }
                        return
                    }

                    val rawSpoken = validMatches.first().trim()
                    val detectedMaxWord = findMaxLikeWord(validMatches)

                    if (detectedMaxWord == null) {
                        isRejected = true
                        lastCapturedWord = rawSpoken
                        statusMessage = "Suna: '$rawSpoken' ❌ ('MAX' jaisa nahi laga)"

                        retryJob?.cancel()
                        retryJob = scope.launch {
                            delay(1000L)
                            if (isDialogActive && currentStep == step && !stepAccepted) {
                                startListeningOnly(step)
                            }
                        }
                        return
                    }

                    stepAccepted = true
                    acceptMaxWordForStep(step, detectedMaxWord, validMatches)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (!isDialogActive || stepAccepted || currentStep != step) return
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val validMatches = matches?.filter { it.isNotBlank() } ?: emptyList()
                    val partial = validMatches.firstOrNull() ?: return

                    lastCapturedWord = partial
                    val detectedMaxWord = findMaxLikeWord(validMatches)
                    if (detectedMaxWord != null) {
                        stepAccepted = true
                        isListening = false
                        acceptMaxWordForStep(step, detectedMaxWord, validMatches)
                    } else {
                        statusMessage = "Sun raha hoon: '$partial'"
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e("WakeWordTraining", "Error starting speech recognition: ${e.message}")
            isListening = false
            statusMessage = "Mic error: ${e.message}"
        }
    }

    val startListeningForStep: (Int) -> Unit = { step ->
        if (permissionGranted && isDialogActive && step in 1..3) {
            isRejected = false
            lastCapturedWord = ""
            consecutiveErrors = 0
            stopListeningSafe()
            val (title, _) = getStepPrompt(step, prefs.language)
            statusMessage = title
            retryJob = scope.launch {
                delay(500L)
                if (isDialogActive && currentStep == step) {
                    startListeningOnly(step)
                }
            }
        }
    }

    LaunchedEffect(permissionGranted, currentStep) {
        if (permissionGranted && currentStep in 1..3) {
            startListeningForStep(currentStep)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDialogActive = false
            stopListeningSafe()
            GeminiVoiceSpeaker.stop()
        }
    }

    // Glowing infinite pulse
    val inf = rememberInfiniteTransition(label = "pulse")
    val pulseScale by inf.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(1400, easing = EaseOutQuad), RepeatMode.Restart),
        label = "pulse_s"
    )
    val pulseAlpha by inf.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1400, easing = EaseOutQuad), RepeatMode.Restart),
        label = "pulse_a"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .navigationBarsPadding()
            .background(TrainingTokens.CardSurface, RoundedCornerShape(24.dp))
            .border(1.dp, TrainingTokens.BorderCard, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "VOICE WAKE WORD TRAINING",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TrainingTokens.AccentPurple,
                    letterSpacing = 1.5.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (currentStep <= 3) "Say 'MAX' 3 Times" else "Calibration Complete!",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TrainingTokens.TextPrimary
                )
            }

            // Step Indicator Badge (1/3, 2/3, 3/3)
            Box(
                modifier = Modifier
                    .background(TrainingTokens.InputSurface, RoundedCornerShape(100.dp))
                    .border(1.dp, TrainingTokens.BorderCard, RoundedCornerShape(100.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (currentStep <= 3) "Step $currentStep / 3" else "3 / 3 Done",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (currentStep > 3) TrainingTokens.StateSuccess else TrainingTokens.AccentIndigo
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // 3-Step Visual Progress Dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (step in 1..3) {
                val isCompleted = step < currentStep || currentStep > 3
                val isCurrent = step == currentStep && currentStep <= 3
                val stepColor = when {
                    isCompleted -> TrainingTokens.StateSuccess
                    isCurrent -> TrainingTokens.AccentPurple
                    else -> TrainingTokens.BorderCard
                }
                val stepWeight = if (isCurrent) 1.5f else 1.0f

                Box(
                    modifier = Modifier
                        .weight(stepWeight)
                        .height(6.dp)
                        .background(stepColor, RoundedCornerShape(100.dp))
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        if (!permissionGranted) {
            // Permission Request Card
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .background(TrainingTokens.AccentPurple.copy(alpha = 0.15f), CircleShape)
                    .border(1.dp, TrainingTokens.AccentPurple.copy(alpha = 0.35f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Mic,
                    contentDescription = null,
                    tint = TrainingTokens.AccentPurple,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Microphone Permission Chahiye",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TrainingTokens.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "MAX ko aapki aawaaz sikhane ke liye audio permission grant karein.",
                fontSize = 12.5.sp,
                color = TrainingTokens.TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                colors = ButtonDefaults.buttonColors(containerColor = TrainingTokens.AccentIndigo),
                shape = RoundedCornerShape(100.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow Microphone", fontWeight = FontWeight.Bold, color = Color.White)
            }
        } else if (currentStep <= 3) {
            // Active Step (1, 2, or 3)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(116.dp)
            ) {
                if (isListening || isModelSpeaking) {
                    Box(
                        modifier = Modifier
                            .size(108.dp)
                            .scale(pulseScale)
                            .background(
                                (if (isModelSpeaking) TrainingTokens.AccentPurple else TrainingTokens.AccentIndigo)
                                    .copy(alpha = pulseAlpha),
                                CircleShape
                            )
                    )
                }

                // Interactive Mic Orb
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(88.dp)
                        .shadow(
                            elevation = if (isListening || isModelSpeaking) 16.dp else 4.dp,
                            shape = CircleShape,
                            ambientColor = TrainingTokens.AccentPurple.copy(alpha = 0.4f),
                            spotColor = TrainingTokens.AccentIndigo.copy(alpha = 0.4f)
                        )
                        .background(
                            brush = Brush.radialGradient(
                                colors = if (isModelSpeaking) listOf(Color(0xFFA855F7), Color(0xFF6B21A8))
                                else if (isRejected) listOf(Color(0xFFEF4444), Color(0xFF991B1B))
                                else if (isListening) listOf(Color(0xFF818CF8), Color(0xFF4F46E5))
                                else listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                            ),
                            shape = CircleShape
                        )
                        .border(
                            width = 2.dp,
                            color = if (isModelSpeaking) TrainingTokens.AccentPurple
                            else if (isRejected) Color(0xFFEF4444)
                            else if (isListening) TrainingTokens.AccentIndigo
                            else TrainingTokens.BorderCard,
                            shape = CircleShape
                        )
                        .clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, null) {
                            if (!isModelSpeaking) {
                                isRejected = false
                                startListeningOnly(currentStep)
                            }
                        }
                ) {
                    Icon(
                        imageVector = if (isModelSpeaking) Icons.Outlined.AutoAwesome else Icons.Outlined.Mic,
                        contentDescription = if (isModelSpeaking) "MAX Speaking" else "Mic",
                        tint = if (isRejected) Color(0xFFFCA5A5) else if (isListening || isModelSpeaking) Color.White else TrainingTokens.AccentPurple,
                        modifier = Modifier
                            .size(42.dp)
                            .scale(if (isListening) 1.0f + (rmsLevel * 0.25f) else 1.0f)
                    )
                }
            }

            val (stepTitle, stepSubtitle) = remember(currentStep, prefs.language) {
                getStepPrompt(currentStep, prefs.language)
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = stepTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TrainingTokens.TextPrimary
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = stepSubtitle,
                fontSize = 12.sp,
                color = TrainingTokens.TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(14.dp))

            // 📝 Live Detected Box: "jo bhi detect ho vo niche likh ke aaye"
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TrainingTokens.InputSurface, RoundedCornerShape(14.dp))
                    .border(
                        1.dp,
                        if (isRejected) Color(0xFFEF4444).copy(alpha = 0.5f)
                        else if (lastCapturedWord.isNotBlank() && !isListening) TrainingTokens.StateSuccess.copy(alpha = 0.5f)
                        else TrainingTokens.BorderCard,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "DETECTED SPEECH",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isRejected) Color(0xFFFCA5A5) else TrainingTokens.AccentPurple,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            isRejected && lastCapturedWord.isNotBlank() ->
                                "❌ Suna: \"$lastCapturedWord\"\n(Yeh 'MAX' se match nahi hua, dobara 'MAX' bolein)"
                            lastCapturedWord.isNotBlank() && !isListening ->
                                "✓ Suna: \"$lastCapturedWord\" (Matched!)"
                            isListening ->
                                statusMessage
                            else ->
                                "Microphone tayyar hai, 'MAX' bolein..."
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isRejected) Color(0xFFFCA5A5)
                        else if (lastCapturedWord.isNotBlank() && !isListening) TrainingTokens.StateSuccess
                        else TrainingTokens.TextSecondary,
                        textAlign = TextAlign.Center,
                        lineHeight = 17.sp
                    )
                }
            }

            if (recordedWords.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Verified: ",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TrainingTokens.TextSecondary
                    )
                    recordedWords.distinct().forEach { w ->
                        Box(
                            modifier = Modifier
                                .background(TrainingTokens.StateSuccess.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                .border(1.dp, TrainingTokens.StateSuccess.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "✓ $w",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TrainingTokens.StateSuccess
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Only retry mic listening — no fake button to bypass speaking!
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                OutlinedButton(
                    onClick = {
                        if (!isModelSpeaking) {
                            isRejected = false
                            startListeningOnly(currentStep)
                        }
                    },
                    shape = RoundedCornerShape(100.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isRejected) Color(0xFFEF4444).copy(alpha = 0.6f) else TrainingTokens.BorderCard
                    )
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = if (isRejected) Color(0xFFFCA5A5) else TrainingTokens.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (isRejected) "Dobara 'MAX' bolein" else "Retry Listening",
                        fontSize = 12.5.sp,
                        color = if (isRejected) Color(0xFFFCA5A5) else TrainingTokens.TextSecondary
                    )
                }
            }
        } else {
            // Step 4: Finished!
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .background(TrainingTokens.StateSuccess.copy(alpha = 0.15f), CircleShape)
                    .border(1.5.dp, TrainingTokens.StateSuccess.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Success",
                    tint = TrainingTokens.StateSuccess,
                    modifier = Modifier.size(42.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Voice Successfully Calibrated!",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TrainingTokens.StateSuccess
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "MAX ne aapki aawaaz seekh li hai. Ab aap 'Max' bolkar kabhi bhi activate kar sakte hain.",
                fontSize = 13.sp,
                color = TrainingTokens.TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            // Show list of captured variations
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TrainingTokens.InputSurface, RoundedCornerShape(14.dp))
                    .border(1.dp, TrainingTokens.BorderCard, RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = "TRAINED WAKE WORDS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TrainingTokens.AccentPurple,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val uniqueWords = (recordedWords + "max").distinct()
                    uniqueWords.forEach { w ->
                        Box(
                            modifier = Modifier
                                .background(TrainingTokens.AccentIndigo.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                .border(1.dp, TrainingTokens.AccentIndigo.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "✓ $w",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TrainingTokens.TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    onCompleted(recordedWords.toList())
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TrainingTokens.AccentIndigo)
            ) {
                Text("Start Using MAX", fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }

        // Cancel / Skip button if allowed
        if (onCancel != null && currentStep <= 3) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = {
                stopListeningSafe()
                onCancel()
            }) {
                Text("Skip for Now", fontSize = 12.sp, color = TrainingTokens.TextSecondary)
            }
        }
    }
}

/**
 * Dialog wrapper for First-time trigger or Settings re-training
 */
@Composable
fun WakeWordTrainingDialog(
    onDismiss: () -> Unit,
    onCompleted: (List<String>) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            WakeWordTrainingContent(
                onCompleted = { words ->
                    onCompleted(words)
                    onDismiss()
                },
                onCancel = onDismiss
            )
        }
    }
}
