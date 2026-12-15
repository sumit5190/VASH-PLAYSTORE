package com.max.assistant

import android.util.Log
import java.util.concurrent.ConcurrentHashMap

object TaskCancellationManager {
    private const val TAG = "TaskCancellation"
    
    @Volatile
    var activeTaskId: String? = null
        private set

    private val cancelledTaskIds = ConcurrentHashMap.newKeySet<String>()

    fun startNewTask(): String {
        val newId = java.util.UUID.randomUUID().toString()
        activeTaskId = newId
        Log.d(TAG, "REQUEST_RECEIVED | Tool Execution/Task started with ID: $newId")
        return newId
    }

    fun cancelActiveTask() {
        activeTaskId?.let { id ->
            cancelledTaskIds.add(id)
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Task $id has been cancelled")
        }
        activeTaskId = null
    }

    fun isCancelled(taskId: String?): Boolean {
        if (taskId == null || taskId.isEmpty()) return false
        val cancelled = cancelledTaskIds.contains(taskId)
        if (cancelled) {
            Log.d(TAG, "Check: Task $taskId is CANCELLED")
        }
        return cancelled
    }
    
    fun clear() {
        cancelledTaskIds.clear()
        activeTaskId = null
    }
}
