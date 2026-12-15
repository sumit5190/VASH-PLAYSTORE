package com.max.assistant

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*

/**
 * High-fidelity, low-latency procedural audio engine for MAX Onboarding.
 * Features realistic mechanical keyboard keypress synthesis, tactile UI clicks,
 * and cinematic transitions pre-allocated to static memory AudioTracks.
 */
class OnboardingAudioSystem {

    companion object {
        private const val SAMPLE_RATE = 44100
    }

    private val isDisposed = AtomicBoolean(false)

    // 6 distinct mechanical keyboard keypress tracks for realistic typing variation
    private var keyTrack1: AudioTrack? = null
    private var keyTrack2: AudioTrack? = null
    private var keyTrack3: AudioTrack? = null
    private var keyTrack4: AudioTrack? = null
    private var keyTrack5: AudioTrack? = null
    private var keyTrack6: AudioTrack? = null

    // UI and feedback tracks
    private var buttonClickTrack: AudioTrack? = null
    private var selectClickTrack: AudioTrack? = null
    private var transitionTrack: AudioTrack? = null
    private var successTrack: AudioTrack? = null
    private var ascentTrack: AudioTrack? = null

    private var keyIndex = 0

    init {
        try {
            // Pre-allocate 6 unique acoustic keyboard key profiles
            keyTrack1 = createStaticTrack(generateKeyboardKeyBuffer(impactFreq = 380f, resonanceFreq = 2100f, durationMs = 22, seed = 101L))
            keyTrack2 = createStaticTrack(generateKeyboardKeyBuffer(impactFreq = 420f, resonanceFreq = 2400f, durationMs = 20, seed = 202L))
            keyTrack3 = createStaticTrack(generateKeyboardKeyBuffer(impactFreq = 290f, resonanceFreq = 1650f, durationMs = 26, seed = 303L, noiseRatio = 0.65f)) // Deeper thumb/spacebar key
            keyTrack4 = createStaticTrack(generateKeyboardKeyBuffer(impactFreq = 350f, resonanceFreq = 2700f, durationMs = 21, seed = 404L))
            keyTrack5 = createStaticTrack(generateKeyboardKeyBuffer(impactFreq = 320f, resonanceFreq = 1900f, durationMs = 24, seed = 505L))
            keyTrack6 = createStaticTrack(generateKeyboardKeyBuffer(impactFreq = 370f, resonanceFreq = 2250f, durationMs = 22, seed = 606L))

            // Tactile UI and scene tracks
            buttonClickTrack = createStaticTrack(generateButtonTapBuffer(frequency = 750f, durationMs = 36))
            selectClickTrack = createStaticTrack(generateSelectPopBuffer(frequency = 1200f, durationMs = 28))
            transitionTrack = createStaticTrack(generateSwellBuffer(durationMs = 180))
            successTrack = createStaticTrack(generateSuccessChimeBuffer())
            ascentTrack = createStaticTrack(generateAscentChimeBuffer())
        } catch (e: Exception) {
            android.util.Log.e("OnboardingAudio", "AudioTrack init error: ${e.message}", e)
        }
    }

    private fun createStaticTrack(buffer: ShortArray): AudioTrack {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(buffer, 0, buffer.size)
        return track
    }

