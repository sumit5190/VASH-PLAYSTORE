package com.max.assistant

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * ═══════════════════════════════════════════════════════════════════════
 * TASK ORCHESTRATOR — CORE INTELLIGENCE & TASK STATE MACHINE
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Governs the cognitive lifecycle of user requests in MAX:
 * USER COMMAND ➔ UNDERSTAND ➔ PLAN ➔ TOOL CALL ➔ WAIT FOR ACTUAL RESULT ➔ VERIFY ➔ RESPOND
 *
 * State Flow:
 * IDLE ➔ UNDERSTANDING ➔ PLANNING ➔ EXECUTING ➔ TOOL_RESULT_RECEIVED ➔ VERIFYING ➔ COMPLETED / PARTIALLY_COMPLETED / FAILED
 *
 * HARD RULE:
 * The tool result is the ONLY source of truth for tool execution.
 * MAX must NEVER claim that a tool/action succeeded before the actual tool result is available.
 */
enum class TaskState {
    IDLE,
    UNDERSTANDING,
    PLANNING,
    WAITING_FOR_REQUIRED_INPUT,
    EXECUTING,
    TOOL_RESULT_RECEIVED,
    RETRYING,
    VERIFYING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED
}

enum class RequestCategory {
    INFORMATIONAL,      // General Q&A, time, date, battery, calculations
    DEVICE_ACTION,      // Single device control (flashlight, volume, app launch, wifi)
    COMMUNICATION,      // Call, SMS, WhatsApp
    REALTIME_SEARCH,    // Search, weather, news, places, navigation
    MULTI_STEP_TASK,    // Chained workflow with dependencies
    PLANNING,           // Advisory / itinerary creation
    CASUAL_CHAT         // Small talk, greetings, personality
}

data class SubTask(
    val id: String = UUID.randomUUID().toString(),
    val description: String,
    val toolName: String? = null,
    var state: TaskState = TaskState.PLANNING,
    var result: ToolResult? = null,
    var error: String? = null,
    var retryCount: Int = 0
)

data class ActiveTask(
    val taskId: String = UUID.randomUUID().toString(),
    val userQuery: String,
    var category: RequestCategory = RequestCategory.DEVICE_ACTION,
    var state: TaskState = TaskState.UNDERSTANDING,
    var objective: String = userQuery,
    val subtasks: MutableList<SubTask> = mutableListOf(),
    var currentSubtaskIndex: Int = 0,
    val entities: MutableMap<String, String> = ConcurrentHashMap(),
    val constraints: MutableMap<String, String> = ConcurrentHashMap(),
    var lastToolExecuted: String? = null,
    var lastToolResult: String? = null,
    var lastStructuredResult: ToolResult? = null,
    val toolResults: MutableList<ToolResult> = mutableListOf(),
    var isVerified: Boolean = false,
    val startTimeMs: Long = System.currentTimeMillis(),
    var completedTimeMs: Long? = null
)

object TaskOrchestrator {
    private const val TAG = "TaskOrchestrator"
    private const val MAX_RETRIES_PER_SUBTASK = 2

    private val _currentTaskState = MutableStateFlow(TaskState.IDLE)
    val currentTaskState: StateFlow<TaskState> = _currentTaskState.asStateFlow()

    @Volatile
    var activeTask: ActiveTask? = null
        private set

    // Retained conversation context across turns
    private val persistentEntities = ConcurrentHashMap<String, String>()
    private val persistentConstraints = ConcurrentHashMap<String, String>()

    @Synchronized
    fun startTask(userQuery: String, category: RequestCategory = RequestCategory.DEVICE_ACTION): ActiveTask {
        val task = ActiveTask(
            userQuery = userQuery,
            category = category,
            state = TaskState.UNDERSTANDING,
            objective = userQuery
        )
        // Seed with persistent entities & constraints from previous turns
        task.entities.putAll(persistentEntities)
        task.constraints.putAll(persistentConstraints)

        activeTask = task
        _currentTaskState.value = TaskState.UNDERSTANDING
        Log.i(TAG, "🚀 [TASK_STARTED] id=${task.taskId} | category=$category | query='$userQuery'")
        return task
    }

    @Synchronized
    fun transitionState(newState: TaskState, reason: String = "") {
        val task = activeTask
        val oldState = _currentTaskState.value
        _currentTaskState.value = newState
        task?.state = newState
        Log.d(TAG, "🔀 [TASK_STATE] $oldState ➔ $newState | reason='$reason' | taskId=${task?.taskId ?: "none"}")
    }

