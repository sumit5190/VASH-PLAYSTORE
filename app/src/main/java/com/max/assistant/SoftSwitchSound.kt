package com.max.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates and plays ultra-soft, premium tactile sounds with zero audio asset files:
 * - Toggle switch tick (ON brighter, OFF softer)
 * - Soft glass/wood tap click for cards & buttons
 * - Elastic rubber-band stretch & snap-back for overscroll / elastic pull
 * Respects Silent / Vibrate ringer mode automatically.
 */
object SoftSwitchSound {
    private const val SAMPLE_RATE = 44100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var lastTapMs = 0L
    @Volatile private var lastStretchMs = 0L
    @Volatile private var lastSnapMs = 0L

    private val onPcm: ShortArray by lazy {
        synthesizeTick(startHz = 560.0, endHz = 880.0, durationMs = 24, gain = 0.22)
    }
    private val offPcm: ShortArray by lazy {
        synthesizeTick(startHz = 620.0, endHz = 410.0, durationMs = 22, gain = 0.17)
    }
    private val tapPcm: ShortArray by lazy {
        synthesizeTick(startHz = 460.0, endHz = 230.0, durationMs = 15, gain = 0.16)
    }
    private val rubberStretchSoftPcm: ShortArray by lazy {
        synthesizeRubber(startHz = 120.0, endHz = 195.0, durationMs = 52, gain = 0.11)
    }
    private val rubberStretchStrongPcm: ShortArray by lazy {
        synthesizeRubber(startHz = 150.0, endHz = 245.0, durationMs = 58, gain = 0.16)
    }
    private val rubberSnapPcm: ShortArray by lazy {
        synthesizeRubber(startHz = 210.0, endHz = 110.0, durationMs = 34, gain = 0.11)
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
        vibrateTick(context, strong = turnedOn)
        playPcm(context, if (turnedOn) onPcm else offPcm, sleepMs = 60L)
    }

    fun playTap(context: Context) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTapMs < 35L) return
        lastTapMs = now
        vibrateTick(context, strong = false)
        playPcm(context, tapPcm, sleepMs = 45L)
    }

    /** Crisp, ultra-light haptic tick for taps & toggles (respects Silent mode). */
    fun vibrateTick(context: Context, strong: Boolean = false) {
        runCatching {
            val appCtx = context.applicationContext
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am?.ringerMode == AudioManager.RINGER_MODE_SILENT) return@runCatching

            val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            } ?: return@runCatching

            if (!vibrator.hasVibrator()) return@runCatching

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val effectId = if (strong) {
                    android.os.VibrationEffect.EFFECT_CLICK
                } else {
                    android.os.VibrationEffect.EFFECT_TICK
                }
                vibrator.vibrate(android.os.VibrationEffect.createPredefined(effectId))
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    android.os.VibrationEffect.createOneShot(
                        if (strong) 14L else 10L,
                        if (strong) 130 else 85
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (strong) 14L else 10L)
            }
        }
    }

    fun playRubberStretch(context: Context, intensity: Float = 0.5f) {
        val now = SystemClock.uptimeMillis()
        if (now - lastStretchMs < 160L) return
        lastStretchMs = now
        val pcm = if (intensity >= 0.6f) rubberStretchStrongPcm else rubberStretchSoftPcm
        playPcm(context, pcm, sleepMs = 85L)
    }

    fun playRubberSnap(context: Context) {
        val now = SystemClock.uptimeMillis()
        if (now - lastSnapMs < 140L) return
        lastSnapMs = now
        playPcm(context, rubberSnapPcm, sleepMs = 65L)
    }

    private fun playPcm(context: Context, pcm: ShortArray, sleepMs: Long) {
        val appCtx = context.applicationContext
        scope.launch {
            runCatching {
                val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching
                if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@runCatching

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                val bufferSize = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(sleepMs)
                track.stop()
                track.release()
            }
        }
    }
}
