package com.max.assistant

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Exact deterministic Voice Session States.
 *
 * Invariant transition order:
 * IDLE -> WAKE_WORD_LISTENING -> CONNECTING_GEMINI -> GEMINI_READY -> CONVERSATION -> DISCONNECTING -> WAKE_WORD_LISTENING
 */
enum class VoiceSessionState {
    IDLE,
    WAKE_WORD_LISTENING,
    CONNECTING_GEMINI,
    GEMINI_READY,
    CONVERSATION,
    DISCONNECTING;

    val isConversationActive: Boolean
        get() = this == GEMINI_READY || this == CONVERSATION
}

/**
 * Microphone Ownership States.
 * Invariant: VOSK + GEMINI = FORBIDDEN.
 */
enum class AudioOwner {
    NONE,
    VOSK,
    GEMINI
}

/**
 * Centralized thread-safe controller for exclusive microphone ownership.
 */
object AudioOwnershipController {
    private const val TAG = "AudioOwnership"

    @Volatile
    private var _currentOwner = AudioOwner.NONE
    val currentOwner: AudioOwner get() = _currentOwner

    @Synchronized
    fun acquire(owner: AudioOwner): Boolean {
        if (owner == AudioOwner.NONE) {
            _currentOwner = AudioOwner.NONE
            return true
        }
        if (_currentOwner == owner) {
            return true
        }
        if (_currentOwner != AudioOwner.NONE) {
            Log.e(TAG, "❌ [OWNERSHIP_REJECTED] Cannot acquire $owner because $_currentOwner already owns the microphone! (VOSK + GEMINI = FORBIDDEN)")
            return false
        }
        _currentOwner = owner
        Log.i(TAG, "🎤 [OWNERSHIP_ACQUIRED] Microphone acquired by $owner")
        return true
    }

    @Synchronized
    fun release(owner: AudioOwner) {
        if (_currentOwner == owner) {
            _currentOwner = AudioOwner.NONE
            Log.i(TAG, "🔓 [OWNERSHIP_RELEASED] Microphone released by $owner -> NONE")
        } else {
            Log.w(TAG, "⚠️ release($owner) called but current owner is $_currentOwner")
        }
    }

    @Synchronized
    fun forceReset() {
        Log.w(TAG, "⚠️ [OWNERSHIP_RESET] Forcing audio ownership to NONE from $_currentOwner")
        _currentOwner = AudioOwner.NONE
    }
}

/**
 * Runtime log levels to prevent logcat flooding in production.
 */
enum class RuntimeLogLevel {
    ERROR, WARN, INFO, DEBUG, TRACE
}

/**
 * Central controller for managing Voice Session state, generation IDs, and structured performance metrics.
 */
object VoiceSessionController {
    private const val TAG = "VoiceRuntime"
    private const val TAG_AUDIO = "GEMINI_AUDIO"

    // Default to INFO for production; can be set to DEBUG for troubleshooting
    @Volatile
    var logLevel: RuntimeLogLevel = RuntimeLogLevel.INFO

    private val _currentState = MutableStateFlow(VoiceSessionState.IDLE)
    val currentState: StateFlow<VoiceSessionState> = _currentState.asStateFlow()

    @Volatile
    var currentSessionGeneration: Long = 1L
        private set

    // Startup latency metrics
    var tGeminiStart: Long = 0L
    var tWsOpen: Long = 0L
    var tSetupSent: Long = 0L
    var tSetupComplete: Long = 0L
    var tReady: Long = 0L
    var tGreetingRequested: Long = 0L
    var tGreetingResponseStarted: Long = 0L
    var tFirstAudio: Long = 0L
    var tPlaybackStarted: Long = 0L

    @Volatile
    var geminiAudioChunksReceived: Int = 0

    /**
     * Advance generation ID to immediately invalidate stale async callbacks/coroutines.
     */
    @Synchronized
    fun nextGeneration(): Long {
        currentSessionGeneration++
        log(RuntimeLogLevel.INFO, "🔄 Session generation advanced to #$currentSessionGeneration")
        return currentSessionGeneration
    }