    @Synchronized
    fun decomposeTask(objective: String, subtasks: List<SubTask>) {
        val task = activeTask ?: return
        task.objective = objective
        task.subtasks.clear()
        task.subtasks.addAll(subtasks)
        task.currentSubtaskIndex = 0
        task.category = if (subtasks.size > 1) RequestCategory.MULTI_STEP_TASK else task.category
        transitionState(TaskState.PLANNING, "Task decomposed into ${subtasks.size} subtasks")
    }

    @Synchronized
    fun recordToolStart(toolName: String) {
        val task = activeTask
        task?.lastToolExecuted = toolName
        task?.isVerified = false
        task?.state = TaskState.EXECUTING
        _currentTaskState.value = TaskState.EXECUTING

        val currentSub = getCurrentSubtask()
        if (currentSub != null) {
            currentSub.state = TaskState.EXECUTING
        }
        Log.i(TAG, "⚙️ [TOOL_DISPATCH] tool='$toolName' | taskId=${task?.taskId ?: "none"}")
    }

    @Synchronized
    fun recordToolResult(toolResult: ToolResult) {
        val task = activeTask
        val toolName = toolResult.toolName
        task?.lastToolExecuted = toolName
        task?.lastToolResult = toolResult.rawResult
        task?.lastStructuredResult = toolResult
        task?.toolResults?.add(toolResult)

        val currentSub = getCurrentSubtask()
        if (currentSub != null) {
            currentSub.result = toolResult
            currentSub.state = when (toolResult.status) {
                ToolStatus.SUCCESS -> TaskState.VERIFYING
                ToolStatus.PARTIAL -> TaskState.PARTIALLY_COMPLETED
                ToolStatus.FAILED, ToolStatus.TIMEOUT, ToolStatus.CANCELLED -> TaskState.FAILED
            }
            currentSub.error = toolResult.errorMessage
        }

        transitionState(TaskState.TOOL_RESULT_RECEIVED, "Tool returned status=${toolResult.status}: $toolName")

        when (toolResult.status) {
            ToolStatus.SUCCESS -> {
                task?.isVerified = toolResult.isVerified
                transitionState(TaskState.VERIFYING, "Tool execution returned success: $toolName")
            }
            ToolStatus.FAILED -> {
                if (canRetryCurrentSubtask()) {
                    currentSub?.retryCount = (currentSub?.retryCount ?: 0) + 1
                    transitionState(TaskState.RETRYING, "Retrying tool $toolName (attempt ${currentSub?.retryCount})")
                } else {
                    transitionState(TaskState.FAILED, "Tool failed: ${toolResult.errorMessage ?: toolResult.rawResult}")
                }
            }
            ToolStatus.PARTIAL -> {
                transitionState(TaskState.PARTIALLY_COMPLETED, "Tool returned partial: ${toolResult.userMessage ?: toolResult.rawResult}")
            }
            ToolStatus.TIMEOUT -> {
                transitionState(TaskState.FAILED, "Tool execution timed out: $toolName")
            }
            ToolStatus.CANCELLED -> {
                transitionState(TaskState.FAILED, "Tool execution cancelled by user: $toolName")
            }
        }
    }

    @Synchronized
    fun recordToolResult(toolName: String, rawResult: String, isSuccess: Boolean, errorMessage: String? = null) {
        val status = if (isSuccess) ToolStatus.SUCCESS else ToolStatus.FAILED
        val toolResult = ToolResult(
            toolName = toolName,
            status = status,
            rawResult = rawResult,
            userMessage = if (isSuccess) rawResult else null,
            errorMessage = errorMessage ?: if (!isSuccess) rawResult else null,
            isVerified = isSuccess
        )
        recordToolResult(toolResult)
    }

    @Synchronized
    fun canRetryCurrentSubtask(): Boolean {
        val sub = getCurrentSubtask() ?: return false
        return sub.retryCount < MAX_RETRIES_PER_SUBTASK
    }

