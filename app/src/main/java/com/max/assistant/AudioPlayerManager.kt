package com.max.assistant

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.*

/**
 * Production-Grade Streaming Audio Player with Zero-Latency Jitter Buffer,
 * Main Loudspeaker Audio Attributes (USAGE_ASSISTANT), and Sub-20ms Barge-In Flush.
 * Sole Authoritative Owner of Gemini Live conversational audio playback.
 */
class AudioPlayerManager {
    companion object {
        private const val TAG = "AudioPlayerManager"
        const val SAMPLE_RATE = 24000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_OUT_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

        @Volatile
        private var currentGain: Float = 1.0f
        private val activeInstances = java.util.Collections.newSetFromMap(java.util.WeakHashMap<AudioPlayerManager, Boolean>())

        fun setGlobalVolume(gain: Float) {
            val clamped = gain.coerceIn(0.0f, 1.0f)
            currentGain = clamped
            synchronized(activeInstances) {
                activeInstances.forEach { player ->
                    try { player.audioTrack?.setVolume(clamped) } catch (_: Exception) {}
                }
            }
            Log.d(TAG, "🔊 Global assistant/announcement gain set to ${(clamped * 100).toInt()}%")
        }

        fun getGlobalVolumePercent(): Int = (currentGain * 100f).toInt().coerceIn(0, 100)
    }

    private var audioTrack: AudioTrack? = null
    private val audioQueue = java.util.LinkedList<ByteArray>()
    private val lock = java.lang.Object()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var playbackEndJob: Job? = null

    var onPlaybackStateChanged: ((Boolean) -> Unit)? = null
    var onAudioLevelChanged: ((Float) -> Unit)? = null
    @Volatile
    private var lastLevelEmitMs: Long = 0L

    @Volatile
    var isPlayingState = false
        private set

