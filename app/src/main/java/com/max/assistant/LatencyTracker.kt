package com.max.assistant

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * ═══════════════════════════════════════════════════════════════════════
 * LATENCY TRACKER & OBSERVABILITY DASHBOARD
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Instruments every stage of the voice assistant pipeline:
 * Wake Word -> Audio Capture -> VAD Speech Start -> VAD Speech End
 * -> STT First/Final -> Fast Router -> LLM First Token
 * -> Spoken Acknowledgment -> Tool Start/Exec -> TTS First Audio
 * -> Playback Start -> Total Perceived Latency.
 *
 * Calculates rolling p50, p90, p95, and p99 percentile tail distributions.
 */
object LatencyTracker {
    private const val TAG = "LatencyDashboard"
    private const val MAX_HISTORY = 100

    data class RequestMetrics(
        val requestId: String,
        val startTime: Long = System.currentTimeMillis(),
        var tWakeWord: Long = 0L,
        var tAudioCaptureStart: Long = 0L,
        var tVadSpeechStart: Long = 0L,
        var tVadSpeechEnd: Long = 0L,
        var tSttFirstToken: Long = 0L,
        var tSttFinal: Long = 0L,
        var tFastRouterHit: Long = 0L,
        var tLlmFirstToken: Long = 0L,
        var tAckSpoken: Long = 0L,
        var tToolStart: Long = 0L,
        var tToolComplete: Long = 0L,
        var tTtsFirstAudio: Long = 0L,
        var tPlaybackStart: Long = 0L,
        var tEndTime: Long = 0L,
        var isFastPath: Boolean = false,
        var isBargeIn: Boolean = false
    ) {
        val totalPerceivedLatencyMs: Long
            get() {
                val origin = if (tVadSpeechEnd > 0) tVadSpeechEnd else if (tVadSpeechStart > 0) tVadSpeechStart else startTime
                val firstResponse = when {
                    tFastRouterHit > 0 && isFastPath -> tFastRouterHit
                    tAckSpoken > 0 -> tAckSpoken
                    tPlaybackStart > 0 -> tPlaybackStart
                    tLlmFirstToken > 0 -> tLlmFirstToken
                    else -> tEndTime
                }
                return if (firstResponse >= origin) firstResponse - origin else 0L
            }

        val totalTurnLatencyMs: Long
            get() = if (tEndTime >= startTime) tEndTime - startTime else 0L

        val toolExecutionDurationMs: Long
            get() = if (tToolComplete >= tToolStart && tToolStart > 0) tToolComplete - tToolStart else 0L
    }

    private val activeRequests = ConcurrentHashMap<String, RequestMetrics>()
    private val completedMetrics = CopyOnWriteArrayList<RequestMetrics>()

    fun startRequest(requestId: String): RequestMetrics {
        val metrics = RequestMetrics(requestId = requestId)
        activeRequests[requestId] = metrics
        Log.d(TAG, "⏱️ [REQUEST_STARTED] id=$requestId")
        return metrics
    }

    fun getMetrics(requestId: String): RequestMetrics? = activeRequests[requestId]

    fun markWakeWord(requestId: String) {
        activeRequests[requestId]?.tWakeWord = System.currentTimeMillis()
    }

    fun markAudioCaptureStart(requestId: String) {
        activeRequests[requestId]?.tAudioCaptureStart = System.currentTimeMillis()
    }

    fun markVadSpeechStart(requestId: String) {
        activeRequests[requestId]?.tVadSpeechStart = System.currentTimeMillis()
    }

    fun markVadSpeechEnd(requestId: String) {
        activeRequests[requestId]?.tVadSpeechEnd = System.currentTimeMillis()
    }

    fun markSttFirstToken(requestId: String) {
        activeRequests[requestId]?.tSttFirstToken = System.currentTimeMillis()
    }

    fun markSttFinal(requestId: String) {
        activeRequests[requestId]?.tSttFinal = System.currentTimeMillis()
    }

    fun markFastRouterHit(requestId: String) {
        activeRequests[requestId]?.let {
            it.tFastRouterHit = System.currentTimeMillis()
            it.isFastPath = true
        }
    }

    fun markLlmFirstToken(requestId: String) {
        activeRequests[requestId]?.tLlmFirstToken = System.currentTimeMillis()
    }

    fun markAckSpoken(requestId: String) {
        activeRequests[requestId]?.tAckSpoken = System.currentTimeMillis()
    }

    fun markToolStart(requestId: String) {
        activeRequests[requestId]?.tToolStart = System.currentTimeMillis()
    }

