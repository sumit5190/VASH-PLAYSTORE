package com.max.assistant

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream

/**
 * ═══════════════════════════════════════════════════════════════════════
 * CURRENT VISUAL CONTEXT — REALTIME VISUAL STATE TRACKER
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Maintains the latest verified visual state of the device screen or camera:
 * • Visual freshness validation (< 4000ms TTL for immediate zero-lag answers).
 * • Non-black pixel & luminance integrity verification.
 * • Strict zero-hallucination policy metadata (timestamp, source, width, height, validity).
 * • Direct integration with Gemini Multimodal model and ToolHandler.
 */
object CurrentVisualContext {
    private const val TAG = "CurrentVisualContext"
    const val DEFAULT_FRESHNESS_TTL_MS = 4000L

    enum class VisualSource {
        SCREEN,
        FRONT_CAMERA,
        REAR_CAMERA
    }

    data class VisualFrame(
        val timestamp: Long = System.currentTimeMillis(),
        val source: VisualSource = VisualSource.SCREEN,
        val width: Int = 0,
        val height: Int = 0,
        val isValid: Boolean = false,
        val meanLuminance: Double = 0.0,
        val base64Jpeg: String? = null,
        val packageName: String = "",
        val ocrText: String = ""
    ) {
        fun isFresh(maxAgeMs: Long = DEFAULT_FRESHNESS_TTL_MS): Boolean {
            return isValid && (System.currentTimeMillis() - timestamp) <= maxAgeMs && !base64Jpeg.isNullOrBlank()
        }
    }

    @Volatile
    private var latestFrame: VisualFrame? = null

    private val _currentVisualState = MutableStateFlow<VisualFrame?>(null)
    val currentVisualState: StateFlow<VisualFrame?> = _currentVisualState

    /**
     * Updates the active screen frame from continuous background screen capture.
     */
    fun updateScreenFrame(
        bitmap: Bitmap,
        packageName: String = "",
        ocrText: String = "",
        quality: Int = 85
    ): VisualFrame? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null

            // Validate non-black pixels and calculate mean luminance
            val luminance = calculateMeanLuminance(bitmap)
            val isValid = luminance >= 3.0 // Screen should not be pitch black

            val base64 = if (isValid) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 95), out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } else null

            val frame = VisualFrame(
                timestamp = System.currentTimeMillis(),
                source = VisualSource.SCREEN,
                width = width,
                height = height,
                isValid = isValid && !base64.isNullOrBlank(),
                meanLuminance = luminance,
                base64Jpeg = base64,
                packageName = packageName,
                ocrText = ocrText
            )

            latestFrame = frame
            _currentVisualState.value = frame
            Log.d(TAG, "📺 [SCREEN_CONTEXT_UPDATED] ${width}x${height} lum=${String.format("%.1f", luminance)} valid=${frame.isValid}")
            frame
        } catch (e: Exception) {
            Log.e(TAG, "Error updating screen frame: ${e.message}")
            null
        }
    }

    /**
     * Updates visual context from discrete camera capture.
     */
    fun updateCameraFrame(
        source: VisualSource,
        bitmap: Bitmap,
        quality: Int = 90
    ): VisualFrame? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null

            val luminance = calculateMeanLuminance(bitmap)
            val isValid = luminance >= 6.0 // Camera frame non-black threshold

            val base64 = if (isValid) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 95), out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } else null

            val frame = VisualFrame(
                timestamp = System.currentTimeMillis(),
                source = source,
                width = width,
                height = height,
                isValid = isValid && !base64.isNullOrBlank(),
                meanLuminance = luminance,
                base64Jpeg = base64
            )

            latestFrame = frame
            _currentVisualState.value = frame
            Log.d(TAG, "📸 [CAMERA_CONTEXT_UPDATED] source=$source ${width}x${height} lum=${String.format("%.1f", luminance)} valid=${frame.isValid}")
            frame
        } catch (e: Exception) {
            Log.e(TAG, "Error updating camera frame: ${e.message}")
            null
        }
    }

    /**
     * Retrieves the latest valid visual frame if fresh within [maxAgeMs].
     */
    fun getFreshFrame(source: VisualSource? = null, maxAgeMs: Long = DEFAULT_FRESHNESS_TTL_MS): VisualFrame? {
        val frame = latestFrame ?: return null
        if (source != null && frame.source != source) return null
        return if (frame.isFresh(maxAgeMs)) frame else null
    }

    /**
     * Returns true if there is a verified fresh frame available.
     */
    fun hasFreshScreenFrame(maxAgeMs: Long = DEFAULT_FRESHNESS_TTL_MS): Boolean {
        return getFreshFrame(VisualSource.SCREEN, maxAgeMs) != null
    }

    /**
     * Clears and invalidates all visual context data on STOP MAX or privacy release.
     */
    fun clear() {
        latestFrame = null
        _currentVisualState.value = null
        Log.d(TAG, "🧹 CurrentVisualContext cleared")
    }

    /**
     * Calculates the mean luminance of a 16x16 downsampled bitmap sample.
     */
    fun calculateMeanLuminance(bitmap: Bitmap): Double {
        return try {
            val sampleW = 16
            val sampleH = 16
            val small = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, false)
            val pixels = IntArray(sampleW * sampleH)
            small.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
            small.recycle()

            var totalLuminance = 0.0
            for (pixel in pixels) {
                val r = (pixel shr 16) and 0xff
                val g = (pixel shr 8) and 0xff
                val b = pixel and 0xff
                totalLuminance += 0.299 * r + 0.587 * g + 0.114 * b
            }
            totalLuminance / pixels.size
        } catch (e: Exception) {
            Log.w(TAG, "Luminance calculation fallback: ${e.message}")
            10.0
        }
    }
}
