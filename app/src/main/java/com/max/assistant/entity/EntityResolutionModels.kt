package com.max.assistant.entity

/**
 * Supported entity domains for the reusable Entity Resolution & Disambiguation engine.
 * Designed so Contact Calling, WhatsApp, SMS, App Launching, and File Search can share
 * the exact same retrieval, ranking, pending-state, and disambiguation pipeline.
 */
enum class EntityType {
    CONTACT,
    WHATSAPP_CONTACT,
    APP,
    FILE,
    GENERIC
}

enum class ResolutionIntent {
    CALL,
    CALL_SPEAKER,
    WHATSAPP_MSG,
    WHATSAPP_CALL,
    WHATSAPP_VIDEO,
    SMS,
    OPEN_APP,
    OPEN_FILE,
    GENERIC
}

enum class DisambiguationStatus {
    IDLE,
    AWAITING_SELECTION,
    NEEDS_REFINEMENT,
    RESOLVED,
    CANCELLED,
    EXPIRED
}

/**
 * A single grounded entity candidate retrieved from a real data source
 * (ContactsContract, installed apps, filesystem, etc.).
 */
data class EntityCandidate(
    val id: String,
    val displayName: String,
    val rawDisplayName: String = displayName,
    val primaryValue: String,
    val secondaryLabel: String = "",
    val entityType: EntityType = EntityType.CONTACT,
    val relevanceScore: Double = 0.0,
    val matchReasons: List<String> = emptyList(),
    val metadata: Map<String, String> = emptyMap()
)

data class ScoredCandidate(
    val candidate: EntityCandidate,
    val score: Double,
    val reasons: List<String> = emptyList()
)

data class PendingResolutionState(
    val sessionId: String,
    val originalQuery: String,
    val intent: ResolutionIntent,
    val candidates: List<EntityCandidate>,
    val status: DisambiguationStatus = DisambiguationStatus.AWAITING_SELECTION,
    val extraPayload: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long = System.currentTimeMillis() + DEFAULT_TTL_MS
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs > expiresAtMs

    companion object {
        const val DEFAULT_TTL_MS = 120_000L // 2 minutes for multi-turn voice disambiguation
    }
}

sealed class ResolutionOutcome {
    data class Resolved(
        val candidate: EntityCandidate,
        val confidence: Double,
        val reason: String
    ) : ResolutionOutcome()

    data class Ambiguous(
        val candidates: List<EntityCandidate>,
        val reason: String
    ) : ResolutionOutcome()

    data class NoMatch(
        val query: String,
        val candidates: List<EntityCandidate>
    ) : ResolutionOutcome()

    object Cancelled : ResolutionOutcome()
    object ExpiredOrEmpty : ResolutionOutcome()
}
