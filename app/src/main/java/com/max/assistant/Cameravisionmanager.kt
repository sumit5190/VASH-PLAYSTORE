package com.max.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.camera2.*
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import android.util.Log
import android.Manifest
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * ═══════════════════════════════════════════════════════════════════════
 * CAMERA VISION MANAGER — NATIVE GOOGLE GEMINI MULTIMODAL (PHASE 6)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Utilizes the existing Google Gemini model (gemini-4-live) directly
 * for all visual intelligence, scene understanding, camera perception,
 * screen diagnostics, OCR, appearance evaluation, and spatial reasoning.
 *
 * Zero external vision models. Zero OpenRouter dependency.
 */
object CameraVisionManager {

    private const val TAG = "CameraVisionManager"
    private const val GEMINI_MODEL = "gemini-4-live"
    private const val GEMINI_REST_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // ───────────────────────────────────────────────────────────────────
    // PUBLIC ENTRY POINTS
    // ───────────────────────────────────────────────────────────────────

    fun captureCameraBitmap(
        context: Context,
        useFrontCamera: Boolean = false,
        onCaptured: (Bitmap) -> Unit,
        onFail: (String) -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            onFail("Camera permission chahiye Boss! Settings mein jaakar Camera permission ON karein.")
            return
        }
        captureFrame(context, useFrontCamera, onCaptured, onFail)
    }

    fun analyzeScene(
        context: Context,
        question: String = "",
        useFrontCamera: Boolean = false,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            onError("Camera permission chahiye Boss! Settings mein jaakar Camera permission ON karein.")
            return
        }

        Log.d(TAG, "📸 [SCENE_ANALYSIS_START] frontCamera=$useFrontCamera question='$question'")

        scope.launch {
            captureFrame(
                context = context,
                useFrontCamera = useFrontCamera,
                onCaptured = { bitmap ->
                    analyzeBitmap(
                        context = context,
                        bitmap = bitmap,
                        question = question,
                        isScreenshot = false,
                        isFrontCamera = useFrontCamera,
                        onResult = onResult,
                        onError = onError
                    )
                },
                onFail = { err ->
                    Log.e(TAG, "Camera capture error: $err")
                    onError("Camera capture nahi ho paya: $err")
                }
            )
        }
    }

    fun analyzeBitmap(
        context: Context,
        bitmap: Bitmap,
        question: String = "",
        isScreenshot: Boolean = false,
        isFrontCamera: Boolean = false,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val prefs = AppPreferences(context)
                val apiKey = prefs.googleApiKey

                if (apiKey.isBlank()) {
                    onError("Boss, Google Gemini API Key missing hai! Settings mein jaakar apni key setup karein.")
                    bitmap.recycle()
                    return@launch
                }

                val base64Image = bitmapToBase64(bitmap)
                bitmap.recycle()

                if (base64Image == null) {
                    onError("Image compression error.")
                    return@launch
                }

                val promptText = buildGeminiVisionPrompt(question, isScreenshot)
                Log.d(TAG, "🧠 [GEMINI_VISION_REQUEST] prompt='$promptText' size=${base64Image.length} bytes")

                val result = callGeminiVisionAPI(apiKey, base64Image, promptText)
                if (!result.isNullOrBlank()) {
                    Log.d(TAG, "✅ [GEMINI_VISION_SUCCESS] result='$result'")
                    VisionContextManager.updateContext(
                        source = if (isScreenshot) VisionContextManager.VisualSource.SCREEN else VisionContextManager.VisualSource.CAMERA_BACK,
                        question = question,
                        analysis = result,
                        base64Jpeg = base64Image
                    )
                    onResult(result)
                } else {
                    onError("Gemini se visual response nahi mila Boss.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gemini vision error: ${e.message}", e)
                val errorMsg = when {
                    e.message?.contains("API_KEY_INVALID", ignoreCase = true) == true -> "Google Gemini API Key invalid hai Boss!"
                    e.message?.contains("RESOURCE_EXHAUSTED", ignoreCase = true) == true -> "Quota limit poori ho gayi hai, thodi der baad try karein."
                    else -> "Visual analysis fail ho gayi: ${e.localizedMessage}"
                }
                onError(errorMsg)
            }
        }
    }

    fun captureSingleFrame(
        context: Context,
        useFrontCamera: Boolean = false,
        onCaptured: (Bitmap?) -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            onCaptured(null)
            return
        }

        captureFrame(
            context = context,
            useFrontCamera = useFrontCamera,
            onCaptured = { bmp -> onCaptured(bmp) },
            onFail = { _ -> onCaptured(null) }
        )
    }

    // ───────────────────────────────────────────────────────────────────
    // GEMINI MULTIMODAL PROMPT BUILDER
    // ───────────────────────────────────────────────────────────────────

    private fun buildGeminiVisionPrompt(question: String, isScreenshot: Boolean): String {
        val qLower = question.lowercase().trim()
        val baseRule = "You are MAX, an ultra-smart, observant, and engaging AI assistant. Provide a rich, detailed, and lively spoken analysis in natural Hinglish (or Hindi). Describe specific details — colors, materials/textures, design, environment, style, text, and key insights (2-4 natural spoken sentences, NO markdown, NO asterisks, NO bullet points)."

        return when {
            // 1. Appearance / Grooming ("Main kaisa lag raha hoon?", "How do I look?")
            qLower.contains("kaisa lag raha") || qLower.contains("kaisi lag rahi") || qLower.contains("how do i look") || qLower.contains("outfit") || qLower.contains("look") -> {
                "$baseRule Look at the person in front of the camera. Provide a detailed, stylish, and thoughtful breakdown of their clothing, color combinations, grooming, posture, facial expression, and overall aesthetic vibe with genuine feedback."
            }

            // 2. Screen Error / Diagnostics ("Ye error kya hai?", "Problem kya hai?")
            isScreenshot && (qLower.contains("error") || qLower.contains("problem") || qLower.contains("issue") || qLower.contains("kharaabi")) -> {
                "$baseRule Inspect this phone screen for error dialogs, crash messages, or alerts. Read the exact error text clearly, explain why it happened, and give practical step-by-step guidance on how to fix it."
            }

            // 3. OCR / Reading Text ("Isme kya likha hai?")
            qLower.contains("kya likha hai") || qLower.contains("padh") || qLower.contains("read") || qLower.contains("text") -> {
                "$baseRule Read, transcribe, and clearly explain all legible text, headings, numbers, and important details visible in this image."
            }

            // 4. Spatial Reasoning ("Left mein kya hai?", "Upar wala button")
            qLower.contains("left") || qLower.contains("right") || qLower.contains("upar") || qLower.contains("neeche") || qLower.contains("top") || qLower.contains("bottom") -> {
                "$baseRule Pay special attention to the spatial layout (left, right, top, bottom, center) and explain the visible elements in detail to answer: $question"
            }

            // 5. Product / Object Evaluation ("Ye kaisa hai", "Bag kaisa lag raha hai", "Product kya hai")
            qLower.contains("bag") || qLower.contains("product") || qLower.contains("price") || qLower.contains("cheez") || qLower.contains("item") || qLower.contains("saman") || qLower.contains("room") || qLower.contains("dress") || qLower.contains("shoes") -> {
                "$baseRule Identify and thoroughly analyze the specific object, bag, product, or item visible. Describe its design, color, build/material quality, aesthetics, and details to answer: $question"
            }

            // 6. Generic Screen Summary
            isScreenshot -> {
                val uiContext = try {
                    MJAccessibilityService.instance?.getVisibleScreenTextSummary(800) ?: ""
                } catch (e: Exception) { "" }
                val uiSnippet = if (uiContext.isNotBlank()) "\n[Active Device Context: $uiContext]" else ""
                if (question.isNotBlank()) {
                    "$baseRule Answer this question strictly based on the real attached phone screen image (DO NOT GUESS OR INVENT): $question$uiSnippet"
                } else {
                    "$baseRule Identify what application is open on this phone screen, and describe the visible content, active tab, key information, cards, buttons, text, and status in accurate detail. Strictly describe only what is actually visible on the attached screenshot image.$uiSnippet"
                }
            }

            // 7. Generic Camera Scene ("Samne kya hai?", "Ye dekho")
            else -> {
                if (question.isNotBlank()) {
                    "$baseRule Provide a rich, detailed visual analysis answering this question about what is in front of the camera: $question"
                } else {
                    "$baseRule Clearly identify and describe the main objects, environment, surroundings, colors, lighting, and scene in front of the camera in rich, expressive detail. If blurry or dark, mention that clearly."
                }
            }
        }
    }

    // ───────────────────────────────────────────────────────────────────
    // GEMINI MULTIMODAL REST API CALL
    // ───────────────────────────────────────────────────────────────────

    private suspend fun callGeminiVisionAPI(
        apiKey: String,
        base64Image: String,
        promptText: String
    ): String? {
        Log.d(TAG, "Gemini Live Vision → sending compressed image via ${GeminiLiveClient.MODEL}")
        val text = GeminiLiveClient.sendTurn(
            apiKey = apiKey,
            userText = promptText,
            imageBase64 = base64Image,
            imageMimeType = "image/jpeg",
            timeoutMs = 28_000L
        ).trim()

        if (text.isBlank()) return null
        return text.replace(Regex("[*#_`]"), "").trim()
    }

    // ───────────────────────────────────────────────────────────────────
    // BITMAP UTILITIES & VALIDATION
    // ───────────────────────────────────────────────────────────────────

    fun isValidNonBlackBitmap(bitmap: Bitmap?): Boolean {
        if (bitmap == null || bitmap.isRecycled) return false
        if (bitmap.width <= 0 || bitmap.height <= 0) return false

        try {
            val width = bitmap.width
            val height = bitmap.height
            val samplesX = 10
            val samplesY = 10
            val stepX = maxOf(1, width / samplesX)
            val stepY = maxOf(1, height / samplesY)

            var totalLuminance = 0.0
            var sampleCount = 0
            var minLum = 255.0
            var maxLum = 0.0

            for (y in stepY / 2 until height step stepY) {
                for (x in stepX / 2 until width step stepX) {
                    val pixel = bitmap.getPixel(x, y)
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    // Standard luminance formula
                    val lum = 0.299 * r + 0.587 * g + 0.114 * b
                    totalLuminance += lum
                    if (lum < minLum) minLum = lum
                    if (lum > maxLum) maxLum = lum
                    sampleCount++
                }
            }

            if (sampleCount == 0) return false
            val avgLuminance = totalLuminance / sampleCount

            // If average luminance is below 6.0 and max luminance is below 15.0, frame is pitch black
            if (avgLuminance < 6.0 && maxLum < 15.0) {
                Log.w(TAG, "❌ Image failed validation: Pitch black frame detected (avgLum=$avgLuminance, maxLum=$maxLum)")
                return false
            }

            Log.d(TAG, "✅ Image validated successfully: ${width}x${height}, avgLum=$avgLuminance, maxLum=$maxLum")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Bitmap validation exception: ${e.message}")
            return false
        }
    }

    private fun bitmapToBase64(bitmap: Bitmap): String? = try {
        val out = ByteArrayOutputStream()
        val scaled = if (bitmap.width > 1280 || bitmap.height > 1280) {
            val scale = 1280f / Math.max(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        } else {
            bitmap
        }
        scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
        val bytes = out.toByteArray()
        out.close()
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (e: Exception) {
        Log.e(TAG, "Base64 conversion failed: ${e.message}")
        null
    }

    // ───────────────────────────────────────────────────────────────────
    // CAMERA2 HARDWARE CAPTURE (minSdk 26 compatible)
    // ───────────────────────────────────────────────────────────────────

    @SuppressLint("MissingPermission")
    private fun captureFrame(
        context: Context,
        useFrontCamera: Boolean,
        onCaptured: (Bitmap) -> Unit,
        onFail: (String) -> Unit
    ) {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        val targetFacing = if (useFrontCamera) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK

        val cameraId: String? = try {
            cameraManager.cameraIdList.firstOrNull { id: String ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: cameraManager.cameraIdList.firstOrNull()
        } catch (e: Exception) {
            onFail("Camera list error: ${e.message}")
            return
        }

        if (cameraId == null) {
            onFail("No camera found")
            return
        }

        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG) ?: emptyArray()

        // Choose optimal resolution closest to 1280x960 or 1280x720 (1-2 MP for fast high-quality vision)
        val targetWidth = 1280
        val targetHeight = 960
        val chosenSize = jpegSizes.minByOrNull { size ->
            val diffW = Math.abs(size.width - targetWidth)
            val diffH = Math.abs(size.height - targetHeight)
            diffW + diffH
        } ?: android.util.Size(1280, 720)

        val captureWidth = chosenSize.width
        val captureHeight = chosenSize.height
        Log.d(TAG, "📸 Selected camera resolution: ${captureWidth}x${captureHeight} for cameraId=$cameraId (front=$useFrontCamera)")

        val thread = HandlerThread("CameraVisionThread").apply { start() }
        val handler = Handler(thread.looper)
        val imageReader = ImageReader.newInstance(captureWidth, captureHeight, ImageFormat.JPEG, 2)
        val finished = booleanArrayOf(false)
        var device: CameraDevice? = null
        var captureSession: CameraCaptureSession? = null

        fun cleanup() {
            try { captureSession?.stopRepeating() } catch (_: Exception) {}
            try { captureSession?.close() } catch (_: Exception) {}
            try { device?.close() } catch (_: Exception) {}
            try { imageReader.close() } catch (_: Exception) {}
            handler.postDelayed({
                try { thread.quitSafely() } catch (_: Exception) {}
            }, 500)
        }

        handler.postDelayed({
            if (!finished[0]) {
                finished[0] = true
                cleanup()
                onFail("Camera capture timed out (7s)")
            }
        }, 7_000)

        imageReader.setOnImageAvailableListener({ reader ->
            if (finished[0]) return@setOnImageAvailableListener
            finished[0] = true
            try {
                val img = reader.acquireLatestImage() ?: throw Exception("Null image frame")
                val buf = img.planes[0].buffer
                val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                img.close()
                var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw Exception("Bitmap decode failed")
                cleanup()

                val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)

                bmp = if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    rotateBitmap(bmp, sensorOrientation.toFloat(), flipHorizontal = true)
                } else {
                    rotateBitmap(bmp, sensorOrientation.toFloat(), flipHorizontal = false)
                }

                if (!isValidNonBlackBitmap(bmp)) {
                    bmp.recycle()
                    onFail("Camera se valid photo capture nahi ho payi (black/dark frame). Kripya dobara try karein.")
                } else {
                    onCaptured(bmp)
                }
            } catch (e: Exception) {
                cleanup()
                onFail("Image processing error: ${e.message}")
            }
        }, handler)

        try {
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    device = cam
                    try {
                        // Request for AE/AWB preview warmup
                        val previewReq = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(imageReader.surface)
                            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                        }

                        val stillReq = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                            addTarget(imageReader.surface)
                            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                            set(CaptureRequest.JPEG_ORIENTATION, 0)
                            set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                        }

                        @Suppress("DEPRECATION")
                        cam.createCaptureSession(
                            listOf(imageReader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    captureSession = session
                                    try {
                                        // 1. Start repeating preview for 450ms so Auto-Exposure & White Balance converge
                                        session.setRepeatingRequest(previewReq.build(), null, handler)
                                        
                                        handler.postDelayed({
                                            if (finished[0]) return@postDelayed
                                            try {
                                                session.stopRepeating()
                                                session.capture(stillReq.build(), null, handler)
                                            } catch (e: Exception) {
                                                if (!finished[0]) {
                                                    finished[0] = true
                                                    cleanup()
                                                    onFail("Still capture fail: ${e.message}")
                                                }
                                            }
                                        }, 450)
                                    } catch (e: Exception) {
                                        // Fallback immediate capture if repeating request is unsupported
                                        try {
                                            session.capture(stillReq.build(), null, handler)
                                        } catch (e2: Exception) {
                                            if (!finished[0]) {
                                                finished[0] = true
                                                cleanup()
                                                onFail("Capture fail: ${e2.message}")
                                            }
                                        }
                                    }
                                }

                                override fun onConfigureFailed(session: CameraCaptureSession) {
                                    if (!finished[0]) {
                                        finished[0] = true
                                        cleanup()
                                        onFail("Camera session configuration failed")
                                    }
                                }
                            }, handler
                        )
                    } catch (e: Exception) {
                        if (!finished[0]) {
                            finished[0] = true
                            cleanup()
                            onFail("Request error: ${e.message}")
                        }
                    }
                }

                override fun onDisconnected(cam: CameraDevice) {
                    if (!finished[0]) {
                        finished[0] = true
                        cleanup()
                        onFail("Camera disconnected")
                    }
                }

                override fun onError(cam: CameraDevice, error: Int) {
                    if (!finished[0]) {
                        finished[0] = true
                        cleanup()
                        onFail("Camera error $error")
                    }
                }
            }, handler)
        } catch (e: Exception) {
            if (!finished[0]) {
                finished[0] = true
                cleanup()
                onFail("Camera open failed: ${e.message}")
            }
        }
    }

    private fun rotateBitmap(bitmap: Bitmap, degrees: Float, flipHorizontal: Boolean): Bitmap {
        if (degrees == 0f && !flipHorizontal) return bitmap
        val matrix = Matrix()
        if (degrees != 0f) {
            matrix.postRotate(degrees)
        }
        if (flipHorizontal) {
            matrix.postScale(-1f, 1f, bitmap.width / 2f, bitmap.height / 2f)
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, prefix: String = "MAX_VISION"): Uri? {
        val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val name = "${prefix}_$ts"

        val cv = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Max")
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
        if (uri != null) {
            try {
                resolver.openOutputStream(uri).use { out ->
                    if (out != null) {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        Log.d(TAG, "✅ Photo saved to gallery: $uri")
                        return uri
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Failed to save photo to gallery: ${e.message}")
            }
        }
        return null
    }
}
