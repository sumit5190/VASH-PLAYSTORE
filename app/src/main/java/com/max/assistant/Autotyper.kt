package com.max.assistant

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*
import kotlin.text.iterator

/**
 * ═══════════════════════════════════════════════════════════════════════
 * AUTO TYPER - IMPROVED VERSION
 * ═══════════════════════════════════════════════════════════════════════
 *
 * FIXES:
 * ✅ Text shows properly while typing (not just last character)
 * ✅ Fallback to paste if character typing fails
 * ✅ Better error handling
 * ✅ Task cancellation checks to prevent orphaned typing tasks
 */
object AutoTyper {

    private const val TAG = "AutoTyper"

    /**
     * Type text in currently focused input field
     */
    fun typeText(
        context: Context,
        text: String,
        usePaste: Boolean = false,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "⌨️ Typing: '$text' | paste=$usePaste")
        val taskId = TaskCancellationManager.activeTaskId ?: ""

        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ Accessibility service not available")
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            onResult(false, "Accessibility service nahi chal rahi Boss!")
            return
        }

        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            try {
                if (TaskCancellationManager.isCancelled(taskId)) {
                    Log.d(TAG, "TOOL_EXECUTION_CANCELLED | AutoTyper task $taskId was cancelled, aborting.")
                    onResult(false, "Typing cancelled.")
                    return@launch
                }

                val root = service.rootInActiveWindow
                if (root == null) {
                    Log.e(TAG, "❌ No active window")
                    onResult(false, "Screen nahi mil rahi Boss!")
                    return@launch
                }

                // Find input field
                val inputField = findInputField(root)
                root.recycle()

                if (inputField == null) {
                    Log.w(TAG, "⚠️ No input field found")
                    onResult(false, "Input field nahi mila Boss! Pehle kisi text box pe tap karo.")
                    return@launch
                }

                if (TaskCancellationManager.isCancelled(taskId)) {
                    inputField.recycle()
                    Log.d(TAG, "TOOL_EXECUTION_CANCELLED | AutoTyper task $taskId was cancelled, aborting.")
                    onResult(false, "Typing cancelled.")
                    return@launch
                }

                Log.d(TAG, "✅ Input field found")

                // Focus if needed
                if (!inputField.isFocused) {
                    Log.d(TAG, "🎯 Focusing input field...")
                    inputField.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    delay(300)
                }

                if (TaskCancellationManager.isCancelled(taskId)) {
                    inputField.recycle()
                    Log.d(TAG, "TOOL_EXECUTION_CANCELLED | AutoTyper task $taskId was cancelled, aborting.")
                    onResult(false, "Typing cancelled.")
                    return@launch
                }

                // Type or paste
                val success = if (usePaste) {
                    // Direct paste (instant)
                    setTextDirectly(inputField, text)
                } else {
                    // Character by character (visible typing)
                    typeCharByChar(inputField, text, taskId)
                }

                inputField.recycle()

                if (success) {
                    Log.d(TAG, "✅ Text typed successfully")
                    onResult(true, "Type kar diya Boss!")
                } else {
                    Log.e(TAG, "❌ Typing failed or cancelled")
                    onResult(false, "Type karne mein problem hui Boss!")
                }

            } catch (e: Exception) {
                Log.e(TAG, "❌ Error: ${e.message}")
                onResult(false, "Type karne mein error aa gayi Boss!")
            }
        }
    }

    /**
     * Find input field (focused or first visible)
     */
    private fun findInputField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // Priority 1: Focused field
        val focused = findFocusedEditText(root)
        if (focused != null) {
            Log.d(TAG, "🎯 Found focused field")
            return focused
        }

        // Priority 2: First visible field
        val visible = findFirstEditableField(root)
        if (visible != null) {
            Log.d(TAG, "👀 Found visible field")
            return visible
        }

        return null
    }

    /**
     * Find focused EditText
     */
    private fun findFocusedEditText(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused && isEditableField(node)) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFocusedEditText(child)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    /**
     * Find first visible editable field
     */
    private fun findFirstEditableField(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (isEditableField(node) && node.isVisibleToUser) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstEditableField(child)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    /**
     * Check if node is editable field
     */
    private fun isEditableField(node: AccessibilityNodeInfo): Boolean {
        val className = node.className?.toString() ?: ""

        return (className.contains("EditText", ignoreCase = true) ||
                className.contains("TextInputEditText", ignoreCase = true) ||
                className.contains("AutoCompleteTextView", ignoreCase = true)) &&
                node.isEditable
    }

    /**
     * Type character by character (VISIBLE TYPING)
     */
    private suspend fun typeCharByChar(
        node: AccessibilityNodeInfo,
        text: String,
        taskId: String
    ): Boolean = withContext(Dispatchers.Main) {
        try {
            // Get existing text, ignoring placeholder/hint text (e.g. WhatsApp empty box reports "Message")
            val rawExisting = node.text?.toString()?.trim() ?: ""
            val hintMatches = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                (node.isShowingHintText ||
                    (!node.hintText.isNullOrBlank() && rawExisting.equals(node.hintText.toString().trim(), ignoreCase = true)))
            val commonPlaceholder = rawExisting.lowercase() in setOf(
                "message", "type a message", "send a message", "write a message",
                "search", "ask anything", "reply", "add a comment", "message..."
            )
            var currentText = if (hintMatches || commonPlaceholder) "" else (node.text?.toString() ?: "")
            Log.d(TAG, "📝 Starting text: '$currentText' (raw='$rawExisting', isHint=${hintMatches || commonPlaceholder})")

            // Type each character
            for (char in text) {
                if (TaskCancellationManager.isCancelled(taskId)) {
                    Log.d(TAG, "TOOL_EXECUTION_CANCELLED | AutoTyper character typing task $taskId cancelled.")
                    return@withContext false
                }

                currentText += char
                Log.d(TAG, "⌨️ Typing '$char' → Current: '$currentText'")

                val bundle = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        currentText
                    )
                }

                val success = node.performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                    bundle
                )

                if (!success) {
                    Log.w(TAG, "⚠️ Character typing failed at '$char' - falling back to paste")
                    return@withContext setTextDirectly(node, text)
                }

                delay(80) // Visible typing speed
            }

            Log.d(TAG, "✅ Typing complete: '$currentText'")
            true

        } catch (e: Exception) {
            Log.e(TAG, "❌ Typing error: ${e.message}")
            setTextDirectly(node, text)
        }
    }

    /**
     * Set text directly (instant)
     */
    private suspend fun setTextDirectly(
        node: AccessibilityNodeInfo,
        text: String
    ): Boolean = withContext(Dispatchers.Main) {
        try {
            Log.d(TAG, "⚡ Setting text directly: '$text'")

            val bundle = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    text
                )
            }

            val success = node.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT,
                bundle
            )

            if (success) {
                Log.d(TAG, "✅ Text set successfully")
                true
            } else {
                Log.w(TAG, "⚠️ Direct set failed - trying clipboard")
                tryClipboardPaste(node, text)
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Set text error: ${e.message}")
            false
        }
    }

    /**
     * Try clipboard paste (last resort)
     */
    private fun tryClipboardPaste(
        node: AccessibilityNodeInfo,
        text: String
    ): Boolean {
        return try {
            Log.d(TAG, "📋 Trying clipboard paste...")
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Clipboard paste error: ${e.message}")
            false
        }
    }

    /**
     * Clear focused input field
     */
    fun clearTextField(onResult: (Boolean) -> Unit) {
        Log.d(TAG, "🗑️ Clearing text field")
        val taskId = TaskCancellationManager.activeTaskId ?: ""

        val service = MJAccessibilityService.instance
        if (service == null) {
            onResult(false)
            return
        }

        CoroutineScope(Dispatchers.Main).launch {
            if (TaskCancellationManager.isCancelled(taskId)) {
                Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Clear text field task $taskId cancelled.")
                onResult(false)
                return@launch
            }

            val root = service.rootInActiveWindow
            if (root == null) {
                onResult(false)
                return@launch
            }

            val inputField = findInputField(root)
            root.recycle()

            if (inputField == null) {
                onResult(false)
                return@launch
            }

            if (TaskCancellationManager.isCancelled(taskId)) {
                inputField.recycle()
                Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Clear text field task $taskId cancelled.")
                onResult(false)
                return@launch
            }

            // Clear text
            val bundle = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    ""
                )
            }

            val success = inputField.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT,
                bundle
            )

            inputField.recycle()
            onResult(success)
        }
    }
}