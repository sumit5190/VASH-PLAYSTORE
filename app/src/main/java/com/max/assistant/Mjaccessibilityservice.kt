package com.max.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat

class MJAccessibilityService : AccessibilityService() {

    companion object {
        const val TAG = "MJAccessibilityService"
        @Volatile
        private var rawInstance: MJAccessibilityService? = null

        /**
         * Returns the active AccessibilityService ONLY when the user has explicitly
         * saved consent in the prominent disclosure screen. Without saved consent,
         * callers see null so the service reads and does NOTHING.
         */
        var instance: MJAccessibilityService?
            get() {
                val svc = rawInstance ?: return null
                return if (hasConsent(svc.applicationContext)) svc else null
            }
            set(value) {
                rawInstance = value
            }

        fun hasConsent(context: Context): Boolean = runCatching {
            AppPreferences.getInstance(context).accessibilityConsentGranted
        }.getOrDefault(false)

        fun isEnabledInSystemSettings(context: Context): Boolean = rawInstance != null

        @Volatile
        var isSpeakerEnforcerRunning = false
        private var lastUnlockNotifyTime = 0L

        val DIALER_PACKAGES = setOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.incallui",
            "com.samsung.android.incallui",
            "com.samsung.android.dialer",
            "com.miui.incallui",
            "com.xiaomi.incallui",
            "com.coloros.incallui",
            "com.oplus.dialer",
            "com.oplus.incallui",
            "com.oneplus.dialer",
            "com.vivo.incallui",
            "com.vivo.phone",
            "com.vivo.dialer",
            "com.vivo.contacts",
            "com.vivo.smartanswer",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.samsung.android.contacts",
            "com.realme.dialer",
            "com.oppo.dialer",
            "com.oneplus.incallui",
            "com.motorola.dialer",
            "com.nothing.dialer",
            "com.transsion.dialer",
            "com.sh.smart.caller",
            "com.huawei.phone",
            "com.asus.contacts",
            "com.truecaller",
            "com.android.phone",
            "com.android.server.telecom"
        )

        // Lock screen check
        fun isPhoneLocked(context: Context): Boolean {
            val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            return keyguardManager.isKeyguardLocked
        }

        fun isPhoneLocked(): Boolean {
            val ctx = instance?.applicationContext ?: return false
            val keyguardManager = ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            return keyguardManager.isKeyguardLocked
        }

        // Show prominent disclosure inside Vash AI before launching Android Accessibility Settings
        fun openAccessibilitySettings(context: Context, skipDisclosure: Boolean = false) {
            if (!skipDisclosure || !hasConsent(context)) {
                try {
                    InAppNavigator.navigate(context, "accessibility")
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to open in-app accessibility disclosure: ${e.message}")
                    return
                }
            }

            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                Handler(Looper.getMainLooper()).post {
                    try {
                        android.widget.Toast.makeText(
                            context.applicationContext,
                            "Installed apps / Downloaded services mein 'Vash AI Voice Assistant' ON karein",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to open accessibility settings: ${e.message}", e)
            }
        }

        // Notify user to unlock phone
        fun notifyUnlockRequired(toolName: String) {
            val now = System.currentTimeMillis()
            if (now - lastUnlockNotifyTime < 10000) {
                Log.d(TAG, "🔒 Locked: Suppressing repeat unlock notification for '$toolName'")
                return
            }
            lastUnlockNotifyTime = now
            val msg = "Phone unlock karo Boss! Lock hai, '$toolName' execute nahi kar sakti."
            Handler(Looper.getMainLooper()).post {
                WakeWordService.activeInstance?.injectReminderMessage(msg)
            }
            Log.d(TAG, "🔒 Locked: Cannot execute '$toolName'")
        }

        private val SHUTTER_ID_KEYWORDS = listOf(
            "shutter", "capture", "photo_button", "btn_shutter",
            "camera_button", "take_photo", "shoot", "snap",
            "photo_video_button", "shutter_button",
            "shot_button", "btn_photo", "camera_shutter",
            "capture_button", "take_picture",
            "shutter_btn", "photo_btn",
            "captureButton", "camera_shutter_button"
        )

        private val SHUTTER_DESC_KEYWORDS = listOf(
            "shutter\" button",
            "shutter button",
            "take photo",
            "take a photo",
            "capture",
            "take picture",
            "shoot",
            "snap",
            "click photo",
            "double-tap to take"
        )

        private val SHUTTER_EXCLUDE = listOf(
            "interval", "view photo", "view video", "gallery",
            "album", "flash", "settings", "timer", "filter",
            "zoom", "effect", "hdr", "aspect", "hi-res", "dazzle",
            "subset", "latest video", "rear camera", "front camera", "filters", "pop up"
        )

        private val FLIP_KEYWORDS = listOf(
            "switch camera", "flip camera", "toggle camera",
            "switch to front", "switch to rear",
            "switchfront", "switchrear",
            "rear camera", "front camera"
        )

        private val FLIP_EXCLUDE_KEYWORDS = listOf(
            "shutter", "capture", "flash", "gallery", "zoom", "take photo"
        )

        private val FLIP_CAMERA_VIEW_IDS = listOf(
            "com.oplus.camera:id/switch_camera_button",
            "com.oneplus.camera:id/switch_camera_button",
            "com.google.android.GoogleCamera:id/photo_video_button",
            "com.google.android.GoogleCamera:id/switch_camera",
            "com.sec.android.app.camera:id/switch_button",
            "com.sec.android.app.camera:id/btn_switching",
            "com.miui.camera:id/switch_camera_button",
            "com.miui.camera:id/btn_switch_camera",
            "com.vivo.camera:id/switch_camera_button",
            "com.huawei.camera:id/switch_camera_button",
            "com.motorola.camera2:id/switch_camera_button",
            "com.sonyericsson.android.camera:id/switch_camera",
            "com.asus.camera:id/switch_camera_button",
            "com.android.camera2:id/camera_toggle_button",
            "com.android.camera:id/camera_toggle_button"
        )

        private val GESTURE_Y_POSITIONS = listOf(0.85f, 0.80f, 0.88f, 0.75f)

        private const val MAX_RETRIES = 10
        private const val RETRY_DELAY_MS = 600L
    }

    private val coroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Caught unhandled coroutine exception in AccessibilityService: ${throwable.message}", throwable)
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob() + coroutineExceptionHandler)

    override fun onServiceConnected() {
        try {
            super.onServiceConnected()
            rawInstance = this
            Log.d(TAG, "✅ Accessibility Service connected (consentGranted=${hasConsent(applicationContext)})")
        } catch (e: Exception) {
            Log.e(TAG, "onServiceConnected error: ${e.message}", e)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.w(TAG, "⚠️ MJAccessibilityService onUnbind called!")
        rawInstance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Without explicit saved consent, service reads and does nothing.
        if (!hasConsent(applicationContext)) return
        // Play-Store-safe instant caller name detection: when a call is ringing and the
        // dialer / heads-up call window appears, immediately read the caller name or number.
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            CallReceiver.isRingingOrOffhook()
        ) {
            CallReceiver.onCallerNotificationUpdated(applicationContext)
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "⚠️ MJAccessibilityService onInterrupt called")
    }

