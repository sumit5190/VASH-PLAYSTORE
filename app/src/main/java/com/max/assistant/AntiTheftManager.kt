package com.max.assistant

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AntiTheftManager : SensorEventListener {

    private const val TAG = "AntiTheftManager"
    private const val MOTION_THRESHOLD = 1.2f // Sensitive enough for touch/tilt/pickup (m/s^2 linear acceleration)
    private const val DEBOUNCE_MS = 3000L

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var isRegistered = false
    @Volatile
    private var isAlarmTriggered = false
    @Volatile
    private var pendingLockedPhotoSave = false
    private var lastTriggerTime = 0L

    @Volatile
    private var isArmed = false
    @Volatile
    private var isReceiverRegistered = false

    private var mediaPlayer: MediaPlayer? = null
    private var applicationContext: Context? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null

    // For low-pass filtering gravity out
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 0f
    private var isFirstSample = true

    // Automatically deactivates the guard and stops alarm on unlock
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                if (isArmed) {
                    val needFallbackPhoto = pendingLockedPhotoSave
                    pendingLockedPhotoSave = false
                    isArmed = false
                    Log.d(TAG, "🔓 User present (phone unlocked) — disabling touch guard (needFallbackPhoto=$needFallbackPhoto)")
                    val ctx = context?.applicationContext ?: applicationContext
                    disable()
                    if (needFallbackPhoto && ctx != null) {
                        Log.i(TAG, "📸 Lockscreen blocked camera earlier — capturing intruder photo immediately on unlock!")
                        Handler(Looper.getMainLooper()).postDelayed({
                            captureAndSavePhoto(ctx) { saved ->
                                Log.i(TAG, "📸 Post-unlock fallback photo saved to album=$saved")
                            }
                        }, 300L)
                    }
                    WakeWordService.activeInstance?.injectReminderMessage("Phone unlock ho gaya Boss! Touch guard off kar diya.")
                }
            }
        }
    }

    fun enable(context: Context): String {
        val appCtx = context.applicationContext
        applicationContext = appCtx
        
        if (isRegistered) {
            return "Touch guard pehle se hi active hai Boss!"
        }

        sensorManager = appCtx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (accelerometer == null) {
            Log.e(TAG, "Accelerometer not supported on this device")
            return "Phone mein accelerometer support nahi hai Boss!"
        }

        // Use SENSOR_DELAY_GAME or SENSOR_DELAY_UI for faster sampling (so we don't miss rapid changes)
        sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        isRegistered = true
        isArmed = true
        isAlarmTriggered = false
        isFirstSample = true

        // Acquire CPU partial wake lock to keep accelerometer reporting active even when screen goes off
        try {
            val pm = appCtx.getSystemService(Context.POWER_SERVICE) as PowerManager
            cpuWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nova:AntiTheftCpuWakeLock").apply {
                acquire()
            }
            Log.d(TAG, "🔒 CPU Partial WakeLock acquired")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to acquire CPU wake lock: ${e.message}")
        }

        // Register unlock receiver using applicationContext
        try {
            if (!isReceiverRegistered) {
                val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
                appCtx.registerReceiver(unlockReceiver, filter)
                isReceiverRegistered = true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register unlock receiver: ${e.message}")
        }

        Log.d(TAG, "🛡️ Touch guard enabled")
        return "Touch guard on kar diya hai!"
    }

    fun disable(): String {
        isArmed = false
        if (!isRegistered) {
            stopAlarm()
            return "Touch guard active nahi tha Boss!"
        }

        try {
            sensorManager?.unregisterListener(this)
            if (isReceiverRegistered) {
                applicationContext?.unregisterReceiver(unlockReceiver)
                isReceiverRegistered = false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error unregistering resources: ${e.message}")
        }

        // Release CPU wake lock
        try {
            cpuWakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
            cpuWakeLock = null
            Log.d(TAG, "🔓 CPU Partial WakeLock released")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release CPU wake lock: ${e.message}")
        }

        sensorManager = null
        accelerometer = null
        isRegistered = false

        stopAlarm()

        Log.d(TAG, "🛡️ Touch guard disabled")
        return "Touch guard off kar diya Boss!"
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isRegistered || isAlarmTriggered) return

        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]

            if (isFirstSample) {
                gravityX = x
                gravityY = y
                gravityZ = z
                isFirstSample = false
                return
            }

            // Low-pass filter to track slowly changing gravity vector (alpha = 0.95)
            val alpha = 0.95f
            gravityX = alpha * gravityX + (1 - alpha) * x
            gravityY = alpha * gravityY + (1 - alpha) * y
            gravityZ = alpha * gravityZ + (1 - alpha) * z

            // Linear acceleration = current acceleration - gravity baseline
            val linearX = x - gravityX
            val linearY = y - gravityY
            val linearZ = z - gravityZ

            // Magnitude of change vector (Euclidean distance of deviation)
            val changeMagnitude = Math.sqrt((linearX * linearX + linearY * linearY + linearZ * linearZ).toDouble()).toFloat()

            if (changeMagnitude > MOTION_THRESHOLD) {
                val now = System.currentTimeMillis()
                if (now - lastTriggerTime > DEBOUNCE_MS) {
                    lastTriggerTime = now
                    triggerAlarm()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun triggerAlarm() {
        val context = applicationContext ?: return
        val isLocked = MJAccessibilityService.isPhoneLocked(context)
        Log.d(TAG, "🚨 MOTION DETECTED! isLocked=$isLocked")
        isAlarmTriggered = true

        if (!isLocked) {
            // Phone is UNLOCKED: NO alarm siren — take & save photo ONCE, announce once, then disarm so it never repeats!
            Log.d(TAG, "📱 Phone is unlocked — skipping alarm, capturing ONE intruder photo and disarming")
            captureAndSavePhoto(context) { saved ->
                Log.d(TAG, "📸 Unlocked Touch Guard photo saved to album=$saved")
                disable()
                WakeWordService.activeInstance?.injectReminderMessage("Photo le liya hai, kisi ne phone touch kiya hai!")
            }
            return
        }

        // Phone is LOCKED: wake screen, play alarm siren, alert, and capture + save photo to album
        // 1. Wake up the screen to illuminate intruder
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val screenWakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "Nova:AntiTheftWakeLock"
            )
            screenWakeLock.acquire(8000) // 8 seconds screen wake lock
            Log.d(TAG, "💡 Screen woken up")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to wake up screen: ${e.message}")
        }

        // 2. Set alarm volume to maximum
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxAlarmVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxAlarmVol, 0)
            Log.d(TAG, "🔊 Alarm volume set to MAX ($maxAlarmVol)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set alarm volume: ${e.message}")
        }

        // 3. Play looping alarm siren sound
        try {
            val alert: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, alert)
                setAudioStreamType(AudioManager.STREAM_ALARM)
                isLooping = true
                prepare()
                start()
            }
            Log.d(TAG, "🎵 Looping alarm started")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play alarm media player: ${e.message}")
        }

        // 4. Alert the user via voice immediately
        WakeWordService.activeInstance?.injectReminderMessage("Alert! Mera phone chhua kisne?! Maine photo le li hai!")

        // 5. Capture front-camera photo & save to album (with up to 3 retries for lockscreen/FaceUnlock/dark frame,
        //    plus automatic capture right on unlock if OS blocks Camera2 on the lockscreen)
        pendingLockedPhotoSave = true
        fun attemptLockedCapture(attempt: Int) {
            if (!pendingLockedPhotoSave) return
            captureAndSavePhoto(context) { saved ->
                Log.i(TAG, "📸 Locked Touch Guard photo attempt #$attempt saved to album=$saved")
                if (saved) {
                    pendingLockedPhotoSave = false
                } else if (attempt < 3) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        attemptLockedCapture(attempt + 1)
                    }, 1500L)
                }
            }
        }
        Handler(Looper.getMainLooper()).postDelayed({
            attemptLockedCapture(1)
        }, 400L)
    }

    private fun captureAndSavePhoto(context: Context, onDone: (Boolean) -> Unit) {
        try {
            CameraVisionManager.captureCameraBitmap(
                context = context,
                useFrontCamera = true,
                onCaptured = { bitmap ->
                    val saved = try {
                        saveBitmapToGallery(context, bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                    onDone(saved)
                },
                onFail = { err ->
                    Log.e(TAG, "Touch Guard photo capture failed: $err")
                    onDone(false)
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Touch Guard capture exception: ${e.message}", e)
            onDone(false)
        }
    }

    private fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "TouchGuard_$timestamp.jpg"

        // Also update cache copy so existing show_intruder/open_selfie tool keeps working
        try {
            val cacheFile = File(context.cacheDir, "intruder_selfie.jpg")
            FileOutputStream(cacheFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write cache copy: ${e.message}")
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val nowSec = System.currentTimeMillis() / 1000L
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Vash AI")
                    put(MediaStore.Images.Media.DATE_ADDED, nowSec)
                    put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Log.i(TAG, "✅ Saved Touch Guard photo to album: Pictures/Vash AI/$fileName")
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Vash AI"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                @Suppress("DEPRECATION")
                context.sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)))
                Log.i(TAG, "✅ Saved Touch Guard photo to album: ${file.absolutePath}")
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to save Touch Guard photo to gallery: ${e.message}", e)
            false
        }
    }

    private fun stopAlarm() {
        isAlarmTriggered = false
        try {
            mediaPlayer?.let {
                if (it.isPlaying) {
                    it.stop()
                }
                it.release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop alarm: ${e.message}")
        }
        mediaPlayer = null
    }
}
