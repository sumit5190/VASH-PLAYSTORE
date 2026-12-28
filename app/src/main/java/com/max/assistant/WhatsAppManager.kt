package com.max.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * ═══════════════════════════════════════════════════════════════════════
 * WHATSAPP MANAGER - ACCESSIBILITY DRIVEN (NO CONTACTS PERMISSION VERSION)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Direct Accessibility UI Interaction:
 * ✅ Launch WhatsApp
 * ✅ Find search icon & click
 * ✅ Type contact name in search field
 * ✅ Select first search result
 * ✅ Type message in chat input & Click send
 * ✅ Go back to main screen when done
 * ✅ Task cancellation checks to abort mid-operation
 */
object WhatsAppManager {

    private const val TAG = "WhatsAppManager"
    private const val WHATSAPP_PKG = "com.whatsapp"
    private const val WHATSAPP_BUSINESS_PKG = "com.whatsapp.w4b"

    private const val POLL_INTERVAL_MS = 200L
    private const val MAX_POLL_TIME_MS = 15_000L
    private const val MAX_POLL_ATTEMPTS = (MAX_POLL_TIME_MS / POLL_INTERVAL_MS).toInt()

    // Stabilization delay - nodes visible hone ke baad wait
    private const val STABILIZATION_DELAY_MS = 2500L

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentSessionId: String? = null
    @Volatile
    private var isSendingInProgress = false
    fun isBusy(): Boolean = isSendingInProgress
    @Volatile
    private var activeTaskId: String? = null
    @Volatile
    private var activeCallback: ((WhatsAppResult) -> Unit)? = null
    @Volatile
    private var activeStatusCallback: ((Boolean, String) -> Unit)? = null
    @Volatile
    private var lastSentSignature: String = ""
    @Volatile
    private var lastSentTimestampMs: Long = 0L

    sealed class WhatsAppResult {
        data class Success(val name: String) : WhatsAppResult()
        data class MultipleContacts(val contacts: List<ContactManager.Contact>) : WhatsAppResult()
        data class NotFound(val query: String) : WhatsAppResult()
        data class Error(val reason: String) : WhatsAppResult()
    }

    private fun cleanupSession() {
        isSendingInProgress = false
        currentSessionId = null
        activeTaskId = null
        activeCallback = null
        activeStatusCallback = null
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun isPackageMatching(pkg: String, isBusiness: Boolean): Boolean {
        return if (isBusiness) {
            pkg.contains("whatsapp.w4b") || pkg == WHATSAPP_BUSINESS_PKG
        } else {
            pkg == WHATSAPP_PKG || (pkg.contains("whatsapp") && !pkg.contains("w4b"))
        }
    }

    fun sendMessage(
        context: Context,
        contactName: String,
        message: String,
        taskId: String,
        isBusiness: Boolean = false,
        onResult: (WhatsAppResult) -> Unit
    ) {
        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"
        val pkgName = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG

        val cleanContact = contactName.trim()
        val cleanMessage = message.trim()

        if (MJAccessibilityService.instance == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            onResult(WhatsAppResult.Error("Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke Settings se Vash AI Voice Assistant ON kar dein."))
            return
        }

        Log.d(TAG, "📱 sendMessage: app='$appName', contact='$cleanContact', message='$cleanMessage', taskId='$taskId'")

        val signature = "${pkgName}|${cleanContact.lowercase()}|${cleanMessage}"
        val now = System.currentTimeMillis()
        if (signature == lastSentSignature && (now - lastSentTimestampMs) < 5_000L) {
            Log.w(TAG, "⚠️ Duplicate WhatsApp sendMessage ignored within 5s: $signature")
            onResult(WhatsAppResult.Success(cleanContact))
            return
        }
        lastSentSignature = signature
        lastSentTimestampMs = now

        // Stop any previous running automation and clear Handler
        cleanupSession()

        val newSessionId = java.util.UUID.randomUUID().toString()
        currentSessionId = newSessionId
        isSendingInProgress = true
        activeTaskId = taskId
        activeCallback = onResult
        activeStatusCallback = null

        val intent = context.packageManager.getLaunchIntentForPackage(pkgName)
        if (intent == null) {
            cleanupSession()
            onResult(WhatsAppResult.Error("$appName application install nahi hai."))
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            Log.d(TAG, "✅ $appName launched for in-app search")
            
            mainHandler.postDelayed({
                if (currentSessionId == newSessionId && isSendingInProgress) {
                    startDirectSearchAndSend(cleanContact, cleanMessage, attemptCount = 0, isBusiness = isBusiness, sessionId = newSessionId)
                }
            }, 800)
        } catch (e: Exception) {
            Log.e(TAG, "❌ $appName open failed: ${e.message}")
            cleanupSession()
            onResult(WhatsAppResult.Error("$appName launch failed."))
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PHONE NUMBER → E164 (International-safe)
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Converts any saved phone number to E164 format for WhatsApp API.
     */
    private fun normalizeToE164(raw: String): String {
        val clean = raw.replace(Regex("[^\\d+]"), "").let {
            if (it.startsWith("+")) "+" + it.replace("+", "") else it.replace("+", "")
        }

        val e164 = when {
            clean.startsWith("+")  -> clean                        // Already E164 (international)
            clean.startsWith("00") -> "+${clean.substring(2)}"    // 00XX... international dialing
            clean.startsWith("0")  -> "+91${clean.substring(1)}" // Indian STD 0xx-xxxxxxx
            clean.length == 10     -> "+91$clean"                 // Indian 10-digit mobile
            clean.length > 10      -> "+$clean"                   // Already has country code digits
            else                   -> "+$clean"                   // Fallback
        }

        Log.d(TAG, "📞 Number normalized: '$raw' → '$e164'")
        return e164
    }

    fun sendMessageToNumber(
        context: Context,
        name: String,
        number: String,
        message: String,
        taskId: String,
        isBusiness: Boolean = false,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "📱 sendMessageToNumber: $name ($number), isBusiness=$isBusiness")
        activeTaskId = taskId
        activeStatusCallback = onResult
        activeCallback = null
        openChatWithMessage(context, number, message, isBusiness = isBusiness)
    }

    fun voiceCall(
        context: Context,
        contactName: String,
        taskId: String,
        onResult: (WhatsAppResult) -> Unit
    ) {
        Log.d(TAG, "📞 voiceCall directly via WhatsApp search: contact='$contactName'")
        activeTaskId = taskId
        activeCallback = onResult
        activeStatusCallback = null
        launchWhatsAppAndSearchCall(context, contactName, isVideo = false)
    }

    fun voiceCallToNumber(
        context: Context,
        number: String,
        taskId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        activeTaskId = taskId
        activeStatusCallback = onResult
        activeCallback = null
        makeWhatsAppCall(context, number, false)
    }

    fun videoCall(
        context: Context,
        contactName: String,
        taskId: String,
        onResult: (WhatsAppResult) -> Unit
    ) {
        Log.d(TAG, "📹 videoCall directly via WhatsApp search: contact='$contactName'")
        activeTaskId = taskId
        activeCallback = onResult
        activeStatusCallback = null
        launchWhatsAppAndSearchCall(context, contactName, isVideo = true)
    }

    fun videoCallToNumber(
        context: Context,
        number: String,
        taskId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        activeTaskId = taskId
        activeStatusCallback = onResult
        activeCallback = null
        makeWhatsAppCall(context, number, true)
    }

    private fun launchWhatsAppAndSearchCall(context: Context, contactName: String, isVideo: Boolean) {
        if (MJAccessibilityService.instance == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            injectReminder("Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke Settings se Vash AI Voice Assistant ON kar dein.")
            return
        }
        val intent = context.packageManager.getLaunchIntentForPackage(WHATSAPP_PKG)
        if (intent == null) {
            injectReminder("WhatsApp application install nahi hai.")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            Log.d(TAG, "✅ WhatsApp launched for direct call search")
            
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchForCall(contactName, isVideo, attemptCount = 0)
            }, 1000)
        } catch (e: Exception) {
            Log.e(TAG, "❌ WhatsApp open failed: ${e.message}")
            injectReminder("WhatsApp launch failed.")
        }
    }

