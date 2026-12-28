package com.max.assistant

import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ═══════════════════════════════════════════════════════════════════════
 * UNIVERSAL SMART SCROLL ENGINE (PHASE 5)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Production-grade intelligent scrolling engine:
 * 1. Automatic Foreground App & Screen Content Detection (Reels/Shorts vs Normal Page).
 * 2. Safe Touch Corridor (avoids like, comment, share, avatar buttons on screen margins).
 * 3. Two-Tier Interaction: Semantic Accessibility Action ➔ Controlled Gesture Fallback.
 * 4. Multi-Step Continuous Scrolling with Adaptive Settling & Instant Cancellation.
 * 5. App-Specific Gesture Profiles for Instagram, YouTube, TikTok, Chrome, Reddit, etc.
 */
object SmartScrollEngine {
    private const val TAG = "SmartScrollEngine"

    private val isScrollingActive = AtomicBoolean(false)
    private var activeScrollJob: Job? = null

    // Known Short-Form Video App Packages
    private val INSTAGRAM_PKG = "com.instagram.android"
    private val YOUTUBE_PKG = "com.google.android.youtube"
    private val TIKTOK_PKGS = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.ss.android.ugc.aweme"
    )
    private val SNAPCHAT_PKG = "com.snapchat.android"
    private val FACEBOOK_PKG = "com.facebook.katana"

    // App Scroll Profile Registry
    private val PROFILES = mapOf(
        INSTAGRAM_PKG to ScrollProfile(
            packageName = INSTAGRAM_PKG,
            mode = ScrollMode.NORMAL,
            defaultDurationMs = 280L,
            settlingDelayMs = 450L,
            safeRegion = SafeRegion(minXPercent = 0.42f, maxXPercent = 0.58f, minYPercent = 0.25f, maxYPercent = 0.75f),
            swipeDistanceRatio = 0.45f
        ),
        YOUTUBE_PKG to ScrollProfile(
            packageName = YOUTUBE_PKG,
            mode = ScrollMode.NORMAL,
            defaultDurationMs = 260L,
            settlingDelayMs = 420L,
            safeRegion = SafeRegion(minXPercent = 0.40f, maxXPercent = 0.60f, minYPercent = 0.25f, maxYPercent = 0.75f),
            swipeDistanceRatio = 0.45f
        ),
        "in.amazon.mShop.android.shopping" to ScrollProfile(
            packageName = "in.amazon.mShop.android.shopping",
            mode = ScrollMode.NORMAL,
            defaultDurationMs = 300L,
            settlingDelayMs = 450L,
            safeRegion = SafeRegion(minXPercent = 0.35f, maxXPercent = 0.65f, minYPercent = 0.25f, maxYPercent = 0.75f),
            swipeDistanceRatio = 0.45f
        ),
        "com.amazon.mShop.android.shopping" to ScrollProfile(
            packageName = "com.amazon.mShop.android.shopping",
            mode = ScrollMode.NORMAL,
            defaultDurationMs = 300L,
            settlingDelayMs = 450L,
            safeRegion = SafeRegion(minXPercent = 0.35f, maxXPercent = 0.65f, minYPercent = 0.25f, maxYPercent = 0.75f),
            swipeDistanceRatio = 0.45f
        ),
        "com.android.chrome" to ScrollProfile(
            packageName = "com.android.chrome",
            mode = ScrollMode.PAGE,
            defaultDurationMs = 300L,
            settlingDelayMs = 350L,
            safeRegion = SafeRegion(minXPercent = 0.45f, maxXPercent = 0.55f, minYPercent = 0.30f, maxYPercent = 0.70f),
            swipeDistanceRatio = 0.40f
        ),
        "com.whatsapp" to ScrollProfile(
            packageName = "com.whatsapp",
            mode = ScrollMode.LIST,
            defaultDurationMs = 200L,
            settlingDelayMs = 220L,
            safeRegion = SafeRegion(minXPercent = 0.45f, maxXPercent = 0.55f, minYPercent = 0.24f, maxYPercent = 0.78f),
            swipeDistanceRatio = 0.52f
        ),
        "com.whatsapp.w4b" to ScrollProfile(
            packageName = "com.whatsapp.w4b",
            mode = ScrollMode.LIST,
            defaultDurationMs = 200L,
            settlingDelayMs = 220L,
            safeRegion = SafeRegion(minXPercent = 0.45f, maxXPercent = 0.55f, minYPercent = 0.24f, maxYPercent = 0.78f),
            swipeDistanceRatio = 0.52f
        )
    )

    private val DEFAULT_PROFILE = ScrollProfile(
        packageName = "generic",
        mode = ScrollMode.NORMAL,
        defaultDurationMs = 280L,
        settlingDelayMs = 400L,
        safeRegion = SafeRegion(minXPercent = 0.45f, maxXPercent = 0.55f, minYPercent = 0.25f, maxYPercent = 0.75f),
        swipeDistanceRatio = 0.42f
    )

    /**
     * Executes a scroll command asynchronously, respecting task cancellation.
     */
    suspend fun executeCommand(command: ScrollCommand, context: Context): ScrollExecutionResult = withContext(Dispatchers.IO) {
        val taskId = TaskCancellationManager.activeTaskId ?: ""

        // 1. Check lock screen
        if (MJAccessibilityService.isPhoneLocked(context)) {
            Log.w(TAG, "🔒 Screen is locked; cannot execute scroll")
            return@withContext ScrollExecutionResult(
                success = false,
                reason = "PHONE_LOCKED",
                spokenResponse = "Phone unlock karo Boss, lock screen pe scroll nahi kar sakti."
            )
        }

        // 2. Check Accessibility Service
        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.w(TAG, "⚠️ Accessibility service is disabled")
            return@withContext ScrollExecutionResult(
                success = false,
                reason = "ACCESSIBILITY_DISABLED",
                spokenResponse = "Boss, MAX ko screen scroll karne ke liye Accessibility permission chahiye."
            )
        }

        stopActiveScroll()
        isScrollingActive.set(true)
        activeScrollJob = coroutineContext[Job]

        val rootNode = try { service.rootInActiveWindow } catch (e: Exception) { null }
        val currentPkg = rootNode?.packageName?.toString() ?: ""
        val detectedMode = detectContentMode(currentPkg, rootNode, command.mode)
        rootNode?.let { safeRecycle(it) }

        // Feature on hold: Reels & Shorts scrolling disabled for now
        if (command.mode == ScrollMode.REEL || command.mode == ScrollMode.SHORTS ||
            detectedMode == ScrollMode.REEL || detectedMode == ScrollMode.SHORTS
        ) {
            isScrollingActive.set(false)
            Log.i(TAG, "⏸️ [SMART_SCROLL_HOLD] Reels/Shorts scroll feature is currently on hold")
            return@withContext ScrollExecutionResult(
                success = false,
                reason = "FEATURE_ON_HOLD",
                spokenResponse = "Boss, Reels aur Shorts scroll feature abhi hold par hai."
            )
        }

        Log.d(TAG, "🎬 [SMART_SCROLL_START] pkg='$currentPkg' detectedMode=$detectedMode command=$command taskId=$taskId")

        val profile = PROFILES[currentPkg] ?: DEFAULT_PROFILE
        var completedCount = 0

        try {
            for (step in 1..command.count) {
                if (!isScrollingActive.get() || TaskCancellationManager.isCancelled(taskId) || !isActive) {
                    Log.d(TAG, "🛑 [SCROLL_INTERRUPTED] Terminating scroll loop at step $step/${command.count}")
                    break
                }

                val stepSuccess = performSingleStep(service, command.direction, detectedMode, command.speed, profile)
                if (stepSuccess) {
                    completedCount++
                } else {
                    Log.w(TAG, "⚠️ Scroll step $step failed to dispatch")
                }

                if (step < command.count) {
                    val settleDelay = when (command.speed) {
                        ScrollSpeed.FAST -> (profile.settlingDelayMs * 0.7).toLong()
                        ScrollSpeed.SLOW -> (profile.settlingDelayMs * 1.5).toLong()
                        ScrollSpeed.NORMAL -> profile.settlingDelayMs
                    }
                    delay(settleDelay)
                }
            }
        } finally {
            isScrollingActive.set(false)
        }

        val wasCancelled = TaskCancellationManager.isCancelled(taskId)
        val isSuccess = completedCount > 0
        val isReelOrShort = (detectedMode == ScrollMode.REEL || detectedMode == ScrollMode.SHORTS)

        val responseMessage = when {
            wasCancelled -> "Scroll rok diya Boss."
            !isSuccess -> "Screen scroll nahi ho payi Boss."
            command.count == 1 -> {
                when (command.direction) {
                    ScrollDirection.NEXT, ScrollDirection.DOWN -> if (isReelOrShort) "Agli reel chala di Boss!" else "Neeche scroll kar diya Boss!"
                    ScrollDirection.PREVIOUS, ScrollDirection.UP -> if (isReelOrShort) "Pichli reel chala di Boss!" else "Upar scroll kar diya Boss!"
                }
            }
            else -> {
                if (isReelOrShort) "$completedCount reels scroll kar di Boss!" else "$completedCount baar scroll kar diya Boss!"
            }
        }

        return@withContext ScrollExecutionResult(
            success = isSuccess,
            reason = if (isSuccess) "SUCCESS" else "GESTURE_FAILED",
            completedCount = completedCount,
            spokenResponse = responseMessage
        )
    }

    /**
     * Immediately stops any running continuous scroll loop.
     */
    fun stopActiveScroll() {
        if (isScrollingActive.get()) {
            Log.d(TAG, "🛑 [STOP_SCROLL_REQUESTED] Halting scroll engine")
            isScrollingActive.set(false)
            activeScrollJob?.cancel()
            activeScrollJob = null
        }
    }

    fun isScrolling(): Boolean = isScrollingActive.get()
    fun hasActiveScroll(): Boolean = isScrollingActive.get()

    /**
     * Inspects active package and accessibility tree to identify whether the current screen is a short-form video feed.
     */
    private fun detectContentMode(
        packageName: String,
        rootNode: AccessibilityNodeInfo?,
        requestedMode: ScrollMode
    ): ScrollMode {
        // If the user or tool explicitly requested a specific mode, obey it
        if (requestedMode != ScrollMode.AUTO) {
            return requestedMode
        }

        if (TIKTOK_PKGS.contains(packageName)) {
            return ScrollMode.REEL
        }

        if (rootNode == null) return ScrollMode.NORMAL

        // 1. Instagram Reel Inspector (Require actual video player container, NOT bottom bar "Reels" tab button)
        if (packageName == INSTAGRAM_PKG) {
            val isReelView = hasMatchingViewId(rootNode, listOf(
                "layout_clips_item",
                "clips_video_container",
                "reel_viewer",
                "instagram_clips_viewer",
                "clips_swipe_refresh_container"
            ))
            if (isReelView) return ScrollMode.REEL
        }

        // 2. YouTube Shorts Inspector (Require actual shorts player container, NOT bottom bar "Shorts" tab button)
        if (packageName == YOUTUBE_PKG) {
            val isShortsView = hasMatchingViewId(rootNode, listOf(
                "shorts_container",
                "shorts_player_view",
                "reel_player_page_container",
                "reel_recycler"
            ))
            if (isShortsView) return ScrollMode.SHORTS
        }

        // 3. Web browsers
        if (packageName.contains("chrome") || packageName.contains("browser")) {
            return ScrollMode.PAGE
        }

        // 4. Messaging & Lists
        if (packageName.contains("whatsapp") || packageName.contains("messaging") || packageName.contains("settings")) {
            return ScrollMode.LIST
        }

        // 5. Default fallback is always standard NORMAL scrolling (never Reel)
        return ScrollMode.NORMAL
    }

    /**
     * Performs a single scroll or swipe action based on the selected mode.
     */
    private fun performSingleStep(
        service: MJAccessibilityService,
        direction: ScrollDirection,
        mode: ScrollMode,
        speed: ScrollSpeed,
        profile: ScrollProfile
    ): Boolean {
        // Priority 1: Semantic vertical scroll on the largest vertical scrollable container
        // (avoids WhatsApp horizontal filter chips, ViewPager2 tab switchers, and status strips!)
        if (mode == ScrollMode.NORMAL || mode == ScrollMode.LIST || mode == ScrollMode.PAGE) {
            val root = try { service.rootInActiveWindow } catch (e: Exception) { null }
            if (root != null) {
                val action = when (direction) {
                    ScrollDirection.NEXT, ScrollDirection.DOWN -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    ScrollDirection.PREVIOUS, ScrollDirection.UP -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                val screenH = service.resources.displayMetrics.heightPixels
                val screenW = service.resources.displayMetrics.widthPixels
                val scrollable = findBestVerticalScrollableNode(root, screenW, screenH, action)
                if (scrollable != null) {
                    val actionSuccess = scrollable.performAction(action)
                    val cls = scrollable.className?.toString() ?: ""
                    val id = scrollable.viewIdResourceName ?: ""
                    safeRecycle(scrollable)
                    safeRecycle(root)
                    if (actionSuccess) {
                        Log.d(TAG, "📜 [SEMANTIC_SCROLL_SUCCESS] action=$action cls=$cls id=$id")
                        return true
                    }
                } else {
                    safeRecycle(root)
                }
            }
        }

        // Priority 2: Controlled gesture dispatch in safe content region
        val isReelOrShort = (mode == ScrollMode.REEL || mode == ScrollMode.SHORTS)
        val adjustedProfile = if (isReelOrShort) {
            profile.copy(swipeDistanceRatio = 0.65f)
        } else {
            profile.copy(swipeDistanceRatio = maxOf(profile.swipeDistanceRatio, 0.48f))
        }
        return dispatchSafeGesture(service, direction, speed, adjustedProfile)
    }

    /**
     * Dispatches a calibrated gesture along the safe central vertical corridor.
     */
    private fun dispatchSafeGesture(
        service: MJAccessibilityService,
        direction: ScrollDirection,
        speed: ScrollSpeed,
        profile: ScrollProfile
    ): Boolean {
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val screenH = metrics.heightPixels.toFloat()

        // Center X inside safe bounds (e.g. 50% width, avoiding right-side action buttons)
        val safeX = (screenW * (profile.safeRegion.minXPercent + profile.safeRegion.maxXPercent) / 2f)

        val durationMs = when (speed) {
            ScrollSpeed.FAST -> 180L
            ScrollSpeed.SLOW -> 450L
            ScrollSpeed.NORMAL -> profile.defaultDurationMs
        }

        val (startY, endY) = when (direction) {
            ScrollDirection.NEXT, ScrollDirection.DOWN -> {
                val sY = screenH * profile.safeRegion.maxYPercent
                val eY = sY - (screenH * profile.swipeDistanceRatio)
                Pair(sY, eY.coerceAtLeast(screenH * profile.safeRegion.minYPercent))
            }
            ScrollDirection.PREVIOUS, ScrollDirection.UP -> {
                val sY = screenH * profile.safeRegion.minYPercent
                val eY = sY + (screenH * profile.swipeDistanceRatio)
                Pair(sY, eY.coerceAtMost(screenH * profile.safeRegion.maxYPercent))
            }
        }

        val path = Path().apply {
            moveTo(safeX, startY)
            lineTo(safeX, endY)
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val dispatched = service.dispatchGesture(gesture, null, null)
        Log.d(TAG, "👆 [GESTURE_DISPATCHED] dir=$direction start=($safeX,$startY) end=($safeX,$endY) dur=${durationMs}ms result=$dispatched")
        return dispatched
    }

    // ── Helper Inspection Utilities ──────────────────────────────────

    private fun findBestVerticalScrollableNode(
        root: AccessibilityNodeInfo,
        screenW: Int,
        screenH: Int,
        desiredAction: Int
    ): AccessibilityNodeInfo? {
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Long>>()

        fun collect(node: AccessibilityNodeInfo) {
            if (!node.isVisibleToUser) return
            val cls = node.className?.toString()?.lowercase() ?: ""
            val isHorizontalOnly = cls.contains("horizontalscrollview") || cls.contains("viewpager")
            if (node.isScrollable && !isHorizontalOnly) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val w = rect.width()
                val h = rect.height()
                val hasDesiredAction = node.actionList.any { it.id == desiredAction }
                // Must span a meaningful vertical portion of the screen (skips filter chips & status bars)
                if (w > screenW * 0.35f && h > screenH * 0.25f) {
                    var score = w.toLong() * h.toLong()
                    if (hasDesiredAction) score += 100_000_000L
                    if (cls.contains("recyclerview") || cls.contains("listview") || cls.contains("scrollview")) {
                        score += 50_000_000L
                    }
                    candidates.add(AccessibilityNodeInfo.obtain(node) to score)
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                collect(child)
                safeRecycle(child)
            }
        }

        collect(root)
        if (candidates.isEmpty()) return null
        val best = candidates.maxByOrNull { it.second }?.first
        candidates.forEach { if (it.first !== best) safeRecycle(it.first) }
        return best
    }

    private fun hasMatchingViewId(node: AccessibilityNodeInfo, keywords: List<String>): Boolean {
        val id = node.viewIdResourceName?.lowercase() ?: ""
        if (keywords.any { id.contains(it) }) return true

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = hasMatchingViewId(child, keywords)
            safeRecycle(child)
            if (found) return true
        }
        return false
    }

    private fun hasMatchingContentDesc(node: AccessibilityNodeInfo, keywords: List<String>): Boolean {
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        if (keywords.any { desc.contains(it) }) return true

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = hasMatchingContentDesc(child, keywords)
            safeRecycle(child)
            if (found) return true
        }
        return false
    }

    private fun safeRecycle(node: AccessibilityNodeInfo) {
        try { node.recycle() } catch (_: Exception) {}
    }

    data class ScrollExecutionResult(
        val success: Boolean,
        val reason: String,
        val completedCount: Int = 0,
        val spokenResponse: String = ""
    )
}