    /**
     * Authoritative, thread-safe state transition with origin tracking.
     */
    @Synchronized
    fun transitionTo(newState: VoiceSessionState, caller: String, reason: String) {
        val oldState = _currentState.value
        if (oldState == newState) return

        log(RuntimeLogLevel.INFO, "🔀 [STATE] $oldState ➔ $newState | caller=$caller | reason=$reason | genId=$currentSessionGeneration")
        _currentState.value = newState
    }

    /**
     * Check if a conversational voice exchange is actively ongoing.
     */
    fun isConversationActive(): Boolean {
        return _currentState.value.isConversationActive
    }

    /**
     * Validate generation ID against the active voice session.
     */
    fun isSessionValid(generationId: Long): Boolean {
        return generationId == currentSessionGeneration
    }

    fun recordGeminiStart() {
        tGeminiStart = System.currentTimeMillis()
        geminiAudioChunksReceived = 0
        log(RuntimeLogLevel.INFO, "[GEMINI_START]")
    }

    fun recordWsOpen() {
        tWsOpen = System.currentTimeMillis()
        log(RuntimeLogLevel.INFO, "[GEMINI_WS_OPEN] elapsed=${tWsOpen - tGeminiStart}ms")
    }

    fun recordSetupSent() {
        tSetupSent = System.currentTimeMillis()
        log(RuntimeLogLevel.INFO, "[GEMINI_SETUP_SENT] elapsed=${tSetupSent - tGeminiStart}ms")
    }

    fun recordSetupComplete() {
        tSetupComplete = System.currentTimeMillis()
        log(RuntimeLogLevel.INFO, "[GEMINI_SETUP_COMPLETE] elapsed=${tSetupComplete - tGeminiStart}ms")
    }

    fun recordReady() {
        tReady = System.currentTimeMillis()
        log(RuntimeLogLevel.INFO, "[GEMINI_READY] elapsed=${tReady - tGeminiStart}ms")
    }

    fun recordGreetingRequested() {
        tGreetingRequested = System.currentTimeMillis()
        val delta = if (tReady > 0) tGreetingRequested - tReady else 0L
        log(RuntimeLogLevel.INFO, "[GREETING_REQUESTED] delta_from_ready=${delta}ms")
    }

    fun recordGreetingResponseStarted() {
        tGreetingResponseStarted = System.currentTimeMillis()
        val delta = if (tGreetingRequested > 0) tGreetingResponseStarted - tGreetingRequested else 0L
        log(RuntimeLogLevel.INFO, "[GREETING_RESPONSE_STARTED] delta_from_req=${delta}ms")
    }

    fun logGeminiAudioChunkReceived(byteSize: Int) {
        geminiAudioChunksReceived++
        if (geminiAudioChunksReceived == 1) {
            tFirstAudio = System.currentTimeMillis()
            Log.i(TAG_AUDIO, "[GEMINI_AUDIO]\naudio_chunk_received=true\nbytes=$byteSize")
            log(RuntimeLogLevel.INFO, "[FIRST_AUDIO_RECEIVED] delta=${if (tGreetingRequested > 0) tFirstAudio - tGreetingRequested else 0L}ms")
        } else {
            log(RuntimeLogLevel.DEBUG, "[GEMINI_AUDIO] audio_chunk_received=true bytes=$byteSize")
        }
    }

    fun logGeminiAudioDecoded(samples: Int) {
        if (geminiAudioChunksReceived == 1) {
            Log.i(TAG_AUDIO, "[GEMINI_AUDIO]\ndecoded=true\nsamples=$samples")
        }
    }

    fun logGeminiAudioQueued(queueDepth: Int) {
        if (geminiAudioChunksReceived == 1) {
            Log.i(TAG_AUDIO, "[GEMINI_AUDIO]\nqueued=true\nqueue_depth=$queueDepth")
        }
    }

    fun recordGeminiAudioPlaybackStarted() {
        tPlaybackStarted = System.currentTimeMillis()
        val pbMs = if (tFirstAudio > 0) tPlaybackStarted - tFirstAudio else 0L
        Log.i(TAG_AUDIO, "[GEMINI_AUDIO]\nplayback_started=true")
        log(RuntimeLogLevel.INFO, "[PLAYBACK_STARTED] delta_from_first_audio=${pbMs}ms")
        logVoicePerf()
    }

