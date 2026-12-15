package com.max.assistant

import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.GestureDescription
import kotlinx.coroutines.*

/**
 * ═══════════════════════════════════════════════════════════════════════
 * UNIVERSAL SCROLL MANAGER - WORKS EVERYWHERE ON INSTAGRAM
 * ═══════════════════════════════════════════════════════════════════════
 */
object ScrollManager {

    private const val TAG = "ScrollManager"

    private val ALWAYS_SWIPE_APPS = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    // ─────────────────────────────────────────────────────────────────
    // PUBLIC API
    // ─────────────────────────────────────────────────────────────────

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())

    fun scrollDown(context: Context, onResult: ((Boolean) -> Unit)? = null) {
        val cmd = ScrollCommand(direction = ScrollDirection.NEXT, count = 1)
        scope.launch {
            val res = SmartScrollEngine.executeCommand(cmd, context)
            onResult?.invoke(res.success)
        }
    }

    fun scrollUp(context: Context, onResult: ((Boolean) -> Unit)? = null) {
        val cmd = ScrollCommand(direction = ScrollDirection.PREVIOUS, count = 1)
        scope.launch {
            val res = SmartScrollEngine.executeCommand(cmd, context)
            onResult?.invoke(res.success)
        }
    }

    fun scrollDownTimes(context: Context, times: Int, onResult: ((Boolean) -> Unit)? = null) {
        val t = times.coerceIn(1, 20)
        val cmd = ScrollCommand(direction = ScrollDirection.NEXT, count = t)
        scope.launch {
            val res = SmartScrollEngine.executeCommand(cmd, context)
            onResult?.invoke(res.success)
        }
    }

    fun scrollUpTimes(context: Context, times: Int, onResult: ((Boolean) -> Unit)? = null) {
        val t = times.coerceIn(1, 20)
        val cmd = ScrollCommand(direction = ScrollDirection.PREVIOUS, count = t)
        scope.launch {
            val res = SmartScrollEngine.executeCommand(cmd, context)
            onResult?.invoke(res.success)
        }
    }

    fun stop() {
        SmartScrollEngine.stopActiveScroll()
    }

    // ─────────────────────────────────────────────────────────────────
    // SCROLL TO BOTTOM / TOP (COMPATIBLE WITH ALL ANDROID VERSIONS)
    // ─────────────────────────────────────────────────────────────────

    fun scrollToBottom(context: Context, onResult: ((Boolean) -> Unit)? = null) {
        val pkg = getCurrentPackage()
        Log.d(TAG, "📱 Scroll to bottom: $pkg")

        val maxAttempts = 40
        var attempt = 0
        var previousScrollY = -1
        val handler = Handler(Looper.getMainLooper())

        fun performScroll() {
            attempt++
            if (attempt > maxAttempts) {
                Log.d(TAG, "📱 Reached max attempts ($maxAttempts), stopping")
                onResult?.invoke(true)
                return
            }

            // Check if we're stuck (same position for 2 attempts)
            val currentScrollY = getCurrentScrollY()
            if (currentScrollY == previousScrollY && previousScrollY != -1) {
                Log.d(TAG, "📱 Scroll position not changing, reached bottom")
                onResult?.invoke(true)
                return
            }
            previousScrollY = currentScrollY

            Log.d(TAG, "📱 Scroll to bottom attempt $attempt/$maxAttempts, scrollY=$currentScrollY")

            when {
                ALWAYS_SWIPE_APPS.contains(pkg) -> {
                    doTikTokSwipe(forward = true) { success ->
                        handler.postDelayed({ performScroll() }, 350)
                    }
                }
                else -> {
                    if (tryActionScroll(true)) {
                        handler.postDelayed({ performScroll() }, 250)
                    } else {
                        tryNormalGestureScroll(true)
                        handler.postDelayed({ performScroll() }, 400)
                    }
                }
            }
        }

        performScroll()
    }

    fun scrollToTop(context: Context, onResult: ((Boolean) -> Unit)? = null) {
        val pkg = getCurrentPackage()
        Log.d(TAG, "📱 Scroll to top: $pkg")

        val maxAttempts = 40
        var attempt = 0
        var previousScrollY = -1
        val handler = Handler(Looper.getMainLooper())

        fun performScroll() {
            attempt++
            if (attempt > maxAttempts) {
                Log.d(TAG, "📱 Reached max attempts ($maxAttempts), stopping")
                onResult?.invoke(true)
                return
            }

            // Check if we're at top (scrollY is 0 or negative)
            val currentScrollY = getCurrentScrollY()
            if (currentScrollY <= 0) {
                Log.d(TAG, "📱 Already at top, scrollY=$currentScrollY")
                onResult?.invoke(true)
                return
            }

            if (currentScrollY == previousScrollY && previousScrollY != -1) {
                Log.d(TAG, "📱 Scroll position not changing, reached top")
                onResult?.invoke(true)
                return
            }
            previousScrollY = currentScrollY

            Log.d(TAG, "📱 Scroll to top attempt $attempt/$maxAttempts, scrollY=$currentScrollY")

            when {
                ALWAYS_SWIPE_APPS.contains(pkg) -> {
                    doTikTokSwipe(forward = false) { success ->
                        handler.postDelayed({ performScroll() }, 350)
                    }
                }
                else -> {
                    if (tryActionScroll(false)) {
                        handler.postDelayed({ performScroll() }, 250)
                    } else {
                        tryNormalGestureScroll(false)
                        handler.postDelayed({ performScroll() }, 400)
                    }
                }
            }
        }

        performScroll()
    }

    private fun performSwipeGesture(startYPercent: Float, endYPercent: Float, durationMs: Long): Boolean {
        val svc = MJAccessibilityService.instance ?: return false
        val metrics = svc.resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val h = metrics.heightPixels.toFloat()

        val startY = h * startYPercent
        val endY = h * endYPercent

        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val result = svc.dispatchGesture(gesture, null, null)
        Log.d(TAG, "👆 Swipe gesture from ${startYPercent}% to ${endYPercent}% (duration=${durationMs}ms): $result")
        return result
    }

    // ─────────────────────────────────────────────────────────────────
    // TIKTOK SWIPE
    // ─────────────────────────────────────────────────────────────────

    private fun doTikTokSwipe(forward: Boolean, onResult: ((Boolean) -> Unit)? = null) {
        val svc = MJAccessibilityService.instance ?: run { onResult?.invoke(false); return }
        val metrics = svc.resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val h = metrics.heightPixels.toFloat()

        val startY = if (forward) h * 0.75f else h * 0.25f
        val endY = if (forward) h * 0.25f else h * 0.75f
        val midY = (startY + endY) / 2f
        val arcOffset = if (forward) cx + 10f else cx - 10f

        val path = Path().apply {
            moveTo(cx, startY)
            quadTo(arcOffset, midY, cx, endY)
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, 450L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val result = svc.dispatchGesture(gesture, null, null)

        Log.d(TAG, "🎬 TikTok swipe ${if (forward) "DOWN" else "UP"}: $result")

        Handler(Looper.getMainLooper()).postDelayed({
            onResult?.invoke(result)
        }, 550)
    }

    private fun repeatTikTokSwipe(forward: Boolean, times: Int, onResult: ((Boolean) -> Unit)?) {
        var currentIndex = 0
        val handler = Handler(Looper.getMainLooper())

        fun doNext() {
            if (currentIndex >= times) {
                onResult?.invoke(true)
                return
            }

            doTikTokSwipe(forward) { success ->
                currentIndex++
                handler.postDelayed({ doNext() }, 600)
            }
        }

        doNext()
    }

    // ─────────────────────────────────────────────────────────────────
    // NORMAL APP SCROLL
    // ─────────────────────────────────────────────────────────────────

    private fun doNormalAppScroll(forward: Boolean, onResult: ((Boolean) -> Unit)?) {
        if (tryActionScroll(forward)) {
            onResult?.invoke(true)
        } else {
            tryNormalGestureScroll(forward)
            Handler(Looper.getMainLooper()).postDelayed({
                onResult?.invoke(true)
            }, 400)
        }
    }

    private fun repeatNormalScroll(forward: Boolean, times: Int, onResult: ((Boolean) -> Unit)?) {
        var currentIndex = 0
        val handler = Handler(Looper.getMainLooper())

        fun doNext() {
            if (currentIndex >= times) {
                onResult?.invoke(true)
                return
            }

            doNormalAppScroll(forward) { success ->
                currentIndex++
                handler.postDelayed({ doNext() }, 400)
            }
        }

        doNext()
    }

    // ─────────────────────────────────────────────────────────────────
    // SCROLL METHODS
    // ─────────────────────────────────────────────────────────────────

    private fun tryActionScroll(forward: Boolean): Boolean {
        val svc = MJAccessibilityService.instance ?: return false
        val root = svc.rootInActiveWindow ?: return false

        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }

        val scrollable = findScrollableNode(root)
        val result = scrollable?.performAction(action) ?: false

        scrollable?.recycle()
        root.recycle()

        return result
    }

    private fun tryNormalGestureScroll(forward: Boolean): Boolean {
        val svc = MJAccessibilityService.instance ?: return false
        val metrics = svc.resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val h = metrics.heightPixels.toFloat()

        val startY = if (forward) h * 0.7f else h * 0.3f
        val endY = if (forward) h * 0.3f else h * 0.7f

        val path = Path().apply { moveTo(cx, startY); lineTo(cx, endY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 300L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        return svc.dispatchGesture(gesture, null, null)
    }

    private fun tryReelsEdgeSwipe(forward: Boolean): Boolean {
        val svc = MJAccessibilityService.instance ?: return false
        val metrics = svc.resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels

        val startX = (screenWidth / 2).toFloat()
        val startY = if (forward) screenHeight * 0.92f else screenHeight * 0.08f
        val endX = (screenWidth / 2).toFloat()
        val endY = if (forward) screenHeight * 0.08f else screenHeight * 0.92f

        val path = Path().apply {
            moveTo(startX, startY)
            val midX = if (forward) startX + 10f else startX - 10f
            val midY = (startY + endY) / 2
            quadTo(midX, midY, endX, endY)
        }

        val duration = 500L
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        return svc.dispatchGesture(gesture, null, null)
    }

    private fun tryMultiStepSwipe(forward: Boolean, onResult: ((Boolean) -> Unit)?) {
        val svc = MJAccessibilityService.instance ?: run { onResult?.invoke(false); return }
        val metrics = svc.resources.displayMetrics
        val screenHeight = metrics.heightPixels.toFloat()
        val centerX = (metrics.widthPixels / 2).toFloat()

        val steps = 3
        val stepDuration = 200L
        val builder = GestureDescription.Builder()

        val startY = if (forward) screenHeight * 0.85f else screenHeight * 0.15f
        val endY = if (forward) screenHeight * 0.15f else screenHeight * 0.85f
        val stepDistance = (endY - startY) / steps

        for (i in 0 until steps) {
            val stepStartY = startY + (stepDistance * i)
            val stepEndY = startY + (stepDistance * (i + 1))
            val offset = i * stepDuration

            val path = Path().apply {
                moveTo(centerX, stepStartY)
                lineTo(centerX, stepEndY)
            }

            val stroke = GestureDescription.StrokeDescription(path, offset, stepDuration)
            builder.addStroke(stroke)
        }

        val gesture = builder.build()
        val result = svc.dispatchGesture(gesture, null, null)

        Handler(Looper.getMainLooper()).postDelayed({
            onResult?.invoke(result)
        }, (steps * stepDuration) + 200)
    }

    // ─────────────────────────────────────────────────────────────────
    // HELPER FUNCTIONS
    // ─────────────────────────────────────────────────────────────────

    private fun getCurrentPackage(): String {
        val root = MJAccessibilityService.instance?.rootInActiveWindow ?: return ""
        val pkg = root.packageName?.toString() ?: ""
        root.recycle()
        return pkg
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable && node.isVisibleToUser) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 100 && rect.height() > 100) {
                return node
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findScrollableNode(child)
            if (found != null) {
                child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    /**
     * Get current scroll position (works on all Android versions)
     * Returns -1 if cannot determine
     */
    private fun getCurrentScrollY(): Int {
        val svc = MJAccessibilityService.instance ?: return -1
        val root = svc.rootInActiveWindow ?: return -1

        val scrollable = findScrollableNode(root)
        if (scrollable == null) {
            root.recycle()
            return -1
        }

        val rect = Rect()
        scrollable.getBoundsInScreen(rect)
        scrollable.recycle()
        root.recycle()

        // Return top position as scroll indicator
        return rect.top
    }
}