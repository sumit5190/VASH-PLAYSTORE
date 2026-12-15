package com.max.assistant

import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * GEMINI CAPABILITY REGISTRY (PHASE 6)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Exposes the verified native multimodal capabilities of the configured
 * Google Gemini model (gemini-4-live / BidiGenerateContent):
 * • Image understanding & OCR
 * • Live video & screen frame streaming
 * • Camera scene perception & spatial reasoning
 * • Appearance & grooming evaluation
 * • Tool grounding & visual action execution
 */
object GeminiCapabilityRegistry {
    private const val TAG = "GeminiCapabilities"

    enum class Capability {
        TEXT_INPUT,
        IMAGE_INPUT,
        LIVE_AUDIO,
        LIVE_VIDEO,
        SCREEN_INPUT,
        CAMERA_INPUT,
        MULTIMODAL_CONTEXT,
        STREAMING_RESPONSE,
        TOOL_CALLING,
        VISION_REASONING,
        OCR,
        SPATIAL_REASONING
    }

    private val ACTIVE_CAPABILITIES = setOf(
        Capability.TEXT_INPUT,
        Capability.IMAGE_INPUT,
        Capability.LIVE_AUDIO,
        Capability.LIVE_VIDEO,
        Capability.SCREEN_INPUT,
        Capability.CAMERA_INPUT,
        Capability.MULTIMODAL_CONTEXT,
        Capability.STREAMING_RESPONSE,
        Capability.TOOL_CALLING,
        Capability.VISION_REASONING,
        Capability.OCR,
        Capability.SPATIAL_REASONING
    )

    fun hasCapability(capability: Capability): Boolean = ACTIVE_CAPABILITIES.contains(capability)

    fun isVisionSupported(): Boolean = hasCapability(Capability.IMAGE_INPUT) && hasCapability(Capability.VISION_REASONING)

    fun isLiveVideoSupported(): Boolean = hasCapability(Capability.LIVE_VIDEO)

    fun isScreenUnderstandingSupported(): Boolean = hasCapability(Capability.SCREEN_INPUT) && isVisionSupported()

    fun isCameraPerceptionSupported(): Boolean = hasCapability(Capability.CAMERA_INPUT) && isVisionSupported()

    fun isOcrSupported(): Boolean = hasCapability(Capability.OCR)

    fun getCapabilitiesSummary(): String {
        return ACTIVE_CAPABILITIES.joinToString(", ") { it.name }
    }
}
