package com.max.assistant

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import android.content.ContentValues
import android.content.Intent
import android.os.Build

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * ═══════════════════════════════════════════════════════════════════════
 * NOVA CAMERA — FIXED VERSION
 *
 * ✅ Instant photo: auto-captures 1.5s after camera is ready
 * ✅ Countdown photo/selfie: countdown then auto-capture
 * ✅ Video: waits for cameraReady flag before starting recording
 * ✅ Manual video: user taps to stop
 * ✅ Front/back flip in-activity
 * ═══════════════════════════════════════════════════════════════════════
 */
class NovaCameraActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE      = "mode"
        @Volatile var activeInstance: NovaCameraActivity? = null
        const val EXTRA_FACING    = "facing"
        const val EXTRA_COUNTDOWN = "countdown"
        const val EXTRA_DURATION  = "duration"
        const val EXTRA_ANALYZE   = "analyze"
        const val EXTRA_QUESTION  = "question"
        private const val TAG     = "NovaCamera"
    }

    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var camera: Camera? = null
    private var recording: Recording? = null
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var previewView: PreviewView

    private var currentFacing = CameraSelector.LENS_FACING_BACK
    private var shouldAnalyze = false
    private var analyzeQuestion = ""

    // ── Signals that camera is fully bound and ready ──────────────
    private var cameraReady = false
    private val onCameraReadyCallbacks = mutableListOf<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = this

        val mode      = intent.getStringExtra(EXTRA_MODE)      ?: "photo"
        val facing    = intent.getStringExtra(EXTRA_FACING)    ?: "back"
        val countdown = intent.getIntExtra(EXTRA_COUNTDOWN, 0)
        val duration  = intent.getIntExtra(EXTRA_DURATION, 0)
        shouldAnalyze   = intent.getBooleanExtra(EXTRA_ANALYZE, false)
        analyzeQuestion  = intent.getStringExtra(EXTRA_QUESTION) ?: ""
        val taskId = intent.getStringExtra("EXTRA_TASK_ID")

        currentFacing = if (facing == "front") CameraSelector.LENS_FACING_FRONT
                        else                   CameraSelector.LENS_FACING_BACK

        Log.d(TAG, "📷 Camera: mode=$mode facing=$facing countdown=$countdown duration=$duration analyze=$shouldAnalyze")


        cameraExecutor = Executors.newSingleThreadExecutor()
        previewView    = PreviewView(this)

        setContent {
            var countdownActive  by remember { mutableStateOf(countdown > 0) }
            var countdownValue   by remember { mutableStateOf(countdown) }
            var recordingTime    by remember { mutableStateOf(0) }
            var recordingActive  by remember { mutableStateOf(false) }
            var autoCapturePending by remember { mutableStateOf(mode == "photo" && countdown == 0) }

            // ── Task cancellation check loop ──
            LaunchedEffect(Unit) {
                while (isActive) {
                    if (TaskCancellationManager.isCancelled(taskId)) {
                        Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Camera activity task $taskId cancelled, finishing activity.")
                        finish()
                        break
                    }
                    delay(300)
                }
            }

            // ── Auto-capture (instant photo, no countdown) ────────────
            LaunchedEffect(Unit) {
                if (mode == "photo" && countdown == 0) {
                    // Wait for camera to be ready (max 4s), then capture
                    var waited = 0
                    while (!cameraReady && waited < 40) {
                        delay(100)
                        waited++
                    }
                    delay(800) // extra stabilization for AE/AF
                    autoCapturePending = false
                    capturePhoto()
                }
            }

            // ── Countdown then capture/record ────────────────────────
            LaunchedEffect(countdownActive) {
                if (countdownActive && countdownValue > 0) {
                    while (countdownValue > 0) {
                        delay(1000)
                        countdownValue--
                    }
                    countdownActive = false

                    if (mode == "photo") {
                        capturePhoto()
                    } else {
                        // Ensure camera is ready before recording starts
                        var waited = 0
                        while (!cameraReady && waited < 30) {
                            delay(100)
                            waited++
                        }
                        startVideoRecording(duration)
                        recordingActive = true
                    }
                }
            }

            // ── Start video immediately (no countdown) ────────────────
            LaunchedEffect(Unit) {
                if (mode == "video" && countdown == 0) {
                    // Wait for camera ready (max 4s)
                    var waited = 0
                    while (!cameraReady && waited < 40) {
                        delay(100)
                        waited++
                    }
                    startVideoRecording(duration)
                    recordingActive = true
                }
            }

            // ── Recording timer ───────────────────────────────────────
            LaunchedEffect(recordingActive) {
                if (recordingActive) {
                    recordingTime = 0
                    while (recordingActive && (duration == 0 || recordingTime < duration)) {
                        delay(1000)
                        recordingTime++
                        if (duration > 0 && recordingTime >= duration) {
                            stopVideoRecording()
                            recordingActive = false
                        }
                    }
                }
            }

            CameraScreen(
                previewView      = previewView,
                mode             = mode,
                countdownActive  = countdownActive,
                countdownValue   = countdownValue,
                recordingActive  = recordingActive,
                recordingTime    = recordingTime,
                autoCapturePending = autoCapturePending,
                onCapture        = { capturePhoto() },
                onRecordToggle   = {
                    if (recordingActive) {
                        stopVideoRecording()
                        recordingActive = false
                    } else {
                        startVideoRecording(duration)
                        recordingActive = true
                    }
                },
                onFlip  = {
                    currentFacing = if (currentFacing == CameraSelector.LENS_FACING_BACK)
                        CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                    rebindCamera()
                },
                onClose = { finish() }
            )
        }

        startCamera()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val facing = intent.getStringExtra(EXTRA_FACING) ?: return
        val target = if (facing == "front") CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        switchCamera(target)
    }

    fun switchCamera(targetFacing: Int? = null): Boolean {
        return try {
            val next = targetFacing ?: if (currentFacing == CameraSelector.LENS_FACING_BACK)
                CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
            runOnUiThread {
                currentFacing = next
                rebindCamera()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ switchCamera failed: ${e.message}")
            false
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    // ─────────────────────────────────────────────────────────────
    // CAMERA SETUP
    // ─────────────────────────────────────────────────────────────

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            bindCameraUseCases(future.get())
        }, ContextCompat.getMainExecutor(this))
    }

    private fun rebindCamera() {
        cameraReady = false
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            bindCameraUseCases(future.get())
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCameraUseCases(cameraProvider: ProcessCameraProvider) {
        val selector = CameraSelector.Builder()
            .requireLensFacing(currentFacing)
            .build()

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()

        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD))
            .build()
        videoCapture = VideoCapture.withOutput(recorder)

        try {
            if (!cameraProvider.hasCamera(selector)) {
                Log.w(TAG, "⚠️ Requested camera facing=$currentFacing not available on this device")
                return
            }
            cameraProvider.unbindAll()
            camera = try {
                cameraProvider.bindToLifecycle(
                    this, selector, preview, imageCapture, videoCapture
                )
            } catch (comboEx: Exception) {
                // Universal fallback for OEM/budget phones that don't support Preview+ImageCapture+VideoCapture simultaneously
                Log.w(TAG, "⚠️ 3-usecase bind failed (${comboEx.message}), falling back to Preview + ImageCapture")
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, selector, preview, imageCapture
                )
            }
            cameraReady = true
            Log.d(TAG, "✅ Camera bound — ready (facing=$currentFacing)")

            // Drain any deferred callbacks
            onCameraReadyCallbacks.forEach { it() }
            onCameraReadyCallbacks.clear()
        } catch (e: Exception) {
            Log.e(TAG, "❌ Camera binding failed: ${e.message}")
        }
    }

    // ─────────────────────────────────────────────────────────────
    // PHOTO
    // ─────────────────────────────────────────────────────────────

    private fun capturePhoto() {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "Camera not ready", Toast.LENGTH_SHORT).show()
            return
        }

        val ts   = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "NOVA_$ts"

        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE,    "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Nova")
            }
        }

        val opts = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv
        ).build()

        capture.takePicture(opts, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    Log.d(TAG, "✅ Photo saved: ${output.savedUri}")
                    Toast.makeText(this@NovaCameraActivity, "📸 Photo saved!", Toast.LENGTH_SHORT).show()

                    val uri = output.savedUri
                    if (uri != null) {
                        try {
                            AppPreferences(this@NovaCameraActivity).lastCapturedPhotoUri = uri.toString()
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to save lastCapturedPhotoUri: ${e.message}")
                        }
                    }
                    if (shouldAnalyze && uri != null) {
                        CoroutineScope(Dispatchers.IO).launch {

                            try {
                                contentResolver.openInputStream(uri)?.use { inputStream ->
                                    val bitmap = BitmapFactory.decodeStream(inputStream)
                                    if (bitmap != null) {
                                        CameraVisionManager.analyzeBitmap(
                                            context = applicationContext,
                                            bitmap = bitmap,
                                            question = analyzeQuestion,
                                            onResult = { result ->
                                                CameraManager.cameraResultCallback?.invoke(true, result)
                                                WakeWordService.activeInstance?.injectReminderMessage(result)
                                            },
                                            onError = { err ->
                                                CameraManager.cameraResultCallback?.invoke(false, "Camera analysis failed: $err")
                                                WakeWordService.activeInstance?.injectReminderMessage("Camera analysis failed: $err")
                                            }
                                        )
                                    } else {
                                        Log.e(TAG, "Failed to decode bitmap from saved photo URI")
                                        CameraManager.cameraResultCallback?.invoke(false, "Failed to decode photo")
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to load and analyze image: ${e.message}")
                                CameraManager.cameraResultCallback?.invoke(false, "Failed to analyze photo: ${e.message}")
                            }
                        }
                    } else {
                        CameraManager.cameraResultCallback?.invoke(true, if (currentFacing == CameraSelector.LENS_FACING_FRONT) "Selfie click kar diya Boss!" else "Photo click kar diya Boss!")
                    }

                    val isPreviewOnly = intent.getStringExtra(EXTRA_MODE) == "preview"
                    if (!isPreviewOnly) {
                        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 600)
                    }
                }
                override fun onError(exc: ImageCaptureException) {
                    Log.e(TAG, "❌ Photo failed: ${exc.message}")
                    Toast.makeText(this@NovaCameraActivity, "Photo failed!", Toast.LENGTH_SHORT).show()
                    CameraManager.cameraResultCallback?.invoke(false, "Photo click nahi ho paya: ${exc.message}")
                }
            })
    }


    // ─────────────────────────────────────────────────────────────
    // VIDEO
    // ─────────────────────────────────────────────────────────────

    @OptIn(ExperimentalGetImage::class)
    private fun startVideoRecording(duration: Int) {
        val capture = videoCapture ?: run {
            Toast.makeText(this, "Camera not ready for video", Toast.LENGTH_SHORT).show()
            return
        }

        val ts   = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "NOVA_$ts"

        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE,    "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Nova")
            }
        }

        val mediaOut = MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(cv).build()

        recording = capture.output
            .prepareRecording(this, mediaOut)
            .apply {
                if (PermissionChecker.checkSelfPermission(
                        this@NovaCameraActivity, Manifest.permission.RECORD_AUDIO
                    ) == PermissionChecker.PERMISSION_GRANTED
                ) withAudioEnabled()
            }
            .start(ContextCompat.getMainExecutor(this)) { event ->
                when (event) {
                    is VideoRecordEvent.Start    -> Log.d(TAG, "🔴 Recording started")
                    is VideoRecordEvent.Finalize -> {
                        if (!event.hasError()) {
                            Log.d(TAG, "✅ Video saved: ${event.outputResults.outputUri}")
                            Toast.makeText(this, "🎥 Video saved!", Toast.LENGTH_SHORT).show()
                            CameraManager.cameraResultCallback?.invoke(true, "Video saved successfully Boss!")
                            val isPreviewOnly = intent.getStringExtra(EXTRA_MODE) == "preview"
                    if (!isPreviewOnly) {
                        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 600)
                    }
                        } else {
                            Log.e(TAG, "❌ Recording error: ${event.error}")
                            Toast.makeText(this, "Recording failed!", Toast.LENGTH_SHORT).show()
                            CameraManager.cameraResultCallback?.invoke(false, "Video recording error: ${event.error}")
                        }
                    }
                }
            }
    }

    private fun stopVideoRecording() {
        recording?.stop()
        recording = null
        Log.d(TAG, "⏹️ Recording stopped")
    }
}

