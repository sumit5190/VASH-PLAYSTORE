package com.max.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class TypingAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG          = "TypingAccessService"
        const val ACTION_TYPE_TEXT     = "com.example.nova.TYPE_TEXT"
        const val ACTION_WA_SEND       = "com.example.nova.WA_SEND"
        const val EXTRA_TEXT           = "text"
        const val EXTRA_WA_NUMBER      = "wa_number"
        const val EXTRA_WA_MESSAGE     = "wa_message"

        private const val WHATSAPP_PKG = "com.whatsapp"
        private const val WHATSAPP_W4B = "com.whatsapp.w4b"

        var instance: TypingAccessibilityService? = null

        fun isServiceEnabled(): Boolean = instance != null
    }

    private val handler      = Handler(Looper.getMainLooper())

    private var pendingWaNumber:  String? = null
    private var pendingWaMessage: String? = null
    private var waTaskPending     = false
    private var waAttempts        = 0
    private val MAX_ATTEMPTS      = 20
    private var messageTyped      = false

    // ── BroadcastReceiver ─────────────────────────────────────────────────────
    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_TYPE_TEXT -> {
                    val text = intent.getStringExtra(EXTRA_TEXT) ?: return
                    Log.d(TAG, "TYPE_TEXT received: $text")
                    handler.postDelayed({ typeText(text) }, 300)
                }
                ACTION_WA_SEND -> {
                    val number  = intent.getStringExtra(EXTRA_WA_NUMBER)  ?: return
                    val message = intent.getStringExtra(EXTRA_WA_MESSAGE) ?: return
                    Log.d(TAG, "WA_SEND: number=$number msg=$message")
                    pendingWaNumber  = number
                    pendingWaMessage = message
                    waTaskPending    = true
                    waAttempts       = 0
                    messageTyped     = false
                    openWhatsAppChat(number)
                }
            }
        }
    }

    // ── onServiceConnected ────────────────────────────────────────────────────
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "✅ Accessibility Service connected")

        serviceInfo = serviceInfo.apply {
            eventTypes          = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            packageNames        = null
            feedbackType        = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags               = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 100
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_TYPE_TEXT)
            addAction(ACTION_WA_SEND)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            broadcastReceiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    // ── Accessibility Events ──────────────────────────────────────────────────
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (!waTaskPending) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg != WHATSAPP_PKG && pkg != WHATSAPP_W4B) return

        waAttempts++
        if (waAttempts > MAX_ATTEMPTS) {
            Log.w(TAG, "Max attempts — giving up")
            resetWaTask()
            return
        }

        Log.d(TAG, "WA event type=${event.eventType} attempt=$waAttempts typed=$messageTyped")

        if (!messageTyped) {
            handler.postDelayed({ tryTypeMessage() }, 1200)
        } else {
            handler.postDelayed({ trySendButton() }, 600)
        }
    }

    // ── Step 1: Type ──────────────────────────────────────────────────────────
    private fun tryTypeMessage() {
        if (!waTaskPending || messageTyped) return
        val message  = pendingWaMessage ?: return
        val rootNode = rootInActiveWindow ?: run {
            Log.w(TAG, "tryTypeMessage — root null"); return
        }

        val inputNode = findWhatsAppInputField(rootNode)
        rootNode.recycle()

        if (inputNode == null) {
            Log.w(TAG, "Input not found — attempt $waAttempts")
            return
        }

        Log.d(TAG, "✅ Input found: id=${inputNode.viewIdResourceName}")

        // Click → Focus → SetText
        inputNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        handler.postDelayed({
            inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            handler.postDelayed({
                val args = Bundle().apply {
                    putString(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        message
                    )
                }
                val result = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                Log.d(TAG, "SET_TEXT result=$result")
                inputNode.recycle()

                // Verify
                handler.postDelayed({
                    val root2    = rootInActiveWindow ?: return@postDelayed
                    val inp2     = findWhatsAppInputField(root2)
                    val currText = inp2?.text?.toString() ?: ""
                    inp2?.recycle()
                    root2.recycle()
                    Log.d(TAG, "Verify text: '$currText'")

                    if (currText.isNotEmpty()) {
                        messageTyped = true
                        Log.d(TAG, "✅ Typed!")
                        handler.postDelayed({ trySendButton() }, 500)
                    } else {
                        Log.w(TAG, "SET_TEXT empty — trying paste")
                        tryPaste(message)
                    }
                }, 600)
            }, 250)
        }, 200)
    }

    // ── Paste fallback ────────────────────────────────────────────────────────
    private fun tryPaste(message: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE)
                as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText("msg", message)
        )

        val root      = rootInActiveWindow ?: return
        val inputNode = findWhatsAppInputField(root)
        root.recycle()
        inputNode ?: return

        inputNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        handler.postDelayed({
            inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            handler.postDelayed({
                inputNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                Log.d(TAG, "Paste performed")
                inputNode.recycle()

                handler.postDelayed({
                    val root2    = rootInActiveWindow ?: return@postDelayed
                    val inp2     = findWhatsAppInputField(root2)
                    val currText = inp2?.text?.toString() ?: ""
                    inp2?.recycle()
                    root2.recycle()

                    if (currText.isNotEmpty()) {
                        messageTyped = true
                        Log.d(TAG, "✅ Pasted!")
                        handler.postDelayed({ trySendButton() }, 500)
                    } else {
                        Log.e(TAG, "❌ Both SET_TEXT and paste failed")
                    }
                }, 600)
            }, 200)
        }, 200)
    }

    // ── Step 2: Send ─────────────────────────────────────────────────────────
    private fun trySendButton() {
        if (!waTaskPending) return
        val root = rootInActiveWindow ?: return

        val sendNode = findSendButton(root)
        root.recycle()

        if (sendNode != null) {
            sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            sendNode.recycle()
            Log.d(TAG, "✅ Message sent!")
            resetWaTask()
        } else {
            Log.w(TAG, "Send button not found — attempt $waAttempts")
        }
    }

    // ── Find Input Field — 3 strategies ──────────────────────────────────────
    private fun findWhatsAppInputField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // Strategy 1: Known IDs
        val ids = listOf(
            "com.whatsapp:id/entry",
            "com.whatsapp:id/conversation_entry",
            "com.whatsapp:id/conversation_entry_tray",
            "com.whatsapp:id/input",
            "com.whatsapp.w4b:id/entry",
            "com.whatsapp.w4b:id/conversation_entry",
            "com.whatsapp.w4b:id/input"
        )
        for (id in ids) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            val node  = nodes.firstOrNull { it.isEnabled }
            if (node != null) {
                Log.d(TAG, "Input by ID: $id")
                if (node.isEditable) return node
                val child = findEditableChild(node)
                if (child != null) { node.recycle(); return child }
                return node
            }
        }

        // Strategy 2: Hint text
        listOf("Type a message", "Message", "type a message", "संदेश लिखें").forEach { hint ->
            val nodes = root.findAccessibilityNodeInfosByText(hint)
            val node  = nodes.firstOrNull { it.isEditable || it.className?.contains("EditText") == true }
            if (node != null) {
                Log.d(TAG, "Input by hint: '$hint'")
                return node
            }
        }

        // Strategy 3: Editable node near bottom
        Log.d(TAG, "Input fallback: traversal")
        return findEditableNearBottom(root)
    }

    private fun findEditableChild(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child  = node.getChild(i) ?: continue
            val result = findEditableChild(child)
            if (result != null) { child.recycle(); return result }
            child.recycle()
        }
        return null
    }

    private fun findEditableNearBottom(node: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 15) return null
        val screenH = resources.displayMetrics.heightPixels
        val rect    = Rect()
        node.getBoundsInScreen(rect)

        if (node.isEditable && rect.top > screenH * 0.35) return node

        val children = (0 until node.childCount).mapNotNull { node.getChild(it) }
        for (child in children.sortedByDescending { c ->
            val r = Rect(); c.getBoundsInScreen(r); r.top
        }) {
            val result = findEditableNearBottom(child, depth + 1)
            if (result != null) {
                children.filter { it !== result }.forEach { it.recycle() }
                return result
            }
            child.recycle()
        }
        return null
    }

    // ── Find Send Button ──────────────────────────────────────────────────────
    private fun findSendButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val ids = listOf(
            "com.whatsapp:id/send",
            "com.whatsapp:id/send_btn",
            "com.whatsapp:id/send_button",
            "com.whatsapp:id/conversation_send_button",
            "com.whatsapp.w4b:id/send",
            "com.whatsapp.w4b:id/send_btn",
            "com.whatsapp.w4b:id/send_button"
        )
        for (id in ids) {
            val node = root.findAccessibilityNodeInfosByViewId(id)
                .firstOrNull { it.isEnabled && it.isClickable }
            if (node != null) { Log.d(TAG, "Send by ID: $id"); return node }
        }

        listOf("Send", "Send message", "भेजें").forEach { desc ->
            val node = root.findAccessibilityNodeInfosByText(desc)
                .firstOrNull { it.isClickable && it.isEnabled }
            if (node != null) { Log.d(TAG, "Send by desc: $desc"); return node }
        }

        return findSendByTraversal(root)
    }

    private fun findSendByTraversal(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isClickable && node.isEnabled) {
            val desc    = node.contentDescription?.toString()?.lowercase() ?: ""
            val cls     = node.className?.toString() ?: ""
            val rect    = Rect()
            node.getBoundsInScreen(rect)
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels

            val isSendDesc    = desc.contains("send")
            val isRightBottom = rect.left > screenW * 0.65 && rect.top > screenH * 0.55
            val isButton      = cls.contains("ImageButton") || cls.contains("Button")
            val isNotBad      = !desc.contains("attach") && !desc.contains("emoji") &&
                    !desc.contains("mic") && !desc.contains("camera") &&
                    !desc.contains("audio") && !desc.contains("record")

            if (isSendDesc || (isButton && isRightBottom && isNotBad)) {
                Log.d(TAG, "Send by traversal: desc='$desc' rect=$rect")
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val child  = node.getChild(i) ?: continue
            val result = findSendByTraversal(child)
            child.recycle()
            if (result != null) return result
        }
        return null
    }

    // ── Open WhatsApp — Uri.Builder use karo (parse nahi) ────────────────────
    private fun openWhatsAppChat(phoneNumber: String) {
        try {
            var clean = phoneNumber.replace(Regex("[^0-9+]"), "")
            if (!clean.startsWith("+")) {
                clean = when {
                    clean.length == 10                             -> "+91$clean"
                    clean.startsWith("91") && clean.length == 12  -> "+$clean"
                    clean.startsWith("0")  && clean.length == 11  -> "+91${clean.drop(1)}"
                    else                                           -> "+91$clean"
                }
            }
            Log.d(TAG, "Opening WA: $clean")

            // ✅ Uri.Builder — + sign auto-encode hoga, parse error nahi aayega
            val uri = Uri.Builder()
                .scheme("https")
                .authority("api.whatsapp.com")
                .path("/send")
                .appendQueryParameter("phone", clean)
                .build()

            val pm = applicationContext.packageManager

            val waIntent = Intent(Intent.ACTION_VIEW).apply {
                setPackage(WHATSAPP_PKG)
                data = uri
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pm.resolveActivity(waIntent, 0) != null) {
                applicationContext.startActivity(waIntent)
                Log.d(TAG, "✅ WA opened")
                return
            }

            val bizIntent = Intent(Intent.ACTION_VIEW).apply {
                setPackage(WHATSAPP_W4B)
                data = uri
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pm.resolveActivity(bizIntent, 0) != null) {
                applicationContext.startActivity(bizIntent)
                Log.d(TAG, "✅ WA Business opened")
                return
            }

            Log.e(TAG, "WhatsApp not found!")
            waTaskPending = false
        } catch (e: Exception) {
            Log.e(TAG, "openWhatsAppChat error: ${e.message}")
            waTaskPending = false
        }
    }

    // ── Normal typing ─────────────────────────────────────────────────────────
    private fun typeText(text: String) {
        val root     = rootInActiveWindow ?: return
        val editNode = findEditableChild(root)
        if (editNode != null) {
            editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            editNode.recycle()
            Log.d(TAG, "✅ Typed: $text")
        }
        root.recycle()
    }

    private fun resetWaTask() {
        waTaskPending    = false
        pendingWaNumber  = null
        pendingWaMessage = null
        waAttempts       = 0
        messageTyped     = false
    }

    override fun onInterrupt() { Log.d(TAG, "Interrupted") }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        try { unregisterReceiver(broadcastReceiver) } catch (e: Exception) { }
    }
}