    private fun makeWhatsAppCall(context: Context, number: String, isVideo: Boolean) {
        val e164 = normalizeToE164(number)
        val callType = if (isVideo) "video" else "voice"
        Log.d(TAG, "📞 WhatsApp $callType call → $e164")

        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://api.whatsapp.com/send?phone=$e164")
            setPackage(WHATSAPP_PKG)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
            Log.d(TAG, "✅ WhatsApp intent sent")
            startSmartCallPolling(isVideo = isVideo, attemptCount = 0, firstDetection = true)
        } catch (e: Exception) {
            Log.e(TAG, "❌ WhatsApp open failed: ${e.message}")
            injectReminder("WhatsApp open fail ho gaya.")
        }
    }

    private fun openChatWithMessage(context: Context, number: String, message: String, isBusiness: Boolean = false) {
        val pkgName = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"
        val e164 = normalizeToE164(number)
        val encodedMsg = Uri.encode(message)
        val url = "https://api.whatsapp.com/send?phone=$e164&text=$encodedMsg"

        Log.d(TAG, "🔗 Opening $appName: $url")

        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse(url)
            setPackage(pkgName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
            Log.d(TAG, "✅ $appName intent sent")
            startSmartMessagePolling(attemptCount = 0, firstDetection = true)
        } catch (e: Exception) {
            Log.e(TAG, "❌ $appName open failed: ${e.message}")
            injectReminder("$appName open fail ho gaya.")
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // SMART POLLING FOR CALLS - WITH STABILIZATION
    // ═══════════════════════════════════════════════════════════════════════

    private fun startSmartCallPolling(isVideo: Boolean, attemptCount: Int, firstDetection: Boolean) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp call task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ AccessibilityService not available")
            return
        }

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: Call button not found on screen")
            injectReminder("Boss, call button nahi mil pa raha hai screen par.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartCallPolling(isVideo, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("whatsapp")) {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartCallPolling(isVideo, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val callNode = findCallButton(root, isVideo)
        if (callNode != null) {
            if (firstDetection) {
                Log.d(TAG, "✅ Call button detected! Stabilizing for ${STABILIZATION_DELAY_MS}ms...")
                callNode.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartCallPolling(isVideo, 0, firstDetection = false)
                }, STABILIZATION_DELAY_MS)
            } else {
                Log.d(TAG, "✅ Clicking call button (isVideo=$isVideo)")
                val clicked = callNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                callNode.recycle()
                root.recycle()

                if (clicked) {
                    val callTypeStr = if (isVideo) "video call" else "voice call"
                    Log.d(TAG, "🎉 WhatsApp $callTypeStr initiated successfully!")
                    injectSuccess("WhatsApp $callTypeStr mila kar call kar rahi hoon Boss!")

                    Handler(Looper.getMainLooper()).postDelayed({
                        confirmCallIfPrompted()
                    }, 800)
                } else {
                    Log.e(TAG, "❌ Failed to click call button")
                    Handler(Looper.getMainLooper()).postDelayed({
                        startSmartCallPolling(isVideo, attemptCount + 1, firstDetection = false)
                    }, POLL_INTERVAL_MS)
                }
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartCallPolling(isVideo, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun findCallButton(root: AccessibilityNodeInfo, isVideo: Boolean): AccessibilityNodeInfo? {
        val targets = if (isVideo) {
            listOf("video call", "वीडियो कॉल", "new video call")
        } else {
            listOf("voice call", "audio call", "वॉयस कॉल", "new voice call", "call")
        }
        val excludes = if (isVideo) {
            listOf("voice", "audio", "वॉयस", "group")
        } else {
            listOf("video", "वीडियो", "group")
        }

        val ids = if (isVideo) {
            listOf(
                "com.whatsapp:id/video_call_btn",
                "com.whatsapp:id/menuitem_video_call",
                "com.whatsapp:id/video_call",
                "com.whatsapp:id/call_video",
                "com.whatsapp.w4b:id/video_call_btn",
                "com.whatsapp.w4b:id/menuitem_video_call"
            )
        } else {
            listOf(
                "com.whatsapp:id/voice_call_btn",
                "com.whatsapp:id/menuitem_voice_call",
                "com.whatsapp:id/menuitem_audio_call",
                "com.whatsapp:id/audio_call_btn",
                "com.whatsapp:id/voice_call",
                "com.whatsapp:id/call_voice",
                "com.whatsapp.w4b:id/voice_call_btn",
                "com.whatsapp.w4b:id/menuitem_voice_call",
                "com.whatsapp.w4b:id/menuitem_audio_call"
            )
        }

        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { node ->
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                node.isClickable && node.isEnabled && excludes.none { desc.contains(it) }
            }
            if (found != null) {
                results.forEach { if (it != found) it.recycle() }
                return found
            }
            results.forEach { it.recycle() }
        }

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectImageButtons(root, candidates)

        // Pass 1: exact high-confidence match (Voice call / Video call) excluding the opposite type
        for (btn in candidates) {
            val desc = btn.contentDescription?.toString()?.lowercase()?.trim() ?: ""
            val resId = btn.viewIdResourceName?.lowercase() ?: ""
            if (excludes.any { desc.contains(it) || resId.contains(it) }) continue
            val isExactVoice = !isVideo && (desc.contains("voice call") || desc.contains("audio call") || desc.contains("वॉयस कॉल"))
            val isExactVideo = isVideo && (desc.contains("video call") || desc.contains("वीडियो कॉल"))
            if (isExactVoice || isExactVideo) {
                candidates.filter { it != btn }.forEach { it.recycle() }
                return btn
            }
        }

        // Pass 2: generic match while strictly excluding the opposite call type
        for (btn in candidates) {
            val desc = btn.contentDescription?.toString()?.lowercase()?.trim() ?: ""
            val resId = btn.viewIdResourceName?.lowercase() ?: ""
            if (excludes.any { desc.contains(it) || resId.contains(it) }) continue
            if (targets.any { desc.contains(it) }) {
                candidates.filter { it != btn }.forEach { it.recycle() }
                return btn
            }
        }
        candidates.forEach { it.recycle() }

        return null
    }

    // ═══════════════════════════════════════════════════════════════════════
    // SMART POLLING FOR MESSAGES - WITH STABILIZATION
    // ═══════════════════════════════════════════════════════════════════════

    private fun startSmartMessagePolling(attemptCount: Int, firstDetection: Boolean) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp send task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ AccessibilityService not available")
            return
        }

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: Send button not found on screen")
            injectReminder("Boss, WhatsApp send button nahi mil pa raha hai.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartMessagePolling(attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("whatsapp")) {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartMessagePolling(attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val sendNode = findSendButton(root)
        if (sendNode != null) {
            if (firstDetection) {
                Log.d(TAG, "✅ Send button detected! Stabilizing for ${STABILIZATION_DELAY_MS}ms...")
                sendNode.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartMessagePolling(0, firstDetection = false)
                }, STABILIZATION_DELAY_MS)
            } else {
                Log.d(TAG, "✅ Clicking WhatsApp Send button...")
                val clicked = sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                sendNode.recycle()
                root.recycle()

                if (clicked) {
                    Log.d(TAG, "🎉 WhatsApp message sent successfully via deep link!")
                    injectSuccess("WhatsApp message send kar diya Boss!")

                    Handler(Looper.getMainLooper()).postDelayed({
                        val serviceInstance = MJAccessibilityService.instance
                        if (serviceInstance != null) {
                            Log.d(TAG, "⬅️ Performing back action 1")
                            serviceInstance.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                            
                            Handler(Looper.getMainLooper()).postDelayed({
                                Log.d(TAG, "      Performing back action 2")
                                MJAccessibilityService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                            }, 800)
                        }
                    }, 1000)
                } else {
                    Log.e(TAG, "❌ Failed to click send button")
                    Handler(Looper.getMainLooper()).postDelayed({
                        startSmartMessagePolling(attemptCount + 1, firstDetection = false)
                    }, POLL_INTERVAL_MS)
                }
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartMessagePolling(attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun findSendButton(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG): AccessibilityNodeInfo? {
        val targets = listOf("Send", "send", "भेजें", "Send message", "Send Message", "Enviar")
        val ids = listOf(
            "$pkg:id/send",
            "$pkg:id/send_btn",
            "$pkg:id/send_button",
            "$pkg:id/message_send_button",
            "com.whatsapp:id/send",
            "com.whatsapp:id/send_btn",
            "com.whatsapp:id/send_button",
            "com.whatsapp:id/message_send_button",
            "com.whatsapp.w4b:id/send",
            "com.whatsapp.w4b:id/send_btn",
            "com.whatsapp.w4b:id/send_button",
            "com.whatsapp.w4b:id/message_send_button"
        ).distinct()

        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { it.isEnabled && (it.isClickable || it.actionList.any { a -> a.id == AccessibilityNodeInfo.ACTION_CLICK } || it.parent?.isClickable == true) }
                ?: results.firstOrNull { it.isEnabled }
            if (found != null) {
                results.forEach { if (it != found) it.recycle() }
                return found
            }
            results.forEach { it.recycle() }
        }

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectImageButtons(root, candidates)

        for (btn in candidates) {
            val desc = btn.contentDescription?.toString() ?: ""
            val text = btn.text?.toString() ?: ""
            if (targets.any { desc.contains(it, ignoreCase = true) || text.contains(it, ignoreCase = true) }) {
                candidates.filter { it != btn }.forEach { it.recycle() }
                return btn
            }
        }
        candidates.forEach { it.recycle() }

        return null
    }

    private fun collectImageButtons(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        val className = node.className?.toString() ?: ""
        if (className.contains("ImageButton") || className.contains("ImageView")) {
            if (node.isClickable && node.isVisibleToUser && node.isEnabled) {
                list.add(AccessibilityNodeInfo.obtain(node))
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectImageButtons(child, list)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DIRECT SEARCH AND SEND WORKFLOW (BYPASS CONTACTS PROVIDER)
    // ═══════════════════════════════════════════════════════════════════════

    private fun startDirectSearchAndSend(
        contactName: String,
        message: String,
        attemptCount: Int,
        isBusiness: Boolean,
        sessionId: String
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) {
            Log.d(TAG, "Operation cancelled or obsolete session: $sessionId")
            return
        }
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp direct search send task cancelled.")
            cleanupSession()
            return
        }

        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ AccessibilityService not available")
            return
        }

        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: $appName main screen not ready")
            injectReminder("Boss, $appName open karne mein dikkat aa rahi hai.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchAndSend(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!isPackageMatching(pkg, isBusiness)) {
            root.recycle()
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchAndSend(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
            return
        }

        val targetPkg = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG

        // 1. Check if a chat is ALREADY open
        val existingChatField = findChatInputField(root, targetPkg)
        if (existingChatField != null) {
            existingChatField.recycle()
            if (contactName.isBlank()) {
                Log.d(TAG, "💬 Chat screen is already active and no contact specified! Typing message directly...")
                root.recycle()
                startDirectChatInput(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                return
            } else {
                // User named a specific contact: go back to chat list so we search for that exact contact!
                Log.d(TAG, "⬅️ Another chat is open; pressing Back to search for '$contactName'...")
                root.recycle()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSearchAndSend(contactName, message, attemptCount + 1, isBusiness, sessionId)
                    }
                }, 500)
                return
            }
        }

        // If no contact name was specified (e.g. user just said "WhatsApp message bhejo ...")
        if (contactName.isBlank()) {
            val topChat = findSearchResultNode(root, targetPkg)
            if (topChat != null) {
                Log.d(TAG, "💬 No contact name specified, clicking top chat...")
                val clicked = performClickSafely(topChat)
                topChat.recycle()
                root.recycle()
                if (clicked) {
                    mainHandler.postDelayed({
                        if (currentSessionId == sessionId && isSendingInProgress) {
                            startDirectChatInput("", message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                        }
                    }, 800)
                }
                return
            }
        }

        // 2. Check if search button exists on the main screen
        val searchButton = findSearchButton(root, targetPkg)
        if (searchButton != null) {
            Log.d(TAG, "🔍 Search button found! Clicking it...")
            val clicked = performClickSafely(searchButton)
            searchButton.recycle()
            root.recycle()
            
            if (clicked) {
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSearchField(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                    }
                }, 600)
            } else {
                Log.e(TAG, "❌ Failed to click search button")
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSearchAndSend(contactName, message, attemptCount + 1, isBusiness, sessionId)
                    }
                }, POLL_INTERVAL_MS)
            }
        } else {
            // Check if search field is already open
            val searchField = findSearchField(root, targetPkg)
            if (searchField != null) {
                Log.d(TAG, "🔍 Search field already active! Proceeding to type name...")
                searchField.recycle()
                root.recycle()
                startDirectSearchField(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                return
            }
            root.recycle()
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchAndSend(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectSearchField(
        contactName: String,
        message: String,
        attemptCount: Int,
        isBusiness: Boolean,
        sessionId: String
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp direct search field task cancelled.")
            cleanupSession()
            return
        }

        val service = MJAccessibilityService.instance ?: return
        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: $appName search input field not found")
            injectReminder("Boss, $appName search field nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchField(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
            return
        }

        val targetPkg = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val searchField = findSearchField(root, targetPkg)
        if (searchField != null) {
            val currentQuery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && searchField.isShowingHintText) {
                ""
            } else {
                searchField.text?.toString() ?: ""
            }
            val typed = if (currentQuery.trim().equals(contactName.trim(), ignoreCase = true)) {
                Log.d(TAG, "✏️ Search field already has '$contactName', skipping re-type")
                true
            } else {
                Log.d(TAG, "✏️ Search field found! Typing contact name: $contactName")
                setNodeText(searchField, contactName)
            }
            searchField.recycle()
            root.recycle()

            if (typed) {
                Log.d(TAG, "Contact name typed. Waiting for search results to load...")
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSearchResultClick(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                    }
                }, 1200)
            } else {
                Log.e(TAG, "❌ Failed to set text on search field")
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSearchField(contactName, message, attemptCount + 1, isBusiness, sessionId)
                    }
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchField(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectSearchResultClick(
        contactName: String,
        message: String,
        attemptCount: Int,
        isBusiness: Boolean,
        sessionId: String
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp search result click task cancelled.")
            cleanupSession()
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: WhatsApp search results not found for $contactName")
            injectReminder("Boss, '$contactName' search mein nahi mila.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchResultClick(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
            return
        }

        val targetPkg = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG

        // Check if chat is ALREADY open
        val chatCheck = findChatInputField(root, targetPkg)
        if (chatCheck != null) {
            chatCheck.recycle()
            root.recycle()
            startDirectChatInput(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
            return
        }

        val resultNode = findSearchResultNode(root, targetPkg, contactName)
        if (resultNode != null) {
            Log.d(TAG, "👤 Search result found for '$contactName'! Clicking it...")
            val clicked = performClickSafely(resultNode)
            resultNode.recycle()
            root.recycle()

            if (clicked) {
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectChatInput(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                    }
                }, 800)
            } else {
                Log.e(TAG, "❌ Failed to click search result")
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSearchResultClick(contactName, message, attemptCount + 1, isBusiness, sessionId)
                    }
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSearchResultClick(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectChatInput(
        contactName: String,
        message: String,
        attemptCount: Int,
        isBusiness: Boolean,
        sessionId: String
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp direct chat input task cancelled.")
            cleanupSession()
            return
        }

        val service = MJAccessibilityService.instance ?: return
        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: $appName chat input field not found")
            injectReminder("Boss, chat message box nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectChatInput(contactName, message, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
            return
        }

        val targetPkg = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val chatField = findChatInputField(root, targetPkg)
        if (chatField != null) {
            val existingMsg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && chatField.isShowingHintText) {
                ""
            } else {
                chatField.text?.toString() ?: ""
            }
            val typed = if (existingMsg.trim() == message.trim()) {
                Log.d(TAG, "✏️ Chat input already contains message, skipping duplicate type")
                true
            } else {
                Log.d(TAG, "✏️ Real chat message input field found! Typing message: '$message'")
                setNodeText(chatField, message)
            }
            chatField.recycle()
            root.recycle()

            if (typed) {
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSendClick(contactName, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                    }
                }, 400)
            } else {
                Log.e(TAG, "❌ Failed to set text on chat input field")
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectChatInput(contactName, message, attemptCount + 1, isBusiness, sessionId)
                    }
                }, POLL_INTERVAL_MS)
            }
        } else {
            // Check if profile dialog or popup opened by accident: click its Message button to enter chat
            val profileMessageBtn = findProfileDialogMessageButton(root, targetPkg)
            if (profileMessageBtn != null) {
                Log.d(TAG, "Profile dialog detected! Clicking Message button to enter chat...")
                val clicked = performClickSafely(profileMessageBtn)
                profileMessageBtn.recycle()
                root.recycle()
                if (clicked) {
                    mainHandler.postDelayed({
                        if (currentSessionId == sessionId && isSendingInProgress) {
                            startDirectChatInput(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                        }
                    }, 500)
                    return
                }
            }

            root.recycle()
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    // Retry clicking search result only if chat hasn't opened after 12 attempts (2.4 seconds)
                    if (attemptCount == 12) {
                        Log.d(TAG, "Chat not yet open after 2.4s, retrying search result click...")
                        startDirectSearchResultClick(contactName, message, attemptCount = 0, isBusiness = isBusiness, sessionId = sessionId)
                    } else {
                        startDirectChatInput(contactName, message, attemptCount + 1, isBusiness, sessionId)
                    }
                }
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectSendClick(
        contactName: String,
        attemptCount: Int,
        isBusiness: Boolean,
        sessionId: String
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp send button click task cancelled.")
            cleanupSession()
            return
        }

        val service = MJAccessibilityService.instance ?: return
        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: $appName send button not found")
            injectReminder("Boss, message send button nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSendClick(contactName, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
            return
        }

        val targetPkg = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val sendButton = findSendButton(root, targetPkg)
        if (sendButton != null) {
            Log.d(TAG, "📤 Send button found! Clicking it...")
            val clicked = performClickSafely(sendButton)
            sendButton.recycle()
            root.recycle()

            if (clicked) {
                Log.d(TAG, "🎉 $appName message sent successfully!")

                // 🛑 CRITICAL: Stop sending flow immediately & purge pending handlers so NO further actions execute!
                isSendingInProgress = false
                currentSessionId = null
                mainHandler.removeCallbacksAndMessages(null)

                injectSuccess(contactName)

                // Only go back to WhatsApp chat list when we searched for a specific contact.
                // If user sent into the already-open chat (contactName blank), stay on the chat screen!
                if (contactName.isNotBlank()) {
                    mainHandler.postDelayed({
                        navigateBackToChatList(isBusiness, step = 0)
                    }, 600)
                }
            } else {
                Log.e(TAG, "❌ Failed to click send button")
                mainHandler.postDelayed({
                    if (currentSessionId == sessionId && isSendingInProgress) {
                        startDirectSendClick(contactName, attemptCount + 1, isBusiness, sessionId)
                    }
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && isSendingInProgress) {
                    startDirectSendClick(contactName, attemptCount + 1, isBusiness, sessionId)
                }
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectSearchForCall(contactName: String, isVideo: Boolean, attemptCount: Int) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp direct search call task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ AccessibilityService not available")
            return
        }

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: WhatsApp main screen not ready")
            injectReminder("Boss, WhatsApp open karne mein dikkat aa rahi hai.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchForCall(contactName, isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("whatsapp")) {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchForCall(contactName, isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }

        val searchButton = findSearchButton(root)
        if (searchButton != null) {
            Log.d(TAG, "🔍 Call Search button found! Clicking it...")
            val clicked = searchButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            searchButton.recycle()
            root.recycle()
            
            if (clicked) {
                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectSearchFieldForCall(contactName, isVideo, attemptCount = 0)
                }, 500)
            } else {
                Log.e(TAG, "❌ Failed to click search button for call")
                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectSearchForCall(contactName, isVideo, attemptCount + 1)
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchForCall(contactName, isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectSearchFieldForCall(contactName: String, isVideo: Boolean, attemptCount: Int) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp direct search field call task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: WhatsApp search input field not found")
            injectReminder("Boss, WhatsApp search field nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchFieldForCall(contactName, isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }

        val searchField = findSearchField(root)
        if (searchField != null) {
            Log.d(TAG, "✏️ Search field found for call! Typing name: $contactName")
            val typed = setNodeText(searchField, contactName)
            searchField.recycle()
            root.recycle()

            if (typed) {
                Log.d(TAG, "      Name typed successfully for call. Waiting for search results...")
                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectSearchResultClickForCall(isVideo, attemptCount = 0)
                }, 2000)
            } else {
                Log.e(TAG, "❌ Failed to set text on search field for call")
                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectSearchFieldForCall(contactName, isVideo, attemptCount + 1)
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchFieldForCall(contactName, isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectSearchResultClickForCall(isVideo: Boolean, attemptCount: Int) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp search result click call task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: WhatsApp call search results not found")
            injectReminder("Boss, search kiya hua chat nahi mila.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchResultClickForCall(isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }

        val firstResult = findFirstSearchResult(root)
        if (firstResult != null) {
            Log.d(TAG, "👤 First search result found for call! Clicking it...")
            val clicked = firstResult.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            firstResult.recycle()
            root.recycle()

            if (clicked) {
                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectClickCallButton(isVideo, attemptCount = 0, firstDetection = true)
                }, 1200)
            } else {
                Log.e(TAG, "❌ Failed to click search result for call")
                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectSearchResultClickForCall(isVideo, attemptCount + 1)
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectSearchResultClickForCall(isVideo, attemptCount + 1)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startDirectClickCallButton(isVideo: Boolean, attemptCount: Int, firstDetection: Boolean) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | WhatsApp click call button task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: WhatsApp call button not found in chat")
            injectReminder("Boss, WhatsApp call button nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectClickCallButton(isVideo, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val callNode = findCallButton(root, isVideo)
        if (callNode != null) {
            if (firstDetection) {
                Log.d(TAG, "✅ Call button detected in chat! Stabilizing for ${STABILIZATION_DELAY_MS}ms...")
                callNode.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startDirectClickCallButton(isVideo, 0, firstDetection = false)
                }, STABILIZATION_DELAY_MS)
            } else {
                Log.d(TAG, "✅ Clicking call button in chat (isVideo=$isVideo)")
                val clicked = callNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                callNode.recycle()
                root.recycle()

                if (clicked) {
                    val callTypeStr = if (isVideo) "video call" else "voice call"
                    Log.d(TAG, "🎉 WhatsApp $callTypeStr initiated successfully via direct search!")
                    injectSuccess("WhatsApp $callTypeStr mila kar call kar rahi hoon Boss!")

                    Handler(Looper.getMainLooper()).postDelayed({
                        confirmCallIfPrompted()
                    }, 800)
                } else {
                    Log.e(TAG, "❌ Failed to click call button")
                    Handler(Looper.getMainLooper()).postDelayed({
                        startDirectClickCallButton(isVideo, attemptCount + 1, firstDetection = false)
                    }, POLL_INTERVAL_MS)
                }
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startDirectClickCallButton(isVideo, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun confirmCallIfPrompted() {
        val service = MJAccessibilityService.instance ?: return
        val root = service.rootInActiveWindow ?: return

        val confirmNode = findCallConfirmButton(root)
        if (confirmNode != null) {
            Log.d(TAG, "📞 Call confirmation dialog detected! Clicking confirm...")
            confirmNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            confirmNode.recycle()
        }
        root.recycle()
    }

    private fun findCallConfirmButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // Guard: if the actual active call screen is already open, NEVER click anything
        // (avoids accidentally clicking "Add people / Add more to call" button whose description contains "call")
        val activeCallIds = listOf(
            "com.whatsapp:id/end_call_btn",
            "com.whatsapp:id/voip_call_control_bar",
            "com.whatsapp:id/call_screen_root",
            "com.whatsapp:id/call_status",
            "com.whatsapp:id/add_participant_button"
        )
        for (id in activeCallIds) {
            if (root.findAccessibilityNodeInfosByViewId(id).isNotEmpty()) {
                Log.d(TAG, "📞 Active WhatsApp call screen already open ($id) — skipping confirm click")
                return null
            }
        }
        val activeCallMarkers = listOf("end call", "leave call", "add people", "add participant", "add more", "flip camera")
        fun hasActiveCallMarker(node: AccessibilityNodeInfo?): Boolean {
            if (node == null) return false
            val d = node.contentDescription?.toString()?.lowercase() ?: ""
            val t = node.text?.toString()?.lowercase() ?: ""
            if (activeCallMarkers.any { d.contains(it) || t.contains(it) }) return true
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val hit = hasActiveCallMarker(child)
                child.recycle()
                if (hit) return true
            }
            return false
        }
        if (hasActiveCallMarker(root)) {
            Log.d(TAG, "📞 Active WhatsApp call UI marker detected — skipping confirm click")
            return null
        }

        val ids = listOf(
            "android:id/button1",
            "com.whatsapp:id/call_confirmation_button",
            "com.whatsapp:id/start_call",
            "com.whatsapp:id/button_start_call"
        )
        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { it.isClickable && it.isEnabled }
            if (found != null) return found
        }

        // Exact match only on dialog confirmation buttons (never substring match "call")
        val exactConfirmLabels = setOf("call", "start call", "कॉल", "voice call", "video call")
        fun findExactConfirm(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            val d = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
            val t = node.text?.toString()?.trim()?.lowercase() ?: ""
            if (node.isVisibleToUser && (d in exactConfirmLabels || t in exactConfirmLabels)) {
                if (node.isClickable) return node
                val parent = findClickableParent(node)
                if (parent != null) return parent
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findExactConfirm(child)
                if (found != null) return found
                child.recycle()
            }
            return null
        }
        return findExactConfirm(root)
    }

    private fun injectReminder(text: String) {
        val cb = activeCallback
        val scb = activeStatusCallback
        isSendingInProgress = false
        currentSessionId = null
        activeTaskId = null
        activeCallback = null
        activeStatusCallback = null

        Handler(Looper.getMainLooper()).post {
            if (cb != null) {
                cb(WhatsAppResult.Error(text))
            } else if (scb != null) {
                scb(false, text)
            } else {
                val callName = WakeWordService.activeInstance?.let { AppPreferences(it).callName } ?: "User"
                WakeWordService.activeInstance?.injectReminderMessage("[SYSTEM] Kaam nahi ho paya. $callName ko exactly batao: '$text'")
            }
        }
    }

    private fun injectSuccess(text: String) {
        val cb = activeCallback
        val scb = activeStatusCallback
        isSendingInProgress = false
        currentSessionId = null
        activeTaskId = null
        activeCallback = null
        activeStatusCallback = null

        Handler(Looper.getMainLooper()).post {
            if (cb != null) {
                cb(WhatsAppResult.Success(text))
            } else if (scb != null) {
                scb(true, text)
            } else {
                val callName = WakeWordService.activeInstance?.let { AppPreferences(it).callName } ?: "User"
                WakeWordService.activeInstance?.injectReminderMessage("[SYSTEM] Kaam ho gaya. $callName ko ek chhoti natural line mein confirm karo: '$text'")
            }
        }
    }

    private fun performClickSafely(node: AccessibilityNodeInfo): Boolean {
        if (isProfilePhotoNode(node)) return false

        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        if (node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }) {
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        var parent = node.parent
        var count = 0
        while (parent != null && count < 6) {
            if (!isProfilePhotoNode(parent)) {
                if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    parent.recycle()
                    return true
                }
                if (parent.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }) {
                    if (parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        parent.recycle()
                        return true
                    }
                }
            }
            val grandParent = parent.parent
            parent.recycle()
            parent = grandParent
            count++
        }
        return false
    }

    private fun isProfilePhotoNode(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val className = node.className?.toString() ?: ""

        val isImage = className.contains("ImageView") || className.contains("ImageButton")
        val hasProfileKeyword = desc.contains("profile") ||
                desc.contains("photo") ||
                desc.contains("picture") ||
                desc.contains("avatar") ||
                desc.contains("dp") ||
                viewId.contains("avatar") ||
                viewId.contains("photo") ||
                viewId.contains("picture") ||
                viewId.contains("profile") ||
                viewId.contains("thumbnail") ||
                viewId.contains("contact_photo")

        return (isImage && hasProfileKeyword) ||
                viewId.contains("contact_photo") ||
                viewId.contains("contact_photo_layout") ||
                viewId.contains("avatar")
    }

    private fun isSearchNode(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""
        val className = node.className?.toString() ?: ""
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.lowercase() ?: ""
        } else ""

        val isChatEntryId = viewId.endsWith(":id/entry") ||
                viewId.endsWith(":id/message_entry") ||
                viewId.endsWith(":id/entry_text")

        if (isChatEntryId) return false

        val isSearchIdOrDesc = viewId.contains("search") ||
                viewId.contains("meta_ai") ||
                desc.contains("search") ||
                desc.contains("meta ai") ||
                desc.contains("clear query") ||
                desc.contains("खोज") ||
                hint.contains("search") ||
                hint.contains("meta ai") ||
                hint.contains("ask") ||
                hint.contains("खोज")

        return isSearchIdOrDesc || (className.contains("EditText") && (hint.contains("search") || hint.contains("meta ai") || text.contains("search")))
    }

    private fun navigateBackToChatList(isBusiness: Boolean, step: Int) {
        if (step >= 4 || isSendingInProgress) return
        val service = MJAccessibilityService.instance ?: return
        val root = service.rootInActiveWindow
        if (root == null) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            mainHandler.postDelayed({ navigateBackToChatList(isBusiness, step + 1) }, 550)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!isPackageMatching(pkg, isBusiness)) {
            root.recycle()
            return
        }

        val targetPkg = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val chatField = findChatInputField(root, targetPkg)
        val searchField = findSearchField(root, targetPkg)
        val searchButton = findSearchButton(root, targetPkg)

        val isOnChatList = chatField == null && searchField == null && searchButton != null
        chatField?.recycle()
        searchField?.recycle()
        searchButton?.recycle()
        root.recycle()

        if (isOnChatList) {
            Log.d(TAG, "✅ Back on WhatsApp chat list (step=$step)")
            return
        }

        Log.d(TAG, "⬅️ Navigating back to WhatsApp chat list (step=${step + 1})")
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        mainHandler.postDelayed({ navigateBackToChatList(isBusiness, step + 1) }, 550)
    }

    private fun findChatRowOrClickableTarget(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var current: AccessibilityNodeInfo? = node
        var count = 0
        var bestCandidate: AccessibilityNodeInfo = node

        while (current != null && count < 6) {
            val viewId = current.viewIdResourceName?.lowercase() ?: ""
            val isRow = viewId.contains("row") || viewId.contains("container") || viewId.contains("layout")
            if (isRow && !isProfilePhotoNode(current)) {
                return current
            }
            if (current.isClickable && !isProfilePhotoNode(current)) {
                bestCandidate = current
            }
            val parent = current.parent
            if (current != node && current != bestCandidate) {
                current.recycle()
            }
            current = parent
            count++
        }
        return bestCandidate
    }

    private fun findSearchResultNode(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG, contactName: String = ""): AccessibilityNodeInfo? {
        val query = contactName.trim().lowercase()

        fun isMetaAiOrHeader(node: AccessibilityNodeInfo): Boolean {
            val t = node.text?.toString()?.lowercase() ?: ""
            val d = node.contentDescription?.toString()?.lowercase() ?: ""
            return t.contains("meta ai") || d.contains("meta ai") ||
                    t == "chats" || t == "contacts" || t == "search"
        }

        // 1. View ID based search for contact name or conversation row in search results
        val nameIds = listOf(
            "$pkg:id/contact_name",
            "$pkg:id/conversations_row_contact_name",
            "$pkg:id/chat_title",
            "$pkg:id/name",
            "com.whatsapp:id/contact_name",
            "com.whatsapp:id/conversations_row_contact_name",
            "com.whatsapp:id/chat_title",
            "com.whatsapp:id/name",
            "com.whatsapp.w4b:id/contact_name",
            "com.whatsapp.w4b:id/conversations_row_contact_name",
            "com.whatsapp.w4b:id/chat_title",
            "com.whatsapp.w4b:id/name"
        ).distinct()

        var firstFallback: AccessibilityNodeInfo? = null
        for (id in nameIds) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            for (node in results) {
                if (!isSearchNode(node) && !isProfilePhotoNode(node) && !isMetaAiOrHeader(node)) {
                    val nodeText = node.text?.toString()?.trim()?.lowercase() ?: ""
                    val isNameMatch = query.isNotEmpty() && (nodeText == query || nodeText.contains(query))
                    if (isNameMatch) {
                        val chatTarget = findChatRowOrClickableTarget(node)
                        firstFallback?.recycle()
                        results.filter { it != chatTarget && it != node }.forEach { it.recycle() }
                        return chatTarget
                    }
                    if (firstFallback == null && nodeText.isNotEmpty()) {
                        firstFallback = findChatRowOrClickableTarget(node)
                        continue
                    }
                }
                node.recycle()
            }
        }
        if (firstFallback != null) {
            return firstFallback
        }

        // 2. Fallback: Search conversation row layouts directly
        val rowIds = listOf(
            "$pkg:id/conversations_row",
            "$pkg:id/conversations_row_layout",
            "$pkg:id/contact_row_container",
            "$pkg:id/contact_picker_row",
            "com.whatsapp:id/conversations_row",
            "com.whatsapp:id/conversations_row_layout",
            "com.whatsapp:id/contact_row_container",
            "com.whatsapp:id/contact_picker_row",
            "com.whatsapp.w4b:id/conversations_row",
            "com.whatsapp.w4b:id/conversations_row_layout",
            "com.whatsapp.w4b:id/contact_row_container",
            "com.whatsapp.w4b:id/contact_picker_row"
        ).distinct()

        for (id in rowIds) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            for (node in results) {
                if (!isSearchNode(node) && !isProfilePhotoNode(node)) {
                    results.filter { it != node }.forEach { it.recycle() }
                    return node
                }
            }
            results.forEach { it.recycle() }
        }

        // 3. Fallback: First clickable text node that is not search-related and not a profile photo
        return findFirstClickableTextNode(root)
    }

    private fun findProfileDialogMessageButton(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG): AccessibilityNodeInfo? {
        val btnIds = listOf(
            "$pkg:id/message_btn",
            "$pkg:id/chat_btn",
            "$pkg:id/quick_action_message",
            "$pkg:id/message",
            "com.whatsapp:id/message_btn",
            "com.whatsapp:id/chat_btn",
            "com.whatsapp:id/quick_action_message",
            "com.whatsapp:id/message",
            "com.whatsapp.w4b:id/message_btn",
            "com.whatsapp.w4b:id/chat_btn",
            "com.whatsapp.w4b:id/quick_action_message",
            "com.whatsapp.w4b:id/message"
        ).distinct()

        for (id in btnIds) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { it.isEnabled }
            if (found != null) {
                results.filter { it != found }.forEach { it.recycle() }
                return found
            }
            results.forEach { it.recycle() }
        }

        val descs = listOf("Message", "Chat", "संदेश")
        return findNodeByDescriptionOrTextWithClickableAncestor(root, descs)
    }

    private fun findFirstSearchResult(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG): AccessibilityNodeInfo? {
        val ids = listOf(
            "$pkg:id/contact_name",
            "$pkg:id/conversations_row_contact_name",
            "$pkg:id/chat_title",
            "$pkg:id/name",
            "$pkg:id/contact_row_container",
            "$pkg:id/contact_picker_row",
            "$pkg:id/conversations_row_tip",
            "com.whatsapp:id/contact_name",
            "com.whatsapp:id/conversations_row_contact_name",
            "com.whatsapp:id/chat_title",
            "com.whatsapp:id/name",
            "com.whatsapp:id/contact_row_container",
            "com.whatsapp:id/contact_picker_row",
            "com.whatsapp:id/conversations_row_tip",
            "com.whatsapp.w4b:id/contact_name",
            "com.whatsapp.w4b:id/conversations_row_contact_name",
            "com.whatsapp.w4b:id/chat_title",
            "com.whatsapp.w4b:id/name",
            "com.whatsapp.w4b:id/contact_row_container",
            "com.whatsapp.w4b:id/contact_picker_row",
            "com.whatsapp.w4b:id/conversations_row_tip"
        ).distinct()
        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            for (node in results) {
                val clickable = findClickableAncestor(node)
                if (clickable != null) {
                    results.forEach { if (it != node && it != clickable) it.recycle() }
                    return clickable
                }
            }
            results.forEach { it.recycle() }
        }
        return findFirstClickableTextNode(root)
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.isEnabled) {
                return current
            }
            val parent = current.parent
            if (current != node) {
                current.recycle()
            }
            current = parent
        }
        return null
    }

    private fun findFirstClickableTextNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        val className = node.className?.toString() ?: ""
        
        val isIgnored = className.contains("EditText") ||
                desc.contains("Search", ignoreCase = true) ||
                text.contains("Search", ignoreCase = true) ||
                desc.contains("Clear query", ignoreCase = true) ||
                isSearchNode(node) ||
                isProfilePhotoNode(node)
                
        if (node.isClickable && node.isEnabled && !isIgnored) {
            if (text.isNotEmpty() || desc.isNotEmpty()) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstClickableTextNode(child)
            if (found != null) {
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun findChatInputField(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG): AccessibilityNodeInfo? {
        val ids = listOf(
            "$pkg:id/entry",
            "$pkg:id/message_entry",
            "$pkg:id/entry_text",
            "com.whatsapp:id/entry",
            "com.whatsapp:id/message_entry",
            "com.whatsapp:id/entry_text",
            "com.whatsapp.w4b:id/entry",
            "com.whatsapp.w4b:id/message_entry",
            "com.whatsapp.w4b:id/entry_text"
        ).distinct()
        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { it.isEnabled && !isSearchNode(it) }
            if (found != null) {
                results.filter { it != found }.forEach { it.recycle() }
                return found
            }
            results.forEach { it.recycle() }
        }

        // Fallback: Strictly find an editable text that is NOT a search node and only when not on search screen
        if (findSearchField(root, pkg)?.also { it.recycle() } != null) {
            return null
        }
        val editTexts = mutableListOf<AccessibilityNodeInfo>()
        collectEditTexts(root, editTexts)
        val nonSearchInput = editTexts.firstOrNull { node ->
            if (!node.isEnabled || isSearchNode(node)) return@firstOrNull false
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.lowercase() ?: ""
            } else ""
            hint.isEmpty() || hint.contains("message") || hint.contains("type") || hint.contains("संदेश")
        }
        editTexts.filter { it != nonSearchInput }.forEach { it.recycle() }
        return nonSearchInput
    }

    private fun collectEditTexts(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        val className = node.className?.toString() ?: ""
        if (className.contains("EditText") && node.isEnabled) {
            list.add(AccessibilityNodeInfo.obtain(node))
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditTexts(child, list)
            child.recycle()
        }
    }

    private fun setNodeText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    private fun findSearchButton(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG): AccessibilityNodeInfo? {
        val ids = listOf(
            "$pkg:id/menuitem_search",
            "$pkg:id/search_btn",
            "$pkg:id/search_button",
            "$pkg:id/search",
            "$pkg:id/search_bar",
            "$pkg:id/search_holder",
            "$pkg:id/search_box",
            "$pkg:id/search_bar_layout",
            "$pkg:id/search_text_input",
            "$pkg:id/search_text",
            "com.whatsapp:id/menuitem_search",
            "com.whatsapp:id/search_btn",
            "com.whatsapp:id/search_button",
            "com.whatsapp:id/search",
            "com.whatsapp:id/search_bar",
            "com.whatsapp:id/search_holder",
            "com.whatsapp:id/search_box",
            "com.whatsapp:id/search_bar_layout",
            "com.whatsapp:id/search_text_input",
            "com.whatsapp:id/search_text",
            "com.whatsapp.w4b:id/menuitem_search",
            "com.whatsapp.w4b:id/search_btn",
            "com.whatsapp.w4b:id/search_button",
            "com.whatsapp.w4b:id/search",
            "com.whatsapp.w4b:id/search_bar",
            "com.whatsapp.w4b:id/search_holder",
            "com.whatsapp.w4b:id/search_box",
            "com.whatsapp.w4b:id/search_bar_layout",
            "com.whatsapp.w4b:id/search_text_input",
            "com.whatsapp.w4b:id/search_text"
        ).distinct()
        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            for (node in results) {
                val clickable = findClickableAncestor(node) ?: if (node.isEnabled) node else null
                if (clickable != null) {
                    results.forEach { if (it != clickable && it != node) it.recycle() }
                    return clickable
                }
                node.recycle()
            }
        }
        
        val descs = listOf("Search", "search", "खोजें", "खोज", "Search chats", "Search...", "Ask Meta AI or Search", "Meta AI")
        val byDesc = findNodeByDescriptionOrTextWithClickableAncestor(root, descs)
        if (byDesc != null) return byDesc
        return null
    }

    private fun findSearchField(root: AccessibilityNodeInfo, pkg: String = WHATSAPP_PKG): AccessibilityNodeInfo? {
        val searchIds = listOf(
            "$pkg:id/search_src_text",
            "$pkg:id/search_input",
            "$pkg:id/search_view_text",
            "android:id/search_src_text",
            "com.whatsapp:id/search_src_text",
            "com.whatsapp:id/search_input",
            "com.whatsapp:id/search_view_text",
            "com.whatsapp.w4b:id/search_src_text",
            "com.whatsapp.w4b:id/search_input",
            "com.whatsapp.w4b:id/search_view_text"
        ).distinct()
        for (id in searchIds) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { it.isEnabled && (it.isEditable || it.isFocusable) }
            if (found != null) {
                results.forEach { if (it != found) it.recycle() }
                return found
            }
            results.forEach { it.recycle() }
        }
        
        // Search among editables that are STRICTLY search inputs (NOT chat entry)
        val editables = mutableListOf<AccessibilityNodeInfo>()
        collectEditableNodes(root, editables)
        val result = editables.firstOrNull { isSearchNode(it) }
        for (node in editables) {
            if (node != result) node.recycle()
        }
        return result
    }

    private fun collectEditableNodes(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        val className = node.className?.toString() ?: ""
        val isInput = node.isEditable ||
                className.contains("EditText", ignoreCase = true) ||
                className.contains("AutoCompleteTextView", ignoreCase = true) ||
                className.contains("SearchAutoComplete", ignoreCase = true)
        if (isInput && node.isEnabled) {
            list.add(AccessibilityNodeInfo.obtain(node))
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditableNodes(child, list)
            child.recycle()
        }
    }

    private fun findNodeByDescriptionOrTextWithClickableAncestor(node: AccessibilityNodeInfo, descriptions: List<String>): AccessibilityNodeInfo? {
        val desc = node.contentDescription?.toString() ?: ""
        val text = node.text?.toString() ?: ""
        
        if (descriptions.any { desc.contains(it, ignoreCase = true) } || descriptions.any { text.contains(it, ignoreCase = true) }) {
            val clickable = findClickableAncestor(node)
            if (clickable != null) return clickable
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByDescriptionOrTextWithClickableAncestor(child, descriptions)
            if (found != null) {
                child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun findNodeByDescriptions(
        node: AccessibilityNodeInfo,
        descriptions: List<String>
    ): AccessibilityNodeInfo? {
        val desc = node.contentDescription?.toString() ?: ""
        val text = node.text?.toString() ?: ""

        val isMatch = descriptions.any { desc.equals(it, ignoreCase = true) || desc.contains(it, ignoreCase = true) } ||
                descriptions.any { text.equals(it, ignoreCase = true) || text.contains(it, ignoreCase = true) }

        if (isMatch && node.isVisibleToUser) {
            if (node.isClickable) {
                return node
            }
            val clickableParent = findClickableParent(node)
            if (clickableParent != null) {
                return clickableParent
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByDescriptions(child, descriptions)
            if (found != null) return found
            child.recycle()
        }
        return null
    }

    private fun findClickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var parent = node.parent ?: return null
        repeat(5) {
            if (parent.isClickable && parent.isVisibleToUser) {
                return parent
            }
            val grandParent = parent.parent ?: return null
            parent.recycle()
            parent = grandParent
        }
        return null
    }

    // ═══════════════════════════════════════════════════════════════════════
    // OPEN SPECIFIC CHAT / GROUP / ARCHIVED (SMART: LAUNCH -> SEARCH -> CLICK)
    // ═══════════════════════════════════════════════════════════════════════

    fun openChat(
        context: Context,
        targetName: String,
        taskId: String,
        isBusiness: Boolean = false,
        onResult: (WhatsAppResult) -> Unit
    ) {
        val cleanTarget = targetName
            .replace(Regex("(?i)\\b(wala|wali|wale|group|grp|chat|chats|open|kholo|khol|dikhao|par|pe|ko|mein|me)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { targetName.trim() }

        val appName = if (isBusiness) "WhatsApp Business" else "WhatsApp"
        val pkgName = if (isBusiness) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG

        if (MJAccessibilityService.instance == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            onResult(WhatsAppResult.Error("Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke Settings se Vash AI Voice Assistant ON kar dein."))
            return
        }

        if (cleanTarget.isBlank()) {
            onResult(WhatsAppResult.Error("Kaunsi chat ya group open karna hai Boss?"))
            return
        }

        Log.d(TAG, "📂 openChat: app='$appName', target='$cleanTarget' (raw='$targetName')")
        cleanupSession()

        val newSessionId = java.util.UUID.randomUUID().toString()
        currentSessionId = newSessionId
        isSendingInProgress = true
        activeTaskId = taskId
        activeCallback = onResult
        activeStatusCallback = null

        val currentFgPkg = try {
            MJAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString() ?: ""
        } catch (_: Exception) {
            ""
        }

        val alreadyInWhatsApp = isPackageMatching(currentFgPkg, isBusiness)
        if (!alreadyInWhatsApp) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkgName)
                ?: context.packageManager.getLaunchIntentForPackage(WHATSAPP_BUSINESS_PKG)
            if (intent == null) {
                cleanupSession()
                onResult(WhatsAppResult.Error("$appName install nahi hai Boss."))
                return
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                Log.d(TAG, "🚀 Launched $appName because active window was '$currentFgPkg'")
            } catch (e: Exception) {
                cleanupSession()
                onResult(WhatsAppResult.Error("$appName open nahi ho paya Boss."))
                return
            }
        }

        val initialDelay = if (alreadyInWhatsApp) 150L else 900L
        mainHandler.postDelayed({
            if (currentSessionId == newSessionId && isSendingInProgress) {
                stepOpenChatEnsureList(context, cleanTarget, isBusiness, newSessionId, attemptCount = 0)
            }
        }, initialDelay)
    }

    private fun stepOpenChatEnsureList(
        context: Context,
        targetName: String,
        isBusiness: Boolean,
        sessionId: String,
        attemptCount: Int
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            cleanupSession()
            return
        }
        val service = MJAccessibilityService.instance ?: run {
            injectReminder("Accessibility service off hai Boss.")
            return
        }
        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            injectReminder("WhatsApp open karne mein time lag raha hai Boss.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!isPackageMatching(pkg, isBusiness) && !pkg.contains("whatsapp")) {
            root.recycle()
            mainHandler.postDelayed({
                stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }

        val targetPkg = if (pkg.contains("w4b")) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val isArchiveRequest = targetName.contains("archive", ignoreCase = true) ||
            targetName.contains("aerchive", ignoreCase = true)

        // If inside a chat already, go back to chat list first
        val chatInput = findChatInputField(root, targetPkg)
        if (chatInput != null) {
            chatInput.recycle()
            root.recycle()
            Log.d(TAG, "⬅️ Inside a chat — pressing Back to chat list before opening '$targetName'")
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            mainHandler.postDelayed({
                stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, 450L)
            return
        }

        // Archive request: scroll up if needed and click "Archived" directly
        if (isArchiveRequest) {
            root.recycle()
            if (ScreenReader.smartClickText(context, "Archived")) {
                Log.d(TAG, "✅ Clicked Archived chats directly!")
                injectSuccess("Archived chats")
                return
            }
            if (attemptCount < 4) {
                val dm = service.resources.displayMetrics
                service.performSwipe(dm.widthPixels / 2f, dm.heightPixels * 0.35f, dm.widthPixels / 2f, dm.heightPixels * 0.78f, 250L)
                mainHandler.postDelayed({
                    stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
                }, 450L)
            } else {
                injectReminder("Archived chats screen pe nahi mili Boss.")
            }
            return
        }

        // 1. Check if search field is ALREADY open -> type target directly
        val existingSearchField = findSearchField(root, targetPkg)
        if (existingSearchField != null) {
            Log.d(TAG, "🔍 Search field already open — typing '$targetName'")
            setNodeText(existingSearchField, targetName)
            existingSearchField.recycle()
            root.recycle()
            mainHandler.postDelayed({
                stepOpenChatClickResult(context, targetName, isBusiness, sessionId, attemptCount = 0)
            }, 1100L)
            return
        }

        root.recycle()

        // 2. Fast path: Is the chat/group already directly visible on screen?
        if (ScreenReader.smartClickText(context, targetName)) {
            Log.d(TAG, "✅ Found and clicked '$targetName' directly on WhatsApp screen!")
            injectSuccess(targetName)
            return
        }

        // 3. Otherwise click Search button and search for the exact group/chat!
        val rootForSearch = service.rootInActiveWindow
        if (rootForSearch == null) {
            mainHandler.postDelayed({
                stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }
        val searchBtn = findSearchButton(rootForSearch, targetPkg)
        if (searchBtn != null) {
            Log.d(TAG, "🔍 '$targetName' not visible on list — clicking Search icon...")
            val clicked = performClickSafely(searchBtn)
            searchBtn.recycle()
            rootForSearch.recycle()
            if (clicked) {
                mainHandler.postDelayed({
                    stepOpenChatTypeQuery(context, targetName, isBusiness, sessionId, attemptCount = 0)
                }, 550L)
            } else {
                mainHandler.postDelayed({
                    stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
                }, POLL_INTERVAL_MS)
            }
        } else {
            rootForSearch.recycle()
            mainHandler.postDelayed({
                stepOpenChatEnsureList(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun stepOpenChatTypeQuery(
        context: Context,
        targetName: String,
        isBusiness: Boolean,
        sessionId: String,
        attemptCount: Int
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            cleanupSession()
            return
        }
        val service = MJAccessibilityService.instance ?: return
        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            injectReminder("WhatsApp search bar nahi mil raha Boss.")
            return
        }
        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                stepOpenChatTypeQuery(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }
        val pkg = root.packageName?.toString() ?: ""
        val targetPkg = if (pkg.contains("w4b")) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val searchField = findSearchField(root, targetPkg)
        if (searchField != null) {
            Log.d(TAG, "✏️ Typing '$targetName' into WhatsApp search")
            val typed = setNodeText(searchField, targetName)
            searchField.recycle()
            root.recycle()
            if (typed) {
                mainHandler.postDelayed({
                    stepOpenChatClickResult(context, targetName, isBusiness, sessionId, attemptCount = 0)
                }, 1100L)
            } else {
                mainHandler.postDelayed({
                    stepOpenChatTypeQuery(context, targetName, isBusiness, sessionId, attemptCount + 1)
                }, POLL_INTERVAL_MS)
            }
        } else {
            root.recycle()
            mainHandler.postDelayed({
                stepOpenChatTypeQuery(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun stepOpenChatClickResult(
        context: Context,
        targetName: String,
        isBusiness: Boolean,
        sessionId: String,
        attemptCount: Int
    ) {
        if (currentSessionId != sessionId || !isSendingInProgress) return
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            cleanupSession()
            return
        }
        val service = MJAccessibilityService.instance ?: return
        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            injectReminder("WhatsApp par '$targetName' chat ya group nahi mila Boss.")
            return
        }
        val root = service.rootInActiveWindow
        if (root == null) {
            mainHandler.postDelayed({
                stepOpenChatClickResult(context, targetName, isBusiness, sessionId, attemptCount + 1)
            }, POLL_INTERVAL_MS)
            return
        }
        val pkg = root.packageName?.toString() ?: ""
        val targetPkg = if (pkg.contains("w4b")) WHATSAPP_BUSINESS_PKG else WHATSAPP_PKG
        val resultNode = findSearchResultNode(root, targetPkg, targetName)
        if (resultNode != null) {
            Log.d(TAG, "👤 Clicking WhatsApp search result for '$targetName'")
            val clicked = performClickSafely(resultNode)
            resultNode.recycle()
            root.recycle()
            if (clicked) {
                injectSuccess(targetName)
                return
            }
        } else {
            root.recycle()
        }

        // Fallback: try ScreenReader smart click on the search results list
        if (attemptCount >= 4 && ScreenReader.smartClickText(context, targetName)) {
            Log.d(TAG, "✅ Fallback smartClickText opened '$targetName'!")
            injectSuccess(targetName)
            return
        }

        mainHandler.postDelayed({
            stepOpenChatClickResult(context, targetName, isBusiness, sessionId, attemptCount + 1)
        }, POLL_INTERVAL_MS)
    }

    /**
     * Instantly taps Voice Call or Video Call inside the currently open WhatsApp chat.
     */
    fun clickCallInCurrentChat(context: Context, isVideo: Boolean): Boolean {
        val service = MJAccessibilityService.instance ?: run {
            MJAccessibilityService.openAccessibilitySettings(context)
            return false
        }
        val root = service.rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("whatsapp")) {
            root.recycle()
            return false
        }
        val callBtn = findCallButton(root, isVideo)
        if (callBtn != null) {
            val clicked = performClickSafely(callBtn)
            callBtn.recycle()
            root.recycle()
            if (clicked) {
                mainHandler.postDelayed({ confirmCallIfPrompted() }, 650L)
            }
            return clicked
        }
        root.recycle()
        return false
    }

    /**
     * Instantly taps the contact/group header in the currently open WhatsApp chat to open Profile/Info.
     */
    fun openProfileInCurrentChat(context: Context): Boolean {
        val service = MJAccessibilityService.instance ?: run {
            MJAccessibilityService.openAccessibilitySettings(context)
            return false
        }
        val root = service.rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("whatsapp")) {
            root.recycle()
            return false
        }
        val headerIds = listOf(
            "$pkg:id/conversation_contact_name",
            "$pkg:id/conversation_contact_status",
            "$pkg:id/contact_info_header",
            "$pkg:id/conversation_toolbar",
            "com.whatsapp:id/conversation_contact_name",
            "com.whatsapp:id/conversation_contact_status",
            "com.whatsapp:id/conversation_toolbar",
            "com.whatsapp.w4b:id/conversation_contact_name"
        ).distinct()

        for (id in headerIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            val node = nodes.firstOrNull { it.isVisibleToUser }
            if (node != null) {
                val rect = android.graphics.Rect()
                node.getBoundsInScreen(rect)
                var clicked = node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (!clicked) {
                    var p = node.parent
                    var depth = 0
                    while (p != null && depth < 3 && !clicked) {
                        if (p.isClickable) clicked = p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        val next = p.parent
                        p.recycle()
                        p = next
                        depth++
                    }
                    p?.recycle()
                }
                if (!clicked && rect.width() > 0 && rect.height() > 0) {
                    clicked = service.performTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
                }
                nodes.forEach { it.recycle() }
                root.recycle()
                return clicked
            }
            nodes.forEach { it.recycle() }
        }

        // Fast coordinate fallback: top-center chat header bar
        val dm = service.resources.displayMetrics
        root.recycle()
        return service.performTapGesture(dm.widthPixels * 0.42f, dm.heightPixels * 0.075f)
    }
}