    override fun onDestroy() {
        try {
            super.onDestroy()
        } catch (e: Exception) {
            Log.w(TAG, "onDestroy error: ${e.message}")
        } finally {
            rawInstance = null
            scope.cancel()
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    // LOCK SCREEN CHECK WRAPPERS - HAR FUNCTION MEIN CHECK HOGA
    // ═══════════════════════════════════════════════════════════════════

    private fun checkLockAndProceed(commandName: String, onResult: ((Boolean) -> Unit)? = null, action: () -> Unit): Boolean {
        if (isPhoneLocked()) {
            notifyUnlockRequired(commandName)
            onResult?.invoke(false)
            return false
        }
        action()
        return true
    }

    fun clickShutterWithRetry(onResult: ((Boolean) -> Unit)? = null) {
        if (!checkLockAndProceed("Camera Shutter", onResult) {
                doClickShutterWithRetry(onResult)
            }) return
    }

    private fun doClickShutterWithRetry(onResult: ((Boolean) -> Unit)? = null) {
        scope.launch {
            var attempt = 0
            var success = false

            while (attempt < MAX_RETRIES && !success) {
                attempt++
                Log.d(TAG, "🔄 Attempt $attempt/$MAX_RETRIES")
                success = tryClickShutter()
                if (!success) delay(RETRY_DELAY_MS)
            }

            if (!success) {
                Log.w(TAG, "⚠️ Node nahi mila — gesture fallback")
                success = gestureAllPositions()
            }

            Log.d(TAG, if (success) "✅ Done" else "❌ All failed")
            onResult?.invoke(success)
        }
    }

    fun clickShutterButton(): Boolean {
        if (isPhoneLocked()) {
            notifyUnlockRequired("Camera Shutter")
            return false
        }
        return tryClickShutter()
    }

    fun flipCamera(onResult: ((Boolean) -> Unit)? = null) {
        if (!checkLockAndProceed("Flip Camera", onResult) {
                doFlipCamera(onResult)
            }) return
    }

    private fun doFlipCamera(onResult: ((Boolean) -> Unit)? = null) {
        scope.launch {
            var attempt = 0
            var success = false
            while (attempt < MAX_RETRIES && !success) {
                attempt++
                Log.d(TAG, "🔄 Flip attempt $attempt/$MAX_RETRIES")
                success = tryFlipByViewId()
                if (!success) delay(RETRY_DELAY_MS)
            }
            Log.d(TAG, if (success) "✅ Camera flipped" else "❌ Flip failed")
            onResult?.invoke(success)
        }
    }

    fun searchInSpotify(songName: String, onResult: ((Boolean) -> Unit)? = null) {
        if (!checkLockAndProceed("Spotify Search", onResult) {
                doSearchInSpotify(songName, onResult)
            }) return
    }

    private fun doSearchInSpotify(songName: String, onResult: ((Boolean) -> Unit)? = null) {
        scope.launch {
            var attempt = 0
            var success = false

            while (attempt < 8 && !success) {
                attempt++
                Log.d(TAG, "🔍 Spotify search attempt $attempt")
                success = tryTypeInSpotifySearch(songName)
                if (!success) delay(700L)
            }

            if (success) {
                delay(4000L)
                clickFirstSpotifyResult { clicked ->
                    onResult?.invoke(clicked)
                }
            } else {
                Log.w(TAG, "⚠️ Search bar nahi mila")
                onResult?.invoke(false)
            }
        }
    }

    fun clickFirstSpotifyResult(onResult: ((Boolean) -> Unit)? = null) {
        if (!checkLockAndProceed("Spotify Result", onResult) {
                doClickFirstSpotifyResult(onResult)
            }) return
    }

    private fun doClickFirstSpotifyResult(onResult: ((Boolean) -> Unit)? = null) {
        scope.launch {
            var attempt = 0
            var success = false

            while (attempt < 6 && !success) {
                attempt++
                Log.d(TAG, "🎵 First result attempt $attempt")
                success = tryClickFirstResult()
                if (!success) delay(800L)
            }

            Log.d(TAG, if (success) "✅ First result clicked" else "❌ First result nahi mila")
            onResult?.invoke(success)
        }
    }

    fun clickSpotifyPlayPause() {
        if (!checkLockAndProceed("Spotify Play/Pause", null) {
                doClickSpotifyPlayPause()
            }) return
    }

    private fun doClickSpotifyPlayPause() {
        scope.launch {
            var attempt = 0
            var success = false

            while (attempt < 6 && !success) {
                attempt++
                Log.d(TAG, "⏯️ Play/pause attempt $attempt")
                success = tryClickPlayPause()
                if (!success) delay(700L)
            }

            Log.d(TAG, if (success) "✅ Play/pause clicked" else "❌ Play/pause nahi mila")
        }
    }

    fun searchInChrome(query: String, onResult: ((Boolean) -> Unit)? = null) {
        if (!checkLockAndProceed("Chrome Search", onResult) {
                doSearchInChrome(query, onResult)
            }) return
    }

    private fun doSearchInChrome(query: String, onResult: ((Boolean) -> Unit)? = null) {
        scope.launch {
            var attempt = 0
            var success = false

            while (attempt < 10 && !success) {
                attempt++
                Log.d(TAG, "🌐 Chrome search attempt $attempt")
                success = tryTypeInChromeBar(query)
                if (!success) delay(600L)
            }

            if (success) {
                delay(300L)
                pressEnterOnFocusedNode()
            }

            Log.d(TAG, if (success) "✅ Chrome search done" else "❌ Chrome bar nahi mila")
            onResult?.invoke(success)
        }
    }

    fun performTapGesture(x: Float, y: Float): Boolean {
        if (isPhoneLocked()) {
            notifyUnlockRequired("Tap Gesture")
            return false
        }
        return tapGestureAt(x, y)
    }

    fun performLongPressGesture(x: Float, y: Float, durationMs: Long = 700L): Boolean {
        if (isPhoneLocked()) {
            notifyUnlockRequired("Long Press Gesture")
            return false
        }
        return try {
            val path = Path().apply {
                moveTo(x, y)
                lineTo(x, y)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.e(TAG, "performLongPressGesture error: ${e.message}")
            false
        }
    }

    fun captureScreen(onResult: (Bitmap?) -> Unit) {
        if (!hasConsent(applicationContext)) {
            onResult(null)
            return
        }
        if (isPhoneLocked()) {
            notifyUnlockRequired("Screen Capture")
            onResult(null)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val displayId = android.view.Display.DEFAULT_DISPLAY
            try {
                takeScreenshot(
                    displayId,
                    ContextCompat.getMainExecutor(this),
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hardwareBuffer = screenshot.hardwareBuffer
                            val colorSpace = screenshot.colorSpace
                            val hwBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            val softwareBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            hardwareBuffer.close()
                            onResult(softwareBitmap)
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.e(TAG, "Screenshot failed with error code: $errorCode")
                            onResult(null)
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Exception during takeScreenshot: ${e.message}", e)
                onResult(null)
            }
        } else {
            Log.e(TAG, "Screenshot not supported on this Android version (< Android 11)")
            onResult(null)
        }
    }

    fun getVisibleScreenTextSummary(maxChars: Int = 1200): String {
        if (!hasConsent(applicationContext)) return ""
        val root = rootInActiveWindow ?: return ""
        val textSnippets = mutableListOf<String>()
        val currentPkg = root.packageName?.toString() ?: ""

        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null || textSnippets.joinToString(" ").length >= maxChars) return
            val text = node.text?.toString()?.trim()
            val desc = node.contentDescription?.toString()?.trim()
            if (!text.isNullOrBlank() && text.length > 1 && !textSnippets.contains(text)) {
                textSnippets.add(text)
            } else if (!desc.isNullOrBlank() && desc.length > 1 && !textSnippets.contains(desc)) {
                textSnippets.add(desc)
            }
            for (i in 0 until node.childCount) {
                traverse(node.getChild(i))
            }
        }

        try {
            traverse(root)
        } catch (e: Exception) {
            Log.w(TAG, "getVisibleScreenTextSummary error: ${e.message}")
        }

        val allText = textSnippets.take(30).joinToString(" | ")
        return if (currentPkg.isNotBlank()) "App: $currentPkg. Visible UI text: $allText" else allText
    }

    // ═══════════════════════════════════════════════════════════════════
    // CORE FUNCTIONS (SAME AS BEFORE - NO CHANGES)
    // ═══════════════════════════════════════════════════════════════════

    private fun tryFlipByViewId(): Boolean {
        val root = rootInActiveWindow ?: run {
            Log.w(TAG, "No window yet"); return false
        }

        for (viewId in FLIP_CAMERA_VIEW_IDS) {
            val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
            if (nodes.isNotEmpty()) {
                val node = nodes.first()
                val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                Log.d(TAG, if (clicked) "✅ Flip S1 ID: $viewId" else "❌ Flip S1 failed: $viewId")
                node.recycle(); root.recycle()
                return clicked
            }
        }

        val found = findNodeByDescWithFilter(root, FLIP_KEYWORDS, FLIP_EXCLUDE_KEYWORDS)
        if (found != null) {
            val clicked = found.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, if (clicked) "✅ Flip S2: '${found.contentDescription}'"
            else "❌ Flip S2 failed")
            found.recycle(); root.recycle()
            return clicked
        }

        root.recycle()
        return false
    }

    private fun tryClickShutter(): Boolean {
        val root = rootInActiveWindow ?: run {
            Log.w(TAG, "No window yet"); return false
        }

        val metrics = resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels

        logClickableNodes(root)

        findByIdTraverse(root)?.let { node ->
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "✅ S1 ID: '${node.viewIdResourceName}' clicked=$ok")
            safeRecycle(node); root.recycle()
            return ok
        }

        findByDescTraverse(root)?.let { node ->
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "✅ S2 Desc: '${node.contentDescription}' clicked=$ok")
            safeRecycle(node); root.recycle()
            return ok
        }

