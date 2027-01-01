package com.max.assistant

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedDeque
import kotlin.math.sqrt

enum class MicState {
    MIC_OFF,
    MIC_STARTING,
    MIC_ACTIVE,
    MIC_STOPPING,
    MIC_ERROR
}

enum class AudioCaptureMode {
    WAKE_WORD,     // Audio routed to Vosk wake word recognizer
    CONVERSATION   // Audio routed to Gemini Live
}

/**
 * Production-Grade Persistent Audio Capture Pipeline.
 *
 * 1. Warm persistent microphone across Wake Word and Gemini Live.
 * 2. Standard VOICE_RECOGNITION source (Loudspeaker-compatible, no earpiece switching).
 * 3. Continuous raw audio streaming to Gemini Live during conversation listening.
 * 4. Self-hearing suppression during assistant loudspeaker playback with instant barge-in support.
 */
class AudioRecorderManager {
    companion object {
        const val SAMPLE_RATE = 16000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        const val CHUNK_SIZE = 1600 // 50ms at 16kHz 16-bit Mono

        private const val CALIBRATION_FRAMES = 4
        private const val MIN_SPEECH_FRAMES = 2
        private const val SILENCE_HANGOVER_FRAMES = 6
        private const val ABSOLUTE_MIN_RMS = 90.0f
        private const val MAX_LOOKBACK_CHUNKS = 10 // 500ms lookback so word right after "Max" is never clipped
        private const val CONVERSATION_PRE_ROLL_CHUNKS = 6 // 300ms lookback buffer prior to speech onset
        private const val CONVERSATION_SILENCE_HANGOVER_FRAMES = 14 // ~700ms silence hangover delivered to Gemini server VAD
        private const val WAKE_TARGET_RMS = 3800.0f
        private const val MAX_WAKE_GAIN = 20.0f
        private const val CONV_TARGET_RMS = 2800.0f
        private const val MAX_CONV_GAIN = 8.0f
    }

    private var audioRecord: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var recordingJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Direct ByteArray callbacks
    var onRawAudioChunkAvailable: ((ByteArray, Int) -> Unit)? = null
    var onVoskAudioChunkAvailable: ((ByteArray, Int) -> Unit)? = null
    var onAudioChunkAvailable: ((String) -> Unit)? = null
    var onLocalSpeechStateChanged: ((Boolean) -> Unit)? = null
    var onAudioLevelChanged: ((Float) -> Unit)? = null
    var onBargeInDetected: (() -> Unit)? = null
    var onMicrophoneFailure: (() -> Unit)? = null
    @Volatile
    private var lastLevelEmitMs: Long = 0L

    private val _micState = MutableStateFlow(MicState.MIC_OFF)
    val micState: StateFlow<MicState> = _micState.asStateFlow()

    @Volatile
    var captureMode: AudioCaptureMode = AudioCaptureMode.WAKE_WORD

    @Volatile
    var isMuted: Boolean = false

    @Volatile
    var isAssistantSpeaking: Boolean = false
        set(value) {
            field = value
            if (value) {
                lastAssistantSpeakingEndTime = 0L
                isStreamingGated = true
                conversationLookbackBuffer.clear()
            } else {
                lastAssistantSpeakingEndTime = System.currentTimeMillis()
            }
        }

    private var lastAssistantSpeakingEndTime = 0L

    @Volatile
    var currentGenerationId: Long = 0L

    private var adaptiveNoiseFloor = 200.0f
    private var calibrationCount = 0
    private var smoothedFarFieldGain = 1.0f

