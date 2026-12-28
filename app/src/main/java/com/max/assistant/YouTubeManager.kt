package com.max.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo

object YouTubeManager {

    private const val TAG = "YouTubeManager"
    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    private const val POLL_INTERVAL_MS = 200L
    private const val MAX_POLL_TIME_MS = 15_000L
    private const val MAX_POLL_ATTEMPTS = (MAX_POLL_TIME_MS / POLL_INTERVAL_MS).toInt()
    private const val STABILIZATION_DELAY_MS = 1200L

    private var currentQuery: String = ""

    @Volatile
    private var activeTaskId: String? = null

    fun searchAndPlay(context: Context, query: String, taskId: String, onResult: (String) -> Unit) {
        val cleanQuery = if (query.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(query)
        } else {
            query
        }
        Log.d(TAG, "🔍 YouTube search: '$cleanQuery' (raw: '$query')")
        currentQuery = cleanQuery
        activeTaskId = taskId

        if (!checkAccessibilityService(context, onResult)) return

        val opened = openYouTube(context)
        if (!opened) {
            onResult("Boss, YouTube install nahi hai.")
            return
        }

        Log.d(TAG, "✅ YouTube opened")
        startSmartSearchButtonPolling(onResult = onResult, attemptCount = 0, firstDetection = true)
    }

