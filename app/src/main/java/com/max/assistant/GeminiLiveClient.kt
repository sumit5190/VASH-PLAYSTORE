package com.max.assistant

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Shared Live WebSocket client for `gemini-4-live` (`BidiGenerateContent`).
 *
 * Replaces REST `:generateContent` calls for:
 *  - Text chat commands (`TextCommandManager`)
 *  - Vision analysis with compressed image input (`CameraVisionManager`)
 *  - Grounded search (`GeminiGroundedSearch`)
 *  - One-shot translation (`InterpreterManager`)
 *
 * Images are aggressively resized/compressed (default max 768px, JPEG <= 160 KB)
 * before encoding so requests stay well below the 65k token limit.
 */
object GeminiLiveClient {
    private const val TAG = "GeminiLiveClient"
    const val MODEL = "gemini-4-live"
    private const val BASE_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    // Vision compression defaults to keep token usage low (< 65k limit)
    private const val DEFAULT_MAX_IMAGE_DIM = 768
    private const val DEFAULT_JPEG_QUALITY = 65
    private const val MIN_JPEG_QUALITY = 40
    private const val DEFAULT_MAX_IMAGE_BYTES = 160_000

    /**
     * Sends a single turn (text, and optionally a compressed JPEG image) over
     * `gemini-4-live` Live WebSocket and returns the model's complete text reply.
     */
    suspend fun sendTurn(
        apiKey: String,
        userText: String,
        systemPrompt: String = "",
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg",
        useGoogleSearch: Boolean = false,
        timeoutMs: Long = 25_000L
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext ""

        val compressedImage = if (!imageBase64.isNullOrBlank()) {
            compressBase64Image(imageBase64)
        } else {
            null
        }

        // First try TEXT modality (fast, low bandwidth).
        // If server closes before setupComplete (e.g. model requires AUDIO modality),
        // retry automatically with AUDIO + output_audio_transcription.
        val firstResult = executeTurn(
            apiKey = cleanKey,
            userText = userText,
            systemPrompt = systemPrompt,
            imageBase64 = compressedImage,
            imageMimeType = imageMimeType,
            useGoogleSearch = useGoogleSearch,
            audioFallbackModality = false,
            timeoutMs = timeoutMs
        )

        if (firstResult.retryWithAudio) {
            Log.w(TAG, "TEXT modality rejected before setupComplete; retrying with AUDIO + transcription")
            return@withContext executeTurn(
                apiKey = cleanKey,
                userText = userText,
                systemPrompt = systemPrompt,
                imageBase64 = compressedImage,
                imageMimeType = imageMimeType,
                useGoogleSearch = useGoogleSearch,
                audioFallbackModality = true,
                timeoutMs = timeoutMs
            ).text
        }

        return@withContext firstResult.text
    }

    private data class TurnOutcome(
        val text: String,
        val retryWithAudio: Boolean = false
    )

