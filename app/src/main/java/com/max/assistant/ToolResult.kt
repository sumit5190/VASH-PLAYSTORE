package com.max.assistant

import org.json.JSONObject

/**
 * ═══════════════════════════════════════════════════════════════════════
 * TOOL RESULT — AUTHORITATIVE SOURCE OF TRUTH FOR TOOL EXECUTION
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Enforces the strict rule:
 * The tool result is the ONLY source of truth for tool execution.
 *
 * Statuses:
 * - SUCCESS: The action completed cleanly and verified on the device.
 * - FAILED: The action failed or could not be performed with actual reason.
 * - PARTIAL: Part of a multi-step task completed, but another part failed.
 * - TIMEOUT: Tool did not return within the allotted deadline.
 * - CANCELLED: Action was aborted by user cancellation.
 */
enum class ToolStatus {
    SUCCESS,
    FAILED,
    PARTIAL,
    TIMEOUT,
    CANCELLED
}

data class ToolResult(
    val toolName: String,
    val status: ToolStatus,
    val rawResult: String,
    val userMessage: String? = null,
    val errorMessage: String? = null,
    val isVerified: Boolean = false,
    val data: Map<String, Any?> = emptyMap(),
    val timestampMs: Long = System.currentTimeMillis()
) {
    val isSuccess: Boolean get() = status == ToolStatus.SUCCESS
    val isFailed: Boolean get() = status == ToolStatus.FAILED
    val isPartial: Boolean get() = status == ToolStatus.PARTIAL
    val isTimeout: Boolean get() = status == ToolStatus.TIMEOUT
    val isCancelled: Boolean get() = status == ToolStatus.CANCELLED

    companion object {
        fun success(
            toolName: String,
            rawResult: String,
            userMessage: String? = null,
            data: Map<String, Any?> = emptyMap(),
            isVerified: Boolean = true
        ): ToolResult = ToolResult(
            toolName = toolName,
            status = ToolStatus.SUCCESS,
            rawResult = rawResult,
            userMessage = userMessage ?: rawResult,
            isVerified = isVerified,
            data = data
        )

        fun failed(
            toolName: String,
            rawResult: String,
            errorMessage: String? = null
        ): ToolResult = ToolResult(
            toolName = toolName,
            status = ToolStatus.FAILED,
            rawResult = rawResult,
            userMessage = null,
            errorMessage = errorMessage ?: rawResult,
            isVerified = false
        )

        fun partial(
            toolName: String,
            rawResult: String,
            userMessage: String? = null,
            errorMessage: String? = null
        ): ToolResult = ToolResult(
            toolName = toolName,
            status = ToolStatus.PARTIAL,
            rawResult = rawResult,
            userMessage = userMessage,
            errorMessage = errorMessage,
            isVerified = false
        )

        fun timeout(
            toolName: String,
            rawResult: String = "Tool execution timed out."
        ): ToolResult = ToolResult(
            toolName = toolName,
            status = ToolStatus.TIMEOUT,
            rawResult = rawResult,
            errorMessage = "Response nahi mila, isliye main confirm nahi kar sakti ki task complete hua.",
            isVerified = false
        )

        fun cancelled(
            toolName: String,
            rawResult: String = "Tool execution cancelled by user."
        ): ToolResult = ToolResult(
            toolName = toolName,
            status = ToolStatus.CANCELLED,
            rawResult = rawResult,
            errorMessage = "Task cancel kar diya gaya.",
            isVerified = false
        )
    }
}
