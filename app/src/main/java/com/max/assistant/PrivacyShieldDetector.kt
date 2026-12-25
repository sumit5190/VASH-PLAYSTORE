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
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class PrivacySensitivity(
    val label: String,
    val awayYaw: Float,
    val awayPitch: Float,
    val restoreYaw: Float,
    val restorePitch: Float
) {
    LOW("Low", awayYaw = 28f, awayPitch = 25f, restoreYaw = 20f, restorePitch = 17f),
    MEDIUM("Medium", awayYaw = 21f, awayPitch = 19f, restoreYaw = 15f, restorePitch = 13f),
    HIGH("High", awayYaw = 15f, awayPitch = 14f, restoreYaw = 10f, restorePitch = 9f);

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
 * Uses CameraX ImageAnalysis (front camera, 480x360, KEEP_ONLY_LATEST)
 * and bundled ML Kit Face Detection in FAST mode with tracking & eye classification.
 *
 * Key stability & accuracy guarantees:
 * - EMA smoothing on yaw, pitch, and eye-open probabilities to kill jitter.
 * - Robust median-based calibration accepting natural phone-reading posture.
 * - Asymmetric downward pitch tolerance so reading down the screen doesn't false-trigger.
 * - Multi-face lock-on using tracking ID & largest-face continuity.
 * - Guaranteed ImageProxy close in every error/race path (never deadlocks CameraX).
 * - Unbinds only its own ImageAnalysis use case (never kills other CameraX clients).
 */
class PrivacyShieldDetector(
    private val context: Context,
    initialSensitivity: PrivacySensitivity = PrivacySensitivity.MEDIUM,
    private val onStateChanged: ((ShieldState) -> Unit)? = null,
    private val onFrameHealthChanged: ((healthy: Boolean) -> Unit)? = null
) {
    companion object {
        private const val TAG = "PrivacyShieldDetector"
        private const val MIN_FRAME_INTERVAL_MS = 65L // ~15 fps cap for smooth, low-power detection
        private const val CALIBRATION_TARGET_SAMPLES = 8
        private const val CALIBRATION_MIN_VALID_SAMPLES = 3
        private const val CALIBRATION_MAX_ABS_YAW = 22f
        private const val CALIBRATION_MAX_ABS_PITCH = 28f
        private const val CALIBRATION_MAX_STEP_DELTA = 6f
        private const val CALIBRATION_TIMEOUT_MS = 2000L

        // Smoothing factors (higher = faster response, lower = smoother)
        private const val ANGLE_EMA_ALPHA = 0.42f
        private const val EYE_EMA_ALPHA = 0.35f

        // Asymmetric downward pitch slack for natural reading/typing
        private const val DOWNWARD_PITCH_SLACK_DEG = 8f

        // Eye closure rules
        private const val EYES_CLOSED_BASE_THRESHOLD = 0.24f
        private const val EYES_CLOSED_RELATIVE_RATIO = 0.36f
        private const val EYES_CLOSED_AWAY_MS = 1400L

        // Debounce / hysteresis timings
        private const val AWAY_DEBOUNCE_HEAD_MS = 420L
        private const val AWAY_DEBOUNCE_NO_FACE_MS = 600L
        private const val LOOKING_DEBOUNCE_MS = 90L

        // Watchdog
        private const val CAMERA_STALL_TIMEOUT_MS = 2500L
        private const val MAX_CONSECUTIVE_DETECTOR_ERRORS = 5
    }

    private val _telemetry = MutableStateFlow(PrivacyShieldTelemetry())
    val telemetry: StateFlow<PrivacyShieldTelemetry> = _telemetry.asStateFlow()

    @Volatile
    var sensitivity: PrivacySensitivity = initialSensitivity

    private val mainHandler = Handler(Looper.getMainLooper())
    private var analysisExecutor: ExecutorService? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var imageAnalysis: ImageAnalysis? = null
    @Volatile private var faceDetector: FaceDetector? = null
    @Volatile private var isStarted = false
    @Volatile private var sessionToken = 0L

    // Frame throttling & FPS tracking
    @Volatile private var lastProcessedMs = 0L
    @Volatile private var lastFrameReceivedMs = 0L
    @Volatile private var healthyFrameReported = false
    @Volatile private var consecutiveErrors = 0
    private var fpsWindowStartMs = 0L
    private var fpsCount = 0
    private var measuredFps = 0f

    // Smoothed signal state
    private var hasSmoothedAngles = false
    private var smoothYaw = 0f
    private var smoothPitch = 0f
    private var smoothLeftEye = -1f
    private var smoothRightEye = -1f
    private var lockedFaceTrackingId: Int? = null

    // Calibration state
    private var calibrating = false
    private var calibrationStartMs = 0L
    private val calibSamplesYaw = mutableListOf<Float>()
    private val calibSamplesPitch = mutableListOf<Float>()
    private val calibSamplesEyeOpen = mutableListOf<Float>()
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
                healthyFrameReported = false
                if (currentState != ShieldState.STALLED) {
                    Log.w(TAG, "Camera stalled for ${elapsed}ms -> STALLED")
                    updateState(ShieldState.STALLED)
                    onFrameHealthChanged?.invoke(false)
                }
                _telemetry.value = _telemetry.value.copy(
                    isRunning = true,
                    state = ShieldState.STALLED,
                    reason = "Camera stalled (${"%.1f".format(elapsed / 1000f)}s) — recovering...",
                    fps = 0f
                )
            }
            mainHandler.postDelayed(this, 600L)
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

        val myToken = ++sessionToken
        isStarted = true
        consecutiveErrors = 0
        healthyFrameReported = false
        val now = SystemClock.elapsedRealtime()
        lastFrameReceivedMs = now
        lastProcessedMs = 0L
        fpsWindowStartMs = now
        fpsCount = 0
        measuredFps = 0f
        resetSmoothingAndTracking()
        resetCalibrationInternal()
        updateState(ShieldState.CALIBRATING)

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.18f)
            .enableTracking()
            .build()
        val detector = FaceDetection.getClient(options)
        faceDetector = detector
        val executor = Executors.newSingleThreadExecutor()
        analysisExecutor = executor

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!isStarted || sessionToken != myToken) {
                try {
                    detector.close()
                } catch (_: Exception) {
                }
                executor.shutdownNow()
                return@addListener
            }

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

                analysis.setAnalyzer(executor) { imageProxy ->
                    analyzeFrame(imageProxy, myToken)
                }

                // Unbind ONLY any previous analysis owned by this detector — never unbindAll()
                imageAnalysis?.let { prev ->
                    try {
                        provider.unbind(prev)
                    } catch (_: Exception) {
                    }
                }
                imageAnalysis = analysis

                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    analysis
                )

                mainHandler.removeCallbacks(stallWatchdog)
                mainHandler.postDelayed(stallWatchdog, 1200L)
                Log.d(TAG, "PrivacyShieldDetector started (480x360 front camera)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind front camera: ${e.message}", e)
                if (sessionToken == myToken) {
                    stopInternal(emitStoppedTelemetry = false)
                    emitError("Camera unavailable: ${e.localizedMessage ?: "busy"}")
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun recalibrate() {
        resetSmoothingAndTracking()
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
        stopInternal(emitStoppedTelemetry = true)
    }

    private fun stopInternal(emitStoppedTelemetry: Boolean) {
        sessionToken++
        isStarted = false
        healthyFrameReported = false
        mainHandler.removeCallbacks(stallWatchdog)

        val analysisToUnbind = imageAnalysis
        imageAnalysis = null
        val provider = cameraProvider
        cameraProvider = null

        try {
            analysisToUnbind?.clearAnalyzer()
            if (analysisToUnbind != null && provider != null) {
                provider.unbind(analysisToUnbind)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error unbinding camera: ${e.message}")
        }

        val executorToClose = analysisExecutor
        analysisExecutor = null
        val detectorToClose = faceDetector
        faceDetector = null

        // Close executor first so no new detector.process() starts, then close detector safely
        if (executorToClose != null) {
            try {
                executorToClose.shutdown()
                Thread {
                    try {
                        executorToClose.awaitTermination(300L, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                    }
                    try {
                        detectorToClose?.close()
                    } catch (_: Exception) {
                    }
                }.start()
            } catch (_: Exception) {
                try {
                    detectorToClose?.close()
                } catch (_: Exception) {
                }
            }
        } else {
            try {
                detectorToClose?.close()
            } catch (_: Exception) {
            }
        }

        awaySinceMs = null
        lookingSinceMs = null
        eyesClosedSinceMs = null
        resetSmoothingAndTracking()
        currentState = ShieldState.IDLE

        if (emitStoppedTelemetry) {
            _telemetry.value = PrivacyShieldTelemetry(
                isRunning = false,
                state = ShieldState.IDLE,
                reason = "Stopped"
            )
        }
        Log.d(TAG, "PrivacyShieldDetector stopped cleanly")
    }

    private fun resetSmoothingAndTracking() {
        hasSmoothedAngles = false
        smoothYaw = 0f
        smoothPitch = 0f
        smoothLeftEye = -1f
        smoothRightEye = -1f
        lockedFaceTrackingId = null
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
    private fun analyzeFrame(imageProxy: ImageProxy, token: Long) {
        val now = SystemClock.elapsedRealtime()
        lastFrameReceivedMs = now

        if (!isStarted || sessionToken != token || now - lastProcessedMs < MIN_FRAME_INTERVAL_MS) {
            imageProxy.close()
            return
        }
        lastProcessedMs = now

        val mediaImage = try {
            imageProxy.image
        } catch (_: Exception) {
            null
        }
        val detector = faceDetector
        if (mediaImage == null || detector == null) {
            imageProxy.close()
            return
        }

        val inputImage = try {
            InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        } catch (e: Exception) {
            Log.w(TAG, "InputImage creation failed: ${e.message}")
            imageProxy.close()
            return
        }

        var taskStarted = false
        try {
            detector.process(inputImage)
                .addOnSuccessListener { faces ->
                    if (!isStarted || sessionToken != token) return@addOnSuccessListener
                    consecutiveErrors = 0
                    if (!healthyFrameReported) {
                        healthyFrameReported = true
                        onFrameHealthChanged?.invoke(true)
                    }
                    updateFps(now)
                    processFaces(faces, now)
                }
                .addOnFailureListener { e ->
                    if (!isStarted || sessionToken != token) return@addOnFailureListener
                    consecutiveErrors++
                    Log.w(TAG, "Face detection frame error ($consecutiveErrors): ${e.message}")
                    if (consecutiveErrors >= MAX_CONSECUTIVE_DETECTOR_ERRORS) {
                        emitError("Face detector error: ${e.localizedMessage ?: "failed"}")
                    }
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
            taskStarted = true
        } catch (e: Exception) {
            Log.w(TAG, "detector.process threw synchronously: ${e.message}")
        } finally {
            if (!taskStarted) {
                imageProxy.close()
            }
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

    private fun pickPrimaryFace(faces: List<Face>): Face? {
        if (faces.isEmpty()) return null
        if (faces.size == 1) {
            lockedFaceTrackingId = faces[0].trackingId
            return faces[0]
        }

        // Prefer the previously tracked face if it's still prominently visible
        val largest = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() } ?: return null
        val largestArea = (largest.boundingBox.width() * largest.boundingBox.height()).toFloat()

        val lockedId = lockedFaceTrackingId
        if (lockedId != null) {
            val tracked = faces.firstOrNull { it.trackingId == lockedId }
            if (tracked != null) {
                val trackedArea = (tracked.boundingBox.width() * tracked.boundingBox.height()).toFloat()
                if (trackedArea >= largestArea * 0.60f) {
                    return tracked
                }
            }
        }

        lockedFaceTrackingId = largest.trackingId
        return largest
    }

    private fun processFaces(faces: List<Face>, now: Long) {
        val primaryFace = pickPrimaryFace(faces)
        if (primaryFace == null) {
            if (calibrating && now - calibrationStartMs >= CALIBRATION_TIMEOUT_MS) {
                finishCalibration(useZero = true)
            }
            eyesClosedSinceMs = null
            // Reset smoothing slightly when face disappears so re-acquisition is instant
            hasSmoothedAngles = false
            handleCondition(
                isLooking = false,
                debounceAwayMs = AWAY_DEBOUNCE_NO_FACE_MS,
                reason = "No face detected",
                now = now
            )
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

        val rawYaw = primaryFace.headEulerAngleY
        val rawPitch = primaryFace.headEulerAngleX
        val rawLeftOpen = primaryFace.leftEyeOpenProbability ?: -1f
        val rawRightOpen = primaryFace.rightEyeOpenProbability ?: -1f

        // Smooth Euler angles with EMA
        if (!hasSmoothedAngles) {
            smoothYaw = rawYaw
            smoothPitch = rawPitch
            hasSmoothedAngles = true
        } else {
            smoothYaw += ANGLE_EMA_ALPHA * (rawYaw - smoothYaw)
            smoothPitch += ANGLE_EMA_ALPHA * (rawPitch - smoothPitch)
        }

        // Smooth eye open probabilities independently
        if (rawLeftOpen >= 0f) {
            smoothLeftEye = if (smoothLeftEye < 0f) rawLeftOpen
            else smoothLeftEye + EYE_EMA_ALPHA * (rawLeftOpen - smoothLeftEye)
        } else {
            smoothLeftEye = -1f
        }
        if (rawRightOpen >= 0f) {
            smoothRightEye = if (smoothRightEye < 0f) rawRightOpen
            else smoothRightEye + EYE_EMA_ALPHA * (rawRightOpen - smoothRightEye)
        } else {
            smoothRightEye = -1f
        }

        // Robust median-based calibration
        if (calibrating) {
            val isNaturalPosture =
                abs(rawYaw) <= CALIBRATION_MAX_ABS_YAW &&
                    abs(rawPitch) <= CALIBRATION_MAX_ABS_PITCH
            val prevY = prevCalibYaw
            val prevP = prevCalibPitch
            val isStable = prevY == null || prevP == null || (
                abs(rawYaw - prevY) <= CALIBRATION_MAX_STEP_DELTA &&
                    abs(rawPitch - prevP) <= CALIBRATION_MAX_STEP_DELTA
                )
            prevCalibYaw = rawYaw
            prevCalibPitch = rawPitch

            if (isNaturalPosture && isStable) {
                calibSamplesYaw.add(rawYaw)
                calibSamplesPitch.add(rawPitch)
                if (rawLeftOpen >= 0f && rawRightOpen >= 0f) {
                    val avgEye = (rawLeftOpen + rawRightOpen) * 0.5f
                    if (avgEye > 0.50f) calibSamplesEyeOpen.add(avgEye)
                }
                if (calibSamplesYaw.size >= CALIBRATION_TARGET_SAMPLES) {
                    finishCalibration(useZero = false)
                }
            }

            if (calibrating && now - calibrationStartMs >= CALIBRATION_TIMEOUT_MS) {
                finishCalibration(useZero = calibSamplesYaw.size < CALIBRATION_MIN_VALID_SAMPLES)
            }

            if (calibrating) {
                _telemetry.value = PrivacyShieldTelemetry(
                    isRunning = true,
                    state = ShieldState.CALIBRATING,
                    faceDetected = true,
                    rawYaw = rawYaw,
                    rawPitch = rawPitch,
                    deltaYaw = smoothYaw,
                    deltaPitch = smoothPitch,
                    leftEyeOpenProb = smoothLeftEye,
                    rightEyeOpenProb = smoothRightEye,
                    calibrated = false,
                    reason = "Calibrating (${calibSamplesYaw.size}/$CALIBRATION_TARGET_SAMPLES)...",
                    fps = measuredFps
                )
                return
            }
        }

        val deltaYaw = smoothYaw - baseYaw
        val deltaPitch = smoothPitch - basePitch

        val s = sensitivity
        val useRestoreThresholds = currentState == ShieldState.AWAY
        val maxYaw = if (useRestoreThresholds) s.restoreYaw else s.awayYaw
        val maxPitchUp = if (useRestoreThresholds) s.restorePitch else s.awayPitch
        // Extra downward slack so reading the bottom of the screen doesn't false-trigger
        val maxPitchDown = maxPitchUp + DOWNWARD_PITCH_SLACK_DEG

        val yawAway = abs(deltaYaw) >= maxYaw
        val pitchAway = deltaPitch >= maxPitchUp || deltaPitch <= -maxPitchDown
        val headLooking = !yawAway && !pitchAway

        // Adaptive eye closure check (avoid false triggers when tilting downward or in dim light)
        val bothEyesKnown = smoothLeftEye >= 0f && smoothRightEye >= 0f
        val adaptiveEyeThreshold = if (baseEyeOpen > 0.5f) {
            minOf(EYES_CLOSED_BASE_THRESHOLD, baseEyeOpen * EYES_CLOSED_RELATIVE_RATIO)
        } else {
            EYES_CLOSED_BASE_THRESHOLD
        }
        val lookingSharplyDown = deltaPitch <= -12f
        val eyesLookClosed = bothEyesKnown &&
            !lookingSharplyDown &&
            smoothLeftEye < adaptiveEyeThreshold &&
            smoothRightEye < adaptiveEyeThreshold

        val closedDuration = if (eyesLookClosed) {
            if (eyesClosedSinceMs == null) eyesClosedSinceMs = now
            now - (eyesClosedSinceMs ?: now)
        } else {
            eyesClosedSinceMs = null
            0L
        }

        val eyesAway = closedDuration >= EYES_CLOSED_AWAY_MS
        val isLooking = headLooking && !eyesAway

        val reason = when {
            eyesAway -> "Eyes closed (${"%.1f".format(closedDuration / 1000f)}s)"
            yawAway && deltaYaw > 0 -> "Looking left (Y: ${"%.1f".format(deltaYaw)}°)"
            yawAway -> "Looking right (Y: ${"%.1f".format(deltaYaw)}°)"
            pitchAway && deltaPitch > 0 -> "Looking up (X: ${"%.1f".format(deltaPitch)}°)"
            pitchAway -> "Looking down (X: ${"%.1f".format(deltaPitch)}°)"
            else -> "Looking at screen"
        }

        handleCondition(
            isLooking = isLooking,
            debounceAwayMs = AWAY_DEBOUNCE_HEAD_MS,
            reason = reason,
            now = now
        )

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
            leftEyeOpenProb = smoothLeftEye,
            rightEyeOpenProb = smoothRightEye,
            eyesClosedMs = closedDuration,
            reason = reason,
            fps = measuredFps
        )
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) * 0.5f else sorted[mid]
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
            baseYaw = median(calibSamplesYaw)
            basePitch = median(calibSamplesPitch)
            baseEyeOpen = if (calibSamplesEyeOpen.isNotEmpty()) {
                median(calibSamplesEyeOpen)
            } else {
                -1f
            }
            usedZeroFallback = false
            Log.d(
                TAG,
                "Calibrated median baseline yaw=${"%.1f".format(baseYaw)}° pitch=${"%.1f".format(basePitch)}° eye=${"%.2f".format(baseEyeOpen)}"
            )
        }
        updateState(ShieldState.LOOKING)
    }

    private fun handleCondition(
        isLooking: Boolean,
        debounceAwayMs: Long,
        reason: String,
        now: Long
    ) {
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
                if (now - (awaySinceMs ?: now) >= debounceAwayMs) {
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
