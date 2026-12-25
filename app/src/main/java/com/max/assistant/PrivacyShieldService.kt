package com.max.assistant

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PrivacyShieldRunStatus {
    STOPPED,
    ACTIVE,
    PAUSED,
    BLOCKED_BG
}

/**
 * Dedicated camera-typed LifecycleService for Look-Away Privacy Shield.
 * Keeps WakeWordService completely safe from Android 14+ background camera FGS restrictions.
 */
class PrivacyShieldService : LifecycleService() {

    companion object {
        private const val TAG = "PrivacyShieldService"
        private const val CHANNEL_ID = "privacy_shield_channel"
        private const val NOTIFICATION_ID = 4088
        private const val PAUSE_DURATION_MS = 60_000L

        const val ACTION_START = "com.max.assistant.PRIVACY_SHIELD_START"
        const val ACTION_STOP = "com.max.assistant.PRIVACY_SHIELD_STOP"
        const val ACTION_PAUSE = "com.max.assistant.PRIVACY_SHIELD_PAUSE"
        const val ACTION_RESUME = "com.max.assistant.PRIVACY_SHIELD_RESUME"

        private val _status = MutableStateFlow(PrivacyShieldRunStatus.STOPPED)
        val status: StateFlow<PrivacyShieldRunStatus> = _status.asStateFlow()

        private val _liveState = MutableStateFlow(ShieldState.IDLE)
        val liveState: StateFlow<ShieldState> = _liveState.asStateFlow()

        /**
         * Safely starts the Privacy Shield service.
         * Never crashes on Android 14+ if called from background; instead posts a tappable notification.
         */
        fun startSafely(context: Context): Boolean {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED
            ) {
                Log.w(TAG, "Cannot start PrivacyShieldService: CAMERA permission missing")
                postPausedNotification(context, "Camera permission missing — tap to open Settings")
                return false
            }

            val intent = Intent(context, PrivacyShieldService::class.java).setAction(ACTION_START)
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                    Log.w(TAG, "Android 14+ blocked background camera FGS start; posting tap-to-start notification")
                } else {
                    Log.w(TAG, "Could not start PrivacyShieldService: ${e.message}")
                }
                _status.value = PrivacyShieldRunStatus.BLOCKED_BG
                postPausedNotification(context, "Privacy Shield paused — tap to start")
                false
            }
        }

        fun stop(context: Context) {
            val prefs = AppPreferences(context)
            prefs.privacyShieldEnabled = false
            context.stopService(Intent(context, PrivacyShieldService::class.java))
            _status.value = PrivacyShieldRunStatus.STOPPED
            _liveState.value = ShieldState.IDLE
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, PrivacyShieldService::class.java).setAction(action)
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "sendAction($action) failed: ${e.message}")
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        "Privacy Shield",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Look-Away Privacy Shield status & quick Pause/Resume"
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
        }

        private fun postPausedNotification(context: Context, text: String) {
            ensureChannel(context)
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_vash)
                .setContentTitle("Privacy Shield")
                .setContentText(text)
                .setColor(0xFF0E8AA8.toInt())
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            try {
                nm.notify(NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                Log.w(TAG, "POST_NOTIFICATIONS missing: ${e.message}")
            }
        }
    }

    private lateinit var prefs: AppPreferences
    private lateinit var overlay: PrivacyShieldOverlay
    private var detector: PrivacyShieldDetector? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isPaused = false
    private var pausedByExternalCamera = false
    private var pausedByUserOrTripleTap = false
    private var ownCameraActive = false
    private var frontCameraId: String? = null
    private var cameraManager: CameraManager? = null
    private var autoResumeRunnable: Runnable? = null
    private var cameraRestartRunnable: Runnable? = null

    private val cameraAvailabilityCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            if (cameraId != frontCameraId) return
            // If we did NOT open it ourselves, another app (Camera, WhatsApp, Instagram, etc.) grabbed it
            if (!ownCameraActive && !pausedByUserOrTripleTap && prefs.privacyShieldEnabled) {
                Log.d(TAG, "Front camera taken by another app -> pausing shield")
                pausedByExternalCamera = true
                releaseCameraAndHideOverlay()
                _status.value = PrivacyShieldRunStatus.PAUSED
                updateNotification("Paused (camera in use by another app)", paused = true)
            }
        }

        override fun onCameraAvailable(cameraId: String) {
            if (cameraId != frontCameraId) return
            if (pausedByExternalCamera && !pausedByUserOrTripleTap && prefs.privacyShieldEnabled && isScreenInteractiveAndUnlocked()) {
                Log.d(TAG, "Front camera free again -> scheduling auto-restart")
                cameraRestartRunnable?.let { mainHandler.removeCallbacks(it) }
                cameraRestartRunnable = Runnable {
                    if (pausedByExternalCamera && !pausedByUserOrTripleTap && prefs.privacyShieldEnabled && isScreenInteractiveAndUnlocked()) {
                        pausedByExternalCamera = false
                        isPaused = false
                        startDetectorIfEligible()
                    }
                }
                mainHandler.postDelayed(cameraRestartRunnable!!, 450L)
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    Log.d(TAG, "Screen OFF -> releasing camera & removing overlay")
                    releaseCameraAndHideOverlay()
                    isPaused = true
                    _status.value = PrivacyShieldRunStatus.PAUSED
                    updateNotification("Paused while screen off — tap to resume", paused = true)
                }
                Intent.ACTION_USER_PRESENT -> {
                    // Do NOT blindly restart camera FGS from background on Android 14+.
                    // Update notification so user can tap to resume if not active.
                    if (isPaused) {
                        updateNotification("Unlocked — tap Resume to activate shield", paused = true)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        prefs = AppPreferences(this)
        overlay = PrivacyShieldOverlay(this) {
            pauseForOneMinute()
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }

        // Listen for other apps opening/closing the front camera so we pause & auto-resume seamlessly
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cameraManager = cm
            frontCameraId = cm?.cameraIdList?.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_FRONT
            }
            if (frontCameraId != null) {
                cm?.registerAvailabilityCallback(cameraAvailabilityCallback, mainHandler)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Camera availability callback registration failed: ${e.message}")
        }

        startCameraForeground("Monitoring gaze on-device", paused = false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                cancelAutoResume()
                pausedByUserOrTripleTap = true
                pausedByExternalCamera = false
                isPaused = true
                releaseCameraAndHideOverlay()
                _status.value = PrivacyShieldRunStatus.PAUSED
                updateNotification("Privacy Shield paused", paused = true)
                return START_STICKY
            }
            ACTION_RESUME, ACTION_START, null -> {
                cancelAutoResume()
                pausedByUserOrTripleTap = false
                pausedByExternalCamera = false
                isPaused = false
                if (!startCameraForeground("Privacy Shield active", paused = false)) {
                    stopSelfCleanly()
                    return START_NOT_STICKY
                }
                startDetectorIfEligible()
            }
        }
        return START_STICKY
    }

    private fun startCameraForeground(text: String, paused: Boolean): Boolean {
        val notification = buildNotification(text, paused)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Camera foreground start failed: ${e.message}")
            overlay.hideImmediate()
            _status.value = PrivacyShieldRunStatus.BLOCKED_BG
            postPausedNotification(this, "Privacy Shield paused — tap to start")
            false
        }
    }

    private fun startDetectorIfEligible() {
        if (!prefs.privacyShieldEnabled) {
            stopSelfCleanly()
            return
        }
        if (!isScreenInteractiveAndUnlocked()) {
            isPaused = true
            _status.value = PrivacyShieldRunStatus.PAUSED
            updateNotification("Paused while locked", paused = true)
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _status.value = PrivacyShieldRunStatus.PAUSED
            postPausedNotification(this, "Camera permission missing")
            stopSelfCleanly()
            return
        }

        if (detector == null) {
            detector = PrivacyShieldDetector(
                context = this,
                initialSensitivity = PrivacySensitivity.fromKey(prefs.privacyShieldSensitivity),
                onStateChanged = { state -> handleShieldState(state) }
            )
        } else {
            detector?.sensitivity = PrivacySensitivity.fromKey(prefs.privacyShieldSensitivity)
        }

        ownCameraActive = true
        detector?.start(this)
        _status.value = PrivacyShieldRunStatus.ACTIVE
        updateNotification("Privacy Shield active • On-device", paused = false)
    }

    private fun handleShieldState(state: ShieldState) {
        _liveState.value = state
        if (isPaused || !prefs.privacyShieldEnabled) {
            overlay.hideImmediate()
            return
        }

        // Safety: NEVER black out during calls or emergency/SOS screens
        if (CallReceiver.isRingingOrOffhook() || EmergencySOSManager.isEmergencyActive) {
            overlay.hideImmediate()
            return
        }

        when (state) {
            ShieldState.AWAY -> {
                if (isScreenInteractiveAndUnlocked()) {
                    overlay.show()
                }
            }
            ShieldState.LOOKING -> overlay.hide()
            ShieldState.STALLED -> {
                Log.w(TAG, "Camera stalled -> immediately removing black overlay")
                overlay.hideImmediate()
                updateNotification("Privacy Shield paused (camera stalled)", paused = true)
            }
            ShieldState.ERROR -> {
                ownCameraActive = false
                overlay.hideImmediate()
                // Camera likely taken by another app -> mark external pause so AvailabilityCallback auto-resumes!
                if (!pausedByUserOrTripleTap && prefs.privacyShieldEnabled) {
                    pausedByExternalCamera = true
                    _status.value = PrivacyShieldRunStatus.PAUSED
                    updateNotification("Paused (camera in use) • Auto-resumes when closed", paused = true)
                }
            }
            ShieldState.IDLE, ShieldState.CALIBRATING -> overlay.hideImmediate()
        }
    }

    private fun pauseForOneMinute() {
        pausedByUserOrTripleTap = true
        isPaused = true
        releaseCameraAndHideOverlay()
        _status.value = PrivacyShieldRunStatus.PAUSED
        updateNotification("Paused for 1 min (triple tap)", paused = true)

        cancelAutoResume()
        autoResumeRunnable = Runnable {
            if (prefs.privacyShieldEnabled && isScreenInteractiveAndUnlocked()) {
                pausedByUserOrTripleTap = false
                pausedByExternalCamera = false
                isPaused = false
                startDetectorIfEligible()
            }
        }
        mainHandler.postDelayed(autoResumeRunnable!!, PAUSE_DURATION_MS)
    }

    private fun cancelAutoResume() {
        autoResumeRunnable?.let { mainHandler.removeCallbacks(it) }
        autoResumeRunnable = null
        cameraRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        cameraRestartRunnable = null
    }

    private fun isScreenInteractiveAndUnlocked(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        return interactive && !locked
    }

    private fun releaseCameraAndHideOverlay() {
        ownCameraActive = false
        overlay.hideImmediate()
        detector?.stop()
        _liveState.value = ShieldState.IDLE
    }

    private fun stopSelfCleanly() {
        cancelAutoResume()
        releaseCameraAndHideOverlay()
        _status.value = PrivacyShieldRunStatus.STOPPED
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(text: String, paused: Boolean): Notification {
        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        val toggleLabel = if (paused) "Resume" else "Pause"

        val togglePending = PendingIntent.getService(
            this,
            1,
            Intent(this, PrivacyShieldService::class.java).setAction(toggleAction),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            2,
            Intent(this, PrivacyShieldService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openAppPending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_vash)
            .setContentTitle("Privacy Shield")
            .setContentText(text)
            .setColor(0xFF0E8AA8.toInt())
            .setContentIntent(openAppPending)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, toggleLabel, togglePending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun updateNotification(text: String, paused: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            nm.notify(NOTIFICATION_ID, buildNotification(text, paused))
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification update skipped: ${e.message}")
        }
    }

    override fun onDestroy() {
        cancelAutoResume()
        releaseCameraAndHideOverlay()
        try {
            cameraManager?.unregisterAvailabilityCallback(cameraAvailabilityCallback)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        _status.value = PrivacyShieldRunStatus.STOPPED
        super.onDestroy()
    }
}