    fun initialize() {
        try {
            val minBuffer = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
            // Generous jitter buffer (~340ms+ at 24kHz PCM16) prevents choppy/cut-cut voice
            val bufferSize = maxOf(minBuffer * 4, 16384)

            // USAGE_ASSISTANT + CONTENT_TYPE_SPEECH routes cleanly to the phone's MAIN LOUDSPEAKER
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_CONFIG)
                        .setEncoding(AUDIO_FORMAT)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.setVolume(currentGain)
            synchronized(activeInstances) { activeInstances.add(this) }
            audioTrack?.play()
            VoiceSessionController.log(RuntimeLogLevel.DEBUG, "[AUDIO_PLAYER] AudioTrack initialized with USAGE_ASSISTANT (Loudspeaker)")

            scope.launch(Dispatchers.IO) {
                while (isActive) {
                    var audioBytes: ByteArray? = null
                    synchronized(lock) {
                        while (isActive && audioQueue.isEmpty()) {
                            try {
                                lock.wait(100)
                            } catch (e: InterruptedException) {
                                break
                            }
                        }
                        if (isActive && !audioQueue.isEmpty()) {
                            audioBytes = audioQueue.removeFirst()
                        }
                    }

                    audioBytes?.let { bytes ->
                        if (!isPlayingState) {
                            isPlayingState = true
                            VoiceSessionController.recordGeminiAudioPlaybackStarted()
                            Log.i("AudioDiagnostics", "📢 [TTS_START] (Gemini Audio) Assistant started speaking through loudspeaker")
                            withContext(Dispatchers.Main) {
                                onPlaybackStateChanged?.invoke(true)
                            }
                        }

                        try {
                            val levelCb = onAudioLevelChanged
                            if (levelCb != null && bytes.size >= 4) {
                                val nowMs = System.currentTimeMillis()
                                if (nowMs - lastLevelEmitMs >= 30L) {
                                    lastLevelEmitMs = nowMs
                                    var sumSq = 0.0
                                    var samples = 0
                                    var i = 0
                                    while (i < bytes.size - 1) {
                                        val lo = bytes[i].toInt() and 0xFF
                                        val hi = bytes[i + 1].toInt()
                                        val sample = (hi shl 8) or lo
                                        sumSq += (sample * sample).toDouble()
                                        samples++
                                        i += 16 // Fast sub-sampling (every 8th PCM16 sample)
                                    }
                                    val rms = if (samples > 0) kotlin.math.sqrt(sumSq / samples).toFloat() else 0f
                                    levelCb((rms / 5200f).coerceIn(0f, 1f))
                                }
                            }
                            if (audioTrack?.state == AudioTrack.STATE_INITIALIZED) {
                                audioTrack?.write(bytes, 0, bytes.size)
                            }
                        } catch (e: Exception) {
                            VoiceSessionController.log(RuntimeLogLevel.WARN, "[AUDIO_PLAYER] Write error: ${e.message}")
                        }

                        var queueEmpty = false
                        synchronized(lock) {
                            queueEmpty = audioQueue.isEmpty()
                        }
                        if (queueEmpty) {
                            playbackEndJob?.cancel()
                            playbackEndJob = scope.launch {
                                delay(380) // smooth tail so brief packet gaps don't cut echo suppression mid-sentence
                                var stillEmpty = false
                                synchronized(lock) {
                                    stillEmpty = audioQueue.isEmpty()
                                }
                                if (stillEmpty && isPlayingState) {
                                    isPlayingState = false
                                    onAudioLevelChanged?.invoke(0f)
                                    VoiceSessionController.recordGeminiAudioPlaybackEnded()
                                    Log.i("AudioDiagnostics", "🛑 [TTS_END] (Gemini Audio) Assistant stopped speaking")
                                    withContext(Dispatchers.Main) {
                                        onPlaybackStateChanged?.invoke(false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            VoiceSessionController.log(RuntimeLogLevel.ERROR, "[AUDIO_PLAYER] Initialization failed: ${e.message}", e)
        }
    }

    fun playRawAudioChunk(audioBytes: ByteArray) {
        if (audioBytes.isEmpty()) return
        playbackEndJob?.cancel()
        playbackEndJob = null
        val depth: Int
        synchronized(lock) {
            audioQueue.addLast(audioBytes)
            depth = audioQueue.size
            lock.notifyAll()
        }
        if (!isPlayingState) {
            isPlayingState = true
            VoiceSessionController.recordGeminiAudioPlaybackStarted()
            Log.i("AudioDiagnostics", "📢 [TTS_START] (Gemini Audio) Assistant started speaking through loudspeaker")
            scope.launch(Dispatchers.Main) {
                onPlaybackStateChanged?.invoke(true)
            }
        }
        VoiceSessionController.logGeminiAudioQueued(depth)
    }

    fun playAudioChunk(base64Audio: String) {
        try {
            val audioBytes = Base64.decode(base64Audio, Base64.NO_WRAP)
            playRawAudioChunk(audioBytes)
        } catch (e: Exception) {
            VoiceSessionController.log(RuntimeLogLevel.WARN, "[AUDIO_PLAYER] Base64 decode error: ${e.message}")
        }
    }

    fun stopAndClear(requestId: String? = null) {
        val start = System.currentTimeMillis()
        try {
            synchronized(lock) {
                audioQueue.clear()
                lock.notifyAll()
            }
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.setVolume(currentGain)
            synchronized(activeInstances) { activeInstances.add(this) }
            audioTrack?.play()
            if (isPlayingState) {
                isPlayingState = false
                onAudioLevelChanged?.invoke(0f)
                VoiceSessionController.recordGeminiAudioPlaybackEnded()
                scope.launch(Dispatchers.Main) {
                    onPlaybackStateChanged?.invoke(false)
                }
            }
            if (requestId != null) {
                LatencyTracker.markBargeIn(requestId)
            }
            val flushDuration = System.currentTimeMillis() - start
            VoiceSessionController.log(RuntimeLogLevel.INFO, "[AUDIO_PLAYER] Audio flushed and stopped in ${flushDuration}ms (Barge-in / Interruption)")
        } catch (e: Exception) {
            VoiceSessionController.log(RuntimeLogLevel.WARN, "[AUDIO_PLAYER] Error stopping: ${e.message}")
        }
    }

    fun release() {
        try {
            synchronized(lock) {
                audioQueue.clear()
                lock.notifyAll()
            }
            audioTrack?.stop()
            audioTrack?.release()
            audioTrack = null
            if (isPlayingState) {
                isPlayingState = false
                onAudioLevelChanged?.invoke(0f)
                VoiceSessionController.recordGeminiAudioPlaybackEnded()
                onPlaybackStateChanged?.invoke(false)
            }
            scope.cancel()
        } catch (e: Exception) {
            VoiceSessionController.log(RuntimeLogLevel.WARN, "[AUDIO_PLAYER] Release error: ${e.message}")
        }
    }
}