    fun markToolComplete(requestId: String) {
        activeRequests[requestId]?.tToolComplete = System.currentTimeMillis()
    }

    fun markTtsFirstAudio(requestId: String) {
        activeRequests[requestId]?.tTtsFirstAudio = System.currentTimeMillis()
    }

    fun markPlaybackStart(requestId: String) {
        activeRequests[requestId]?.tPlaybackStart = System.currentTimeMillis()
    }

    fun markBargeIn(requestId: String) {
        activeRequests[requestId]?.isBargeIn = true
    }

    fun completeRequest(requestId: String) {
        val metrics = activeRequests.remove(requestId) ?: return
        metrics.tEndTime = System.currentTimeMillis()

        if (completedMetrics.size >= MAX_HISTORY) {
            completedMetrics.removeAt(0)
        }
        completedMetrics.add(metrics)

        logRequestSummary(metrics)
        logDistributionStats()
    }

    private fun logRequestSummary(m: RequestMetrics) {
        val origin = if (m.tVadSpeechEnd > 0) m.tVadSpeechEnd else m.startTime
        val micActivation = if (m.tAudioCaptureStart > 0 && m.tWakeWord > 0) m.tAudioCaptureStart - m.tWakeWord else 0L
        val speechDuration = if (m.tVadSpeechEnd > 0 && m.tVadSpeechStart > 0) m.tVadSpeechEnd - m.tVadSpeechStart else 0L
        val vadToSttFirst = if (m.tSttFirstToken > 0 && origin > 0) m.tSttFirstToken - origin else 0L
        val vadToFastRouter = if (m.tFastRouterHit > 0 && origin > 0) m.tFastRouterHit - origin else 0L
        val vadToLlmToken = if (m.tLlmFirstToken > 0 && origin > 0) m.tLlmFirstToken - origin else 0L
        val llmToTtsAudio = if (m.tTtsFirstAudio > 0 && m.tLlmFirstToken > 0) m.tTtsFirstAudio - m.tLlmFirstToken else 0L
        val ttsToPlayback = if (m.tPlaybackStart > 0 && m.tTtsFirstAudio > 0) m.tPlaybackStart - m.tTtsFirstAudio else 0L
        val toolDuration = m.toolExecutionDurationMs
        val perceivedLatency = m.totalPerceivedLatencyMs

        val pathType = if (m.isFastPath) "⚡ FAST_LOCAL_PATH" else "🌐 CLOUD_STREAM_PATH"
        val bargeInStr = if (m.isBargeIn) " [BARGE-IN]" else ""

        Log.i(
            TAG,
            """
            📊 [LATENCY_BREAKDOWN] id=${m.requestId}$bargeInStr | $pathType
            ├── 1. Mic Handover / Activation: ${micActivation}ms
            ├── 2. User Speech Duration:     ${speechDuration}ms
            ├── 3. VAD End -> STT 1st Token: ${vadToSttFirst}ms
            ├── 4. VAD End -> Early Intent:  ${vadToFastRouter}ms (Fast-Path)
            ├── 5. VAD End -> LLM 1st Token: ${vadToLlmToken}ms
            ├── 6. LLM Token -> TTS Audio:   ${llmToTtsAudio}ms
            ├── 7. TTS Audio -> Playback:    ${ttsToPlayback}ms
            ├── 8. Tool Execution Time:      ${toolDuration}ms
            ├── ─────────────────────────────
            ├── ⚡ Total Perceived Latency:  ${perceivedLatency}ms
            └── ⏱️ Total Turn Duration:      ${m.totalTurnLatencyMs}ms
            """.trimIndent()
        )
    }

    private fun logDistributionStats() {
        if (completedMetrics.size < 3) return

        val latencies = completedMetrics.map { it.totalPerceivedLatencyMs }.sorted()
        val count = latencies.size

        val p50 = percentile(latencies, 50)
        val p90 = percentile(latencies, 90)
        val p95 = percentile(latencies, 95)
        val p99 = percentile(latencies, 99)
        val avg = latencies.average().toInt()

        Log.i(
            TAG,
            "📈 [TAIL_DISTRIBUTION] count=$count | avg=${avg}ms | p50=${p50}ms | p90=${p90}ms | p95=${p95}ms | p99=${p99}ms"
        )
    }

    private fun percentile(sortedList: List<Long>, percentile: Int): Long {
        if (sortedList.isEmpty()) return 0L
        val index = ((percentile / 100.0) * (sortedList.size - 1)).toInt()
        return sortedList[index.coerceIn(0, sortedList.size - 1)]
    }
}