    private suspend fun executeTurn(
        apiKey: String,
        userText: String,
        systemPrompt: String,
        imageBase64: String?,
        imageMimeType: String,
        useGoogleSearch: Boolean,
        audioFallbackModality: Boolean,
        timeoutMs: Long
    ): TurnOutcome {
        val done = CompletableDeferred<TurnOutcome>()
        val modelText = StringBuilder()
        val transcriptText = StringBuilder()
        var setupCompleteReceived = false
        var errorMessage: String? = null

        val uri = URI("$BASE_URL?key=$apiKey")
        var wsClient: WebSocketClient? = null

        val client = object : WebSocketClient(uri) {
            override fun onOpen(handshakedata: ServerHandshake?) {
                val setup = JSONObject().apply {
                    put("setup", JSONObject().apply {
                        put("model", "models/$MODEL")
                        put("generation_config", JSONObject().apply {
                            put("response_modalities", JSONArray().apply {
                                put(if (audioFallbackModality) "AUDIO" else "TEXT")
                            })
                            put("thinking_config", JSONObject().apply {
                                put("thinking_level", "low")
                            })
                        })
                        if (audioFallbackModality) {
                            put("output_audio_transcription", JSONObject())
                        }
                        if (useGoogleSearch) {
                            put("tools", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("google_search", JSONObject())
                                })
                            })
                        }
                        if (systemPrompt.isNotBlank()) {
                            put("system_instruction", JSONObject().apply {
                                put("parts", JSONArray().apply {
                                    put(JSONObject().apply { put("text", systemPrompt) })
                                })
                            })
                        }
                    })
                }
                send(setup.toString())
            }

            override fun onMessage(message: String?) {
                if (message.isNullOrBlank()) return
                handleServerJson(message)
            }

            override fun onMessage(bytes: ByteBuffer?) {
                if (bytes == null) return
                val arr = ByteArray(bytes.remaining())
                bytes.get(arr)
                val text = String(arr, StandardCharsets.UTF_8)
                if (text.trimStart().startsWith("{")) {
                    handleServerJson(text)
                }
            }

            private fun handleServerJson(raw: String) {
                try {
                    val json = JSONObject(raw)

                    if (json.has("error")) {
                        errorMessage = json.optJSONObject("error")?.optString("message", raw) ?: raw
                        Log.e(TAG, "Gemini Live error: $errorMessage")
                        if (!done.isCompleted) done.complete(TurnOutcome(""))
                        return
                    }

                    if (json.has("setupComplete") || json.has("setup_complete")) {
                        setupCompleteReceived = true
                        val parts = JSONArray().apply {
                            if (userText.isNotBlank()) {
                                put(JSONObject().apply { put("text", userText) })
                            }
                            if (!imageBase64.isNullOrBlank()) {
                                put(JSONObject().apply {
                                    put("inlineData", JSONObject().apply {
                                        put("mimeType", imageMimeType)
                                        put("data", imageBase64)
                                    })
                                })
                            }
                        }
                        val payload = JSONObject().apply {
                            put("clientContent", JSONObject().apply {
                                put("turns", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("role", "user")
                                        put("parts", parts)
                                    })
                                })
                                put("turnComplete", true)
                            })
                        }
                        send(payload.toString())
                        return
                    }

                    val serverContent = json.optJSONObject("serverContent")
                        ?: json.optJSONObject("server_content")
                        ?: return

                    val modelTurn = serverContent.optJSONObject("modelTurn")
                        ?: serverContent.optJSONObject("model_turn")
                    val parts = modelTurn?.optJSONArray("parts")
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val t = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                            if (t.isNotEmpty()) modelText.append(t)
                        }
                    }

                    val outTx = serverContent.optJSONObject("outputTranscription")
                        ?: serverContent.optJSONObject("output_transcription")
                    val tx = outTx?.optString("text", "").orEmpty()
                    if (tx.isNotEmpty()) transcriptText.append(tx)

                    val isComplete = serverContent.optBoolean("turnComplete", false) ||
                        serverContent.optBoolean("turn_complete", false)
                    if (isComplete && !done.isCompleted) {
                        val finalOut = if (modelText.isNotBlank()) modelText.toString() else transcriptText.toString()
                        done.complete(TurnOutcome(finalOut.trim()))
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse live message: ${e.message}")
                }
            }

            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                val r = reason.orEmpty()
                if (!done.isCompleted) {
                    if (!setupCompleteReceived && !audioFallbackModality &&
                        (r.contains("modality", ignoreCase = true) ||
                            r.contains("TEXT", ignoreCase = false) ||
                            r.contains("unsupported", ignoreCase = true))
                    ) {
                        done.complete(TurnOutcome("", retryWithAudio = true))
                    } else {
                        val partial = if (modelText.isNotBlank()) modelText.toString() else transcriptText.toString()
                        if (partial.isBlank() && !setupCompleteReceived) {
                            Log.e(TAG, "WebSocket closed before setupComplete (code=$code, reason=$r)")
                        }
                        done.complete(TurnOutcome(partial.trim()))
                    }
                }
            }

            override fun onError(ex: Exception?) {
                Log.e(TAG, "WebSocket error: ${ex?.message}")
                if (!done.isCompleted) {
                    val partial = if (modelText.isNotBlank()) modelText.toString() else transcriptText.toString()
                    done.complete(TurnOutcome(partial.trim()))
                }
            }
        }

        wsClient = client
        return try {
            client.connectionLostTimeout = 15
            client.connect()
            withTimeoutOrNull(timeoutMs) { done.await() }
                ?: TurnOutcome(
                    (if (modelText.isNotBlank()) modelText.toString() else transcriptText.toString()).trim()
                )
        } catch (e: Exception) {
            Log.e(TAG, "GeminiLiveClient request failed: ${e.message}", e)
            TurnOutcome("")
        } finally {
            try {
                wsClient.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Resizes & JPEG-compresses a base64 image so it stays compact and
     * well below Gemini's 65k token limit.
     */
    fun compressBase64Image(
        base64Image: String,
        maxDim: Int = DEFAULT_MAX_IMAGE_DIM,
        initialQuality: Int = DEFAULT_JPEG_QUALITY,
        maxBytes: Int = DEFAULT_MAX_IMAGE_BYTES
    ): String {
        return try {
            val rawBytes = Base64.decode(base64Image, Base64.DEFAULT)
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return base64Image
            val compressedBytes = compressBitmap(decoded, maxDim, initialQuality, maxBytes)
            if (decoded.isRecycled.not()) decoded.recycle()
            Base64.encodeToString(compressedBytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.w(TAG, "Image compression skipped: ${e.message}")
            base64Image
        }
    }

    fun compressBitmap(
        bitmap: Bitmap,
        maxDim: Int = DEFAULT_MAX_IMAGE_DIM,
        initialQuality: Int = DEFAULT_JPEG_QUALITY,
        maxBytes: Int = DEFAULT_MAX_IMAGE_BYTES
    ): ByteArray {
        val longest = maxOf(bitmap.width, bitmap.height)
        val scaled = if (longest > maxDim) {
            val ratio = maxDim.toFloat() / longest.toFloat()
            val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }

        val baos = ByteArrayOutputStream()
        var quality = initialQuality
        do {
            baos.reset()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            quality -= 10
        } while (baos.size() > maxBytes && quality >= MIN_JPEG_QUALITY)

        if (scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }
        Log.d(TAG, "Compressed vision image: ${baos.size() / 1024} KB (quality=${quality + 10})")
        return baos.toByteArray()
    }
}