    fun recordGeminiAudioPlaybackEnded() {
        Log.i(TAG_AUDIO, "[GEMINI_AUDIO]\nplayback_finished=true\nchunks_received=$geminiAudioChunksReceived")
        geminiAudioChunksReceived = 0
    }

    fun logNoAudioFromServer() {
        Log.w(TAG_AUDIO, "[GEMINI_AUDIO]\nNO_AUDIO_FROM_SERVER")
    }

    fun logVoicePerf() {
        val wsMs = if (tWsOpen > 0 && tGeminiStart > 0) tWsOpen - tGeminiStart else 0L
        val setupMs = if (tSetupComplete > 0 && tSetupSent > 0) tSetupComplete - tSetupSent else 0L
        val readyMs = if (tReady > 0 && tGeminiStart > 0) tReady - tGeminiStart else 0L
        val greetReqMs = if (tGreetingRequested > 0 && tReady > 0) tGreetingRequested - tReady else 0L
        val firstAudioMs = if (tFirstAudio > 0 && tGreetingRequested > 0) tFirstAudio - tGreetingRequested else 0L
        val playbackMs = if (tPlaybackStarted > 0 && tFirstAudio > 0) tPlaybackStarted - tFirstAudio else 0L

        Log.i(TAG, "[VOICE PERF] gemini_start_ms=0 websocket_open_ms=$wsMs setup_complete_ms=$setupMs ready_ms=$readyMs greeting_request_ms=$greetReqMs first_audio_ms=$firstAudioMs playback_start_ms=$playbackMs")
    }

    fun logVadPerf(noiseFloor: Float, threshold: Float, confidence: Float, startMs: Long, endMs: Long) {
        val durationMs = if (endMs >= startMs) endMs - startMs else 0L
        Log.i(TAG, "[VAD PERF] noise_floor=${noiseFloor.toInt()} speech_threshold=${threshold.toInt()} speech_confidence=${String.format(java.util.Locale.US, "%.2f", confidence)} speech_start_ms=$startMs speech_end_ms=$endMs duration_ms=$durationMs")
    }

    /**
     * Structured leveled logging helper.
     */
    fun log(level: RuntimeLogLevel, message: String, throwable: Throwable? = null) {
        if (level.ordinal > logLevel.ordinal) return

        when (level) {
            RuntimeLogLevel.ERROR -> Log.e(TAG, message, throwable)
            RuntimeLogLevel.WARN  -> Log.w(TAG, message, throwable)
            RuntimeLogLevel.INFO  -> Log.i(TAG, message)
            RuntimeLogLevel.DEBUG -> Log.d(TAG, message)
            RuntimeLogLevel.TRACE -> Log.v(TAG, message)
        }
    }

    fun logVoiceFlow(event: String, value: String? = null) {
        val msg = if (value != null) "[VOICE] $event = $value" else "[VOICE] $event"
        log(RuntimeLogLevel.INFO, msg)
    }

    fun logVoiceFlowStopped(caller: String, reason: String, state: String = _currentState.value.name) {
        log(RuntimeLogLevel.INFO, "[VOICE] Session stopped: state=$state caller=$caller reason=$reason genId=$currentSessionGeneration")
    }

    fun logDeactivateRequest(caller: String, reason: String) {
        log(RuntimeLogLevel.DEBUG, "[DEACTIVATE_REQUEST] caller=$caller reason=$reason genId=$currentSessionGeneration")
    }

    fun logMicStopRequest(caller: String, reason: String) {
        log(RuntimeLogLevel.DEBUG, "[MIC_STOP_REQUEST] caller=$caller reason=$reason genId=$currentSessionGeneration")
    }

    fun logGeminiDisconnectRequest(caller: String, reason: String) {
        log(RuntimeLogLevel.DEBUG, "[GEMINI_DISCONNECT_REQUEST] caller=$caller reason=$reason genId=$currentSessionGeneration")
    }
}
