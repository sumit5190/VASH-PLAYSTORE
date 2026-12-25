package com.max.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

enum class PrivacySensitivity(
    val label: String,
    val awayYaw: Float,
    val awayPitch: Float,
    val restoreYaw: Float,
    val restorePitch: Float
) {
    LOW("Low", awayYaw = 28f, awayPitch = 25f, restoreYaw = 20f, restorePitch = 18f),
    MEDIUM("Medium", awayYaw = 22f, awayPitch = 20f, restoreYaw = 16f, restorePitch = 14f),
    HIGH("High", awayYaw = 16f, awayPitch = 14f, restoreYaw = 11f, restorePitch = 9f);

    companion object {
        fun fromKey(key: String?): PrivacySensitivity =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: MEDIUM
    }
}

enum class ShieldState {
    IDLE,
    CALIBRATING,
    LOOKING,
    AWAY,
    STALLED,
    ERROR
}

data class PrivacyShieldTelemetry(
    val isRunning: Boolean = false,
    val state: ShieldState = ShieldState.IDLE,
    val faceDetected: Boolean = false,
    val rawYaw: Float = 0f,
    val rawPitch: Float = 0f,
    val deltaYaw: Float = 0f,
    val deltaPitch: Float = 0f,
    val baseYaw: Float = 0f,
    val basePitch: Float = 0f,
    val calibrated: Boolean = false,
    val usedZeroFallback: Boolean = false,
    val leftEyeOpenProb: Float = -1f,
    val rightEyeOpenProb: Float = -1f,
    val eyesClosedMs: Long = 0L,
    val reason: String = "Stopped",
    val fps: Float = 0f,
    val errorMessage: String? = null
)

/**
 * 100% on-device Look-Away Privacy Shield detector.
 * Uses CameraX ImageAnalysis (front camera, 480x360, KEEP_ONLY_LATEST, ~8-10 fps)
 * and bundled ML Kit Face Detection in FAST mode with tracking & eye classification.
 * Frames are NEVER saved or transmitted anywhere.
 */
