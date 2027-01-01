package com.max.assistant

import android.content.Context
import android.graphics.Rect
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo

/**
 * ═══════════════════════════════════════════════════════════════════════
 * SCREEN READER - SIMPLE VERSION
 * ═══════════════════════════════════════════════════════════════════════
 *
 * ✅ Extracts ALL text from screen
 * ✅ Returns to ToolHandler (like other tools)
 * ✅ MAX's normal conversation flow handles summarization
 */
object ScreenReader {

    private const val TAG = "ScreenReader"

    /**
     * Read current screen - returns text for MAX to summarize
     */
    fun readScreen(context: Context): String {
        Log.d(TAG, "📖 Reading screen...")

        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ Accessibility service not available")
            return "Boss, accessibility service on nahi hai!"
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Log.e(TAG, "❌ No active window")
            return "Boss, screen nahi mil rahi!"
        }

        // Get app name
        val packageName = root.packageName?.toString() ?: ""
        val appName = getAppName(packageName)

        // Extract all text from screen
        val screenText = extractAllText(root)
        root.recycle()

        if (screenText.isBlank()) {
            Log.w(TAG, "⚠️ No text found on screen")
            return "Boss, screen pe koi text nahi hai!"
        }

        Log.d(TAG, "✅ Extracted ${screenText.length} characters")

        val prompt = buildScreenSummaryPrompt(appName, screenText)
        VisionContextManager.updateContext(
            source = VisionContextManager.VisualSource.SCREEN,
            packageName = packageName,
            analysis = screenText
        )