    @Synchronized
    fun advanceSubtaskOrComplete(): Boolean {
        val task = activeTask ?: return false
        val currentSub = getCurrentSubtask()
        currentSub?.state = TaskState.COMPLETED

        if (task.currentSubtaskIndex + 1 < task.subtasks.size) {
            task.currentSubtaskIndex++
            transitionState(TaskState.EXECUTING, "Advancing to subtask ${task.currentSubtaskIndex + 1}/${task.subtasks.size}")
            return true // More subtasks remaining
        } else {
            markTaskCompleted("All subtasks completed successfully")
            return false // Task fully done
        }
    }

    @Synchronized
    fun completeCurrentSubtask(): Boolean = advanceSubtaskOrComplete()

    @Synchronized
    fun abortMultiStepOnFailure(failedTool: String, errorReason: String) {
        val task = activeTask ?: return
        val currentSub = getCurrentSubtask()
        currentSub?.state = TaskState.FAILED
        currentSub?.error = errorReason
        markTaskFailed("Multi-step aborted at '$failedTool': $errorReason")
    }

    @Synchronized
    fun markTaskCompleted(summary: String) {
        val task = activeTask
        task?.state = TaskState.COMPLETED
        task?.completedTimeMs = System.currentTimeMillis()
        _currentTaskState.value = TaskState.COMPLETED
        Log.i(TAG, "✅ [TASK_COMPLETED] taskId=${task?.taskId} | summary='$summary'")
    }

    @Synchronized
    fun markTaskPartiallyCompleted(summary: String) {
        val task = activeTask
        task?.state = TaskState.PARTIALLY_COMPLETED
        task?.completedTimeMs = System.currentTimeMillis()
        _currentTaskState.value = TaskState.PARTIALLY_COMPLETED
        Log.w(TAG, "⚠️ [TASK_PARTIAL] taskId=${task?.taskId} | summary='$summary'")
    }

    @Synchronized
    fun markTaskFailed(reason: String) {
        val task = activeTask
        task?.state = TaskState.FAILED
        task?.completedTimeMs = System.currentTimeMillis()
        _currentTaskState.value = TaskState.FAILED
        Log.e(TAG, "❌ [TASK_FAILED] taskId=${task?.taskId} | reason='$reason'")
    }

    /**
     * Final Safety Check:
     * Strictly verifies whether MAX is authorized to claim success.
     *
     * 1. Did the required tool actually execute?
     * 2. Did it return SUCCESS?
     * 3. Is the result available?
     * 4. If verification is required, was it verified?
     *
     * If ANY answer is NO -> returns FALSE.
     */
    fun canSpeakSuccess(): Boolean {
        val task = activeTask ?: return false

        // If tools were executed, verify authoritative result
        if (task.lastToolExecuted != null) {
            val result = task.lastStructuredResult ?: return false
            if (result.status != ToolStatus.SUCCESS) return false
            if (!task.isVerified && !result.isVerified) return false
            if (result.rawResult.isBlank()) return false
        }

        // State must be COMPLETED
        return task.state == TaskState.COMPLETED
    }

    @Synchronized
    fun recordEntity(key: String, value: String) {
        activeTask?.entities?.put(key, value)
        persistentEntities[key] = value
        Log.d(TAG, "🏷️ [ENTITY_RETAINED] $key = $value")
    }

    @Synchronized
    fun recordConstraint(key: String, value: String) {
        activeTask?.constraints?.put(key, value)
        persistentConstraints[key] = value
        Log.d(TAG, "🔒 [CONSTRAINT_RETAINED] $key = $value")
    }

    fun getEntity(key: String): String? = activeTask?.entities?.get(key) ?: persistentEntities[key]

    fun getConstraint(key: String): String? = activeTask?.constraints?.get(key) ?: persistentConstraints[key]

    fun getCurrentSubtask(): SubTask? {
        val task = activeTask ?: return null
        return if (task.currentSubtaskIndex in task.subtasks.indices) {
            task.subtasks[task.currentSubtaskIndex]
        } else null
    }

    @Synchronized
    fun clearActiveTask() {
        activeTask = null
        _currentTaskState.value = TaskState.IDLE
        Log.d(TAG, "🧹 [TASK_CLEARED]")
    }

    @Synchronized
    fun resetAll() {
        activeTask = null
        persistentEntities.clear()
        persistentConstraints.clear()
        _currentTaskState.value = TaskState.IDLE
        Log.d(TAG, "🔄 [TASK_ORCHESTRATOR_RESET]")
    }

