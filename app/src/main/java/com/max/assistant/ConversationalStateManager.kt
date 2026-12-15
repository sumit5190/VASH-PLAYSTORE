package com.max.assistant

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ═══════════════════════════════════════════════════════════════════════
 * CONVERSATIONAL STATE MACHINE (PHASE 4)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Deterministic conversational state model for voice interaction:
 * IDLE ➔ LISTENING ➔ THINKING ➔ EXECUTING ➔ SPEAKING ➔ WAITING_FOR_USER / COMPLETED / CANCELLED / FAILED.
 *
 * Replaces scattered boolean flags with a single, thread-safe, observable state.
 */
enum class ConversationalState {
    IDLE,
    LISTENING,
    THINKING,
    EXECUTING,
    SPEAKING,
    INTERRUPTED,
    WAITING_FOR_USER,
    WAITING_FOR_TOOL,
    COMPLETED,
    PARTIALLY_COMPLETED,
    CANCELLED,
    FAILED
}

object ConversationalStateManager {
    private const val TAG = "ConversationalState"

    private val _state = MutableStateFlow(ConversationalState.IDLE)
    val state: StateFlow<ConversationalState> = _state.asStateFlow()
    val currentState: StateFlow<ConversationalState> = _state.asStateFlow()

    @Volatile
    var lastStateChangeTimestamp: Long = System.currentTimeMillis()
        private set

    @Volatile
    var lastInterruptedTimestamp: Long = 0L
        private set

    @Synchronized
    fun transitionTo(newState: ConversationalState, reason: String = "", caller: String = "Unknown") {
        val oldState = _state.value
        if (oldState == newState) return

        if (newState == ConversationalState.INTERRUPTED) {
            lastInterruptedTimestamp = System.currentTimeMillis()
        }

        lastStateChangeTimestamp = System.currentTimeMillis()
        _state.value = newState

        Log.i(TAG, "🔀 [CONVERSATION_STATE] $oldState ➔ $newState | caller='$caller' | reason='$reason'")
    }

    fun recordInterruption() {
        lastInterruptedTimestamp = System.currentTimeMillis()
    }

    val isSpeaking: Boolean
        get() = _state.value == ConversationalState.SPEAKING

    val isListening: Boolean
        get() = _state.value == ConversationalState.LISTENING

    val isExecuting: Boolean
        get() = _state.value == ConversationalState.EXECUTING || _state.value == ConversationalState.WAITING_FOR_TOOL

    val isThinking: Boolean
        get() = _state.value == ConversationalState.THINKING

    @Synchronized
    fun reset() {
        _state.value = ConversationalState.IDLE
        lastStateChangeTimestamp = System.currentTimeMillis()
        Log.d(TAG, "🔄 [CONVERSATIONAL_STATE_RESET] State reset to IDLE")
    }
}
