package com.max.assistant

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ═══════════════════════════════════════════════════════════════════════
 * VISION CONTEXT MANAGER
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Lightweight infrastructure for visual context lifecycle, caching,
 * perceptual change detection, and routing to the primary Gemini model:
 * • Visual Context Cache with TTL (30s) to power follow-up questions.
 * • Perceptual Hash / Downsample difference calculation to prevent redundant frame transmissions.
 * • Continuous watching modes (Screen Watching & Camera Watching).
 * • Instant privacy and resource cleanup on "stop watching" / "stop MAX".
 */
object VisionContextManager {
    private const val TAG = "VisionContextManager"
    private const val CONTEXT_TTL_MS = 30_000L // 30 seconds TTL for follow-up questions

    enum class VisualSource {
        SCREEN,
        CAMERA_BACK,
        CAMERA_FRONT,
        IMAGE_FILE
    }

    enum class WatchingMode {
        NONE,
        SCREEN_WATCHING,
        CAMERA_WATCHING,
        EVENT_WATCHING
    }

    data class VisualContext(
        val timestamp: Long = System.currentTimeMillis(),
        val source: VisualSource,
        val packageName: String = "",
        val userQuestion: String = "",
        val geminiAnalysis: String = "",
        val detectedEntities: List<String> = emptyList(),
        val perceptualHash: Long = 0L,
        val base64Jpeg: String? = null
    ) {
        fun isValid(): Boolean = (System.currentTimeMillis() - timestamp) < CONTEXT_TTL_MS
    }

    private val _activeWatchingMode = MutableStateFlow(WatchingMode.NONE)
    val activeWatchingMode: StateFlow<WatchingMode> = _activeWatchingMode

    private var cachedVisualContext: VisualContext? = null
    private var watchingJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // ─────────────────────────────────────────────────────────────────
    // CONTEXT CACHING & FOLLOW-UP SUPPORT
    // ─────────────────────────────────────────────────────────────────

    fun updateContext(
        source: VisualSource,
        packageName: String = "",
        question: String = "",
        analysis: String,
        entities: List<String> = emptyList(),
        hash: Long = 0L,
        base64Jpeg: String? = null
    ) {
        cachedVisualContext = VisualContext(
            timestamp = System.currentTimeMillis(),
            source = source,
            packageName = packageName,
            userQuestion = question,
            geminiAnalysis = analysis,
            detectedEntities = entities,
            perceptualHash = hash,
            base64Jpeg = base64Jpeg
        )
        Log.d(TAG, "🧠 [VISUAL_CONTEXT_CACHED] source=$source, entities=$entities, length=${analysis.length}")
    }

    fun getActiveVisualContext(): VisualContext? {
        val ctx = cachedVisualContext
        return if (ctx != null && ctx.isValid()) ctx else null
    }

    fun hasValidVisualContext(): Boolean {
        return getActiveVisualContext() != null
    }

    fun clearVisualContext() {
        cachedVisualContext = null
        CurrentVisualContext.clear()
        Log.d(TAG, "🧹 Visual context cleared")
    }

    // ─────────────────────────────────────────────────────────────────
    // PERCEPTUAL CHANGE DETECTION
    // ─────────────────────────────────────────────────────────────────

    /**
     * Computes a 16x16 downsampled difference score (0.0 to 1.0) between two bitmaps.
     */
    fun computeChangeScore(current: Bitmap, previousSmallPixels: IntArray?): Pair<Double, IntArray> {
        return try {
            val small = Bitmap.createScaledBitmap(current, 16, 16, false)
            val currentPixels = IntArray(256)
            small.getPixels(currentPixels, 0, 16, 0, 0, 16, 16)
            small.recycle()

            if (previousSmallPixels == null || previousSmallPixels.size != 256) {
                return Pair(1.0, currentPixels) // Complete change
            }

            var diff = 0.0
            for (i in 0 until 256) {
                val c1 = currentPixels[i]
                val c2 = previousSmallPixels[i]
                val r1 = (c1 shr 16) and 0xff
                val g1 = (c1 shr 8) and 0xff
                val b1 = c1 and 0xff
                val r2 = (c2 shr 16) and 0xff
                val g2 = (c2 shr 8) and 0xff
                val b2 = c2 and 0xff
                diff += Math.abs(r1 - r2) + Math.abs(g1 - g2) + Math.abs(b1 - b2)
            }
            val score = diff / (256.0 * 3.0 * 255.0)
            Pair(score, currentPixels)
        } catch (e: Exception) {
            Log.w(TAG, "Error computing change score: ${e.message}")
            Pair(1.0, IntArray(256))
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // CONTINUOUS WATCHING MODES
    // ─────────────────────────────────────────────────────────────────

    fun startScreenWatching(context: Context) {
        stopAllWatching()
        _activeWatchingMode.value = WatchingMode.SCREEN_WATCHING
        Log.d(TAG, "📺 [SCREEN_WATCHING_STARTED] Continuous screen awareness active")

        val wakeService = WakeWordService.activeInstance
        if (wakeService != null) {
            wakeService.startScreenMonitor()
        }
    }

    fun startCameraWatching(context: Context, targetEvent: String = "") {
        stopAllWatching()
        _activeWatchingMode.value = if (targetEvent.isNotBlank()) WatchingMode.EVENT_WATCHING else WatchingMode.CAMERA_WATCHING
        Log.d(TAG, "📷 [CAMERA_WATCHING_STARTED] targetEvent='$targetEvent'")

        watchingJob = scope.launch {
            var previousPixels: IntArray? = null
            var consecutiveStaticFrames = 0

            while (isActive && _activeWatchingMode.value != WatchingMode.NONE) {
                if (MJAccessibilityService.isPhoneLocked(context)) {
                    delay(3000)
                    continue
                }

                // Sample camera frame periodically
                CameraVisionManager.captureSingleFrame(context, useFrontCamera = false) { bitmap ->
                    if (bitmap != null) {
                        val (score, newPixels) = computeChangeScore(bitmap, previousPixels)
                        val isSignificant = score > 0.05
                        previousPixels = newPixels

                        if (isSignificant || consecutiveStaticFrames >= 12) {
                            consecutiveStaticFrames = 0
                            val prompt = if (targetEvent.isNotBlank()) {
                                "Focus on detecting: $targetEvent. If observed, describe concisely. If not present, state 'NOT_PRESENT'."
                            } else {
                                "Describe what is currently visible in front of the camera in 1-2 concise sentences."
                            }

                            CameraVisionManager.analyzeBitmap(
                                context = context,
                                bitmap = bitmap,
                                question = prompt,
                                onResult = { result ->
                                    if (targetEvent.isNotBlank() && !result.contains("NOT_PRESENT", ignoreCase = true)) {
                                        WakeWordService.activeInstance?.injectReminderMessage(result)
                                    }
                                },
                                onError = { err ->
                                    Log.w(TAG, "Continuous camera analysis error: $err")
                                }
                            )
                        } else {
                            consecutiveStaticFrames++
                            bitmap.recycle()
                        }
                    }
                }
                delay(2500)
            }
        }
    }

    fun stopAllWatching() {
        Log.d(TAG, "🛑 [STOP_ALL_WATCHING] Terminating all vision watch jobs and releasing resources")
        _activeWatchingMode.value = WatchingMode.NONE
        watchingJob?.cancel()
        watchingJob = null

        val wakeService = WakeWordService.activeInstance
        wakeService?.stopScreenMonitor()
        clearVisualContext()
    }

    fun isWatchingActive(): Boolean = _activeWatchingMode.value != WatchingMode.NONE
}