    /**
     * Determines whether a tool is offline-capable.
     */
    fun isOfflineCapable(toolName: String): Boolean {
        val t = toolName.lowercase().trim().substringBefore(":")
        val offlineTools = setOf(
            "flashlight_on", "flashlight_off", "flashlight_toggle",
            "volume_up", "volume_down", "volume_max", "volume_mute", "volume_unmute", "silent_mode", "vibrate_mode", "normal_mode", "volume_set", "get_volume",
            "brightness_up", "brightness_down", "brightness_max", "brightness_min", "brightness_auto", "brightness_set", "get_brightness",
            "wifi_on", "wifi_off", "wifi_toggle", "data_on", "data_off", "data_toggle",
            "bluetooth_on", "bluetooth_off", "bluetooth_toggle",
            "hotspot_on", "hotspot_off", "hotspot_toggle",
            "airplane_on", "airplane_off", "airplane_toggle",
            "phone_off", "screen_off", "lock_screen", "power_menu",
            "get_time", "get_date", "get_day", "get_battery", "get_datetime",
            "open_app", "launch_app", "go_home",
            "call_accept", "call_reject", "call", "sms",
            "type", "paste", "clear_text", "scroll_down", "scroll_up", "scroll_bottom", "scroll_top", "next_reel", "previous_reel",
            "smart_scroll", "smart_scroll_stop",
            "save_memory", "clear_memories",
            "driving_mode_on", "driving_mode_off",
            "find_my_device_on", "find_my_device_off",
            "touch_guard_on", "touch_guard_off", "emergency_sos",
            "reminder", "set_reminder", "alarm", "set_alarm"
        )
        return offlineTools.contains(t)
    }

    /**
     * Recommends automated retry alternative if a tool fails with recoverable error.
     */
    fun suggestAlternativeTool(failedTool: String, error: String): String? {
        val t = failedTool.lowercase().trim()
        return when {
            t.startsWith("open_app:") -> {
                val app = t.substringAfter("open_app:").trim()
                when (app) {
                    "insta" -> "open_app:instagram"
                    "yt" -> "open_app:youtube"
                    "fb" -> "open_app:facebook"
                    "wa" -> "open_app:whatsapp"
                    "msg", "messages" -> "open_app:sms"
                    "music" -> "open_app:spotify"
                    else -> null
                }
            }
            t.startsWith("spotify_play:") && (error.contains("install nahi", ignoreCase = true) || error.contains("not found", ignoreCase = true)) -> {
                val query = t.substringAfter("spotify_play:").trim()
                "youtube:$query"
            }
            else -> null
        }
    }

    /**
     * Evaluates a typed structured intent and returns a declarative [TaskExecutionPlan].
     */
    fun processIntent(intent: UserIntent, context: android.content.Context? = null): TaskExecutionPlan {
        val resolved = ContextualIntentResolver.resolve(intent, context)

        if (resolved.requiresClarification || (resolved.confidenceLevel == ConfidenceLevel.LOW && !resolved.fallbackToGemini)) {
            val prompt = resolved.clarificationPrompt ?: "Aap kya karna chahte hain Boss?"
            return TaskExecutionPlan(
                actionType = ExecutionActionType.ASK_CLARIFICATION,
                spokenClarification = prompt,
                intent = resolved
            )
        }

        if (resolved.fallbackToGemini || resolved.type == IntentType.CONVERSATIONAL_QA) {
            return TaskExecutionPlan(
                actionType = ExecutionActionType.DELEGATE_TO_GEMINI,
                requiresCloudGemini = true,
                intent = resolved
            )
        }

        val target = resolved.matchedTarget
        if (target != null) {
            return TaskExecutionPlan(
                actionType = ExecutionActionType.EXECUTE_TOOL,
                toolTag = "[TOOL:$target]",
                cleanToolName = target,
                intent = resolved
            )
        }

        return TaskExecutionPlan(
            actionType = ExecutionActionType.DELEGATE_TO_GEMINI,
            requiresCloudGemini = true,
            intent = resolved
        )
    }
}

enum class ExecutionActionType {
    EXECUTE_TOOL,
    ASK_CLARIFICATION,
    DELEGATE_TO_GEMINI,
    IGNORE
}

data class TaskExecutionPlan(
    val actionType: ExecutionActionType,
    val toolTag: String? = null,
    val cleanToolName: String? = null,
    val spokenClarification: String? = null,
    val requiresCloudGemini: Boolean = false,
    val intent: UserIntent
)
