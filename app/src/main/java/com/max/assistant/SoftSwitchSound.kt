package com.max.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates and plays ultra-soft, premium tactile sounds with zero bundled audio assets.
 * Uses a single preloaded SoundPool (zero AudioTrack churn, zero Thread.sleep).
 * Respects Silent / Vibrate ringer mode automatically.
 */
object SoftSwitchSound {
    private const val SAMPLE_RATE = 44100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var lastTapMs = 0L
    @Volatile private var lastStretchMs = 0L
    @Volatile private var lastSnapMs = 0L

    @Volatile private var initialized = false
    @Volatile private var soundPool: SoundPool? = null
    @Volatile private var audioManager: AudioManager? = null
    @Volatile private var vibrator: Vibrator? = null
    @Volatile private var hasVibrator: Boolean = false

    @Volatile private var idOn = 0
    @Volatile private var idOff = 0
    @Volatile private var idTap = 0
    @Volatile private var idStretchSoft = 0
    @Volatile private var idStretchStrong = 0
    @Volatile private var idSnap = 0

    private val loadedIds = HashSet<Int>()

    private fun ensureInit(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        synchronized(this) {
            if (initialized) return
            initialized = true
            audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            hasVibrator = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    synchronized(loadedIds) { loadedIds.add(sampleId) }
                }
            }
            soundPool = pool

            scope.launch {
                runCatching {
                    val dir = File(appCtx.cacheDir, "ui_sfx").apply { mkdirs() }
                    idOn = pool.load(writeWavIfMissing(File(dir, "on.wav")) {
                        synthesizeTick(startHz = 560.0, endHz = 880.0, durationMs = 24, gain = 0.22)
                    }.absolutePath, 1)
                    idOff = pool.load(writeWavIfMissing(File(dir, "off.wav")) {
                        synthesizeTick(startHz = 620.0, endHz = 410.0, durationMs = 22, gain = 0.17)
                    }.absolutePath, 1)
                    idTap = pool.load(writeWavIfMissing(File(dir, "tap.wav")) {
                        synthesizeTick(startHz = 460.0, endHz = 230.0, durationMs = 15, gain = 0.16)
                    }.absolutePath, 1)
                    idStretchSoft = pool.load(writeWavIfMissing(File(dir, "stretch_soft.wav")) {
                        synthesizeRubber(startHz = 120.0, endHz = 195.0, durationMs = 52, gain = 0.11)
                    }.absolutePath, 1)
                    idStretchStrong = pool.load(writeWavIfMissing(File(dir, "stretch_strong.wav")) {
                        synthesizeRubber(startHz = 150.0, endHz = 245.0, durationMs = 58, gain = 0.16)
                    }.absolutePath, 1)
                    idSnap = pool.load(writeWavIfMissing(File(dir, "snap.wav")) {
                        synthesizeRubber(startHz = 210.0, endHz = 110.0, durationMs = 34, gain = 0.11)
                    }.absolutePath, 1)
                }
            }
        }
    }

    private fun writeWavIfMissing(file: File, pcmBuilder: () -> ShortArray): File {
        if (file.exists() && file.length() > 44L) return file
        val pcm = pcmBuilder()
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2) // byte rate
            putShort(2) // block align
            putShort(16) // bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            for (s in pcm) putShort(s)
        }.array()
        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(body)
        }
        return file
    }

    private fun synthesizeTick(
        startHz: Double,
        endHz: Double,
        durationMs: Int,
        gain: Double
    ): ShortArray {
        val sampleCount = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(sampleCount)
        var phase = 0.0
        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleCount.toDouble()
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            // Smooth attack (first 8%) + soft exponential decay so there is zero harsh pop
            val attack = (t / 0.08).coerceAtMost(1.0)
            val decay = exp(-5.2 * t)
            val wave = sin(phase) + 0.18 * sin(phase * 2.0)
            val sample = (wave * attack * decay * gain * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = sample.toShort()
        }
        return out
    }

    private fun synthesizeRubber(
        startHz: Double,
        endHz: Double,
        durationMs: Int,
        gain: Double
    ): ShortArray {
        val sampleCount = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(sampleCount)
        var phase = 0.0
        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleCount.toDouble()
            // Subtle curved pitch bend for an organic rubber-band feel
            val eased = t * t * (3.0 - 2.0 * t)
            val freq = startHz + (endHz - startHz) * eased
            phase += 2.0 * PI * freq / SAMPLE_RATE
            // Rounded envelope so it sounds soft & elastic, never clicky
            val env = sin(PI * t)
            val wave = sin(phase) + 0.25 * sin(phase * 2.0)
            val sample = (wave * env * gain * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = sample.toShort()
        }
        return out
    }

    fun play(context: Context, turnedOn: Boolean) {
        ensureInit(context)
        vibrateTick(context, strong = turnedOn)
        playSoundId(if (turnedOn) idOn else idOff)
    }

    fun playTap(context: Context, withHaptic: Boolean = true) {
        ensureInit(context)
        val now = SystemClock.uptimeMillis()
        if (now - lastTapMs < 35L) return
        lastTapMs = now
        if (withHaptic) {
            vibrateTick(context, strong = false)
        }
        playSoundId(idTap)
    }

    /** Crisp, ultra-light haptic tick for taps & toggles (respects Silent mode). */
    fun vibrateTick(context: Context, strong: Boolean = false) {
        ensureInit(context)
        if (!hasVibrator) return
        scope.launch {
            runCatching {
                val am = audioManager ?: return@runCatching
                if (am.ringerMode == AudioManager.RINGER_MODE_SILENT) return@runCatching
                val vib = vibrator ?: return@runCatching

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val effectId = if (strong) {
                        android.os.VibrationEffect.EFFECT_CLICK
                    } else {
                        android.os.VibrationEffect.EFFECT_TICK
                    }
                    vib.vibrate(android.os.VibrationEffect.createPredefined(effectId))
                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    vib.vibrate(
                        android.os.VibrationEffect.createOneShot(
                            if (strong) 14L else 10L,
                            if (strong) 130 else 85
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(if (strong) 14L else 10L)
                }
            }
        }
    }

    fun playRubberStretch(context: Context, intensity: Float = 0.5f) {
        ensureInit(context)
        val now = SystemClock.uptimeMillis()
        if (now - lastStretchMs < 160L) return
        lastStretchMs = now
        playSoundId(if (intensity >= 0.6f) idStretchStrong else idStretchSoft)
    }

    fun playRubberSnap(context: Context) {
        ensureInit(context)
        val now = SystemClock.uptimeMillis()
        if (now - lastSnapMs < 140L) return
        lastSnapMs = now
        playSoundId(idSnap)
    }

    private fun playSoundId(soundId: Int) {
        if (soundId == 0) return
        scope.launch {
            val am = audioManager ?: return@launch
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@launch
            val isLoaded = synchronized(loadedIds) { soundId in loadedIds }
            if (!isLoaded) return@launch
            soundPool?.play(soundId, 1f, 1f, 1, 0, 1f)
        }
    }
}