    private fun playTrack(track: AudioTrack?) {
        if (isDisposed.get() || track == null) return
        try {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.stop()
                track.reloadStaticData()
                track.play()
            }
        } catch (e: Exception) {
            android.util.Log.d("OnboardingAudio", "Playback error: ${e.message}")
        }
    }

    /**
     * Soft mechanical keyboard keypress sound with acoustic variation.
     * Alternates across 6 distinct keycap impact profiles.
     */
    fun playTypewriterKey(isSpaceOrPunctuation: Boolean = false) {
        // Typing sound disabled for clean, silent transitions.
    }

    /**
     * Backward-compatible alias for typewriter key sound.
     */
    fun playTypewriterTick() {
        playTypewriterKey(isSpaceOrPunctuation = false)
    }

    /**
     * Deep tactile UI click for primary and secondary button presses.
     */
    fun playButtonClick() {
        playTrack(buttonClickTrack)
    }

    /**
     * Subtle bright pop for item selection (e.g. language pick).
     */
    fun playSelectionClick() {
        playTrack(selectClickTrack)
    }

    /**
     * Atmospheric low-mid frequency sweep for scene transitions.
     */
    fun playTransition() {
        playTrack(transitionTrack)
    }

    /**
     * Harmonious 2-tone chime for validation success.
     */
    fun playSuccess() {
        playTrack(successTrack)
    }

    /**
     * Radiant harmonic chord for final onboarding completion.
     */
    fun playAscent() {
        playTrack(ascentTrack)
    }

    fun release() {
        if (isDisposed.compareAndSet(false, true)) {
            val allTracks = listOf(
                keyTrack1, keyTrack2, keyTrack3, keyTrack4, keyTrack5, keyTrack6,
                buttonClickTrack, selectClickTrack, transitionTrack,
                successTrack, ascentTrack
            )
            for (track in allTracks) {
                try {
                    track?.stop()
                    track?.release()
                } catch (e: Exception) {
                    // Safe release
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  ACOUSTIC MECHANICAL KEYBOARD SYNTHESIZER
    // ─────────────────────────────────────────────────────────────

    /**
     * Synthesizes a real physical keyboard keypress:
     * - Micro-transient click (1-2ms keycap strike)
     * - Damped bottom-out plastic impact thump (280Hz - 420Hz)
     * - Keycap housing resonance (1600Hz - 2700Hz)
     * - Filtered mechanical friction texture
     * Zero electronic sine-beep or musical tone.
     */
    private fun generateKeyboardKeyBuffer(
        impactFreq: Float,
        resonanceFreq: Float,
        durationMs: Int,
        seed: Long,
        noiseRatio: Float = 0.55f
    ): ShortArray {
        val numSamples = (SAMPLE_RATE * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        val random = java.util.Random(seed)

        var filteredNoise = 0.0

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE

            // 1. Initial 1.5ms percussive strike transient (keycap contact)
            val strikeEnv = exp(-2200.0 * t)
            val strikeTransient = (random.nextDouble() * 2.0 - 1.0) * strikeEnv

            // 2. Low-frequency plastic bottom-out impact thump (12-15ms decay)
            val impactEnv = exp(-180.0 * t)
            val impactThump = sin(2.0 * PI * impactFreq * t) * impactEnv

            // 3. Resonant keycap body clack (fast exponential damping)
            val clackEnv = exp(-250.0 * t)
            val clackTone = (sin(2.0 * PI * resonanceFreq * t) * 0.65 + sin(2.0 * PI * (resonanceFreq * 1.45) * t) * 0.35) * clackEnv

            // 4. Textured mechanical sliding friction
            val rawNoise = (random.nextDouble() * 2.0 - 1.0)
            filteredNoise = 0.65 * filteredNoise + 0.35 * rawNoise
            val frictionNoise = filteredNoise * exp(-300.0 * t)

            val mixed = (strikeTransient * 0.35 + impactThump * 0.45 + clackTone * 0.30 + frictionNoise * noiseRatio)
            buffer[i] = (mixed * 22000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }

    /**
     * Deeper, solid tactile UI button click.
     */
    private fun generateButtonTapBuffer(frequency: Float = 750f, durationMs: Int = 36): ShortArray {
        val numSamples = (SAMPLE_RATE * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        val random = java.util.Random(42L)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / numSamples
            val env = (1.0 - progress).pow(2.4)
            val currentFreq = frequency * (1.0 - progress * 0.4)
            val click = if (i < (SAMPLE_RATE * 0.002)) (random.nextDouble() * 2.0 - 1.0) * 0.25 else 0.0
            val body = sin(2.0 * PI * currentFreq * t) * 0.8
            buffer[i] = ((click + body) * env * 26000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }

    /**
     * Clean tactile pop for list item selection.
     */
    private fun generateSelectPopBuffer(frequency: Float = 1200f, durationMs: Int = 28): ShortArray {
        val numSamples = (SAMPLE_RATE * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / numSamples
            val env = (1.0 - progress).pow(2.2)
            val currentFreq = frequency * (1.0 - progress * 0.35)
            val sample = sin(2.0 * PI * currentFreq * t) * env
            buffer[i] = (sample * 25000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }

    /**
     * Atmospheric scene transition swell.
     */
    private fun generateSwellBuffer(durationMs: Int = 180): ShortArray {
        val numSamples = (SAMPLE_RATE * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        for (i in 0 until numSamples) {
            val progress = i.toDouble() / numSamples
            val t = i.toDouble() / SAMPLE_RATE
            val env = sin(progress * PI).pow(1.5)
            val freq = 200.0 + progress * 240.0
            val sample = (sin(2.0 * PI * freq * t) * 0.7 + sin(2.0 * PI * (freq * 1.5) * t) * 0.3) * env
            buffer[i] = (sample * 22000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }

    /**
     * Melodic 2-tone verification success chime.
     */
    private fun generateSuccessChimeBuffer(): ShortArray {
        val durationMs = 320
        val numSamples = (SAMPLE_RATE * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        val note1Samples = (SAMPLE_RATE * 0.12).toInt()
        for (i in 0 until numSamples) {
            val sample = if (i < note1Samples) {
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-9.0 * t)
                sin(2.0 * PI * 659.25 * t) * env
            } else {
                val t = (i - note1Samples).toDouble() / SAMPLE_RATE
                val env = exp(-7.0 * t)
                sin(2.0 * PI * 987.77 * t) * env * 0.8 + sin(2.0 * PI * 1318.5 * t) * env * 0.2
            }
            buffer[i] = (sample * 25000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }

    /**
     * Major-9th ascent chord for final onboarding launch.
     */
    private fun generateAscentChimeBuffer(): ShortArray {
        val durationMs = 550
        val numSamples = (SAMPLE_RATE * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        for (i in 0 until numSamples) {
            val progress = i.toDouble() / numSamples
            val t = i.toDouble() / SAMPLE_RATE
            val env = sin(progress * PI).pow(1.2) * exp(-1.8 * progress)
            val c = sin(2.0 * PI * 261.63 * t) * 0.30
            val g = sin(2.0 * PI * 392.00 * t) * 0.25
            val d = sin(2.0 * PI * 587.33 * t) * 0.25
            val e = sin(2.0 * PI * 659.25 * t) * 0.20
            val sample = (c + g + d + e) * env
            buffer[i] = (sample * 26000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }
}