        findShutterByHeuristic(root, screenW, screenH)?.let { node ->
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "✅ S3 Heuristic: '${node.className}' clicked=$ok")
            safeRecycle(node); root.recycle()
            return ok
        }

        root.recycle()
        return false
    }

    private fun findByIdTraverse(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isClickable) {
            val id = node.viewIdResourceName?.lowercase() ?: ""
            if (SHUTTER_ID_KEYWORDS.any { id.contains(it) }) return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findByIdTraverse(child)?.let { return it }
            safeRecycle(child)
        }
        return null
    }

    private fun findByDescTraverse(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isClickable) {
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
            val text = node.text?.toString()?.lowercase() ?: ""
            val combined = "$desc $text"

            val isExcluded = SHUTTER_EXCLUDE.any { combined.contains(it) }
            if (!isExcluded) {
                val isMatch = SHUTTER_DESC_KEYWORDS.any { combined.contains(it) }
                if (isMatch) {
                    Log.d(TAG, "🎯 Shutter candidate: '$combined'")
                    return node
                }
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findByDescTraverse(child)?.let { return it }
            safeRecycle(child)
        }
        return null
    }

    private fun findNodeByDescWithFilter(
        node: AccessibilityNodeInfo,
        include: List<String>,
        exclude: List<String>
    ): AccessibilityNodeInfo? {
        if (node.isClickable) {
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
            val text = node.text?.toString()?.lowercase() ?: ""
            val combined = "$desc $text"
            if (include.any { combined.contains(it) } && exclude.none { combined.contains(it) }) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodeByDescWithFilter(child, include, exclude)?.let { return it }
            safeRecycle(child)
        }
        return null
    }

    private fun findShutterByHeuristic(
        root: AccessibilityNodeInfo,
        screenW: Int,
        screenH: Int
    ): AccessibilityNodeInfo? {
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        collectClickable(root, candidates)

        val centerX = screenW / 2
        val tolerance = (screenW * 0.35).toInt()
        val bottomZoneTop = screenH * 0.70

        return candidates
            .filter { (node, b) ->
                val inBottom = b.top >= bottomZoneTop
                val isCentered = b.centerX() in (centerX - tolerance)..(centerX + tolerance)
                val aspectRatio = if (b.height() > 0) b.width().toFloat() / b.height() else 0f
                val isRound = aspectRatio in 0.6f..1.8f
                val minSize = (screenW * 0.10).toInt()
                val isLargeEnough = b.width() >= minSize && b.height() >= minSize
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                val notExcluded = SHUTTER_EXCLUDE.none { desc.contains(it) }

                inBottom && isCentered && isRound && isLargeEnough && notExcluded
            }
            .maxByOrNull { (_, b) -> b.width() * b.height() }
            ?.first
    }

    private fun collectClickable(
        node: AccessibilityNodeInfo,
        list: MutableList<Pair<AccessibilityNodeInfo, Rect>>
    ) {
        if (node.isClickable) {
            val b = Rect()
            node.getBoundsInScreen(b)
            if (b.width() > 0 && b.height() > 0) list.add(Pair(node, b))
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectClickable(child, list)
        }
    }

    private suspend fun gestureAllPositions(): Boolean {
        val metrics = resources.displayMetrics
        val tapX = metrics.widthPixels / 2f

        for (yPercent in GESTURE_Y_POSITIONS) {
            val tapY = metrics.heightPixels * yPercent
            Log.d(TAG, "👆 Gesture at ($tapX, $tapY)")
            val ok = tapGestureAt(tapX, tapY)
            if (ok) { delay(400); return true }
            delay(300)
        }
        return false
    }

    fun tapGestureAt(x: Float, y: Float): Boolean {
        Handler(Looper.getMainLooper()).post {
            WakeWordService.ghostPointerCoordinates.value = android.graphics.PointF(x, y)
        }

        return try {
            val path = Path().apply {
                moveTo(x, y)
                lineTo(x, y)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, 100)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.e(TAG, "Gesture error: ${e.message}")
            false
        }
    }

    fun swipeUpToScroll(distancePx: Float = 950f, durationMs: Long = 300L): Boolean {
        val displayMetrics = resources.displayMetrics
        val width = displayMetrics.widthPixels.toFloat()
        val height = displayMetrics.heightPixels.toFloat()
        val centerX = width / 2f
        val startY = height * 0.72f
        val endY = (startY - distancePx).coerceAtLeast(height * 0.15f)

        return try {
            val path = Path().apply {
                moveTo(centerX, startY)
                lineTo(centerX, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.e(TAG, "swipeUpToScroll error: ${e.message}")
            false
        }
    }

    private fun tryTypeInSpotifySearch(songName: String): Boolean {
        val root = rootInActiveWindow ?: return false

        val searchNode = findSpotifySearchBar(root)
        if (searchNode == null) {
            root.recycle()
            return false
        }

        searchNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val args = Bundle().apply {
            putString(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                songName
            )
        }
        val typed = searchNode.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT, args
        )

        Log.d(TAG, if (typed) "✅ Typed: '$songName'" else "❌ Type failed")
        safeRecycle(searchNode)
        root.recycle()
        return typed
    }

    private fun findSpotifySearchBar(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val className = node.className?.toString() ?: ""
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""

        val isEditText = className.contains("EditText")
        val isSearchHint = hint.contains("search") || desc.contains("search") ||
                text.contains("search") || hint.contains("artist") ||
                hint.contains("song") || hint.contains("podcast")

        if (isEditText || isSearchHint) {
            Log.d(TAG, "🎯 Spotify search bar found: hint='$hint' desc='$desc'")
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findSpotifySearchBar(child)?.let { return it }
            safeRecycle(child)
        }
        return null
    }

    private fun tryClickFirstResult(): Boolean {
        val root = rootInActiveWindow ?: return false

        val metrics = resources.displayMetrics
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        collectClickable(root, candidates)

        val navBarTop = metrics.heightPixels * 0.88f
        val searchBarBottom = 365

        val firstSongRow = candidates.firstOrNull { (node, rect) ->
            val cls = node.className?.toString() ?: ""
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
            val text = node.text?.toString()?.lowercase() ?: ""

            val isViewGroup = cls.contains("ViewGroup")
            val isBelowSearch = rect.top >= searchBarBottom
            val isFullWidth = rect.left <= 10
            val isNotNavBar = rect.top < navBarTop
            val isNotNowPlaying = desc != "now playing bar"
            val isNotCancel = desc != "cancel"
            val isReasonableHeight = rect.height() in 100..250

            isViewGroup && isBelowSearch && isFullWidth &&
                    isNotNavBar && isNotNowPlaying && isNotCancel && isReasonableHeight
        }

        if (firstSongRow != null) {
            val clicked = firstSongRow.first.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "🎵 Clicking first song row: bounds=${firstSongRow.second} clicked=$clicked")
            root.recycle()
            return clicked
        }

        root.recycle()
        Log.w(TAG, "⚠️ Gesture fallback on first song position")
        return tapGestureAt(
            metrics.widthPixels * 0.4f,
            457f
        )
    }

    private fun tryClickPlayPause(): Boolean {
        val root = rootInActiveWindow ?: return false

        val metrics = resources.displayMetrics
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        collectClickable(root, candidates)

        val playNode = candidates.firstOrNull { (node, _) ->
            val desc = node.contentDescription?.toString()?.lowercase()?.trim() ?: ""
            val cls = node.className?.toString() ?: ""
            (desc == "play" || desc == "pause" || desc == "play/pause") &&
                    (cls.contains("ImageButton") || cls.contains("Button") || cls.contains("View"))
        }

        if (playNode != null) {
            val clicked = playNode.first.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, if (clicked) "✅ Play/pause exact match: '${playNode.first.contentDescription}'"
            else "❌ Exact match click failed")
            root.recycle()
            return clicked
        }

        val bottomRightBtn = candidates.firstOrNull { (node, rect) ->
            val cls = node.className?.toString() ?: ""
            val isImageButton = cls.contains("ImageButton") || cls.contains("Button")
            val isBottom = rect.top > metrics.heightPixels * 0.88f
            val isRightSide = rect.left > metrics.widthPixels * 0.85f
            isImageButton && isBottom && isRightSide
        }

        if (bottomRightBtn != null) {
            val clicked = bottomRightBtn.first.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "✅ Play/pause S2 bottom-right: clicked=$clicked")
            root.recycle()
            return clicked
        }

        root.recycle()
        Log.w(TAG, "⚠️ Gesture fallback on play button position")
        return tapGestureAt(981f, 2111f)
    }

    private fun tryTypeInChromeBar(query: String): Boolean {
        val root = rootInActiveWindow ?: return false

        val barNode = findChromeAddressBar(root)
        if (barNode == null) {
            root.recycle()
            return false
        }

        barNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val clearArgs = Bundle().apply {
            putString(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                ""
            )
        }
        barNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)

        val typeArgs = Bundle().apply {
            putString(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                query
            )
        }
        val typed = barNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, typeArgs)

        Log.d(TAG, if (typed) "✅ Chrome bar mein type kiya: '$query'" else "❌ Type nahi hua")
        safeRecycle(barNode)
        root.recycle()
        return typed
    }

    private fun findChromeAddressBar(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val id = node.viewIdResourceName?.lowercase() ?: ""
        val cls = node.className?.toString() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""

        val isKnownId = id.contains("url_bar") ||
                id.contains("search_box") ||
                id.contains("location_bar") ||
                id.contains("omnibox") ||
                id.contains("address_bar")

        val isEditText = cls.contains("EditText")
        val isSearchHint = hint.contains("search") || hint.contains("url") ||
                hint.contains("address") || desc.contains("search") ||
                desc.contains("address") || desc.contains("url")

        if (isKnownId || (isEditText && isSearchHint)) {
            Log.d(TAG, "🎯 Chrome bar found: id='$id' hint='$hint' desc='$desc'")
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findChromeAddressBar(child)?.let { return it }
            safeRecycle(child)
        }
        return null
    }

    fun pressEnterOnFocusedNode() {
        val root = rootInActiveWindow ?: return
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null) {
            val args = Bundle().apply {
                putInt(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT,
                    AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE
                )
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY, args)
            val enterEvent = KeyEvent(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_ENTER
            )
            focused.performAction(0x00100000 or 0x00000004)
            safeRecycle(focused)
        }
        root.recycle()
    }

    suspend fun waitForWindow(packageName: String, timeoutMs: Long = 3000L): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val root = rootInActiveWindow
            if (root != null) {
                val pkg = root.packageName?.toString() ?: ""
                root.recycle()
                if (pkg.contains(packageName)) return true
            }
            delay(200L)
        }
        return false
    }

    private fun safeRecycle(node: AccessibilityNodeInfo) {
        try { node.recycle() } catch (_: Exception) {}
    }

    private fun logClickableNodes(node: AccessibilityNodeInfo, depth: Int = 0) {
        if (node.isClickable) {
            val b = Rect(); node.getBoundsInScreen(b)
            Log.d(TAG, "${"  ".repeat(depth)}[NODE] " +
                    "id='${node.viewIdResourceName}' " +
                    "desc='${node.contentDescription}' " +
                    "cls=${node.className} " +
                    "bounds=$b ${b.width()}x${b.height()}")
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            logClickableNodes(child, depth + 1)
            safeRecycle(child)
        }
    }

    fun getAllInteractiveRoots(): List<AccessibilityNodeInfo> {
        val windowRoots = try {
            windows.mapNotNull { it.root }
        } catch (_: Exception) {
            emptyList()
        }
        return (windowRoots + listOfNotNull(rootInActiveWindow)).distinct()
    }

    /**
     * Reads the incoming caller's name or number directly from the active Dialer screen
     * or heads-up call banner via Accessibility. Works on Android 9+ without READ_CALL_LOG
     * or NotificationListenerService (which was removed for Play Store compliance).
     */
    fun getIncomingCallerNameFromScreen(context: android.content.Context): String? {
        return try {
            val allRoots = getAllInteractiveRoots()
            val callRoots = allRoots.filter { root ->
                val pkg = root.packageName?.toString()?.lowercase() ?: ""
                if (pkg.isBlank() || pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b" || pkg == context.packageName.lowercase()) {
                    return@filter false
                }
                pkg in DIALER_PACKAGES ||
                    pkg == "com.android.systemui" ||
                    pkg.contains("incall") ||
                    pkg.contains("dialer") ||
                    pkg.contains("telecom") ||
                    pkg.contains("phone") ||
                    pkg.contains("caller") ||
                    pkg.contains("contacts")
            }
            // Universal fallback: include any other visible window (covers unknown OEM dialers / custom call apps)
            val candidateRoots = if (callRoots.isNotEmpty()) {
                callRoots
            } else {
                allRoots.filter { root ->
                    val pkg = root.packageName?.toString()?.lowercase() ?: ""
                    pkg.isNotBlank() && pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b" && pkg != context.packageName.lowercase()
                }
            }
            if (candidateRoots.isEmpty()) {
                Log.d(TAG, "📞 getIncomingCallerNameFromScreen: no windows (allWindows=${allRoots.map { it.packageName }})")
                return null
            }

            val ignoreSet = setOf(
                "incoming call", "incoming voice call", "incoming video call",
                "calling", "calling...", "ringing", "dialing", "phone", "call",
                "voice call", "video call", "answer", "accept", "decline", "reject",
                "dismiss", "reply", "message", "messages", "remind me", "remind",
                "swipe up to answer", "swipe down to reject", "swipe to answer",
                "swipe up", "swipe down", "slide to answer", "send sms",
                "unknown", "unknown caller", "private number", "mobile", "home", "work",
                "sim 1", "sim 2", "sim1", "sim2", "jio", "airtel", "vi", "bsnl",
                "jio 4g", "jio 5g", "airtel 5g", "india", "wifi calling", "hd",
                "volte", "mute", "speaker", "keypad", "hold", "add call", "end",
                "hang up", "record", "notes", "more", "screen call", "screening",
                "इनकमिंग कॉल", "इनकमिंग वॉइस कॉल", "उत्तर दें", "अस्वीकार करें", "मोबाइल", "कॉल"
            )

            fun cleanCandidate(raw: String?): String? {
                if (raw.isNullOrBlank()) return null
                val cleaned = raw.trim()
                    .replace(Regex("(?i)^(incoming\\s+(voice\\s+|video\\s+)?call\\s*(from)?\\s*[:\\-]?\\s*)"), "")
                    .replace(Regex("(?i)\\s*(is calling|calling\\.{0,3})$"), "")
                    .trim()
                if (cleaned.length < 2 || cleaned.length > 60) return null
                val lower = cleaned.lowercase()
                if (lower in ignoreSet) return null
                // Skip call timers (e.g. "00:12") or pure battery/status text
                if (Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(cleaned)) return null
                if (lower.contains("swipe") || lower.contains("answer") || lower.contains("decline") || lower.contains("reject")) return null
                if (lower.contains("remind") || lower.contains("screen call") || lower.contains("calling via")) return null
                return cleaned
            }

            fun resolveIfPhone(text: String): String {
                val digits = text.filter { it.isDigit() || it == '+' }
                val looksLikeNumber = digits.length >= 7 &&
                    text.all { it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')' }
                return if (looksLikeNumber) {
                    CallReceiver.getContactName(context, digits) ?: CallReceiver.formatNumber(digits)
                } else {
                    text
                }
            }

            val priorityIdSubstrings = listOf(
                "contactgrid_contact_name",
                "incall_caller_name",
                "incall_contact_name",
                "tv_caller_name",
                "caller_name",
                "caller_text",
                "call_name",
                "contact_name",
                "contact_name_text",
                "display_name",
                "primary_name",
                "incoming_name",
                "user_name",
                "peer_name",
                "phone_name",
                "txt_name",
                "tv_name",
                "name_view",
                "contactgrid_contact_number",
                "incall_caller_number",
                "caller_number",
                "title"
            )

            // Pass 1: Known Dialer caller-name resource IDs (most accurate)
            for (root in callRoots) {
                val pkg = root.packageName?.toString() ?: ""
                val isDialer = pkg in DIALER_PACKAGES
                if (!isDialer) continue
                val queue = ArrayDeque<AccessibilityNodeInfo>()
                queue.add(root)
                var visited = 0
                while (queue.isNotEmpty() && visited < 300) {
                    val node = queue.removeFirst()
                    visited++
                    val viewId = node.viewIdResourceName?.lowercase() ?: ""
                    if (viewId.isNotEmpty() && priorityIdSubstrings.any { viewId.endsWith(":id/$it") || viewId.endsWith("/$it") || viewId.contains("caller_name") || viewId.contains("contactgrid_contact_name") || viewId.contains("incall_contact_name") }) {
                        val candidate = cleanCandidate(node.text?.toString())
                            ?: cleanCandidate(node.contentDescription?.toString())
                        if (candidate != null) {
                            val resolved = resolveIfPhone(candidate)
                            Log.d(TAG, "📞 Caller resolved via Dialer viewId '$viewId': '$resolved'")
                            return resolved
                        }
                    }
                    for (i in 0 until node.childCount) {
                        node.getChild(i)?.let { queue.add(it) }
                    }
                }
            }

            // Pass 2: Universal incoming call banner/card check (SystemUI + ANY unknown OEM dialer / caller ID app)
            for (root in candidateRoots) {
                val pkg = root.packageName?.toString() ?: ""
                val isCallWindow = pkg in DIALER_PACKAGES || pkg == "com.android.systemui"
                val texts = mutableListOf<String>()
                var hasCallAction = false
                val queue = ArrayDeque<AccessibilityNodeInfo>()
                queue.add(root)
                var visited = 0
                while (queue.isNotEmpty() && visited < 320) {
                    val node = queue.removeFirst()
                    visited++
                    val t = node.text?.toString()?.trim() ?: ""
                    val d = node.contentDescription?.toString()?.trim() ?: ""
                    val vid = node.viewIdResourceName?.lowercase() ?: ""
                    val lowT = t.lowercase()
                    val lowD = d.lowercase()
                    if (lowT == "answer" || lowT == "decline" || lowT == "accept" || lowT == "reject" ||
                        lowT == "pick up" || lowT == "hang up" || lowT == "उठाएँ" || lowT == "काटें" ||
                        lowD == "answer" || lowD == "decline" || lowD == "accept" || lowD == "reject" ||
                        lowD.contains("answer call") || lowD.contains("decline call") ||
                        vid.contains("answer") || vid.contains("decline") || vid.contains("accept") ||
                        vid.contains("reject") || vid.contains("end_call") ||
                        lowT.contains("incoming call") || lowT.contains("इनकमिंग कॉल")
                    ) {
                        hasCallAction = true
                    }
                    if (t.isNotBlank() && node.className?.toString()?.contains("TextView", ignoreCase = true) == true) {
                        texts.add(t)
                    } else if (d.isNotBlank() && (vid.contains("title") || vid.contains("name") || vid.contains("caller"))) {
                        texts.add(d)
                    }
                    for (i in 0 until node.childCount) {
                        node.getChild(i)?.let { queue.add(it) }
                    }
                }
                if (hasCallAction || (!isCallWindow && false)) {
                    for (raw in texts) {
                        val cleaned = cleanCandidate(raw) ?: continue
                        val resolved = resolveIfPhone(cleaned)
                        Log.d(TAG, "📞 Caller resolved via universal call UI ($pkg): '$resolved'")
                        return resolved
                    }
                }
            }

            // Pass 3: First clean non-generic TextView in full-screen Dialer window
            for (root in callRoots) {
                val pkg = root.packageName?.toString() ?: ""
                if (pkg !in DIALER_PACKAGES) continue
                val queue = ArrayDeque<AccessibilityNodeInfo>()
                queue.add(root)
                var visited = 0
                while (queue.isNotEmpty() && visited < 240) {
                    val node = queue.removeFirst()
                    visited++
                    if (node.className?.toString()?.contains("TextView", ignoreCase = true) == true) {
                        val cleaned = cleanCandidate(node.text?.toString())
                        if (cleaned != null) {
                            val resolved = resolveIfPhone(cleaned)
                            Log.d(TAG, "📞 Caller resolved via Dialer TextView fallback: '$resolved'")
                            return resolved
                        }
                    }
                    for (i in 0 until node.childCount) {
                        node.getChild(i)?.let { queue.add(it) }
                    }
                }
            }

            Log.d(TAG, "📞 getIncomingCallerNameFromScreen: no caller found (windows=${callRoots.map { it.packageName }})")
            null
        } catch (e: Exception) {
            Log.w(TAG, "getIncomingCallerNameFromScreen error: ${e.message}")
            null
        }
    }

    fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 250L): Boolean {
        return try {
            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.e(TAG, "❌ performSwipe failed: ${e.message}")
            false
        }
    }

    fun answerWhatsAppCall(): Boolean {
        try {
            val roots = getAllInteractiveRoots()
            val whatsappRoot = roots.firstOrNull { it.packageName == "com.whatsapp" || it.packageName == "com.whatsapp.w4b" }
            if (whatsappRoot == null) {
                Log.d(TAG, "ℹ️ WhatsApp window not visible on screen, skipping answerWhatsAppCall")
                return false
            }

            // 1. Search by button text
            val keywords = listOf("accept", "answer", "receive", "swipe up to answer", "swipe up", "join", "video call", "उत्तर दें", "स्वीकार करें")
            for (kw in keywords) {
                val nodes = whatsappRoot.findAccessibilityNodeInfosByText(kw)
                for (node in nodes) {
                    if (node.isClickable) {
                        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Log.d(TAG, "✅ Clicked WhatsApp Accept button ($kw)")
                        safeRecycle(node)
                        return true
                    }
                    node.parent?.let { p ->
                        if (p.isClickable) {
                            p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "✅ Clicked WhatsApp Accept parent button")
                            safeRecycle(p)
                            safeRecycle(node)
                            return true
                        }
                        safeRecycle(p)
                    }
                    safeRecycle(node)
                }
            }

            // 2. Search by WhatsApp view ID (Voice + Video Calls)
            val idList = listOf(
                "com.whatsapp:id/video_call_answer_btn",
                "com.whatsapp:id/video_call_answer",
                "com.whatsapp:id/call_video_accept_btn",
                "com.whatsapp:id/video_call_accept",
                "com.whatsapp:id/accept_btn",
                "com.whatsapp:id/call_accept_btn",
                "com.whatsapp:id/call_control_btn",
                "com.whatsapp:id/voice_call_answer_btn",
                "com.whatsapp:id/answer",
                "com.whatsapp:id/accept",
                "com.whatsapp.w4b:id/video_call_answer_btn",
                "com.whatsapp.w4b:id/accept_btn",
                "com.whatsapp.w4b:id/call_accept_btn",
                "com.whatsapp.w4b:id/voice_call_answer_btn"
            )
            for (id in idList) {
                val nodes = whatsappRoot.findAccessibilityNodeInfosByViewId(id)
                for (node in nodes) {
                    if (node.isClickable) {
                        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Log.d(TAG, "✅ Clicked WhatsApp Accept view ID ($id)")
                        safeRecycle(node)
                        return true
                    }
                    safeRecycle(node)
                }
            }

            // 3. Fallback: Swipe Up only inside confirmed WhatsApp window
            val displayMetrics = resources.displayMetrics
            val width = displayMetrics.widthPixels.toFloat()
            val height = displayMetrics.heightPixels.toFloat()
            performSwipe(width / 2f, height * 0.85f, width / 2f, height * 0.40f)
            Log.d(TAG, "✅ Dispatched WhatsApp Swipe-Up to answer gesture")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "❌ answerWhatsAppCall failed: ${e.message}")
            return false
        }
    }

    fun rejectWhatsAppCall(): Boolean {
        try {
            val roots = getAllInteractiveRoots()
            val whatsappRoot = roots.firstOrNull { it.packageName == "com.whatsapp" || it.packageName == "com.whatsapp.w4b" }
            if (whatsappRoot == null) {
                Log.d(TAG, "ℹ️ WhatsApp window not visible on screen, skipping rejectWhatsAppCall")
                return false
            }

            val keywords = listOf("decline", "reject", "dismiss", "swipe down to decline", "swipe down", "cancel", "काटें", "अस्वीकार")
            for (kw in keywords) {
                val nodes = whatsappRoot.findAccessibilityNodeInfosByText(kw)
                for (node in nodes) {
                    if (node.isClickable) {
                        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Log.d(TAG, "✅ Clicked WhatsApp Decline button ($kw)")
                        safeRecycle(node)
                        return true
                    }
                    node.parent?.let { p ->
                        if (p.isClickable) {
                            p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "✅ Clicked WhatsApp Decline parent button")
                            safeRecycle(p)
                            safeRecycle(node)
                            return true
                        }
                        safeRecycle(p)
                    }
                    safeRecycle(node)
                }
            }

            val idList = listOf(
                "com.whatsapp:id/video_call_reject_btn",
                "com.whatsapp:id/video_call_decline_btn",
                "com.whatsapp:id/decline_btn",
                "com.whatsapp:id/reject_btn",
                "com.whatsapp:id/call_decline_btn",
                "com.whatsapp:id/voice_call_reject_btn",
                "com.whatsapp:id/decline",
                "com.whatsapp:id/reject",
                "com.whatsapp.w4b:id/video_call_reject_btn",
                "com.whatsapp.w4b:id/decline_btn",
                "com.whatsapp.w4b:id/reject_btn",
                "com.whatsapp.w4b:id/call_decline_btn"
            )
            for (id in idList) {
                val nodes = whatsappRoot.findAccessibilityNodeInfosByViewId(id)
                for (node in nodes) {
                    if (node.isClickable) {
                        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Log.d(TAG, "✅ Clicked WhatsApp Decline view ID ($id)")
                        safeRecycle(node)
                        return true
                    }
                    safeRecycle(node)
                }
            }

            // Fallback: Swipe Down only inside confirmed WhatsApp window
            val displayMetrics = resources.displayMetrics
            val width = displayMetrics.widthPixels.toFloat()
            val height = displayMetrics.heightPixels.toFloat()
            performSwipe(width / 2f, height * 0.65f, width / 2f, height * 0.90f)
            Log.d(TAG, "✅ Dispatched WhatsApp Swipe-Down to reject gesture")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "❌ rejectWhatsAppCall failed: ${e.message}")
            return false
        }
    }

    fun answerPhoneCall(): Boolean {
        try {
            val roots = getAllInteractiveRoots()
            val callRoots = roots.filter { root ->
                val pkg = root.packageName?.toString() ?: ""
                pkg in DIALER_PACKAGES || pkg == "com.android.systemui"
            }
            if (callRoots.isEmpty()) {
                Log.d(TAG, "ℹ️ No dialer or call UI window found on screen")
                return false
            }

            val idList = listOf(
                "com.google.android.dialer:id/incoming_call_puck",
                "com.google.android.dialer:id/incall_first_button",
                "com.google.android.dialer:id/answer_button",
                "com.google.android.dialer:id/voice_call_answer_btn",
                "com.google.android.dialer:id/incall_answer_button",
                "com.google.android.dialer:id/acceptButton",
                "com.google.android.dialer:id/accept",
                "com.samsung.android.incallui:id/answer_btn",
                "com.samsung.android.incallui:id/call_accept_btn",
                "com.samsung.android.incallui:id/incoming_call_accept",
                "com.android.dialer:id/incall_first_button",
                "com.android.incallui:id/answer_button",
                "com.android.incallui:id/answer_call_btn",
                "com.android.dialer:id/answer_button",
                "com.truecaller:id/caller_id_accept_call",
                "com.truecaller:id/answer_button",
                "com.miui.incallui:id/answer_btn",
                "com.miui.incallui:id/incall_answer_button",
                "com.oplus.dialer:id/answer_btn",
                "com.coloros.incallui:id/answer_btn",
                "com.vivo.incallui:id/answer",
                "com.vivo.phone:id/answer"
            )

            val keywords = listOf("answer", "accept", "receive", "swipe up to answer", "swipe right to answer", "uthao", "pick up", "उत्तर दें", "उठाएं", "स्वीकार करें")

            for (root in callRoots) {
                // 1. Search common dialer view IDs
                for (id in idList) {
                    val nodes = root.findAccessibilityNodeInfosByViewId(id)
                    for (node in nodes) {
                        val viewId = node.viewIdResourceName ?: ""
                        if (viewId.contains("incoming_call_puck")) {
                            val rect = Rect()
                            node.getBoundsInScreen(rect)
                            val startX = rect.centerX().toFloat()
                            val startY = rect.centerY().toFloat()
                            val endY = (startY - 350f).coerceAtLeast(100f)
                            performSwipe(startX, startY, startX, endY)
                            Log.d(TAG, "✅ Swiped incoming_call_puck UP to answer")
                            safeRecycle(node)
                            return true
                        }
                        if (node.isClickable) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "✅ Clicked Phone Accept view ID ($id)")
                            safeRecycle(node)
                            return true
                        }
                        node.parent?.let { p ->
                            if (p.isClickable) {
                                p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                Log.d(TAG, "✅ Clicked Phone Accept parent for view ID ($id)")
                                safeRecycle(p)
                                safeRecycle(node)
                                return true
                            }
                            safeRecycle(p)
                        }
                        safeRecycle(node)
                    }
                }

                // 2. Search by button text and contentDescription
                for (kw in keywords) {
                    val nodes = root.findAccessibilityNodeInfosByText(kw)
                    for (node in nodes) {
                        val text = (node.text?.toString() ?: "").lowercase()
                        val desc = (node.contentDescription?.toString() ?: "").lowercase()

                        if (desc.contains("swipe right") || text.contains("swipe right")) {
                            val rect = Rect()
                            node.getBoundsInScreen(rect)
                            val startX = rect.centerX().toFloat()
                            val startY = rect.centerY().toFloat()
                            performSwipe(startX, startY, startX + 350f, startY)
                            Log.d(TAG, "✅ Swiped right to answer ($kw)")
                            safeRecycle(node)
                            return true
                        } else if (desc.contains("swipe up") || text.contains("swipe up")) {
                            val rect = Rect()
                            node.getBoundsInScreen(rect)
                            val startX = rect.centerX().toFloat()
                            val startY = rect.centerY().toFloat()
                            performSwipe(startX, startY, startX, (startY - 350f).coerceAtLeast(100f))
                            Log.d(TAG, "✅ Swiped up to answer ($kw)")
                            safeRecycle(node)
                            return true
                        }

                        if (node.isClickable) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "✅ Clicked Phone Accept button ($kw)")
                            safeRecycle(node)
                            return true
                        }
                        node.parent?.let { p ->
                            if (p.isClickable) {
                                p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                Log.d(TAG, "✅ Clicked Phone Accept parent button ($kw)")
                                safeRecycle(p)
                                safeRecycle(node)
                                return true
                            }
                            safeRecycle(p)
                        }
                        safeRecycle(node)
                    }
                }
            }

            // 3. Fallback: Swipe Up ONLY if a full-screen dialer window is actively confirmed
            val fullDialerRoot = callRoots.firstOrNull { (it.packageName?.toString() ?: "") in DIALER_PACKAGES }
            if (fullDialerRoot != null) {
                val displayMetrics = resources.displayMetrics
                val width = displayMetrics.widthPixels.toFloat()
                val height = displayMetrics.heightPixels.toFloat()
                performSwipe(width / 2f, height * 0.85f, width / 2f, height * 0.40f)
                Log.d(TAG, "✅ Dispatched Phone Swipe-Up in confirmed dialer window")
                return true
            }

            return false
        } catch (e: Exception) {
            Log.e(TAG, "❌ answerPhoneCall failed: ${e.message}")
            return false
        }
    }

    fun rejectPhoneCall(): Boolean {
        try {
            val roots = getAllInteractiveRoots()
            val callRoots = roots.filter { root ->
                val pkg = root.packageName?.toString() ?: ""
                pkg in DIALER_PACKAGES || pkg == "com.android.systemui"
            }
            if (callRoots.isEmpty()) {
                Log.d(TAG, "ℹ️ No dialer or call UI window found on screen")
                return false
            }

            val idList = listOf(
                "com.google.android.dialer:id/incoming_call_puck",
                "com.google.android.dialer:id/incall_second_button",
                "com.google.android.dialer:id/decline_button",
                "com.google.android.dialer:id/end_call_button",
                "com.google.android.dialer:id/incall_decline_button",
                "com.google.android.dialer:id/reject_button",
                "com.samsung.android.incallui:id/decline_btn",
                "com.samsung.android.incallui:id/call_reject_btn",
                "com.samsung.android.incallui:id/reject_call_button",
                "com.android.dialer:id/incall_second_button",
                "com.android.incallui:id/decline_button",
                "com.android.incallui:id/reject_call_btn",
                "com.android.dialer:id/decline_button",
                "com.truecaller:id/caller_id_reject_call",
                "com.truecaller:id/decline_button",
                "com.miui.incallui:id/decline_btn",
                "com.miui.incallui:id/reject_btn",
                "com.oplus.dialer:id/decline_btn",
                "com.coloros.incallui:id/decline_btn",
                "com.vivo.incallui:id/decline",
                "com.vivo.phone:id/decline"
            )

            val keywords = listOf("decline", "reject", "dismiss", "swipe down to decline", "swipe left to decline", "cut", "kaat do", "hang up", "काटें", "अस्वीकार")

            for (root in callRoots) {
                // 1. Search view IDs
                for (id in idList) {
                    val nodes = root.findAccessibilityNodeInfosByViewId(id)
                    for (node in nodes) {
                        val viewId = node.viewIdResourceName ?: ""
                        if (viewId.contains("incoming_call_puck")) {
                            val rect = Rect()
                            node.getBoundsInScreen(rect)
                            val startX = rect.centerX().toFloat()
                            val startY = rect.centerY().toFloat()
                            val endY = (startY + 350f).coerceAtMost(resources.displayMetrics.heightPixels.toFloat() - 50f)
                            performSwipe(startX, startY, startX, endY)
                            Log.d(TAG, "✅ Swiped incoming_call_puck DOWN to decline")
                            safeRecycle(node)
                            return true
                        }
                        if (node.isClickable) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "✅ Clicked Phone Decline view ID ($id)")
                            safeRecycle(node)
                            return true
                        }
                        node.parent?.let { p ->
                            if (p.isClickable) {
                                p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                Log.d(TAG, "✅ Clicked Phone Decline parent for view ID ($id)")
                                safeRecycle(p)
                                safeRecycle(node)
                                return true
                            }
                            safeRecycle(p)
                        }
                        safeRecycle(node)
                    }
                }

                // 2. Search by text and contentDescription
                for (kw in keywords) {
                    val nodes = root.findAccessibilityNodeInfosByText(kw)
                    for (node in nodes) {
                        val text = (node.text?.toString() ?: "").lowercase()
                        val desc = (node.contentDescription?.toString() ?: "").lowercase()

                        if (desc.contains("swipe left") || text.contains("swipe left")) {
                            val rect = Rect()
                            node.getBoundsInScreen(rect)
                            val startX = rect.centerX().toFloat()
                            val startY = rect.centerY().toFloat()
                            performSwipe(startX, startY, (startX - 350f).coerceAtLeast(50f), startY)
                            Log.d(TAG, "✅ Swiped left to decline ($kw)")
                            safeRecycle(node)
                            return true
                        } else if (desc.contains("swipe down") || text.contains("swipe down")) {
                            val rect = Rect()
                            node.getBoundsInScreen(rect)
                            val startX = rect.centerX().toFloat()
                            val startY = rect.centerY().toFloat()
                            performSwipe(startX, startY, startX, (startY + 350f).coerceAtMost(resources.displayMetrics.heightPixels.toFloat() - 50f))
                            Log.d(TAG, "✅ Swiped down to decline ($kw)")
                            safeRecycle(node)
                            return true
                        }

                        if (node.isClickable) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "✅ Clicked Phone Decline button ($kw)")
                            safeRecycle(node)
                            return true
                        }
                        node.parent?.let { p ->
                            if (p.isClickable) {
                                p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                Log.d(TAG, "✅ Clicked Phone Decline parent button ($kw)")
                                safeRecycle(p)
                                safeRecycle(node)
                                return true
                            }
                            safeRecycle(p)
                        }
                        safeRecycle(node)
                    }
                }
            }

            // 3. Fallback: Swipe Down ONLY if full-screen dialer is confirmed
            val fullDialerRoot = callRoots.firstOrNull { (it.packageName?.toString() ?: "") in DIALER_PACKAGES }
            if (fullDialerRoot != null) {
                val displayMetrics = resources.displayMetrics
                val width = displayMetrics.widthPixels.toFloat()
                val height = displayMetrics.heightPixels.toFloat()
                performSwipe(width / 2f, height * 0.65f, width / 2f, height * 0.95f)
                Log.d(TAG, "✅ Dispatched Phone Swipe-Down in confirmed dialer window")
                return true
            }

            return false
        } catch (e: Exception) {
            Log.e(TAG, "❌ rejectPhoneCall failed: ${e.message}")
            return false
        }
    }

    private var speakerEnforcerJob: Job? = null

    fun startSpeakerphoneEnforcer(durationMs: Long = 8000L) {
        speakerEnforcerJob?.cancel()
        isSpeakerEnforcerRunning = true
        speakerEnforcerJob = scope.launch {
            Log.d(TAG, "📢 [SPEAKER_ENFORCER] Started speakerphone enforcer (duration=${durationMs}ms)...")
            val startTime = System.currentTimeMillis()

            // Try UI click scan with retry until clicked or timeout
            while (isActive && isSpeakerEnforcerRunning && (System.currentTimeMillis() - startTime < durationMs)) {
                val clicked = turnOnSpeakerInCall()
                if (clicked) {
                    Log.d(TAG, "📢 [SPEAKER_ENFORCER] Speaker successfully activated in UI!")
                    break
                }
                delay(300L)
            }
            isSpeakerEnforcerRunning = false
            Log.d(TAG, "📢 [SPEAKER_ENFORCER] Enforcer ended.")
        }
    }

    fun stopSpeakerphoneEnforcer() {
        isSpeakerEnforcerRunning = false
        speakerEnforcerJob?.cancel()
        speakerEnforcerJob = null
    }

    fun turnOnSpeakerInCall(): Boolean {
        try {
            val roots = getAllInteractiveRoots()
            val callRoots = roots.filter { root ->
                val pkg = root.packageName?.toString() ?: ""
                pkg in DIALER_PACKAGES || pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b" || pkg == "com.android.systemui"
            }
            if (callRoots.isEmpty()) return false

            val speakerKeywords = listOf(
                "speaker", "speakerphone", "loudspeaker", "स्पीकर", "लाउडस्पीकर",
                "handsfree", "hands-free", "hands free",
                "audio route", "audio_button", "speaker_button"
            )

            val speakerViewIds = listOf(
                "com.google.android.dialer:id/incall_audio_button",
                "com.google.android.dialer:id/audio_button",
                "com.google.android.dialer:id/speaker_button",
                "com.google.android.dialer:id/speakerphone_button",
                "com.android.incallui:id/audioButton",
                "com.android.incallui:id/speakerButton",
                "com.android.incallui:id/speaker",
                "com.android.incallui:id/btn_speaker",
                "com.android.dialer:id/incall_audio_button",
                "com.android.dialer:id/audioButton",
                "com.android.dialer:id/speakerButton",
                "com.samsung.android.incallui:id/speaker_button",
                "com.samsung.android.incallui:id/speaker_layout",
                "com.samsung.android.incallui:id/btn_speaker",
                "com.samsung.android.incallui:id/audio_btn",
                "com.samsung.android.incallui:id/speaker",
                "com.miui.incallui:id/speaker",
                "com.miui.incallui:id/btn_speaker",
                "com.miui.incallui:id/audio_btn",
                "com.xiaomi.incallui:id/speaker",
                "com.xiaomi.incallui:id/btn_speaker",
                "com.oplus.dialer:id/speaker_btn",
                "com.oplus.dialer:id/incall_speaker",
                "com.oplus.incallui:id/speaker",
                "com.oneplus.dialer:id/speaker_btn",
                "com.oneplus.incallui:id/speaker",
                "com.coloros.incallui:id/speaker",
                "com.coloros.incallui:id/btn_speaker",
                "com.realme.dialer:id/speaker_btn",
                "com.vivo.incallui:id/speaker",
                "com.vivo.phone:id/speaker",
                "com.vivo.phone:id/btn_speaker",
                "com.truecaller:id/speaker",
                "com.truecaller:id/incall_speaker",
                "com.whatsapp:id/speaker_btn",
                "com.whatsapp:id/call_speaker_btn",
                "com.whatsapp:id/toggle_speaker_btn",
                "com.whatsapp.w4b:id/speaker_btn",
                "com.whatsapp.w4b:id/call_speaker_btn"
            )

            fun isExplicitlyActiveSpeaker(node: AccessibilityNodeInfo, text: String, desc: String): Boolean {
                if (node.isCheckable) {
                    return node.isChecked
                }
                if (node.isSelected) return true

                val isActionToTurnOn = desc.contains("turn on") || desc.contains("switch to") ||
                        text.contains("turn on") || text.contains("switch to") ||
                        desc.contains("on karein") || text.contains("on karein")
                if (isActionToTurnOn) return false

                return desc.contains("speaker, on") || desc.contains("speakerphone, on") ||
                        desc.contains("speaker active") || desc.contains("speakerphone active") ||
                        desc.contains("speaker is on") || desc.contains("speakerphone is on") ||
                        desc.contains("selected, speaker") ||
                        (desc.contains("turn off") && (desc.contains("speaker") || desc.contains("loudspeaker")))
            }

            fun clickNodeOrParents(node: AccessibilityNodeInfo, label: String): Boolean {
                if (node.isClickable) {
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    Log.d(TAG, "✅ Clicked Speaker node directly: $label")
                    return true
                }
                var parent = node.parent
                var depth = 0
                while (parent != null && depth < 3) {
                    if (parent.isClickable) {
                        parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Log.d(TAG, "✅ Clicked Speaker parent (depth=$depth): $label")
                        safeRecycle(parent)
                        return true
                    }
                    val nextParent = parent.parent
                    safeRecycle(parent)
                    parent = nextParent
                    depth++
                }
                return false
            }

            // Step 1: Direct View ID check across confirmed dialer/call roots only
            for (root in callRoots) {
                for (id in speakerViewIds) {
                    val nodes = root.findAccessibilityNodeInfosByViewId(id)
                    for (node in nodes) {
                        val text = (node.text?.toString() ?: "").trim().lowercase()
                        val desc = (node.contentDescription?.toString() ?: "").trim().lowercase()

                        if (isExplicitlyActiveSpeaker(node, text, desc)) {
                            Log.d(TAG, "📢 Speaker is already ON for viewId=$id (desc='$desc')")
                            safeRecycle(node)
                            return true
                        }

                        if (clickNodeOrParents(node, "viewId=$id")) {
                            safeRecycle(node)
                            // If this button is a generic audio route chooser, keep enforcer running
                            // so the next scan clicks "Speaker" inside the popup menu.
                            val isAudioChooser = id.contains("audio_button") || id.contains("audioButton") || id.contains("audio_btn")
                            return !isAudioChooser
                        }
                        safeRecycle(node)
                    }
                }
            }

            // Step 2: Check for audio route popup / dialog choices (e.g. "Speaker" option in menu)
            val directChoiceKeywords = listOf("speaker", "speakerphone", "loudspeaker", "स्पीकर", "लाउडस्पीकर")
            for (root in callRoots) {
                for (choiceKw in directChoiceKeywords) {
                    val foundNodes = root.findAccessibilityNodeInfosByText(choiceKw)
                    for (node in foundNodes) {
                        val text = (node.text?.toString() ?: "").trim().lowercase()
                        val desc = (node.contentDescription?.toString() ?: "").trim().lowercase()
                        if (text == choiceKw || desc == choiceKw || text.contains(choiceKw) || desc.contains(choiceKw)) {
                            if (isExplicitlyActiveSpeaker(node, text, desc)) {
                                safeRecycle(node)
                                return true
                            }
                            if (clickNodeOrParents(node, "choiceText='$choiceKw'")) {
                                safeRecycle(node)
                                return true
                            }
                        }
                        safeRecycle(node)
                    }
                }
            }

            // Step 3: Recursive search by text / description
            fun searchAndClick(node: AccessibilityNodeInfo): Boolean {
                val text = (node.text?.toString() ?: "").trim().lowercase()
                val desc = (node.contentDescription?.toString() ?: "").trim().lowercase()
                val className = (node.className?.toString() ?: "").lowercase()

                val isMatch = speakerKeywords.any { kw ->
                    text.contains(kw) || desc.contains(kw)
                }

                if (isMatch) {
                    if (isExplicitlyActiveSpeaker(node, text, desc)) {
                        Log.d(TAG, "📢 Speaker is already ACTIVE: text='$text', desc='$desc'")
                        return true
                    }

                    if (clickNodeOrParents(node, "text='$text', desc='$desc', class='$className'")) {
                        return true
                    }
                }

                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    if (searchAndClick(child)) {
                        safeRecycle(child)
                        return true
                    }
                    safeRecycle(child)
                }
                return false
            }

            for (root in callRoots) {
                if (searchAndClick(root)) {
                    return true
                }
            }

            return false
        } catch (e: Exception) {
            Log.e(TAG, "❌ turnOnSpeakerInCall failed: ${e.message}")
            return false
        }
    }
}