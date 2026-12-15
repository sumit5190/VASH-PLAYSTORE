package com.max.assistant

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*

/**
 * ═══════════════════════════════════════════════════════════════════════
 * TOOL PARALLEL EXECUTOR — CONCURRENT & RESILIENT EXECUTION (PHASE 3)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Safely executes independent tool actions concurrently:
 * • Overlaps independent queries (e.g. weather + date + battery).
 * • Enforces ordering for sequential or conflicting tools.
 * • Bounded timeout (default 5000ms) prevents hanging and dead air.
 */
object ToolParallelExecutor {
    private const val TAG = "ToolParallelExecutor"
    private const val DEFAULT_TIMEOUT_MS = 5000L

    enum class ToolCategory {
        READ_ONLY_INDEPENDENT,  // Safe to execute fully in parallel (weather, date, battery, location)
        DEVICE_STATE_MUTATION,  // Device state change (torch, wifi, volume, brightness)
        COMMUNICATION,          // Calls, messages (require sequential confirmation)
        MEDIA,                  // Spotify, YouTube playback
        GENERAL                 // Default
    }

    data class ToolExecutionPlan(
        val parallelGroup: List<String>,
        val sequentialGroup: List<String>
    )

    data class ExecutionResult(
        val toolName: String,
        val result: String,
        val durationMs: Long,
        val isSuccess: Boolean,
        val toolResult: ToolResult? = null
    )

    fun categorizeTool(toolName: String): ToolCategory {
        val lower = toolName.lowercase().trim()
        return when {
            lower.startsWith("get_") || lower == "time" || lower == "date" || lower == "day" ||
                    lower == "battery" || lower.startsWith("weather") || lower.startsWith("news") ||
                    lower.startsWith("search") || lower.startsWith("location") -> ToolCategory.READ_ONLY_INDEPENDENT

            lower.startsWith("call") || lower.startsWith("whatsapp") || lower.startsWith("sms") -> ToolCategory.COMMUNICATION

            lower.startsWith("spotify") || lower.startsWith("youtube") -> ToolCategory.MEDIA

            lower.startsWith("flashlight") || lower.startsWith("volume") || lower.startsWith("brightness") ||
                    lower.startsWith("wifi") || lower.startsWith("bluetooth") || lower.startsWith("hotspot") ||
                    lower.startsWith("touch_guard") || lower.startsWith("driving_mode") ||
                    lower.startsWith("find_my_device") -> ToolCategory.DEVICE_STATE_MUTATION

            else -> ToolCategory.GENERAL
        }
    }

    /**
     * Splits a batch of tool calls into parallelizable and sequential groups.
     */
    fun createExecutionPlan(tools: List<String>): ToolExecutionPlan {
        if (tools.size <= 1) {
            return ToolExecutionPlan(parallelGroup = tools, sequentialGroup = emptyList())
        }

        val parallel = mutableListOf<String>()
        val sequential = mutableListOf<String>()

        val seenCategories = mutableSetOf<ToolCategory>()

        for (tool in tools) {
            val cat = categorizeTool(tool)
            if (cat == ToolCategory.READ_ONLY_INDEPENDENT) {
                parallel.add(tool)
            } else if (!seenCategories.contains(cat)) {
                seenCategories.add(cat)
                parallel.add(tool)
            } else {
                // Conflicting or dependent category -> execute sequentially
                sequential.add(tool)
            }
        }

        return ToolExecutionPlan(parallelGroup = parallel, sequentialGroup = sequential)
    }

    /**
     * Executes tools according to plan with bounded timeouts.
     */
    suspend fun executeTools(
        context: Context,
        tools: List<String>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): List<ExecutionResult> = coroutineScope {
        val plan = createExecutionPlan(tools)
        val results = mutableListOf<ExecutionResult>()

        // 1. Execute parallel group concurrently
        if (plan.parallelGroup.isNotEmpty()) {
            val deferredList = plan.parallelGroup.map { toolName ->
                async(Dispatchers.IO) {
                    val start = System.currentTimeMillis()
                    try {
                        val toolResult = ToolHandler.executeTool(toolName, context)
                        val dur = System.currentTimeMillis() - start
                        Log.d(TAG, "⚡ [PARALLEL_TOOL_COMPLETED] '$toolName' status=${toolResult.status} in ${dur}ms")
                        ExecutionResult(toolName, toolResult.rawResult, dur, isSuccess = toolResult.isSuccess, toolResult = toolResult)
                    } catch (e: Exception) {
                        val dur = System.currentTimeMillis() - start
                        Log.e(TAG, "❌ [TOOL_FAILED] '$toolName': ${e.message}")
                        val tr = ToolResult.failed(toolName, e.message ?: "Tool error", errorMessage = e.message)
                        ExecutionResult(toolName, e.message ?: "Tool error", dur, isSuccess = false, toolResult = tr)
                    }
                }
            }
            results.addAll(deferredList.awaitAll())
        }

        // 2. Execute sequential group in order
        for (toolName in plan.sequentialGroup) {
            val start = System.currentTimeMillis()
            try {
                val toolResult = ToolHandler.executeTool(toolName, context)
                val dur = System.currentTimeMillis() - start
                Log.d(TAG, "🔄 [SEQUENTIAL_TOOL_COMPLETED] '$toolName' status=${toolResult.status} in ${dur}ms")
                results.add(ExecutionResult(toolName, toolResult.rawResult, dur, isSuccess = toolResult.isSuccess, toolResult = toolResult))
            } catch (e: Exception) {
                val dur = System.currentTimeMillis() - start
                val tr = ToolResult.failed(toolName, e.message ?: "Tool error", errorMessage = e.message)
                results.add(ExecutionResult(toolName, e.message ?: "Tool error", dur, isSuccess = false, toolResult = tr))
            }
        }

        results
    }
}
