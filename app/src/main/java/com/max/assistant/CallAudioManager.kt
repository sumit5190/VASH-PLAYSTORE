package com.max.assistant

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.*
import kotlin.math.abs

/**
 * Dedicated manager for call-time audio capture.
 * - Proper init retry
 * - Mute-while-MAX-speaks (echo prevent)
 * - User silence detection (timeout callback)
 */
class CallAudioManager(
    private val onChunk: (String) -> Unit,
    private val onUserSilenceTimeout: (() -> Unit)? = null,
    private val silenceTimeoutMs: Long = 5000L
) {
    companion object {
        private const val TAG = "CallAudioManager"
        private const val SAMPLE_RATE = 16000
        private const val MAX_INIT_RETRIES = 3
        private const val INIT_RETRY_DELAY_MS = 150L
        private const val VOICE_AMPLITUDE_THRESHOLD = 1500 // short max ~32767
    }

    @Volatile var isMuted: Boolean = false
    @Volatile private var isRecording = false
    @Volatile private var timeoutFired = false
    @Volatile private var lastVoiceDetectedAt = 0L
    @Volatile private var activeListeningSince = 0L

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private var silenceMonitorJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @SuppressLint("MissingPermission")
    suspend fun start(): Boolean {
        if (isRecording) {
            Log.w(TAG, "⚠️ Already recording")
            return true
        }

        val sourcesToTry = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )

        val bufferSize = maxOf(
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ), 4096
        )

        for (source in sourcesToTry) {
            for (attempt in 1..MAX_INIT_RETRIES) {
                try {
                    val rec = AudioRecord(
                        source,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize * 4
                    )

                    if (rec.state == AudioRecord.STATE_INITIALIZED) {
                        rec.startRecording()
                        delay(50)
                        if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            audioRecord = rec
                            isRecording = true
                            activeListeningSince = System.currentTimeMillis()
                            lastVoiceDetectedAt = 0L
                            timeoutFired = false
                            Log.d(TAG, "✅ Recording started (source=$source)")
                            startReadLoop(bufferSize)
                            startSilenceMonitor()
                            return true
                        } else {
                            rec.release()
                        }
                    } else {
                        rec.release()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Init exception ($source): ${e.message}")
                }
                delay(INIT_RETRY_DELAY_MS)
            }
        }

        Log.e(TAG, "❌ All sources failed")
        return false
    }

    private fun startReadLoop(bufferSize: Int) {
        recordingJob = scope.launch(Dispatchers.IO) {
            val buffer = ShortArray(bufferSize)
            var consecutiveErrors = 0

            while (isActive && isRecording) {
                val rec = audioRecord ?: break
                val read = try {
                    rec.read(buffer, 0, buffer.size)
                } catch (e: Exception) {
                    Log.e(TAG, "Read error: ${e.message}")
                    -1
                }

                if (read <= 0) {
                    consecutiveErrors++
                    if (consecutiveErrors > 10) {
                        Log.e(TAG, "❌ Too many read errors")
                        break
                    }
                    delay(20)
                    continue
                }
                consecutiveErrors = 0

                if (isMuted) continue

                // Simple amplitude-based voice detection
                var maxAmp = 0
                for (i in 0 until read) {
                    val a = abs(buffer[i].toInt())
                    if (a > maxAmp) maxAmp = a
                }
                if (maxAmp > VOICE_AMPLITUDE_THRESHOLD) {
                    lastVoiceDetectedAt = System.currentTimeMillis()
                }

                val bytes = ByteArray(read * 2)
                for (i in 0 until read) {
                    bytes[i * 2] = (buffer[i].toInt() and 0xFF).toByte()
                    bytes[i * 2 + 1] = (buffer[i].toInt() shr 8 and 0xFF).toByte()
                }
                val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                onChunk(base64)
            }
            Log.d(TAG, "🎤 Read loop exited")
        }
    }

    private fun startSilenceMonitor() {
        if (onUserSilenceTimeout == null) return
        silenceMonitorJob = scope.launch(Dispatchers.IO) {
            while (isActive && isRecording) {
                delay(500)
                if (isMuted || timeoutFired) continue

                val now = System.currentTimeMillis()
                // Mic active hue kaafi time ho gaya aur koi voice nahi detect hui
                val activeFor = now - activeListeningSince
                val noVoiceYet = lastVoiceDetectedAt == 0L
                val silenceDuration = if (noVoiceYet) activeFor else (now - lastVoiceDetectedAt)

                if (activeFor > 1000 && silenceDuration > silenceTimeoutMs) {
                    timeoutFired = true
                    Log.w(TAG, "⏱ User silence timeout — firing callback")
                    withContext(Dispatchers.Main) {
                        onUserSilenceTimeout.invoke()
                    }
                    break
                }
            }
        }
    }

    fun stop() {
        if (!isRecording) return
        isRecording = false
        silenceMonitorJob?.cancel()
        silenceMonitorJob = null
        recordingJob?.cancel()
        recordingJob = null
        try { audioRecord?.stop() } catch (e: Exception) {}
        try { audioRecord?.release() } catch (e: Exception) {}
        audioRecord = null
        Log.d(TAG, "🎤 Recording stopped & released")
    }

    fun destroy() {
        stop()
        scope.cancel()
    }
}