    private fun openYouTube(context: Context): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(YOUTUBE_PACKAGE) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun startSmartSearchButtonPolling(onResult: (String) -> Unit, attemptCount: Int, firstDetection: Boolean) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | YouTube search button polling cancelled.")
            onResult("YouTube task cancelled.")
            return
        }
        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            onResult("Boss, YouTube search button nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSearchButtonPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("youtube")) {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSearchButtonPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val searchButton = findSearchButton(root)

        if (searchButton != null) {
            if (firstDetection) {
                Log.d(TAG, "✅ Search button detected! Stabilizing...")
                searchButton.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartSearchButtonPolling(onResult, 0, firstDetection = false)
                }, STABILIZATION_DELAY_MS)
            } else {
                Log.d(TAG, "✅ Clicking search button")
                searchButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                searchButton.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartSearchFieldPolling(onResult, 0, firstDetection = true)
                }, 500)
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSearchButtonPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startSmartSearchFieldPolling(onResult: (String) -> Unit, attemptCount: Int, firstDetection: Boolean) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | YouTube search field polling cancelled.")
            onResult("YouTube task cancelled.")
            return
        }
        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            onResult("Boss, YouTube search field nahi mil raha.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSearchFieldPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val searchField = findSearchField(root)

        if (searchField != null) {
            if (firstDetection) {
                Log.d(TAG, "✅ Search field detected! Stabilizing...")
                searchField.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartSearchFieldPolling(onResult, 0, firstDetection = false)
                }, STABILIZATION_DELAY_MS)
            } else {
                Log.d(TAG, "✅ Typing query: '$currentQuery'")
                searchField.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                searchField.performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, currentQuery)
                    }
                )
                searchField.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartSuggestionPolling(onResult, 0, firstDetection = true)
                }, 1000)
            }
        } else {
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSearchFieldPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun startSmartSuggestionPolling(onResult: (String) -> Unit, attemptCount: Int, firstDetection: Boolean) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | YouTube suggestion polling cancelled.")
            onResult("YouTube task cancelled.")
            return
        }
        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= 50) {
            Log.w(TAG, "⚠️ No suggestions - submitting search directly")
            service.pressEnterOnFocusedNode()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartFirstVideoPolling(onResult, 0, firstDetection = true)
            }, 1500)
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSuggestionPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
            return
        }

        val firstSuggestion = findFirstSuggestion(root)

        if (firstSuggestion != null) {
            if (firstDetection) {
                Log.d(TAG, "✅ First suggestion detected! Stabilizing...")
                firstSuggestion.recycle()
                root.recycle()

                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartSuggestionPolling(onResult, 0, firstDetection = false)
                }, STABILIZATION_DELAY_MS)
            } else {
                Log.d(TAG, "✅ Clicking first suggestion")
                val clicked = firstSuggestion.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                Log.d(TAG, if (clicked) "✅ Suggestion clicked!" else "❌ Click failed!")

                firstSuggestion.recycle()
                root.recycle()

                if (clicked) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        startSmartFirstVideoPolling(onResult, 0, firstDetection = true)
                    }, 1500)
                }
            }
        } else {
            if (attemptCount % 5 == 0) {
                Log.d(TAG, "⏳ Waiting for suggestions... (${attemptCount * POLL_INTERVAL_MS}ms)")
            }
            root.recycle()
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartSuggestionPolling(onResult, attemptCount + 1, firstDetection)
            }, POLL_INTERVAL_MS)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // SMART VIDEO FINDER: SCROLL IF STUCK IN SHORTS
    // ═══════════════════════════════════════════════════════════════════════

    // ═══════════════════════════════════════════════════════════════════════
    // SMART VIDEO FINDER: SKIP SHORTS & SCROLL UNTIL REGULAR LONG VIDEO
    // ═══════════════════════════════════════════════════════════════════════

    private fun startSmartFirstVideoPolling(
        onResult: (String) -> Unit,
        attemptCount: Int,
        firstDetection: Boolean,
        scrollCount: Int = 0
    ) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | YouTube video polling cancelled.")
            onResult("YouTube task cancelled.")
            return
        }
        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            onResult("Boss, koi video nahi mila.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Handler(Looper.getMainLooper()).postDelayed({
                startSmartFirstVideoPolling(onResult, attemptCount + 1, firstDetection, scrollCount)
            }, POLL_INTERVAL_MS)
            return
        }

        val displayMetrics = service.resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels

        // Debug logs on first few attempts
        if (attemptCount < 2) {
            Log.d(TAG, "═══ YOUTUBE SEARCH RESULTS ATTEMPT $attemptCount (scrolls=$scrollCount) ═══")
            logAllTextViews(root)
        }

        // Check what's on screen: Shorts or Regular long videos (excluding Ads/Sponsored)?
        val analysis = analyzeScreenContent(root, screenWidth)
        val shorts = analysis.shorts
        val regularVideos = analysis.videos
        val adsSkipped = analysis.adsSkipped

        Log.d(TAG, "📊 Screen analysis: ${shorts.size} shorts, ${regularVideos.size} regular long videos, $adsSkipped ads skipped, query='$currentQuery'")

        val minShortsTop = if (shorts.isNotEmpty()) {
            shorts.minOf {
                val b = Rect()
                it.getBoundsInScreen(b)
                b.top
            }
        } else {
            Int.MAX_VALUE
        }

        val firstVideo = regularVideos.firstOrNull()
        val firstVideoBounds = Rect()
        firstVideo?.getBoundsInScreen(firstVideoBounds)

        val shortsAtTop = shorts.isNotEmpty() && (
            regularVideos.isEmpty() ||
            minShortsTop < firstVideoBounds.top ||
            firstVideoBounds.top > 1600
        )
        val shouldScrollPastTopAdsOrShorts = (shortsAtTop || (regularVideos.isEmpty() && adsSkipped > 0)) && scrollCount < 10

        when {
            // Case 1: Shorts or Ads are at the top with no clean organic video -> SCROLL DOWN!
            shouldScrollPastTopAdsOrShorts -> {
                Log.d(TAG, "⚠️ Shorts/Ads detected at top (shortsTop=$minShortsTop, adsSkipped=$adsSkipped, videoTop=${firstVideoBounds.top}) - scrolling down (scroll #$scrollCount)...")
                shorts.forEach { safeRecycle(it) }
                regularVideos.forEach { safeRecycle(it) }
                safeRecycle(root)

                // Swipe up to scroll down through the feed past the Shorts
                performScrollDown(service)

                // Wait for scroll animation to settle, then re-check screen
                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartFirstVideoPolling(onResult, attemptCount + 1, firstDetection, scrollCount = scrollCount + 1)
                }, 750L)
            }

            // Case 2: Clean regular long video found and ready to play!
            regularVideos.isNotEmpty() -> {
                val targetVideo = regularVideos.first()
                val targetBounds = Rect()
                targetVideo.getBoundsInScreen(targetBounds)
                val targetText = extractCardText(targetVideo).take(100)

                if (firstDetection) {
                    Log.d(TAG, "✅ Best matched regular video found at y=${targetBounds.top}: '$targetText'! Stabilizing before click...")
                    regularVideos.forEach { safeRecycle(it) }
                    shorts.forEach { safeRecycle(it) }
                    safeRecycle(root)

                    Handler(Looper.getMainLooper()).postDelayed({
                        startSmartFirstVideoPolling(onResult, 0, firstDetection = false, scrollCount = scrollCount)
                    }, STABILIZATION_DELAY_MS)
                } else {
                    Log.d(TAG, "✅ Clicking best matched regular video at (${targetBounds.centerX()}, ${targetBounds.centerY()}): '$targetText'")
                    var clicked = targetVideo.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (!clicked) {
                        var p = targetVideo.parent
                        var depth = 0
                        while (p != null && depth < 3 && !clicked) {
                            if (p.isClickable) {
                                clicked = p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            }
                            val next = p.parent
                            safeRecycle(p)
                            p = next
                            depth++
                        }
                        if (p != null) safeRecycle(p)
                    }
                    if (!clicked) {
                        Log.d(TAG, "⚠️ Accessibility node click returned false, tapping via coordinates...")
                        clicked = service.tapGestureAt(targetBounds.centerX().toFloat(), targetBounds.centerY().toFloat())
                    }

                    Log.d(TAG, if (clicked) "✅ Regular video clicked successfully!" else "❌ Video click failed!")

                    regularVideos.forEach { safeRecycle(it) }
                    shorts.forEach { safeRecycle(it) }
                    safeRecycle(root)

                    if (clicked) {
                        onResult("YouTube pe video chala diya Boss!")
                    } else {
                        onResult("Video play karne mein dikkat aayi Boss.")
                    }
                }
            }

            // Case 3: Only shorts found and max scroll limit reached -> fallback to report
            shorts.isNotEmpty() && scrollCount >= 10 -> {
                Log.w(TAG, "⚠️ Max scrolls reached without finding a regular video.")
                shorts.forEach { it.recycle() }
                regularVideos.forEach { it.recycle() }
                root.recycle()
                onResult("Boss, search results mein sirf Shorts mil rahe hain, koi long video nahi mila.")
            }

            // Case 4: Nothing found yet -> keep polling
            else -> {
                if (attemptCount % 10 == 0) {
                    Log.d(TAG, "⏳ Looking for video content... (${attemptCount * POLL_INTERVAL_MS}ms)")
                }
                shorts.forEach { it.recycle() }
                regularVideos.forEach { it.recycle() }
                root.recycle()
                Handler(Looper.getMainLooper()).postDelayed({
                    startSmartFirstVideoPolling(onResult, attemptCount + 1, firstDetection, scrollCount)
                }, POLL_INTERVAL_MS)
            }
        }
    }

    private data class ScreenAnalysisResult(
        val shorts: List<AccessibilityNodeInfo>,
        val videos: List<AccessibilityNodeInfo>,
        val adsSkipped: Int
    )

    private fun isAdMarkerText(raw: String): Boolean {
        val s = raw.lowercase().trim()
        if (s.isBlank()) return false
        return s == "ad" ||
            s == "ads" ||
            s == "sponsored" ||
            s == "promoted" ||
            s.startsWith("ad •") ||
            s.startsWith("ad ·") ||
            s.startsWith("sponsored •") ||
            s.startsWith("sponsored ·") ||
            s.contains("ad •") ||
            s.contains("ad ·") ||
            s.contains("sponsored") ||
            s.contains("visit advertiser") ||
            s.contains("visit site") ||
            s.contains("shop now") ||
            s.contains("install") ||
            s.contains("book now")
    }

    private fun hasAdBadgeInSubtree(node: AccessibilityNodeInfo, depth: Int = 0): Boolean {
        val desc = node.contentDescription?.toString().orEmpty()
        val txt = node.text?.toString().orEmpty()
        val resId = node.viewIdResourceName?.toString().orEmpty().lowercase()
        if (isAdMarkerText(desc) || isAdMarkerText(txt)) return true
        if (resId.contains("ad_badge") || resId.contains("sponsored") || resId.contains("promoted") ||
            resId.contains("sparkle_ad") || resId.contains("ad_cta")
        ) {
            return true
        }
        if (depth >= 4) return false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = hasAdBadgeInSubtree(child, depth + 1)
            child.recycle()
            if (hit) return true
        }
        return false
    }

    private fun collectAdBadgeBounds(node: AccessibilityNodeInfo, out: MutableList<Rect>, depth: Int = 0) {
        if (node.isVisibleToUser) {
            val desc = node.contentDescription?.toString().orEmpty()
            val txt = node.text?.toString().orEmpty()
            val resId = node.viewIdResourceName?.toString().orEmpty().lowercase()
            if (isAdMarkerText(desc) || isAdMarkerText(txt) ||
                resId.contains("ad_badge") || resId.contains("sponsored") || resId.contains("promoted")
            ) {
                val b = Rect()
                node.getBoundsInScreen(b)
                if (b.top > 160 && b.height() > 0 && b.width() > 0) {
                    out.add(b)
                }
            }
        }
        if (depth >= 10) return
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectAdBadgeBounds(child, out, depth + 1)
            child.recycle()
        }
    }

    /**
     * Analyze screen: Separate Shorts from Regular Long videos while skipping Ads/Sponsored cards.
     */
    private fun analyzeScreenContent(root: AccessibilityNodeInfo, screenWidth: Int): ScreenAnalysisResult {
        val allClickables = mutableListOf<AccessibilityNodeInfo>()
        collectAllVideoClickables(root, allClickables, screenWidth)
        val adBadgeBounds = mutableListOf<Rect>()
        collectAdBadgeBounds(root, adBadgeBounds)

        val shorts = mutableListOf<AccessibilityNodeInfo>()
        val videos = mutableListOf<AccessibilityNodeInfo>()
        var adsSkipped = 0

        for (node in allClickables) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)

            val overlapsAdBadge = adBadgeBounds.any { adRect ->
                Rect.intersects(bounds, adRect) ||
                    (adRect.top >= bounds.top - 40 && adRect.bottom <= bounds.bottom + 140 && bounds.width() >= screenWidth * 0.5f)
            }
            if (overlapsAdBadge || hasAdBadgeInSubtree(node)) {
                adsSkipped++
                Log.d(TAG, "🚫 Skipping Ad/Sponsored card at y=${bounds.top}..${bounds.bottom}")
                node.recycle()
                continue
            }

            val isShort = isShortsContent(node, bounds, screenWidth)
            val isVideo = !isShort && isRegularLongVideo(node, bounds, screenWidth)

            when {
                isVideo -> videos.add(node)
                isShort -> shorts.add(node)
                else -> node.recycle()
            }
        }

        // Sort videos by semantic text relevance against currentQuery, then vertical position
        shorts.sortBy { val b = Rect(); it.getBoundsInScreen(b); b.top }
        val scoredVideos = videos.map { node ->
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val cardText = extractCardText(node)
            val score = scoreVideoMatch(cardText, currentQuery, bounds.top)
            Log.d(TAG, "🎯 Video candidate score=$score y=${bounds.top} text='${cardText.take(80)}'")
            Triple(node, score, bounds.top)
        }.sortedWith(compareByDescending<Triple<AccessibilityNodeInfo, Int, Int>> { it.second }.thenBy { it.third })

        val rankedVideos = scoredVideos.map { it.first }
        return ScreenAnalysisResult(shorts = shorts, videos = rankedVideos, adsSkipped = adsSkipped)
    }

    private fun safeRecycle(node: AccessibilityNodeInfo?) {
        if (node == null) return
        try { node.recycle() } catch (_: Exception) {}
    }

    private fun extractCardText(node: AccessibilityNodeInfo, maxDepth: Int = 6): String {
        val parts = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        fun walk(curr: AccessibilityNodeInfo?, depth: Int) {
            if (curr == null || depth > maxDepth) return
            val t = curr.text?.toString()?.trim()
            val d = curr.contentDescription?.toString()?.trim()
            if (!t.isNullOrBlank() && seen.add(t.lowercase())) parts.add(t)
            if (!d.isNullOrBlank() && seen.add(d.lowercase())) parts.add(d)
            for (i in 0 until curr.childCount) {
                val c = curr.getChild(i) ?: continue
                walk(c, depth + 1)
                safeRecycle(c)
            }
        }
        walk(node, 0)
        return parts.joinToString(" ")
    }

    private fun scoreVideoMatch(cardText: String, query: String, topY: Int): Int {
        val lowerCard = cardText.lowercase()
        val lowerQuery = query.lowercase().trim()
        if (lowerQuery.isBlank()) return 0

        var score = 0

        // Penalize non-video/channel-only/mix cards
        if (lowerCard.contains("subscribe") && !lowerCard.contains("views") && !lowerCard.contains("ago")) {
            score -= 80
        }
        if (lowerCard.contains("short") && lowerCard.contains("views") && !lowerCard.contains("minutes")) {
            score -= 40
        }

        // Exact phrase match bonus
        if (lowerCard.contains(lowerQuery)) {
            score += 120
        }

        val stopWords = setOf(
            "the", "a", "an", "on", "in", "of", "for", "to", "and", "or",
            "youtube", "yt", "video", "play", "chalao", "chala", "baja", "bajao",
            "ka", "ki", "ko", "ke", "me", "mein", "par", "pe", "se", "dikhao", "show"
        )
        val queryTokens = lowerQuery.split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 && it !in stopWords }
            .distinct()

        var matchedTokens = 0
        for (tok in queryTokens) {
            if (lowerCard.contains(tok)) {
                matchedTokens++
                score += 30
            }
        }
        if (queryTokens.isNotEmpty() && matchedTokens == queryTokens.size) {
            score += 50
        }

        // Reward cards that clearly look like playable YouTube videos (duration/views/timestamp metadata)
        if (lowerCard.contains("views") || lowerCard.contains("ago") ||
            lowerCard.contains("minute") || lowerCard.contains("second") ||
            Regex("\\b\\d{1,2}:\\d{2}\\b").containsMatchIn(lowerCard)
        ) {
            score += 20
        }

        // Small position tie-breaker favoring higher results on screen
        score += (3000 - topY.coerceIn(0, 3000)) / 300
        return score
    }

    private fun isShortsContent(node: AccessibilityNodeInfo, bounds: Rect, screenWidth: Int): Boolean {
        val desc = (node.contentDescription?.toString() ?: "").lowercase()
        val text = (node.text?.toString() ?: "").lowercase()
        val viewId = (node.viewIdResourceName?.toString() ?: "").lowercase()

        // 1. Explicit Shorts markers
        if (desc.contains("play short") || desc.contains("#shorts") || desc.contains("shorts") ||
            text.contains("shorts") || viewId.contains("shorts") || viewId.contains("reel")) {
            return true
        }

        // 2. Aspect ratio: Shorts are tall/portrait (height > width * 1.15)
        if (bounds.width() > 0 && bounds.height() > bounds.width() * 1.15f) {
            return true
        }

        // 3. Narrow thumbnail cards in grid/row (width < 55% of screen width)
        if (bounds.width() < screenWidth * 0.55f && bounds.height() > 200) {
            return true
        }

        // 4. Check child nodes
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childDesc = (child.contentDescription?.toString() ?: "").lowercase()
            val childText = (child.text?.toString() ?: "").lowercase()
            val childId = (child.viewIdResourceName?.toString() ?: "").lowercase()
            val isChildShort = childDesc.contains("short") || childText.contains("short") || childId.contains("short")
            child.recycle()
            if (isChildShort) return true
        }

        return false
    }

    private fun isRegularLongVideo(node: AccessibilityNodeInfo, bounds: Rect, screenWidth: Int): Boolean {
        if (!node.isClickable || !node.isVisibleToUser || !node.isEnabled) return false

        val desc = (node.contentDescription?.toString() ?: "").lowercase()

        // Filter out navigation, system buttons, ads
        if (desc.contains("navigate") || desc.contains("home") || desc.contains("create") ||
            desc.contains("subscriptions") || desc.contains("you") || desc.contains("cast") ||
            desc.contains("voice") || desc.contains("search") || desc.contains("more options") ||
            desc.contains("ad •") || desc.contains("sponsored")) {
            return false
        }

        // Filter out channels without video
        if (desc.contains("channel") && !desc.contains("video") && !desc.contains("views")) {
            return false
        }

        // Must span substantial width (landscape card)
        if (bounds.width() < screenWidth * 0.60f) return false

        // Not portrait
        if (bounds.height() > bounds.width() * 1.1f) return false

        // In active content area (not header/footer bars)
        if (bounds.top < 180 || bounds.height() < 120) return false

        return true
    }

    /**
     * Perform scroll down gesture to escape Shorts feed
     */
    private fun performScrollDown(service: MJAccessibilityService) {
        try {
            Log.d(TAG, "📜 Swiping up to scroll search results down past Shorts...")
            val scrolled = service.swipeUpToScroll(distancePx = 950f, durationMs = 280L)
            if (!scrolled) {
                val root = service.rootInActiveWindow
                if (root != null) {
                    val scrollableNode = findScrollableNode(root)
                    scrollableNode?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    scrollableNode?.recycle()
                    root.recycle()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Scroll error: ${e.message}")
        }
    }

    /**
     * Find scrollable container in node tree
     */
    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable && node.isVisibleToUser) {
            return node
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
     * Collect ALL video clickables (both Shorts and Regular)
     */
    private fun collectAllVideoClickables(
        node: AccessibilityNodeInfo,
        list: MutableList<AccessibilityNodeInfo>,
        screenWidth: Int
    ) {
        val desc = (node.contentDescription?.toString() ?: "").lowercase()

        if (node.isClickable && node.isVisibleToUser && node.isEnabled) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)

            val inContentArea = bounds.top > 180 && bounds.bottom < 2600

            val isNavigation = desc.contains("navigate", ignoreCase = true) ||
                    desc.contains("home", ignoreCase = true) ||
                    desc.contains("create", ignoreCase = true) ||
                    desc.contains("subscriptions", ignoreCase = true) ||
                    desc.contains("you", ignoreCase = true) ||
                    desc.contains("cast", ignoreCase = true) ||
                    desc.contains("voice", ignoreCase = true) ||
                    desc.contains("search", ignoreCase = true) ||
                    desc.contains("more options", ignoreCase = true)

            val isAd = desc.contains("ad •", ignoreCase = true) ||
                    desc.contains("sponsored", ignoreCase = true)

            val isTooSmall = bounds.width() < 120 || bounds.height() < 120

            if (inContentArea && !isNavigation && !isAd && !isTooSmall) {
                list.add(node)
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectAllVideoClickables(child, list, screenWidth)
        }
    }

    private fun logAllTextViews(root: AccessibilityNodeInfo) {
        val texts = mutableListOf<String>()
        collectTextViewsForLog(root, texts)

        Log.d(TAG, "Found ${texts.size} TextViews:")
        texts.take(10).forEach { Log.d(TAG, "  $it") }
        Log.d(TAG, "═══════════════════════")
    }

    private fun collectTextViewsForLog(node: AccessibilityNodeInfo, list: MutableList<String>) {
        val className = node.className?.toString() ?: ""
        val text = node.text?.toString() ?: ""

        if (className.contains("TextView") && text.length > 5 && node.isVisibleToUser) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            list.add("TextView: \"${text.take(30)}\" y=${bounds.top}")
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectTextViewsForLog(child, list)
        }
    }

    private fun findSearchButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val searchDescs = listOf("Search", "search")
        val byDesc = findNodeByDescriptionsExcludingVoice(root, searchDescs)
        if (byDesc != null) return byDesc

        val searchIds = listOf(
            "com.google.android.youtube:id/menu_item_1",
            "com.google.android.youtube:id/search"
        )

        for (id in searchIds) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { node ->
                val desc = node.contentDescription?.toString() ?: ""
                node.isClickable && node.isVisibleToUser &&
                        !desc.contains("voice", ignoreCase = true)
            }
            if (found != null) return found
        }
        return null
    }

    private fun findSearchField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val editableFields = mutableListOf<AccessibilityNodeInfo>()
        collectEditableFields(root, editableFields)
        return editableFields.firstOrNull()
    }

    private fun findFirstSuggestion(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val suggestions = mutableListOf<AccessibilityNodeInfo>()
        collectSuggestionViewGroups(root, suggestions)

        if (suggestions.isNotEmpty()) {
            Log.d(TAG, "✅ Found ${suggestions.size} suggestion ViewGroups")
            return suggestions.first()
        }
        return null
    }

    private fun collectSuggestionViewGroups(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        val className = node.className?.toString() ?: ""

        if (className.contains("ViewGroup") && node.isClickable && node.isVisibleToUser) {
            val hasTextChild = hasTextViewChild(node)
            if (hasTextChild) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                if (bounds.height() > 40 && bounds.width() > 200) {
                    list.add(node)
                }
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectSuggestionViewGroups(child, list)
        }
    }

    private fun hasTextViewChild(node: AccessibilityNodeInfo): Boolean {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val className = child.className?.toString() ?: ""
            val text = child.text?.toString() ?: ""
            val desc = child.contentDescription?.toString() ?: ""

            if (className.contains("TextView") && text.isNotBlank() &&
                !desc.contains("Edit suggestion", ignoreCase = true)) {
                child.recycle()
                return true
            }
            child.recycle()
        }
        return false
    }

    private fun collectEditableFields(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        if (node.isEditable && node.isVisibleToUser) list.add(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditableFields(child, list)
        }
    }

    private fun findNodeByDescriptionsExcludingVoice(node: AccessibilityNodeInfo, descriptions: List<String>): AccessibilityNodeInfo? {
        val desc = node.contentDescription?.toString() ?: ""

        if (node.isClickable && node.isVisibleToUser) {
            val matches = descriptions.any { desc.contains(it, ignoreCase = true) }
            val isVoice = desc.contains("voice", ignoreCase = true)

            if (matches && !isVoice) return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByDescriptionsExcludingVoice(child, descriptions)
            if (found != null) return found
            child.recycle()
        }
        return null
    }

    private fun checkAccessibilityService(context: Context, onResult: (String) -> Unit): Boolean {
        val service = MJAccessibilityService.instance
        if (service == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            onResult("Accessibility service abhi off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke Settings se Vash AI Voice Assistant ON kar dein.")
            return false
        }
        return true
    }


    private fun findNodeByTextOrDesc(node: AccessibilityNodeInfo, targets: List<String>): AccessibilityNodeInfo? {
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        
        val matchesText = targets.any { text.trim().equals(it, ignoreCase = true) || text.contains(it, ignoreCase = true) }
        val matchesDesc = targets.any { desc.trim().equals(it, ignoreCase = true) || desc.contains(it, ignoreCase = true) }

        if ((matchesText || matchesDesc) && node.isVisibleToUser) {
            if (node.isClickable) {
                return AccessibilityNodeInfo.obtain(node)
            }
            var parent = node.parent
            var foundParent: AccessibilityNodeInfo? = null
            var current = parent
            for (i in 0 until 3) {
                if (current == null) break
                if (current.isClickable && current.isVisibleToUser) {
                    foundParent = AccessibilityNodeInfo.obtain(current)
                    break
                }
                val next = current.parent
                current.recycle()
                current = next
            }
            current?.recycle()
            if (foundParent != null) return foundParent
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByTextOrDesc(child, targets)
            if (found != null) {
                child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    // ═══════════════════════════════════════════════════════════════════════
    // NEW FEATURES: PLAYBACK & INTERACTION CONTROLS
    // ═══════════════════════════════════════════════════════════════════════

    private fun tapCenterToRevealControls(service: MJAccessibilityService) {
        val metrics = service.resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val cy = metrics.heightPixels / 2.5f
        service.performTapGesture(cx, cy)
    }

    fun playOrPauseVideo(context: Context, action: String, taskId: String, onResult: (String) -> Unit) {
        activeTaskId = taskId
        val service = MJAccessibilityService.instance
        if (service == null) {
            onResult("Boss, Accessibility Service band hai.")
            return
        }

        try {
            val keyCode = when (action) {
                "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            val down = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            }
            context.sendBroadcast(down)
            val up = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
            context.sendBroadcast(up)
            Log.d(TAG, "Sent global media control broadcast: $action")
        } catch (e: Exception) {
            Log.e(TAG, "Global media control broadcast failed: ${e.message}")
        }

        tapCenterToRevealControls(service)

        Handler(Looper.getMainLooper()).postDelayed({
            if (TaskCancellationManager.isCancelled(activeTaskId)) {
                Log.d(TAG, "TOOL_EXECUTION_CANCELLED | YouTube play/pause video task cancelled.")
                onResult("Play/pause action cancelled.")
                return@postDelayed
            }
            val root = service.rootInActiveWindow
            if (root == null) {
                onResult(if (action == "pause") "Video pause kar diya Boss!" else "Video play/resume kar diya Boss!")
                return@postDelayed
            }

            val playPauseIds = listOf(
                "com.google.android.youtube:id/player_control_play_pause",
                "com.google.android.youtube:id/play_pause_button",
                "com.google.android.youtube:id/play_button"
            )
            for (id in playPauseIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                for (node in nodes) {
                    if (node.isClickable && node.isVisibleToUser) {
                        val nodeDesc = node.contentDescription?.toString()?.lowercase() ?: ""
                        val isPlaying = nodeDesc.contains("pause")
                        
                        val shouldClick = (action == "play" && !isPlaying) ||
                                          (action == "pause" && isPlaying) ||
                                          (action == "toggle")

                        if (shouldClick) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        }
                        node.recycle()
                        nodes.filter { it != node }.forEach { it.recycle() }
                        root.recycle()
                        onResult(if (action == "pause") "Video pause kar diya Boss!" else "Video play/resume kar diya Boss!")
                        return@postDelayed
                    }
                    node.recycle()
                }
            }

            val targetDescs = if (action == "play") listOf("Play video", "Play")
                              else if (action == "pause") listOf("Pause video", "Pause")
                              else listOf("Play video", "Play", "Pause video", "Pause")

            val targetNode = findNodeByTextOrDesc(root, targetDescs)
            if (targetNode != null) {
                targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                targetNode.recycle()
                root.recycle()
                onResult(if (action == "pause") "Video pause kar diya Boss!" else "Video play/resume kar diya Boss!")
                return@postDelayed
            }

            root.recycle()
            onResult(if (action == "pause") "Video pause kar diya Boss!" else "Video play/resume kar diya Boss!")
        }, 500)
    }

    fun likeVideo(taskId: String, onResult: (String) -> Unit) {
        activeTaskId = taskId
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            onResult("Like action cancelled.")
            return
        }
        val service = MJAccessibilityService.instance
        if (service == null) {
            onResult("Boss, Accessibility Service band hai.")
            return
        }
        val root = service.rootInActiveWindow
        if (root == null) {
            onResult("Boss, YouTube screen nahi mili.")
            return
        }
        val likeIds = listOf("com.google.android.youtube:id/like_button")
        for (id in likeIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            for (node in nodes) {
                if (node.isClickable && node.isVisibleToUser) {
                    val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    node.recycle()
                    nodes.filter { it != node }.forEach { it.recycle() }
                    root.recycle()
                    if (clicked) {
                        onResult("Boss, video like kar diya!")
                    } else {
                        onResult("Boss, video like karne mein dikkat aayi.")
                    }
                    return
                }
                node.recycle()
            }
        }

        val likeNode = findNodeByTextOrDesc(root, listOf("like this video", "like video", "Thumbs up"))
        if (likeNode != null) {
            val clicked = likeNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            likeNode.recycle()
            root.recycle()
            if (clicked) {
                onResult("Boss, video like kar diya!")
            } else {
                onResult("Boss, video like karne mein dikkat aayi.")
            }
            return
        }

        root.recycle()
        onResult("Boss, like button nahi mila.")
    }

    fun subscribeChannel(taskId: String, onResult: (String) -> Unit) {
        activeTaskId = taskId
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            onResult("Subscribe action cancelled.")
            return
        }
        val service = MJAccessibilityService.instance
        if (service == null) {
            onResult("Boss, Accessibility Service band hai.")
            return
        }
        val root = service.rootInActiveWindow
        if (root == null) {
            onResult("Boss, YouTube screen nahi mili.")
            return
        }

        val subIds = listOf("com.google.android.youtube:id/subscribe_button")
        for (id in subIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            for (node in nodes) {
                if (node.isVisibleToUser) {
                    val text = node.text?.toString() ?: ""
                    val desc = node.contentDescription?.toString() ?: ""
                    val combined = "$text $desc".lowercase()
                    if (combined.contains("subscribed")) {
                        node.recycle()
                        nodes.filter { it != node }.forEach { it.recycle() }
                        root.recycle()
                        onResult("Aapne pehle se subscribe kiya hua hai Boss!")
                        return
                    }

                    if (node.isClickable) {
                        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        node.recycle()
                        nodes.filter { it != node }.forEach { it.recycle() }
                        root.recycle()
                        if (clicked) {
                            onResult("Boss, channel ko subscribe kar diya!")
                        } else {
                            onResult("Boss, subscribe karne mein dikkat aayi.")
                        }
                        return
                    }
                }
                node.recycle()
            }
        }

        val subNode = findNodeByTextOrDesc(root, listOf("Subscribe", "Subscribe to"))
        if (subNode != null) {
            val text = subNode.text?.toString() ?: ""
            val desc = subNode.contentDescription?.toString() ?: ""
            val combined = "$text $desc".lowercase()
            if (combined.contains("subscribed")) {
                subNode.recycle()
                root.recycle()
                onResult("Aapne pehle se subscribe kiya hua hai Boss!")
                return
            }

            val clicked = subNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            subNode.recycle()
            root.recycle()
            if (clicked) {
                onResult("Boss, channel ko subscribe kar diya!")
            } else {
                onResult("Boss, subscribe karne mein dikkat aayi.")
            }
            return
        }

        root.recycle()
        onResult("Boss, subscribe button nahi mila.")
    }

    fun toggleCaptions(taskId: String, onResult: (String) -> Unit) {
        activeTaskId = taskId
        val service = MJAccessibilityService.instance
        if (service == null) {
            onResult("Boss, Accessibility Service band hai.")
            return
        }
        
        tapCenterToRevealControls(service)

        Handler(Looper.getMainLooper()).postDelayed({
            if (TaskCancellationManager.isCancelled(activeTaskId)) {
                Log.d(TAG, "TOOL_EXECUTION_CANCELLED | YouTube captions toggle cancelled.")
                onResult("Captions toggle cancelled.")
                return@postDelayed
            }
            val root = service.rootInActiveWindow
            if (root == null) {
                onResult("Boss, YouTube controls nahi dikh rahe.")
                return@postDelayed
            }

            val ccIds = listOf(
                "com.google.android.youtube:id/cc_button",
                "com.google.android.youtube:id/player_cc_button"
            )
            for (id in ccIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                for (node in nodes) {
                    if (node.isClickable && node.isVisibleToUser) {
                        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        node.recycle()
                        nodes.filter { it != node }.forEach { it.recycle() }
                        root.recycle()
                        if (clicked) {
                            onResult("Captions toggle kar diya Boss!")
                        } else {
                            onResult("Captions click nahi ho paya.")
                        }
                        return@postDelayed
                    }
                    node.recycle()
                }
            }

            val ccNode = findNodeByTextOrDesc(root, listOf("Captions", "Subtitles", "cc", "CC"))
            if (ccNode != null) {
                val clicked = ccNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                ccNode.recycle()
                root.recycle()
                if (clicked) {
                    onResult("Captions toggle kar diya Boss!")
                } else {
                    onResult("Captions click nahi ho paya.")
                }
                return@postDelayed
            }

            root.recycle()
            onResult("Boss, Captions/CC button nahi mila.")
        }, 500)
    }
}