    private fun applyFarFieldGain(
        src: ByteArray,
        bytesRead: Int,
        rms: Float,
        maxGain: Float,
        targetRms: Float = 2400.0f
    ): ByteArray {
        val desiredGain = if (rms in 8.0f..targetRms) {
            (targetRms / rms).coerceIn(1.0f, maxGain)
        } else {
            1.0f
        }
        // Fast attack smoothing so the first syllable of a distant/soft "Max" or "Nova" boosts immediately
        smoothedFarFieldGain = (smoothedFarFieldGain * 0.35f) + (desiredGain * 0.65f)
        if (smoothedFarFieldGain <= 1.08f) return src

        val out = ByteArray(bytesRead)
        val g = smoothedFarFieldGain
        for (i in 0 until bytesRead - 1 step 2) {
            val low = src[i].toInt() and 0xFF
            val high = src[i + 1].toInt()
            val sample = (high shl 8) or low
            var boosted = (sample * g).toInt()
            if (boosted > 32767) boosted = 32767
            if (boosted < -32768) boosted = -32768
            out[i] = (boosted and 0xFF).toByte()
            out[i + 1] = ((boosted shr 8) and 0xFF).toByte()
        }
        return out
    }

    private val lookbackBuffer = ConcurrentLinkedDeque<ByteArray>()
    private val conversationLookbackBuffer = ConcurrentLinkedDeque<ByteArray>()

    @Volatile
    var isStreamingGated: Boolean = true

