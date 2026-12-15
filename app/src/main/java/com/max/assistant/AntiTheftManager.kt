package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log

object AntiTheftManager : SensorEventListener {

    private const val TAG = "AntiTheftManager"
    private const val MOTION_THRESHOLD = 1.2f // Sensitive enough for touch/tilt/pickup (m/s^2 linear acceleration)
    private const val DEBOUNCE_MS = 3000L

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var isRegistered = false
    private var isAlarmTriggered = false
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
                    isArmed = false
                    Log.d(TAG, "🔓 User present (phone unlocked) — disabling touch guard")
                    disable()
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
        return "Touch guard active kar diya hai Boss! Phone ab safe hai."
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
        Log.d(TAG, "🚨 MOTION DETECTED! Triggering alarm.")
        isAlarmTriggered = true

        val context = applicationContext ?: return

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

        // 5. Take a silent picture with the front camera and analyze it
        Handler(Looper.getMainLooper()).postDelayed({
            CameraVisionManager.analyzeScene(
                context = context,
                question = "Describe the person who just picked up the phone. Mention facial characteristics or clothing if visible.",
                useFrontCamera = true,
                onResult = { description ->
                    Log.d(TAG, "Intruder analysis: $description")
                    try {
                        AppPreferences(context).lastIntruderDescription = description
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to save intruder description: ${e.message}")
                    }
                    WakeWordService.activeInstance?.injectReminderMessage("Maine ek photo click ki hai: $description")
                },
                onError = { err ->
                    Log.e(TAG, "Failed to analyze scene: $err")
                }
            )
        }, 1500)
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
