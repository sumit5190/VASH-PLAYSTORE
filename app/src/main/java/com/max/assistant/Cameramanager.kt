package com.max.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.os.Build

/**
 * ═══════════════════════════════════════════════════════════════════════
 * CAMERA MANAGER - CUSTOM CAMERA VERSION
 * ═══════════════════════════════════════════════════════════════════════
 *
 * ✅ Uses NovaCameraActivity (custom camera)
 * ✅ Reliable photo/video save
 * ✅ Front + back camera support
 * ✅ Countdown timer
 * ✅ Auto-duration for videos
 */
object CameraManager {

    private const val TAG = "CameraManager"

    const val CAMERA_FACING_BACK = 0
    const val CAMERA_FACING_FRONT = 1

    @Volatile
    var cameraResultCallback: ((Boolean, String) -> Unit)? = null

    // ═══════════════════════════════════════════════════════════════════════
    // PERMISSION CHECK
    // ═══════════════════════════════════════════════════════════════════════

    fun hasPermissions(context: Context): Boolean {
        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val hasAudio = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasStorage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES
            ) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_MEDIA_VIDEO
                    ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }

        val result = hasCamera && hasAudio && hasStorage
        Log.d(TAG, "📸 Permissions: Camera=$hasCamera Audio=$hasAudio Storage=$hasStorage Total=$result")

        return result
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PHOTO CAPTURE
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Take photo with countdown
     * Example: "3 second mein photo le" → countdown=3
     */
    fun takePhotoWithCountdown(
        context: Context,
        seconds: Int,
        facing: Int = CAMERA_FACING_BACK,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "📸 Photo: countdown=${seconds}s facing=$facing")
        cameraResultCallback = onResult

        if (!hasPermissions(context)) {
            Log.e(TAG, "❌ Permissions not granted")
            onResult(false, "Camera permissions nahi mili Boss!")
            return
        }

        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            putExtra(NovaCameraActivity.EXTRA_MODE, "photo")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, seconds)
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    /**
     * Take photo immediately (no countdown)
     * Example: "photo le" → instant capture
     */
    fun takePhoto(
        context: Context,
        facing: Int = CAMERA_FACING_BACK,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "📸 Photo: instant facing=$facing")
        cameraResultCallback = onResult

        if (!hasPermissions(context)) {
            Log.e(TAG, "❌ Permissions not granted")
            onResult(false, "Camera permissions nahi mili Boss!")
            return
        }

        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            putExtra(NovaCameraActivity.EXTRA_MODE, "photo")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, 0)
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    /**
     * Take photo and analyze it with visual AI
     */
    fun takePhotoAndAnalyze(
        context: Context,
        facing: Int = CAMERA_FACING_BACK,
        question: String = "",
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "📸 Photo and analyze: facing=$facing question=$question")
        cameraResultCallback = onResult

        if (!hasPermissions(context)) {
            Log.e(TAG, "❌ Permissions not granted")
            onResult(false, "Camera permissions nahi mili Boss!")
            return
        }

        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            putExtra(NovaCameraActivity.EXTRA_MODE, "photo")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, 0)
            putExtra(NovaCameraActivity.EXTRA_ANALYZE, true)
            putExtra(NovaCameraActivity.EXTRA_QUESTION, question)
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // VIDEO RECORDING
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Record video with auto-stop
     * Example: "5 second video banao" → duration=5
     */
    fun recordVideo(
        context: Context,
        durationSeconds: Int,
        facing: Int = CAMERA_FACING_BACK,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "🎥 Video: duration=${durationSeconds}s facing=$facing")
        cameraResultCallback = onResult

        if (!hasPermissions(context)) {
            Log.e(TAG, "❌ Permissions not granted")
            onResult(false, "Camera permission nahi mili Boss!")
            return
        }

        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            putExtra(NovaCameraActivity.EXTRA_MODE, "video")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, 0)
            putExtra(NovaCameraActivity.EXTRA_DURATION, durationSeconds)
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    /**
     * Record video with countdown + auto-stop
     * Example: "3 second mein 5 second video banao" → countdown=3, duration=5
     */
    fun recordVideoWithCountdown(
        context: Context,
        countdownSeconds: Int,
        durationSeconds: Int,
        facing: Int = CAMERA_FACING_BACK,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "🎥 Video: countdown=${countdownSeconds}s duration=${durationSeconds}s facing=$facing")
        cameraResultCallback = onResult

        if (!hasPermissions(context)) {
            Log.e(TAG, "❌ Permissions not granted")
            onResult(false, "Camera permission nahi mili Boss!")
            return
        }

        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            putExtra(NovaCameraActivity.EXTRA_MODE, "video")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, countdownSeconds)
            putExtra(NovaCameraActivity.EXTRA_DURATION, durationSeconds)
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    /**
     * Record video manually (user stops)
     * Example: "video recording shuru karo" → manual stop
     */
    fun recordVideoManual(
        context: Context,
        facing: Int = CAMERA_FACING_BACK,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "🎥 Video: manual stop facing=$facing")
        cameraResultCallback = onResult

        if (!hasPermissions(context)) {
            Log.e(TAG, "❌ Permissions not granted")
            onResult(false, "Camera permission nahi mili Boss!")
            return
        }

        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            putExtra(NovaCameraActivity.EXTRA_MODE, "video")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, 0)
            putExtra(NovaCameraActivity.EXTRA_DURATION, 0) // 0 = manual
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // LEGACY COMPATIBILITY
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Open camera in preview-only mode (NO auto-capture, NO auto-close).
     * Works for both BACK and FRONT camera.
     */
    fun openCamera(context: Context, facing: Int = CAMERA_FACING_BACK) {
        if (!hasPermissions(context)) return
        val intent = Intent(context, NovaCameraActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(NovaCameraActivity.EXTRA_MODE, "preview")
            putExtra(NovaCameraActivity.EXTRA_FACING, if (facing == CAMERA_FACING_FRONT) "front" else "back")
            putExtra(NovaCameraActivity.EXTRA_COUNTDOWN, 0)
            putExtra("EXTRA_TASK_ID", TaskCancellationManager.activeTaskId)
        }
        context.startActivity(intent)
    }
}