    @Synchronized
    @SuppressLint("MissingPermission")
    fun startContinuousRecording(generationId: Long = 0L, initialMode: AudioCaptureMode = AudioCaptureMode.WAKE_WORD) {
        if (_micState.value == MicState.MIC_ACTIVE || _micState.value == MicState.MIC_STARTING) {
            captureMode = initialMode
            currentGenerationId = generationId
            return
        }

        currentGenerationId = generationId
        captureMode = initialMode
        _micState.value = MicState.MIC_STARTING
        VoiceSessionController.log(RuntimeLogLevel.INFO, "[MIC] Starting persistent recording pipeline (genId=$generationId, mode=$initialMode)")

        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        val bufferSize = maxOf(minBufSize, CHUNK_SIZE * 4)

        // Use VOICE_RECOGNITION as primary (standard for speech recognition, avoids call audio mode conflicts)
        val audioSources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        for (source in audioSources) {
            try {
                audioRecord = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
                )
                if (audioRecord?.state == AudioRecord.STATE_INITIALIZED) {
                    VoiceSessionController.log(RuntimeLogLevel.DEBUG, "[MIC] AudioRecord initialized with source=$source")
                    break
                }
                audioRecord?.release()
                audioRecord = null
            } catch (e: Exception) {
                VoiceSessionController.log(RuntimeLogLevel.WARN, "[MIC] Source $source failed: ${e.message}")
            }
        }

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            VoiceSessionController.log(RuntimeLogLevel.ERROR, "[MIC] AudioRecord failed to initialize on all sources")
            _micState.value = MicState.MIC_ERROR
            onMicrophoneFailure?.invoke()
            return
        }

        val audioSessionId = audioRecord!!.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            try {
                aec = AcousticEchoCanceler.create(audioSessionId)?.apply { enabled = true }
            } catch (e: Exception) {}
        }
        if (NoiseSuppressor.isAvailable()) {
            try {
                ns = NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
            } catch (e: Exception) {}
        }
        if (AutomaticGainControl.isAvailable()) {
            try {
                agc = AutomaticGainControl.create(audioSessionId)?.apply { enabled = true }
            } catch (e: Exception) {}
        }

        try {
            audioRecord?.startRecording()
            _micState.value = MicState.MIC_ACTIVE
            calibrationCount = 0
            VoiceSessionController.log(RuntimeLogLevel.INFO, "[MIC] Microphone capture active and listening")
        } catch (e: Exception) {
            VoiceSessionController.log(RuntimeLogLevel.ERROR, "[MIC] startRecording exception: ${e.message}")
            _micState.value = MicState.MIC_ERROR
            onMicrophoneFailure?.invoke()
            return
        }

        recordingJob?.cancel()
        recordingJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(CHUNK_SIZE)
            var consecutiveSpeechFrames = 0
            var consecutiveSilenceFrames = 0
            var consecutiveBargeInFrames = 0
            var consecutiveErrorFrames = 0
            var isUserSpeaking = false
            var speechStartTime = 0L

            while (_micState.value == MicState.MIC_ACTIVE && isActive) {
                val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                if (bytesRead > 0) {
                    consecutiveErrorFrames = 0

                    val now = System.currentTimeMillis()
                    val isEchoSuppressionActive = isAssistantSpeaking || (now - lastAssistantSpeakingEndTime < 250L)

                    if (isEchoSuppressionActive) {
                        // In CONVERSATION mode while assistant is speaking, allow genuine voice interruption (barge-in)
                        // using a high RMS threshold so speaker echo doesn't falsely trigger, while real speech does.
                        if (captureMode == AudioCaptureMode.CONVERSATION && isAssistantSpeaking && !isMuted) {
                            var bargeSumSq = 0.0
                            val sampleCount = bytesRead / 2
                            for (i in 0 until bytesRead step 2) {
                                val low = buffer[i].toInt() and 0xFF
                                val high = buffer[i + 1].toInt()
                                val sample = (high shl 8) or low
                                bargeSumSq += (sample * sample).toDouble()
                            }
                            val bargeRms = if (sampleCount > 0) sqrt(bargeSumSq / sampleCount).toFloat() else 0f
                            // With hardware AEC active, a lower threshold lets normal-voice "ruk jao"/"stop"
                            // interrupt instantly; without AEC, keep a higher threshold to avoid self-echo.
                            val bargeThreshold = if (aec != null) {
                                maxOf(adaptiveNoiseFloor * 4.5f, 3400.0f)
                            } else {
                                maxOf(adaptiveNoiseFloor * 5.5f, 4800.0f)
                            }
                            val requiredFrames = if (aec != null) 5 else 6
                            if (bargeRms >= bargeThreshold) {
                                consecutiveBargeInFrames++
                                if (consecutiveBargeInFrames >= requiredFrames) {
                                    consecutiveBargeInFrames = 0
                                    isAssistantSpeaking = false
                                    lastAssistantSpeakingEndTime = 0L
                                    Log.i("AudioRecorderManager", "⚡ [BARGE_IN] User interrupted assistant (rms=${bargeRms.toInt()}, threshold=${bargeThreshold.toInt()}, aec=${aec != null})")
                                    onBargeInDetected?.invoke()
                                }
                            } else {
                                consecutiveBargeInFrames = 0
                            }
                        } else {
                            consecutiveBargeInFrames = 0
                        }

                        isStreamingGated = true
                        conversationLookbackBuffer.clear()
                        if (isUserSpeaking) {
                            isUserSpeaking = false
                            consecutiveSpeechFrames = 0
                            consecutiveSilenceFrames = 0
                            onLocalSpeechStateChanged?.invoke(false)
                        } else {
                            consecutiveSpeechFrames = 0
                            consecutiveSilenceFrames = 0
                        }
                    } else {
                        consecutiveBargeInFrames = 0
                        // True RMS energy calculation
                        var sumSquare = 0.0
                        val sampleCount = bytesRead / 2
                        for (i in 0 until bytesRead step 2) {
                            val low = buffer[i].toInt() and 0xFF
                            val high = buffer[i + 1].toInt()
                            val sample = (high shl 8) or low
                            sumSquare += (sample * sample).toDouble()
                        }
                        val rms = if (sampleCount > 0) sqrt(sumSquare / sampleCount).toFloat() else 0f

                        // Emit normalized live mic energy (~33fps max) for Liquid Glass notch waveform
                        val levelCb = onAudioLevelChanged
                        if (levelCb != null) {
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastLevelEmitMs >= 30L) {
                                lastLevelEmitMs = nowMs
                                val normalized = ((rms - 120f) / 3600f).coerceIn(0f, 1f)
                                levelCb(normalized)
                            }
                        }

                        // Continuous noise floor tracking (only in clean listening mode)
                        if (calibrationCount < CALIBRATION_FRAMES) {
                            calibrationCount++
                            adaptiveNoiseFloor = if (calibrationCount == 1) rms else (adaptiveNoiseFloor * 0.7f + rms * 0.3f)
                        } else if (rms < adaptiveNoiseFloor * 1.5f) {
                            adaptiveNoiseFloor = (adaptiveNoiseFloor * 0.97f) + (rms * 0.03f)
                        }
                        val currentFloor = adaptiveNoiseFloor.coerceIn(ABSOLUTE_MIN_RMS, 320f)

                        val currentMode = captureMode

                        if (currentMode == AudioCaptureMode.WAKE_WORD) {
                            val convPreBuffer = if (rms >= maxOf(currentFloor * 1.4f, 160f)) {
                                applyFarFieldGain(buffer, bytesRead, rms, maxGain = 4.0f, targetRms = 2200.0f)
                            } else {
                                buffer
                            }
                            lookbackBuffer.addLast(convPreBuffer.copyOf(bytesRead))
                            while (lookbackBuffer.size > MAX_LOOKBACK_CHUNKS) {
                                lookbackBuffer.pollFirst()
                            }

                            if (!isMuted) {
                                // Far-field 20x AGC boost so distant "Max" / "Nova" (2+ arm's lengths away) is crystal clear to Vosk
                                val boostedForVosk = applyFarFieldGain(buffer, bytesRead, rms, maxGain = MAX_WAKE_GAIN, targetRms = WAKE_TARGET_RMS)
                                onVoskAudioChunkAvailable?.invoke(boostedForVosk, bytesRead)
                            }
                        } else {
                            // ── CONVERSATION MODE: High-sensitivity speech stream to Gemini Server VAD ──
                            isStreamingGated = false

                            val baseStartThreshold = maxOf(currentFloor * 1.45f, 180f)
                            val baseHoldThreshold = maxOf(currentFloor * 1.15f, 120f)

                            val isFrameActive = if (!isUserSpeaking) {
                                rms >= baseStartThreshold
                            } else {
                                rms >= baseHoldThreshold
                            }

                            if (isFrameActive) {
                                consecutiveSpeechFrames++
                                consecutiveSilenceFrames = 0

                                if (consecutiveSpeechFrames >= MIN_SPEECH_FRAMES) {
                                    if (!isMuted && !isUserSpeaking) {
                                        isUserSpeaking = true
                                        speechStartTime = System.currentTimeMillis()
                                        VoiceSessionController.log(RuntimeLogLevel.INFO, "[VAD] User speech detected (RMS=${rms.toInt()}, Floor=${currentFloor.toInt()})")
                                        onLocalSpeechStateChanged?.invoke(true)
                                    }
                                }
                            } else {
                                consecutiveSilenceFrames++
                                consecutiveSpeechFrames = (consecutiveSpeechFrames - 1).coerceAtLeast(0)

                                if (isUserSpeaking && consecutiveSilenceFrames > CONVERSATION_SILENCE_HANGOVER_FRAMES) {
                                    isUserSpeaking = false
                                    val speechEndTime = System.currentTimeMillis()
                                    VoiceSessionController.log(RuntimeLogLevel.INFO, "[VAD] User speech ended (700ms silence)")
                                    VoiceSessionController.logVadPerf(currentFloor, baseStartThreshold, 1.0f, speechStartTime, speechEndTime)
                                    onLocalSpeechStateChanged?.invoke(false)
                                }
                            }

                            if (!isMuted) {
                                // Continuously stream clean, boosted audio so Gemini's native VAD hears soft speech effortlessly
                                val outForGemini = when {
                                    isUserSpeaking || rms >= baseStartThreshold || rms >= baseHoldThreshold ->
                                        applyFarFieldGain(buffer, bytesRead, rms, maxGain = MAX_CONV_GAIN, targetRms = CONV_TARGET_RMS)
                                    rms >= ABSOLUTE_MIN_RMS * 0.6f ->
                                        applyFarFieldGain(buffer, bytesRead, rms, maxGain = 3.0f, targetRms = 1800.0f)
                                    else -> buffer
                                }
                                onRawAudioChunkAvailable?.invoke(outForGemini, bytesRead)
                                if (onAudioChunkAvailable != null) {
                                    val base64 = Base64.encodeToString(outForGemini.copyOf(bytesRead), Base64.NO_WRAP)
                                    onAudioChunkAvailable?.invoke(base64)
                                }
                            }
                        }
                    }
                } else {
                    consecutiveErrorFrames++
                    if (consecutiveErrorFrames in 3..6) {
                        VoiceSessionController.log(RuntimeLogLevel.WARN, "[MIC] Read error ($bytesRead), recovering stream...")
                        try {
                            audioRecord?.stop()
                            audioRecord?.startRecording()
                        } catch (e: Exception) {
                            VoiceSessionController.log(RuntimeLogLevel.ERROR, "[MIC] In-place restart failed: ${e.message}")
                        }
                    } else if (consecutiveErrorFrames > 8) {
                        VoiceSessionController.log(RuntimeLogLevel.ERROR, "[MIC] Persistent read errors. Triggering recovery.")
                        _micState.value = MicState.MIC_ERROR
                        onMicrophoneFailure?.invoke()
                        break
                    }
                    delay(30)
                }
            }
        }
    }

    fun switchToConversation(generationId: Long = 0L) {
        currentGenerationId = generationId
        captureMode = AudioCaptureMode.CONVERSATION
        smoothedFarFieldGain = 1.0f
        conversationLookbackBuffer.clear()
        VoiceSessionController.log(RuntimeLogLevel.INFO, "⚡ [MIC_SWITCH] Switch -> CONVERSATION (genId=$generationId)")
        if (lookbackBuffer.isNotEmpty()) {
            isStreamingGated = false
            while (lookbackBuffer.isNotEmpty()) {
                val chunk = lookbackBuffer.pollFirst() ?: break
                if (!isMuted && !isAssistantSpeaking) {
                    onRawAudioChunkAvailable?.invoke(chunk, chunk.size)
                }
            }
        } else {
            isStreamingGated = true
        }
    }

    fun switchToWakeWord() {
        captureMode = AudioCaptureMode.WAKE_WORD
        smoothedFarFieldGain = 1.0f
        lookbackBuffer.clear()
        conversationLookbackBuffer.clear()
        isStreamingGated = true
        VoiceSessionController.log(RuntimeLogLevel.INFO, "⚡ [MIC_SWITCH] Switch -> WAKE_WORD (Vosk)")
    }

    @Synchronized
    fun stopRecording(caller: String = "Unknown", reason: String = "Stop requested") {
        if (_micState.value == MicState.MIC_OFF || _micState.value == MicState.MIC_STOPPING) return

        VoiceSessionController.log(RuntimeLogLevel.DEBUG, "[MIC] Stopping recording caller=$caller reason=$reason")
        _micState.value = MicState.MIC_STOPPING

        recordingJob?.cancel()
        recordingJob = null

        try {
            audioRecord?.stop()
            audioRecord?.release()
            audioRecord = null
            aec?.release(); aec = null
            ns?.release(); ns = null
            agc?.release(); agc = null
        } catch (e: Exception) {
            VoiceSessionController.log(RuntimeLogLevel.WARN, "[MIC] Error releasing AudioRecord: ${e.message}")
        } finally {
            _micState.value = MicState.MIC_OFF
        }
    }

    private fun boostPcm16(
        buffer: ByteArray,
        bytesRead: Int,
        rms: Float,
        targetRms: Float,
        maxGain: Float
    ): ByteArray {
        if (rms !in 20.0f..targetRms) return buffer
        val gain = (targetRms / rms).coerceIn(1.0f, maxGain)
        if (gain <= 1.05f) return buffer
        val boosted = ByteArray(bytesRead)
        for (i in 0 until bytesRead step 2) {
            val low = buffer[i].toInt() and 0xFF
            val high = buffer[i + 1].toInt()
            val sample = (high shl 8) or low
            val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            boosted[i] = (scaled and 0xFF).toByte()
            boosted[i + 1] = ((scaled shr 8) and 0xFF).toByte()
        }
        return boosted
    }

    fun release() {
        stopRecording(caller = "release", reason = "Pipeline disposal")
        scope.cancel()
    }
}