        // Return formatted text - MAX will summarize via Gemini conversation
        return prompt
    }

    /**
     * Read specific app screen
     */
    fun readAppScreen(context: Context, appName: String): String {
        Log.d(TAG, "📖 Reading $appName screen...")

        val service = MJAccessibilityService.instance
        if (service == null) {
            return "Boss, accessibility service on nahi hai!"
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            return "Boss, screen nahi mil rahi!"
        }

        val packageName = root.packageName?.toString() ?: ""

        // Check if correct app is open
        if (!packageName.contains(appName, ignoreCase = true)) {
            root.recycle()
            return "Boss, $appName khuli nahi hai!"
        }

        val screenText = extractAllText(root)
        root.recycle()

        if (screenText.isBlank()) {
            return "Boss, screen pe koi text nahi hai!"
        }

        return buildScreenSummaryPrompt(appName, screenText)
    }

    /**
     * Extract all visible text from accessibility tree
     */
    private fun extractAllText(node: AccessibilityNodeInfo): String {
        val textBuilder = StringBuilder()
        val seenTexts = mutableSetOf<String>() // Avoid duplicates

        collectText(node, textBuilder, seenTexts)

        return textBuilder.toString().trim()
    }

    /**
     * Recursively collect text from nodes
     */
    private fun collectText(
        node: AccessibilityNodeInfo,
        builder: StringBuilder,
        seenTexts: MutableSet<String>
    ) {
        // Skip invisible nodes
        if (!node.isVisibleToUser) {
            return
        }

        // Get text from this node
        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()

        // Add text if not empty and not duplicate
        if (!text.isNullOrBlank() && text.length > 1) {
            if (seenTexts.add(text)) {
                builder.append(text).append("\n")
            }
        }

        // Add description if different from text
        if (!desc.isNullOrBlank() && desc != text && desc.length > 1) {
            if (seenTexts.add(desc)) {
                builder.append(desc).append("\n")
            }
        }

        // Process children
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, builder, seenTexts)
            child.recycle()
        }
    }

    /**
     * Build prompt for MAX to summarize
     */
    private fun buildScreenSummaryPrompt(appName: String, screenText: String): String {
        return """
Boss, main dekh pa rahi hoon screen pe kya hai.

App: $appName

Screen pe yeh text hai:
---
$screenText
---

Isko padh ke mujhe short mein batao ki screen pe kya chal raha hai.
2-3 sentences mein, natural Hinglish mein.
Important points only.
        """.trimIndent()
    }

    /**
     * Get app name from package
     */
    private fun getAppName(packageName: String): String {
        return when {
            packageName.contains("whatsapp", ignoreCase = true) -> "WhatsApp"
            packageName.contains("instagram", ignoreCase = true) -> "Instagram"
            packageName.contains("youtube", ignoreCase = true) -> "YouTube"
            packageName.contains("chrome", ignoreCase = true) -> "Chrome"
            packageName.contains("gmail", ignoreCase = true) -> "Gmail"
            packageName.contains("twitter", ignoreCase = true) -> "Twitter"
            packageName.contains("facebook", ignoreCase = true) -> "Facebook"
            packageName.contains("telegram", ignoreCase = true) -> "Telegram"
            packageName.contains("netflix", ignoreCase = true) -> "Netflix"
            packageName.contains("spotify", ignoreCase = true) -> "Spotify"
            else -> packageName.substringAfterLast(".").capitalize()
        }
    }

    /**
     * Get raw screen text (without prompt)
     */
    fun getRawScreenText(context: Context): String {
        val service = MJAccessibilityService.instance ?: return ""
        val root = service.rootInActiveWindow ?: return ""

        val text = extractAllText(root)
        root.recycle()

        return text
    }

    /**
     * Check if specific text exists on screen
     */
    fun hasTextOnScreen(context: Context, searchText: String): Boolean {
        val screenText = getRawScreenText(context)
        return screenText.contains(searchText, ignoreCase = true)
    }

    /**
     * Find and click node with specific text
     */
    fun clickTextOnScreen(context: Context, searchText: String): Boolean {
        Log.d(TAG, "🔍 Finding and clicking: $searchText")

        val service = MJAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false

        val node = findNodeWithText(root, searchText)

        return if (node != null) {
            val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, if (clicked) "✅ Clicked" else "❌ Click failed")
            node.recycle()
            root.recycle()
            clicked
        } else {
            Log.w(TAG, "⚠️ Text not found: $searchText")
            root.recycle()
            false
        }
    }

    /**
     * Find node containing specific text
     */
    private fun findNodeWithText(node: AccessibilityNodeInfo, searchText: String): AccessibilityNodeInfo? {
        if (!node.isVisibleToUser) return null

        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""

        if (text.contains(searchText, ignoreCase = true) ||
            desc.contains(searchText, ignoreCase = true)) {
            if (node.isClickable) {
                return node
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeWithText(child, searchText)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    /**
     * Smart click text on screen using direct clicking, parent clicking, or coordinate-based tapping.
     */
    fun smartClickText(context: Context, searchText: String): Boolean {
        Log.d(TAG, "Smart click request for: $searchText")

        val service = MJAccessibilityService.instance ?: run {
            Log.e(TAG, "Accessibility service not available")
            return false
        }
        val roots = service.getAllInteractiveRoots()
        val activeRoot = service.rootInActiveWindow ?: roots.firstOrNull() ?: run {
            Log.e(TAG, "No active window root")
            return false
        }

        val packageName = activeRoot.packageName?.toString() ?: ""
        val isChromeOrBrowser = packageName.contains("chrome", ignoreCase = true) ||
                                packageName.contains("browser", ignoreCase = true) ||
                                packageName.contains("webview", ignoreCase = true)
        val displayMetrics = context.resources.displayMetrics
        val screenW = displayMetrics.widthPixels
        val screenH = displayMetrics.heightPixels
        val userWantsProfileOrPhoto = Regex("\\b(profile|photo|pic|picture|dp|avatar|icon|image)\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(searchText)

        val searchVariants = buildSearchVariants(searchText)
        Log.d(TAG, "Smart click variants for '$searchText': $searchVariants (scanning ${roots.size} windows)")

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        val seenKeys = mutableSetOf<String>()

        fun addCandidate(node: AccessibilityNodeInfo) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (bounds.width() <= 0 || bounds.height() <= 0) return
            val boundsKey = "${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}:${node.text}:${node.contentDescription}"
            if (!seenKeys.contains(boundsKey)) {
                seenKeys.add(boundsKey)
                candidates.add(AccessibilityNodeInfo.obtain(node))
            }
        }

        val scanRoots = if (roots.isNotEmpty()) roots else listOf(activeRoot)

        // 1. Fast path: Built-in Accessibility search across ALL interactive windows & variants
        for (scanRoot in scanRoots) {
            for (variant in searchVariants) {
                try {
                    val nativeNodes = scanRoot.findAccessibilityNodeInfosByText(variant)
                    if (nativeNodes != null) {
                        for (node in nativeNodes) {
                            val bounds = Rect()
                            node.getBoundsInScreen(bounds)
                            if (node.isVisibleToUser || (bounds.width() > 0 && bounds.height() > 0)) {
                                addCandidate(node)
                            }
                            node.recycle()
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Native text search failed for '$variant': ${e.message}")
                }
            }
        }

        // 2. Full traversal path (Fuzzy, Transliterated, & Typo-tolerant match across ALL windows)
        for (scanRoot in scanRoots) {
            for (variant in searchVariants) {
                findNodesWithTextSmart(scanRoot, variant) { matchedNode ->
                    addCandidate(matchedNode)
                }
            }
        }

        if (roots.isEmpty()) {
            activeRoot.recycle()
        }

        if (candidates.isEmpty()) {
            Log.w(TAG, "No candidates found for: $searchText (variants=$searchVariants)")
            return false
        }

        // Score candidates based on exact word match, visibility, tight bounds, and clickability
        val scoredCandidates = candidates.map { node ->
            var score = 0
            val text = node.text?.toString()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.trim() ?: ""
            val hint = node.hintText?.toString()?.trim() ?: ""
            val cls = node.className?.toString()?.lowercase() ?: ""
            val b = Rect()
            node.getBoundsInScreen(b)

            // Text match scores (exact visible text ALWAYS beats description-only or substring)
            var bestTextScore = 0
            for (variant in searchVariants) {
                val vLower = variant.lowercase()
                when {
                    isExactMatchSmart(text, variant) ->
                        bestTextScore = maxOf(bestTextScore, 620)
                    isExactMatchSmart(desc, variant) ->
                        bestTextScore = maxOf(bestTextScore, 500)
                    text.lowercase().startsWith(vLower) ->
                        bestTextScore = maxOf(bestTextScore, 340)
                    desc.lowercase().startsWith(vLower) ->
                        bestTextScore = maxOf(bestTextScore, 260)
                    isSubstringMatchSmart(text, variant) -> {
                        // Prefer tighter/shorter labels containing the exact word over long paragraphs
                        val wordBonus = if (Regex("\\b${Regex.escape(vLower)}\\b").containsMatchIn(text.lowercase())) 80 else 0
                        val tightBonus = if (text.length <= variant.length + 12) 40 else 0
                        bestTextScore = maxOf(bestTextScore, 160 + wordBonus + tightBonus)
                    }
                    isSubstringMatchSmart(desc, variant) || isSubstringMatchSmart(hint, variant) ->
                        bestTextScore = maxOf(bestTextScore, 120)
                    else -> {
                        val sim = maxOf(fuzzySimilarity(text, variant), fuzzySimilarity(desc, variant))
                        if (sim >= 0.72f) {
                            bestTextScore = maxOf(bestTextScore, (sim * 200).toInt())
                        }
                    }
                }
            }
            score += bestTextScore
            if (node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }) {
                score += 40
            }
            // Strongly prefer actually visible on-screen nodes over stale/off-screen RecyclerView nodes
            if (node.isVisibleToUser) {
                score += 120
            } else {
                score -= 200
            }

            // Strongly prefer actual TextView / Button elements so we click the exact word the user spoke
            if (cls.contains("textview") || cls.contains("button")) {
                score += 140
            }

            // Penalize huge container nodes (avoid tapping dead-center of an entire screen/panel)
            if (b.height() > screenH * 0.35f) {
                score -= 250
            }

            // In ALL chat/social apps (WhatsApp, Instagram, Telegram, Messages, etc.),
            // NEVER click the left-side profile photo / avatar unless the user explicitly asked for it!
            if (!userWantsProfileOrPhoto && isProfilePhotoNode(node, screenW)) {
                score -= 1200
            }

            // Clickability scores
            if (node.isClickable) {
                score += 50
            } else {
                var current: AccessibilityNodeInfo? = node.parent
                var depth = 0
                var parentClickable = false
                while (current != null && depth < 5) {
                    if (current.isClickable && (userWantsProfileOrPhoto || !isProfilePhotoNode(current, screenW))) {
                        parentClickable = true
                        break
                    }
                    val nextParent = current.parent
                    current.recycle()
                    current = nextParent
                    depth++
                }
                current?.recycle()
                if (parentClickable) {
                    score += 20
                }
            }
            Pair(node, score)
        }.sortedByDescending { it.second }

        Log.d(TAG, "Found ${scoredCandidates.size} candidates. Clicking the best match.")

        var success = false
        // Try each candidate in order of score until one succeeds
        for ((node, score) in scoredCandidates) {
            if (success) {
                node.recycle()
                continue
            }

            Log.d(TAG, "Trying candidate: text='${node.text}' desc='${node.contentDescription}' score=$score")

            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val displayMetrics = context.resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels
            val isWithinScreen = bounds.centerX() in 0..screenWidth && bounds.centerY() in 0..screenHeight
            val hasValidBounds = bounds.width() > 0 && bounds.height() > 0 && isWithinScreen
            val x = bounds.centerX()
            val y = bounds.centerY()

            val isInWebView = isNodeInWebView(node)
            val useGestureFirst = isChromeOrBrowser || isInWebView

            val isTextOrButton = node.className?.toString()?.let {
                it.contains("TextView", ignoreCase = true) || it.contains("Button", ignoreCase = true)
            } == true
            val isProfileNode = !userWantsProfileOrPhoto && isProfilePhotoNode(node, screenWidth)

            // Click the EXACT word/button center (never shift left/right on actual TextView/Button!).
            // Only for full-width non-text row containers, aim at the safe chat-title zone (42% from left)
            // so we neither hit the left profile avatar nor right-side action icons.
            val tapX = if (!isTextOrButton && bounds.left < screenWidth * 0.20f && bounds.width() > screenWidth * 0.55f) {
                (bounds.left + bounds.width() * 0.42f).toInt()
            } else {
                x
            }

            if (useGestureFirst && hasValidBounds && !isProfileNode) {
                // WebView/Chrome: Prioritize physical gesture tap to avoid simulated click bypass bugs
                Log.d(TAG, "WebView/Chrome detected. Prioritizing Gesture Tap Click at ($tapX, $y)")
                success = service.performTapGesture(tapX.toFloat(), y.toFloat())
                Log.d(TAG, "Gesture Click result: $success")

                // Fallback to accessibility action if gesture failed
                if (!success && node.isClickable) {
                    success = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    Log.d(TAG, "WebView Fallback Direct Click result: $success")
                }
            } else {
                // Strategy 1: Direct ACTION_CLICK if the node itself is clickable (skip profile avatars)
                if (node.isClickable && !isProfileNode) {
                    if (hasValidBounds) {
                        Handler(Looper.getMainLooper()).post {
                            WakeWordService.ghostPointerCoordinates.value = PointF(tapX.toFloat(), y.toFloat())
                        }
                    }
                    success = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    Log.d(TAG, "Strategy 1 (Direct Click) result: $success")
                }

                // Strategy 2: Click nearest clickable parent (skip profile avatars & oversized screen wrappers)
                if (!success) {
                    var current: AccessibilityNodeInfo? = node.parent
                    var depth = 0
                    while (current != null && depth < 6) {
                        val pBounds = Rect()
                        current.getBoundsInScreen(pBounds)
                        val isHugeWrapper = pBounds.height() > screenHeight * 0.45f
                        val isParentAvatar = !userWantsProfileOrPhoto && isProfilePhotoNode(current, screenWidth)
                        if (current.isClickable && !isParentAvatar && !isHugeWrapper) {
                            if (pBounds.width() > 0 && pBounds.height() > 0) {
                                // Show pointer on the exact matched word if available, else the parent's center
                                val px = if (hasValidBounds && pBounds.contains(tapX, y)) tapX.toFloat() else pBounds.centerX().toFloat()
                                val py = if (hasValidBounds && pBounds.contains(tapX, y)) y.toFloat() else pBounds.centerY().toFloat()
                                Handler(Looper.getMainLooper()).post {
                                    WakeWordService.ghostPointerCoordinates.value = PointF(px, py)
                                }
                            }
                            success = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Log.d(TAG, "Strategy 2 (Parent Click at depth $depth) result: $success")
                            if (success) {
                                current.recycle()
                                break
                            }
                        }
                        val nextParent = current.parent
                        current.recycle()
                        current = nextParent
                        depth++
                    }
                    current?.recycle()
                }

                // Strategy 3: Physical Gesture Tap fallback at the exact word coordinates
                if (!success && hasValidBounds && !isProfileNode) {
                    Log.d(TAG, "Strategy 3 (Gesture Tap) at ($tapX, $y)")
                    success = service.performTapGesture(tapX.toFloat(), y.toFloat())
                    Log.d(TAG, "Strategy 3 result: $success")
                }
            }

            node.recycle()
        }

        return success
    }

    /**
     * Recursively find all visible nodes containing the search text in text, content description, or hint.
     */
    private fun findNodesWithTextSmart(
        node: AccessibilityNodeInfo,
        searchText: String,
        onMatch: (AccessibilityNodeInfo) -> Unit
    ) {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val isVisible = node.isVisibleToUser || (bounds.width() > 0 && bounds.height() > 0)

        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        val hint = node.hintText?.toString() ?: ""

        if (isVisible && (
            isSubstringMatchSmart(text, searchText) ||
            isSubstringMatchSmart(desc, searchText) ||
            isSubstringMatchSmart(hint, searchText)
        )) {
            onMatch(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodesWithTextSmart(child, searchText, onMatch)
            child.recycle()
        }
    }

    private fun containsHindiCharacters(text: String): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            if (c in '\u0900'..'\u097F') return true
        }
        return false
    }

    private fun transliterateToEnglish(text: String): String {
        if (text.isBlank()) return text
        if (!containsHindiCharacters(text)) return text.lowercase().trim()

        return try {
            HindiTransliterator.manualTransliterate(text)
        } catch (e: Exception) {
            text
        }.lowercase().trim()
    }

    private fun cleanTransliteratedText(text: String): String {
        val t = text.lowercase().trim()
        if (t.endsWith("a") && t.length > 3) {
            return t.substring(0, t.length - 1)
        }
        return t
    }

    private fun isExactMatchSmart(val1: String, val2: String): Boolean {
        val v1 = val1.trim()
        val v2 = val2.trim()
        if (v1.isEmpty() || v2.isEmpty()) return false
        if (v1.equals(v2, ignoreCase = true)) return true

        val t1 = transliterateToEnglish(v1)
        val t2 = transliterateToEnglish(v2)
        if (t1.isEmpty() || t2.isEmpty()) return false
        if (t1.equals(t2, ignoreCase = true)) return true

        val c1 = cleanTransliteratedText(t1)
        val c2 = cleanTransliteratedText(t2)
        if (c1.isEmpty() || c2.isEmpty()) return false
        if (c1.equals(c2, ignoreCase = true)) return true

        return false
    }

    private fun isSubstringMatchSmart(val1: String, val2: String): Boolean {
        val v1 = val1.trim().lowercase()
        val v2 = val2.trim().lowercase()
        if (v1.isEmpty() || v2.isEmpty()) return false
        if (v1.contains(v2) || v2.contains(v1)) return true

        val hasHindi1 = containsHindiCharacters(v1)
        val hasHindi2 = containsHindiCharacters(v2)

        if (hasHindi1 || hasHindi2) {
            val t1 = if (hasHindi1) transliterateToEnglish(v1) else v1
            val t2 = if (hasHindi2) transliterateToEnglish(v2) else v2
            if (t1.isEmpty() || t2.isEmpty()) return false
            if (t1.contains(t2) || t2.contains(t1)) return true

            val c1 = cleanTransliteratedText(t1)
            val c2 = cleanTransliteratedText(t2)
            if (c1.isEmpty() || c2.isEmpty()) return false
            if (c1.contains(c2) || c2.contains(c1)) return true

            val words1 = c1.split(' ').filter { it.length > 2 }
            val words2 = c2.split(' ').filter { it.length > 2 }
            if (words1.isNotEmpty() && words2.isNotEmpty()) {
                for (w1 in words1) {
                    for (w2 in words2) {
                        if (w1 == w2 || w1.contains(w2) || w2.contains(w1)) return true
                    }
                }
            }
        } else {
            val words1 = v1.split(' ').filter { it.length > 2 }
            val words2 = v2.split(' ').filter { it.length > 2 }
            if (words1.isNotEmpty() && words2.isNotEmpty()) {
                for (w1 in words1) {
                    for (w2 in words2) {
                        if (w1 == w2 || w1.contains(w2) || w2.contains(w1)) return true
                    }
                }
            }
        }

        return false
    }

    private fun fuzzySimilarity(aRaw: String, bRaw: String): Float {
        val a = aRaw.trim().lowercase()
        val b = bRaw.trim().lowercase()
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f
        val maxLen = maxOf(a.length, b.length)
        if (maxLen > 60) return 0f
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return 1f - (prev[b.length].toFloat() / maxLen.toFloat())
    }

    private fun isProfilePhotoNode(node: AccessibilityNodeInfo, screenWidth: Int): Boolean {
        val viewId = node.viewIdResourceName?.lowercase() ?: ""
        if (viewId.contains("contact_photo") ||
            viewId.contains("profile_photo") ||
            viewId.contains("profile_pic") ||
            viewId.contains("contact_picture") ||
            viewId.contains("picture") ||
            viewId.contains("avatar") ||
            viewId.contains("group_icon") ||
            viewId.contains("icon_profile") ||
            viewId.contains("user_photo") ||
            viewId.contains("row_inbox_avatar")
        ) {
            return true
        }
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        if (desc.contains("profile photo") ||
            desc.contains("profile picture") ||
            desc.contains("display picture") ||
            desc.contains("avatar")
        ) {
            return true
        }
        val cls = node.className?.toString()?.lowercase() ?: ""
        if (cls.contains("imageview")) {
            val b = Rect()
            node.getBoundsInScreen(b)
            val isLeftEdge = b.left < screenWidth * 0.22f
            val isSmallSquare = b.width() in 40..(screenWidth * 0.26f).toInt() &&
                b.height() in 40..(screenWidth * 0.26f).toInt() &&
                kotlin.math.abs(b.width() - b.height()) < (b.width() * 0.35f)
            if (isLeftEdge && isSmallSquare) return true
        }
        return false
    }

    private fun buildSearchVariants(raw: String): List<String> {
        val clean = raw.trim()
        if (clean.isBlank()) return emptyList()
        val lower = clean.lowercase()
        val variants = linkedSetOf(clean)

        // Common WhatsApp / UI aliases
        if (lower.contains("archive") || lower.contains("aerchive")) {
            variants.add("Archived")
            variants.add("Archive")
        }

        // Strip trailing filler words (e.g. "family grp chat" -> "family", "archived chats" -> "archived")
        val stripped = lower
            .replace(Regex("\\b(chats?|groups?|grp|messages?|msgs?|button|tab|option|icon|section|folder|open|kholo|click|tap|par|pe|wala|wali|wale)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (stripped.isNotBlank() && stripped != lower) {
            variants.add(stripped)
        }

        return variants.toList()
    }

    private fun isNodeInWebView(node: AccessibilityNodeInfo): Boolean {
        var curr: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(node)
        while (curr != null) {
            val cls = curr.className?.toString() ?: ""
            if (cls.contains("WebView", ignoreCase = true) || cls.contains("Web", ignoreCase = true)) {
                curr.recycle()
                return true
            }
            val parent = curr.parent
            curr.recycle()
            curr = parent
        }
        return false
    }
}