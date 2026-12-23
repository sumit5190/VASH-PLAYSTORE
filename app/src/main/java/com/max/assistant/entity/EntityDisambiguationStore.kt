package com.max.assistant.entity

import android.util.Log
import java.util.UUID

/**
 * Thread-safe conversation state store for pending entity disambiguation.
 * Preserves retrieved candidates across multi-turn voice/text interactions and
 * resolves follow-up selections strictly against the active candidate list.
 */
object EntityDisambiguationStore {

    private const val TAG = "EntityDisambigStore"
    private const val MIN_FOLLOWUP_CONFIDENCE = 0.60
    private const val AMBIGUITY_MARGIN = 0.14

    @Volatile
    private var currentState: PendingResolutionState? = null
    private val lock = Any()

    fun startPending(
        originalQuery: String,
        intent: ResolutionIntent,
        candidates: List<EntityCandidate>,
        extraPayload: String? = null,
        ttlMs: Long = PendingResolutionState.DEFAULT_TTL_MS
    ): PendingResolutionState = synchronized(lock) {
        val now = System.currentTimeMillis()
        val state = PendingResolutionState(
            sessionId = UUID.randomUUID().toString().take(8),
            originalQuery = originalQuery,
            intent = intent,
            candidates = candidates,
            status = DisambiguationStatus.AWAITING_SELECTION,
            extraPayload = extraPayload,
            createdAtMs = now,
            updatedAtMs = now,
            expiresAtMs = now + ttlMs
        )
        currentState = state
        Log.d(TAG, "📋 Started pending [${state.sessionId}] intent=$intent query='$originalQuery' candidates=${candidates.size}")
        state
    }

    fun getActiveState(): PendingResolutionState? = synchronized(lock) {
        val state = currentState ?: return null
        if (state.isExpired()) {
            Log.d(TAG, "⌛ Pending [${state.sessionId}] expired")
            currentState = null
            return null
        }
        if (state.status != DisambiguationStatus.AWAITING_SELECTION &&
            state.status != DisambiguationStatus.NEEDS_REFINEMENT
        ) {
            return null
        }
        state
    }

    fun hasActivePending(intent: ResolutionIntent? = null): Boolean {
        val state = getActiveState() ?: return false
        return intent == null || state.intent == intent
    }

    fun hasActiveCallPending(): Boolean {
        val state = getActiveState() ?: return false
        return state.intent == ResolutionIntent.CALL || state.intent == ResolutionIntent.CALL_SPEAKER
    }

    fun clear(reason: String = "manual") = synchronized(lock) {
        if (currentState != null) {
            Log.d(TAG, "🧹 Cleared pending [${currentState?.sessionId}] reason=$reason")
        }
        currentState = null
    }

    /**
     * Checks whether a newly issued [newQuery] (e.g., from "[TOOL:call:Rahul]")
     * actually refers to an existing candidate in the active pending list, or is a
     * completely different request (e.g., user switched from Harsh to Rahul).
     */
    fun matchesPendingCandidate(newQuery: String): Boolean {
        val state = getActiveState() ?: return false
        if (HybridMatcher.parseOrdinalIndex(newQuery, state.candidates.size) != null) return true
        val bestScore = state.candidates.maxOfOrNull {
            HybridMatcher.scoreCandidateForFollowUp(newQuery, it, state.originalQuery).first
        } ?: 0.0
        return bestScore >= 0.52
    }

    /**
     * Resolves a user's follow-up utterance against the preserved [PendingResolutionState.candidates].
     * Never initiates a fresh external search and never guesses when two candidates are tied.
     */
    fun resolveFollowUp(utterance: String): ResolutionOutcome = synchronized(lock) {
        val state = getActiveState() ?: return ResolutionOutcome.ExpiredOrEmpty

        val trimmed = utterance.trim()
        if (trimmed.isEmpty()) {
            return ResolutionOutcome.NoMatch(trimmed, state.candidates)
        }

        // 1. Cancellation check
        if (HybridMatcher.isCancelUtterance(trimmed)) {
            clear("user_cancelled")
            return ResolutionOutcome.Cancelled
        }

        // 2. Deterministic ordinal selection ("first wala", "last wala", "number 3")
        val ordinalIdx = HybridMatcher.parseOrdinalIndex(trimmed, state.candidates.size)
        if (ordinalIdx != null) {
            val picked = state.candidates[ordinalIdx]
            clear("ordinal_resolved_${ordinalIdx + 1}")
            Log.d(TAG, "✅ Ordinal resolved #${ordinalIdx + 1}: '${picked.rawDisplayName}'")
            return ResolutionOutcome.Resolved(picked, 1.0, "ordinal_${ordinalIdx + 1}")
        }

        // 3. Score every candidate in the preserved list
        val scored = state.candidates.map { candidate ->
            val (score, reasons) = HybridMatcher.scoreCandidateForFollowUp(
                utterance = trimmed,
                candidate = candidate,
                originalQuery = state.originalQuery
            )
            ScoredCandidate(candidate, score, reasons)
        }.sortedByDescending { it.score }

        val top = scored.firstOrNull() ?: return ResolutionOutcome.NoMatch(trimmed, state.candidates)
        val second = scored.getOrNull(1)

        Log.d(
            TAG,
            "🔎 Follow-up '$trimmed' scored: top='${top.candidate.rawDisplayName}'(${String.format("%.2f", top.score)})" +
                (second?.let { ", second='${it.candidate.rawDisplayName}'(${String.format("%.2f", it.score)})" } ?: "")
        )

        if (top.score < MIN_FOLLOWUP_CONFIDENCE) {
            // Keep state alive so user can clarify again
            currentState = state.copy(updatedAtMs = System.currentTimeMillis())
            return ResolutionOutcome.NoMatch(trimmed, state.candidates)
        }

        // 4. Ambiguity / tie guard: do not guess if top two candidates are nearly tied,
        //    UNLESS top is a unique exact display-name match (e.g. "Ankit" vs "Ankit Office").
        val uniqueExactMatch = top.reasons.contains("exact_display_name") &&
            (second == null || !second.reasons.contains("exact_display_name"))
        if (!uniqueExactMatch && second != null && second.score >= MIN_FOLLOWUP_CONFIDENCE && (top.score - second.score) < AMBIGUITY_MARGIN) {
            val closeCandidates = scored
                .filter { it.score >= MIN_FOLLOWUP_CONFIDENCE && (top.score - it.score) < AMBIGUITY_MARGIN }
                .map { it.candidate }
            currentState = state.copy(
                candidates = closeCandidates,
                status = DisambiguationStatus.NEEDS_REFINEMENT,
                updatedAtMs = System.currentTimeMillis()
            )
            Log.d(TAG, "⚠️ Tie detected among ${closeCandidates.size} candidates; asking further clarification")
            return ResolutionOutcome.Ambiguous(closeCandidates, "tied_scores")
        }

        // 5. Confident unique resolution
        clear("followup_resolved")
        Log.d(TAG, "✅ Follow-up resolved: '${top.candidate.rawDisplayName}' (${top.reasons.joinToString()})")
        return ResolutionOutcome.Resolved(top.candidate, top.score, top.reasons.joinToString(","))
    }
}