class PrivacyShieldDetector(
    private val context: Context,
    initialSensitivity: PrivacySensitivity = PrivacySensitivity.MEDIUM,
    private val onStateChanged: ((ShieldState) -> Unit)? = null
) {
    companion object {
        private const val TAG = "PrivacyShieldDetector"
        private const val MIN_FRAME_INTERVAL_MS = 60L // ~16 fps for fast, stable detection
        private const val CALIBRATION_TARGET_SAMPLES = 6
        private const val CALIBRATION_MAX_ABS_ANGLE = 20f
        private const val CALIBRATION_MAX_STEP_DELTA = 5f
        private const val CALIBRATION_TIMEOUT_MS = 1800L
        private const val EYES_CLOSED_THRESHOLD = 0.25f
        private const val EYES_CLOSED_AWAY_MS = 1200L
        private const val AWAY_DEBOUNCE_MS = 400L
        private const val LOOKING_DEBOUNCE_MS = 100L
        private const val CAMERA_STALL_TIMEOUT_MS = 2000L
    }

    private val _telemetry = MutableStateFlow(PrivacyShieldTelemetry())
    val telemetry: StateFlow<PrivacyShieldTelemetry> = _telemetry.asStateFlow()

    @Volatile
    var sensitivity: PrivacySensitivity = initialSensitivity

    private val mainHandler = Handler(Looper.getMainLooper())
    private var analysisExecutor: ExecutorService? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var faceDetector: FaceDetector? = null
    private var isStarted = false

    // Frame throttling & FPS tracking
    @Volatile private var lastProcessedMs = 0L
    @Volatile private var lastFrameReceivedMs = 0L
    private var fpsWindowStartMs = 0L
    private var fpsCount = 0
    private var measuredFps = 0f

    // Calibration state (accepts frames only when straight & stable, else falls back to 0,0)
    private var calibrating = false
    private var calibrationStartMs = 0L
    private var calibSamplesYaw = mutableListOf<Float>()
    private var calibSamplesPitch = mutableListOf<Float>()
    private var calibSamplesEyeOpen = mutableListOf<Float>()
    private var prevCalibYaw: Float? = null
    private var prevCalibPitch: Float? = null
    private var baseYaw = 0f
    private var basePitch = 0f
    private var baseEyeOpen = -1f
    private var usedZeroFallback = false

    // Debounce & hysteresis state
    private var currentState = ShieldState.IDLE
    private var awaySinceMs: Long? = null
    private var lookingSinceMs: Long? = null
    private var eyesClosedSinceMs: Long? = null

    private val stallWatchdog = object : Runnable {
        override fun run() {
            if (!isStarted) return
            val elapsed = SystemClock.elapsedRealtime() - lastFrameReceivedMs
            if (lastFrameReceivedMs > 0L && elapsed >= CAMERA_STALL_TIMEOUT_MS) {
                if (currentState != ShieldState.STALLED) {
                    Log.w(TAG, "Camera stalled for ${elapsed}ms -> STALLED")
                    updateState(ShieldState.STALLED)
                }
                _telemetry.value = _telemetry.value.copy(
                    isRunning = true,
                    state = ShieldState.STALLED,
                    reason = "Camera stalled (${elapsed / 1000.0}s)",
                    fps = 0f
                )
            }
            mainHandler.postDelayed(this, 500L)
        }
    }

    fun start(lifecycleOwner: LifecycleOwner) {
        if (isStarted) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            emitError("Camera permission missing")
            return
        }

        isStarted = true
        val now = SystemClock.elapsedRealtime()
        lastFrameReceivedMs = now
        fpsWindowStartMs = now
        fpsCount = 0
        measuredFps = 0f
        resetCalibrationInternal()
        updateState(ShieldState.CALIBRATING)

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking()
            .build()
        faceDetector = FaceDetection.getClient(options)
        analysisExecutor = Executors.newSingleThreadExecutor()

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!isStarted) return@addListener
            try {
                val provider = future.get()
                cameraProvider = provider

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(480, 360),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()

                val executor = analysisExecutor ?: return@addListener
                analysis.setAnalyzer(executor) { imageProxy ->
                    analyzeFrame(imageProxy)
                }
                imageAnalysis = analysis

                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    analysis
                )

                mainHandler.removeCallbacks(stallWatchdog)
                mainHandler.postDelayed(stallWatchdog, 1000L)
                Log.d(TAG, "PrivacyShieldDetector started (480x360 front camera)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind front camera: ${e.message}", e)
                isStarted = false
                emitError("Camera unavailable: ${e.localizedMessage ?: "busy"}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun recalibrate() {
        resetCalibrationInternal()
        if (isStarted) {
            updateState(ShieldState.CALIBRATING)
            _telemetry.value = _telemetry.value.copy(
                state = ShieldState.CALIBRATING,
                calibrated = false,
                usedZeroFallback = false,
                reason = "Recalibrating..."
            )
        }
    }

    fun stop() {
        isStarted = false
        mainHandler.removeCallbacks(stallWatchdog)
        try {
            imageAnalysis?.clearAnalyzer()
            cameraProvider?.unbindAll()
        } catch (e: Exception) {
            Log.w(TAG, "Error unbinding camera: ${e.message}")
        }
        imageAnalysis = null
        cameraProvider = null
        try {
            faceDetector?.close()
        } catch (_: Exception) {
        }
        faceDetector = null
        try {
            analysisExecutor?.shutdownNow()
        } catch (_: Exception) {
        }
        analysisExecutor = null

        awaySinceMs = null
        lookingSinceMs = null
        eyesClosedSinceMs = null
        currentState = ShieldState.IDLE
        _telemetry.value = PrivacyShieldTelemetry(
            isRunning = false,
            state = ShieldState.IDLE,
            reason = "Stopped"
        )
        Log.d(TAG, "PrivacyShieldDetector stopped and camera released")
    }

    private fun resetCalibrationInternal() {
        calibrating = true
        calibrationStartMs = SystemClock.elapsedRealtime()
        calibSamplesYaw.clear()
        calibSamplesPitch.clear()
        calibSamplesEyeOpen.clear()
        prevCalibYaw = null
        prevCalibPitch = null
        baseYaw = 0f
        basePitch = 0f
        baseEyeOpen = -1f
        usedZeroFallback = false
        awaySinceMs = null
        lookingSinceMs = null
        eyesClosedSinceMs = null
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeFrame(imageProxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        lastFrameReceivedMs = now

        if (!isStarted || now - lastProcessedMs < MIN_FRAME_INTERVAL_MS) {
            imageProxy.close()
            return
        }
        lastProcessedMs = now

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val detector = faceDetector
        if (detector == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        detector.process(inputImage)
            .addOnSuccessListener { faces ->
                if (!isStarted) return@addOnSuccessListener
                updateFps(now)
                processFaces(faces, now)
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "Face detection frame error: ${e.message}")
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun updateFps(now: Long) {
        fpsCount++
        val elapsed = now - fpsWindowStartMs
        if (elapsed >= 1000L) {
            measuredFps = fpsCount * 1000f / elapsed
            fpsCount = 0
            fpsWindowStartMs = now
        }
    }

    private fun processFaces(faces: List<Face>, now: Long) {
        val largestFace = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
        if (largestFace == null) {
            // Check calibration timeout if no face appears
            if (calibrating && now - calibrationStartMs >= CALIBRATION_TIMEOUT_MS) {
                finishCalibration(useZero = true)
            }
            eyesClosedSinceMs = null
            handleCondition(isLooking = false, reason = "No face detected", now = now)
            _telemetry.value = PrivacyShieldTelemetry(
                isRunning = true,
                state = currentState,
                faceDetected = false,
                baseYaw = baseYaw,
                basePitch = basePitch,
                calibrated = !calibrating,
                usedZeroFallback = usedZeroFallback,
                reason = "No face detected",
                fps = measuredFps
            )
            return
        }

        val rawYaw = largestFace.headEulerAngleY
        val rawPitch = largestFace.headEulerAngleX
        val leftOpen = largestFace.leftEyeOpenProbability ?: -1f
        val rightOpen = largestFace.rightEyeOpenProbability ?: -1f

        // Smart calibration: accept only straight & stable frames; else fallback to (0, 0)
        if (calibrating) {
            val isRoughlyStraight =
                abs(rawYaw) <= CALIBRATION_MAX_ABS_ANGLE && abs(rawPitch) <= CALIBRATION_MAX_ABS_ANGLE
            val prevY = prevCalibYaw
            val prevP = prevCalibPitch
            val isStable = prevY == null || prevP == null || (
                abs(rawYaw - prevY) <= CALIBRATION_MAX_STEP_DELTA &&
                    abs(rawPitch - prevP) <= CALIBRATION_MAX_STEP_DELTA
                )
            prevCalibYaw = rawYaw
            prevCalibPitch = rawPitch

            if (isRoughlyStraight && isStable) {
                calibSamplesYaw.add(rawYaw)
                calibSamplesPitch.add(rawPitch)
                if (leftOpen >= 0f && rightOpen >= 0f) {
                    val avgEye = (leftOpen + rightOpen) * 0.5f
                    if (avgEye > 0.55f) calibSamplesEyeOpen.add(avgEye)
                }
                if (calibSamplesYaw.size >= CALIBRATION_TARGET_SAMPLES) {
                    finishCalibration(useZero = false)
                }
            }

            if (calibrating && now - calibrationStartMs >= CALIBRATION_TIMEOUT_MS) {
                finishCalibration(useZero = calibSamplesYaw.size < 3)
            }

            if (calibrating) {
                _telemetry.value = PrivacyShieldTelemetry(
                    isRunning = true,
                    state = ShieldState.CALIBRATING,
                    faceDetected = true,
                    rawYaw = rawYaw,
                    rawPitch = rawPitch,
                    deltaYaw = rawYaw,
                    deltaPitch = rawPitch,
                    leftEyeOpenProb = leftOpen,
                    rightEyeOpenProb = rightOpen,
                    calibrated = false,
                    reason = "Calibrating (${calibSamplesYaw.size}/$CALIBRATION_TARGET_SAMPLES)...",
                    fps = measuredFps
                )
                return
            }
        }

        val deltaYaw = rawYaw - baseYaw
        val deltaPitch = rawPitch - basePitch

        // Eye closure tracking: only trigger when BOTH eyes are clearly closed for >1.2s
        // (avoids false blackouts when reading down the screen or in dim light)
        val bothEyesKnown = leftOpen >= 0f && rightOpen >= 0f
        val eyesLookAway = bothEyesKnown &&
            leftOpen < EYES_CLOSED_THRESHOLD && rightOpen < EYES_CLOSED_THRESHOLD
        val closedDuration = if (eyesLookAway) {
            if (eyesClosedSinceMs == null) eyesClosedSinceMs = now
            now - (eyesClosedSinceMs ?: now)
        } else {
            eyesClosedSinceMs = null
            0L
        }

        val s = sensitivity
        val useRestoreThresholds = currentState == ShieldState.AWAY
        val maxYaw = if (useRestoreThresholds) s.restoreYaw else s.awayYaw
        val maxPitch = if (useRestoreThresholds) s.restorePitch else s.awayPitch

        val eyesAway = closedDuration >= EYES_CLOSED_AWAY_MS
        val headLooking = abs(deltaYaw) < maxYaw && abs(deltaPitch) < maxPitch
        val isLooking = headLooking && !eyesAway

        val reason = when {
            eyesAway -> "Eyes closed (${closedDuration / 1000.0}s)"
            !headLooking && abs(deltaYaw) >= maxYaw -> "Head turned (Y: ${"%.1f".format(deltaYaw)}°)"
            !headLooking -> "Head tilted (X: ${"%.1f".format(deltaPitch)}°)"
            else -> "Looking at screen"
        }

        handleCondition(isLooking = isLooking, reason = reason, now = now)

        _telemetry.value = PrivacyShieldTelemetry(
            isRunning = true,
            state = currentState,
            faceDetected = true,
            rawYaw = rawYaw,
            rawPitch = rawPitch,
            deltaYaw = deltaYaw,
            deltaPitch = deltaPitch,
            baseYaw = baseYaw,
            basePitch = basePitch,
            calibrated = true,
            usedZeroFallback = usedZeroFallback,
            leftEyeOpenProb = leftOpen,
            rightEyeOpenProb = rightOpen,
            eyesClosedMs = closedDuration,
            reason = reason,
            fps = measuredFps
        )
    }

    private fun finishCalibration(useZero: Boolean) {
        calibrating = false
        if (useZero || calibSamplesYaw.isEmpty()) {
            baseYaw = 0f
            basePitch = 0f
            baseEyeOpen = -1f
            usedZeroFallback = true
            Log.d(TAG, "Calibration fell back to (0, 0)")
        } else {
            baseYaw = calibSamplesYaw.average().toFloat()
            basePitch = calibSamplesPitch.average().toFloat()
            baseEyeOpen = if (calibSamplesEyeOpen.isNotEmpty()) {
                calibSamplesEyeOpen.average().toFloat()
            } else {
                -1f
            }
            usedZeroFallback = false
            Log.d(TAG, "Calibrated baseline yaw=${"%.1f".format(baseYaw)}° pitch=${"%.1f".format(basePitch)}° eye=${"%.2f".format(baseEyeOpen)}")
        }
        updateState(ShieldState.LOOKING)
    }

    private fun handleCondition(isLooking: Boolean, reason: String, now: Long) {
        if (isLooking) {
            awaySinceMs = null
            if (currentState == ShieldState.AWAY || currentState == ShieldState.STALLED) {
                if (lookingSinceMs == null) lookingSinceMs = now
                if (now - (lookingSinceMs ?: now) >= LOOKING_DEBOUNCE_MS) {
                    updateState(ShieldState.LOOKING)
                    lookingSinceMs = null
                }
            } else {
                lookingSinceMs = null
                if (currentState != ShieldState.LOOKING) {
                    updateState(ShieldState.LOOKING)
                }
            }
        } else {
            lookingSinceMs = null
            if (currentState != ShieldState.AWAY) {
                if (awaySinceMs == null) awaySinceMs = now
                if (now - (awaySinceMs ?: now) >= AWAY_DEBOUNCE_MS) {
                    Log.d(TAG, "Shield -> AWAY ($reason)")
                    updateState(ShieldState.AWAY)
                    awaySinceMs = null
                }
            }
        }
    }

    private fun updateState(newState: ShieldState) {
        if (currentState == newState) return
        currentState = newState
        onStateChanged?.invoke(newState)
    }

    private fun emitError(message: String) {
        currentState = ShieldState.ERROR
        _telemetry.value = PrivacyShieldTelemetry(
            isRunning = false,
            state = ShieldState.ERROR,
            reason = message,
            errorMessage = message
        )
        onStateChanged?.invoke(ShieldState.ERROR)
    }
}