// ═══════════════════════════════════════════════════════════════════════
// CAMERA SCREEN UI
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun CameraScreen(
    previewView: PreviewView,
    mode: String,
    countdownActive: Boolean,
    countdownValue: Int,
    recordingActive: Boolean,
    recordingTime: Int,
    autoCapturePending: Boolean,
    onCapture: () -> Unit,
    onRecordToggle: () -> Unit,
    onFlip: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Camera preview fills full screen
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // ── Auto-capture pending indicator ────────────────────────
        AnimatedVisibility(
            visible = autoCapturePending,
            enter = fadeIn(tween(300)),
            exit  = fadeOut(tween(300)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    "📸 Auto-capturing...",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // ── Countdown overlay ─────────────────────────────────────
        if (countdownActive && countdownValue > 0) {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$countdownValue",
                        fontSize = 96.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // ── Controls (hidden during countdown) ───────────────────
        if (!countdownActive) {
            // Close button — top start
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.size(24.dp))
            }

            // Flip button — top end
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable { onFlip() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Cameraswitch, "Flip", tint = Color.White, modifier = Modifier.size(24.dp))
            }

            // Bottom controls
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Recording time display
                if (recordingActive) {
                    val mins = recordingTime / 60
                    val secs = recordingTime % 60
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.Red)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "%02d:%02d".format(mins, secs),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Shutter / Record button
                val buttonColor = when {
                    recordingActive -> Color(0xFFFF3B30)
                    mode == "photo" || mode == "preview" -> Color.White
                    else            -> Color.White
                }

                Box(
                    Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(buttonColor)
                        .border(
                            width = 4.dp,
                            color = Color.White.copy(alpha = 0.8f),
                            shape = CircleShape
                        )
                        .clickable {
                            if (mode == "photo" || mode == "preview") onCapture()
                            else                 onRecordToggle()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (recordingActive) {
                        // Square stop icon
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White)
                        )
                    } else {
                        Icon(
                            if (mode == "photo" || mode == "preview") Icons.Default.CameraAlt else Icons.Default.Videocam,
                            contentDescription = null,
                            tint = if (mode == "photo" || mode == "preview") Color.Black else Color(0xFFFF3B30),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }
        }
    }
}