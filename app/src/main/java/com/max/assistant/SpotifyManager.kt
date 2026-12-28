package com.max.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo

object SpotifyManager {

    private const val TAG = "SpotifyManager"
    private const val SPOTIFY_PACKAGE = "com.spotify.music"

    private const val POLL_INTERVAL_MS = 200L
    private const val MAX_POLL_TIME_MS = 15_000L
    private const val MAX_POLL_ATTEMPTS = (MAX_POLL_TIME_MS / POLL_INTERVAL_MS).toInt()

    // Songs filter click ke baad results load hone ka wait
    private const val FILTER_CLICK_DELAY_MS = 2000L

    @Volatile
    private var activeTaskId: String? = null
    @Volatile
    private var activeCallback: ((Boolean, String) -> Unit)? = null

    // ═══════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ═══════════════════════════════════════════════════════════════════════

    fun playSong(
        context: Context,
        songName: String,
        taskId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "🎵 playSong: '$songName'")
        activeTaskId = taskId
        activeCallback = onResult

        if (!checkAccessibilityService(context)) return

        // Intercept liked songs query to route to playLikedSongs
        val queryLower = songName.lowercase()
        if (queryLower.contains("liked song") || queryLower.contains("liked songs") ||
            queryLower.contains("liked wale") || queryLower.contains("favorite song") ||
            queryLower.contains("favorite songs") || queryLower.contains("favorite gaane") ||
            queryLower.contains("liked wale gaane")
        ) {
            Log.d(TAG, "🔄 Intercepted liked songs query: '$songName', redirecting to playLikedSongs")
            playLikedSongs(context, taskId, onResult)
            return
        }

        // 1. Detect filter type from keywords in query
        val filterType = when {
            queryLower.contains("playlist") || queryLower.contains("list") -> "Playlists"
            queryLower.contains("artist") || queryLower.contains("singer") || queryLower.contains("singers") -> "Artists"
            queryLower.contains("album") -> "Albums"
            else -> "Songs"
        }

        // Clean query from keywords to get better search matches
        val cleanQuery = songName
            .replace(Regex("(?i)\\b(play|song|gaana|music|spotify|on spotify|suno|play song|bajao)\\b"), "")
            .replace(Regex("(?i)\\b(playlist|list|artist|singer|singers|album)\\b"), "")
            .trim()

        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            notifyUser("Spotify task cancelled.")
            return
        }

        val deepLinkSuccess = tryDeepLinkSearch(context, cleanQuery)
        if (deepLinkSuccess) {
            Log.d(TAG, "      Deep link launched — waiting for search results with filter $filterType...")
            startFilterPolling(filterType, attemptCount = 0)
            return
        }

        openSpotifyAndSearch(context, cleanQuery)
    }

    fun playLikedSongs(
        context: Context,
        taskId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        Log.d(TAG, "🎵 playLikedSongs")
        activeTaskId = taskId
        activeCallback = onResult

        if (!checkAccessibilityService(context)) return

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:collection:tracks")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            `package` = SPOTIFY_PACKAGE
        }
        try {
            context.startActivity(intent)
            Log.d(TAG, "      Liked songs Deep Link launched — waiting for play button...")
            startPlayButtonPolling(attemptCount = 0)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Liked songs launch failed: ${e.message}")
            if (tryOpenSpotify(context)) {
                startPlayButtonPolling(attemptCount = 0)
            } else {
                notifyUser("Boss, Spotify install nahi hai.")
            }
        }
    }

    fun resumeCurrentSong(context: Context, taskId: String, onResult: (Boolean, String) -> Unit) {
        activeTaskId = taskId
        activeCallback = onResult
        sendMediaControl(context, "play")
        notifyUserSuccess("Spotify resume kar diya Boss!")
    }

    fun pauseCurrentSong(context: Context, taskId: String, onResult: (Boolean, String) -> Unit) {
        activeTaskId = taskId
        activeCallback = onResult
        sendMediaControl(context, "pause")
        notifyUserSuccess("Spotify pause kar diya Boss!")
    }

    fun playPauseToggle(context: Context, taskId: String, onResult: (Boolean, String) -> Unit) {
        activeTaskId = taskId
        activeCallback = onResult
        sendMediaControl(context, "togglepause")
        notifyUserSuccess("Spotify play pause toggle kar diya Boss!")
    }

    fun nextSong(context: Context, taskId: String, onResult: (Boolean, String) -> Unit) {
        activeTaskId = taskId
        activeCallback = onResult
        sendMediaControl(context, "next")
        notifyUserSuccess("Agla gaana play kar diya Boss!")
    }

    fun previousSong(context: Context, taskId: String, onResult: (Boolean, String) -> Unit) {
        activeTaskId = taskId
        activeCallback = onResult
        sendMediaControl(context, "previous")
        notifyUserSuccess("Pichla gaana play kar diya Boss!")
    }

    // ═══════════════════════════════════════════════════════════════════════
    // FILTER POLLING
    // ═══════════════════════════════════════════════════════════════════════

    private fun startFilterPolling(filterType: String, attemptCount: Int) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Spotify filter polling task $activeTaskId cancelled.")
            notifyUser("Spotify task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: $filterType filter tab nahi mila")
            notifyUser("Boss, Spotify mein $filterType filter nahi mila.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            delay { startFilterPolling(filterType, attemptCount + 1) }
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("spotify")) {
            root.recycle()
            delay { startFilterPolling(filterType, attemptCount + 1) }
            return
        }

        val filterNode = findFilterTab(root, filterType)

        if (filterNode != null) {
            Log.d(TAG, "✅ '$filterType' filter tab mila! Clicking...")
            val clicked = filterNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, if (clicked) "✅ $filterType filter clicked!" else "❌ $filterType filter click failed")
            filterNode.recycle()
            root.recycle()

            if (TaskCancellationManager.isCancelled(activeTaskId)) {
                notifyUser("Spotify task cancelled.")
                return
            }

            Handler(Looper.getMainLooper()).postDelayed({
                startSongRowPolling(filterType, attemptCount = 0)
            }, FILTER_CLICK_DELAY_MS)
        } else {
            root.recycle()
            delay { startFilterPolling(filterType, attemptCount + 1) }
        }
    }

    private fun findFilterTab(root: AccessibilityNodeInfo, filterType: String): AccessibilityNodeInfo? {
        val targetTexts = when (filterType) {
            "Songs" -> listOf("Songs", "Tracks", "गाने", "गीत")
            "Playlists" -> listOf("Playlists", "प्लेलिस्ट")
            "Artists" -> listOf("Artists", "कलाकार")
            "Albums" -> listOf("Albums", "एल्बम")
            else -> listOf(filterType)
        }

        for (targetText in targetTexts) {
            val textNodes = root.findAccessibilityNodeInfosByText(targetText)
            for (textNode in textNodes) {
                val text = textNode.text?.toString() ?: ""
                if (text.trim().equals(targetText, ignoreCase = true) && textNode.isVisibleToUser) {
                    if (textNode.isClickable) {
                        return textNode
                    }
                    val clickableParent = findClickableParent(textNode)
                    if (clickableParent != null) {
                        textNode.recycle()
                        return clickableParent
                    }
                }
                textNode.recycle()
            }
        }

        // Fallback to recursive traversal
        Log.d(TAG, "🔍 findFilterTab: findAccessibilityNodeInfosByText failed, trying recursive traversal fallback...")
        return findFilterTabByTraversal(root, targetTexts)
    }

    private fun findFilterTabByTraversal(node: AccessibilityNodeInfo, targetTexts: List<String>): AccessibilityNodeInfo? {
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        val matchesText = targetTexts.any { text.trim().equals(it, ignoreCase = true) }
        val matchesDesc = targetTexts.any { desc.trim().equals(it, ignoreCase = true) }

        if ((matchesText || matchesDesc) && node.isVisibleToUser) {
            if (node.isClickable) {
                return AccessibilityNodeInfo.obtain(node)
            }
            val clickableParent = findClickableParent(node)
            if (clickableParent != null) {
                return clickableParent
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFilterTabByTraversal(child, targetTexts)
            if (found != null) {
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun dpToPx(dp: Int): Int {
        val service = MJAccessibilityService.instance ?: return dp * 3
        val density = service.resources.displayMetrics.density
        return (dp * density).toInt()
    }

    private fun getScreenWidth(): Int {
        val service = MJAccessibilityService.instance ?: return 1080
        return service.resources.displayMetrics.widthPixels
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
    // SONG ROW POLLING
    // ═══════════════════════════════════════════════════════════════════════

    private fun startSongRowPolling(filterType: String, attemptCount: Int) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Spotify song row polling task $activeTaskId cancelled.")
            notifyUser("Spotify task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: Row nahi mila")
            notifyUser("Boss, Spotify mein content nahi mila.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            delay { startSongRowPolling(filterType, attemptCount + 1) }
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("spotify")) {
            root.recycle()
            delay { startSongRowPolling(filterType, attemptCount + 1) }
            return
        }

        val songRow = findFirstSongRow(root)

        if (songRow != null) {
            val text = songRow.text?.toString() ?: ""
            val bounds = Rect()
            songRow.getBoundsInScreen(bounds)
            Log.d(TAG, "🎵 Row mila: '${text.take(40)}' bounds=$bounds")

            val clicked = songRow.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, if (clicked) "✅ Row clicked successfully!" else "❌ Row click failed!")
            songRow.recycle()
            root.recycle()

            if (TaskCancellationManager.isCancelled(activeTaskId)) {
                notifyUser("Spotify task cancelled.")
                return
            }

            if (clicked) {
                if (filterType != "Songs") {
                    // Wait for playlist/artist/album screen to load, then click the play button
                    Handler(Looper.getMainLooper()).postDelayed({
                        startPlayButtonPolling(attemptCount = 0)
                    }, FILTER_CLICK_DELAY_MS)
                } else {
                    notifyUserSuccess("Spotify par gaana shuru kar diya Boss!")
                }
            } else {
                notifyUser("Spotify par target gaana click nahi ho paya Boss.")
            }
        } else {
            root.recycle()
            delay { startSongRowPolling(filterType, attemptCount + 1) }
        }
    }

    private fun findFirstSongRow(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        collectSongRowCandidates(root, candidates)

        if (candidates.isEmpty()) return null

        val best = candidates.maxByOrNull { it.second }
        candidates.filter { it != best }.forEach { it.first.recycle() }
        return best?.first
    }

    private fun collectSongRowCandidates(
        node: AccessibilityNodeInfo,
        list: MutableList<Pair<AccessibilityNodeInfo, Int>>
    ) {
        if (node.isClickable && node.isVisibleToUser && node.isEnabled) {
            val className = node.className?.toString() ?: ""
            val desc = node.contentDescription?.toString() ?: ""
            val text = node.text?.toString() ?: ""
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val w = bounds.width()
            val h = bounds.height()

            // ❌ EditText (search bar) — skip
            if (className.contains("EditText")) {
                for (i in 0 until node.childCount) node.getChild(i)?.let { collectSongRowCandidates(it, list) }
                return
            }

            // ❌ Now Playing bar — skip
            if (desc.contains("Now Playing", ignoreCase = true)) {
                for (i in 0 until node.childCount) node.getChild(i)?.let { collectSongRowCandidates(it, list) }
                return
            }

            // ❌ Chhote buttons — skip
            val minWidthForButton = dpToPx(100)
            if (w < minWidthForButton) {
                for (i in 0 until node.childCount) node.getChild(i)?.let { collectSongRowCandidates(it, list) }
                return
            }

            // ✅ Song row size check (device independent)
            val screenW = getScreenWidth()
            val minHeightPx = dpToPx(45)
            val maxHeightPx = dpToPx(135)
            val isSongSized = w > (screenW * 0.7) && h in minHeightPx..maxHeightPx

            if (isSongSized) {
                var score = 0

                // +3: ImageView child hai (album art) — strongest signal
                if (hasDirectImageViewChild(node)) score += 3

                // +2: Do ya zyada TextView children (title + artist)
                if (countDirectTextViewChildren(node) >= 2) score += 2

                // +1: Typical song row height
                if (h in 150..300) score += 1

                // -2: Podcast/Episode/Playlist content (filter ke baad bhi aa sakta hai)
                val combined = "$text $desc"
                if (combined.contains("Playlist", ignoreCase = true) ||
                    combined.contains("Podcast", ignoreCase = true) ||
                    combined.contains("Episode", ignoreCase = true) ||
                    combined.contains("Follow", ignoreCase = true)) {
                    score -= 2
                }

                if (score > 0) {
                    Log.d(TAG, "🎯 Candidate score=$score: '${text.take(30)}' [${w}x${h}]")
                    list.add(Pair(node, score))
                    return
                }
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectSongRowCandidates(child, list)
        }
    }

    private fun hasDirectImageViewChild(node: AccessibilityNodeInfo): Boolean {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val cn = child.className?.toString() ?: ""
            child.recycle()
            if (cn.contains("ImageView") || cn.contains("ImageButton")) return true
        }
        return false
    }

    private fun countDirectTextViewChildren(node: AccessibilityNodeInfo): Int {
        var count = 0
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val cn = child.className?.toString() ?: ""
            if (cn.contains("TextView")) count++
            child.recycle()
        }
        return count
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PLAY BUTTON POLLING
    // ═══════════════════════════════════════════════════════════════════════

    private fun startPlayButtonPolling(attemptCount: Int) {
        if (TaskCancellationManager.isCancelled(activeTaskId)) {
            Log.d(TAG, "TOOL_EXECUTION_CANCELLED | Spotify play button polling task $activeTaskId cancelled.")
            notifyUser("Spotify task cancelled.")
            return
        }

        val service = MJAccessibilityService.instance ?: return

        if (attemptCount >= MAX_POLL_ATTEMPTS) {
            Log.e(TAG, "❌ Timeout: Play button nahi mila")
            notifyUser("Boss, Spotify par play button nahi mila.")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            delay { startPlayButtonPolling(attemptCount + 1) }
            return
        }

        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.contains("spotify")) {
            root.recycle()
            delay { startPlayButtonPolling(attemptCount + 1) }
            return
        }

        val playBtn = findPlayButton(root)
        if (playBtn != null) {
            val clicked = playBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "✅ Play button clicked=$clicked")
            playBtn.recycle()
            root.recycle()

            if (clicked) {
                notifyUserSuccess("Spotify par play kar diya Boss!")
            } else {
                notifyUser("Spotify par play button click nahi ho paya Boss.")
            }
        } else {
            root.recycle()
            delay { startPlayButtonPolling(attemptCount + 1) }
        }
    }

    private fun findPlayButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1. Scan by IDs
        val ids = listOf(
            "com.spotify.music:id/play_button",
            "com.spotify.music:id/button_play_and_pause",
            "com.spotify.music:id/header_play_button",
            "com.spotify.music:id/play_pause_button",
            "com.spotify.music:id/control_play",
            "com.spotify.music:id/play_btn"
        )
        for (id in ids) {
            val results = root.findAccessibilityNodeInfosByViewId(id)
            val found = results.firstOrNull { it.isClickable && it.isVisibleToUser }
            if (found != null) {
                Log.d(TAG, "✅ Play button found by ID: $id")
                return found
            }
        }

        // 2. Scan by content description
        val descs = listOf("Play", "play", "Pause", "pause", "Shuffle play", "Play playlist", "प्ले", "पॉज़", "शफल")
        findNodeByDescriptions(root, descs)?.let {
            Log.d(TAG, "✅ Play button found by description")
            return it
        }

        // 3. Heuristic fallback
        return findPlayButtonByHeuristic(root)
    }

    private fun findPlayButtonByHeuristic(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val service = MJAccessibilityService.instance ?: return null
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val density = metrics.density

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectPlayButtonCandidates(node, candidates)
        if (candidates.isEmpty()) return null

        val best = candidates.map { candidate ->
            val bounds = Rect()
            candidate.getBoundsInScreen(bounds)

            var score = 0
            val cx = bounds.centerX().toFloat()
            val cy = bounds.centerY().toFloat()

            // Play button is usually in the right half of the screen
            if (cx > screenW * 0.5f) score += 5

            // Play button is usually in the middle height region (20% to 65% of screen height)
            if (cy in (screenH * 0.2f)..(screenH * 0.65f)) score += 5

            // Play button is usually larger than other utility icons (using DP for equal density weights)
            val wDp = bounds.width() / density
            val hDp = bounds.height() / density
            val sizeDp = wDp * hDp
            score += (sizeDp / 300).toInt()

            Pair(candidate, score)
        }.maxByOrNull { it.second }?.first

        candidates.filter { it != best }.forEach { it.recycle() }
        return best
    }

    private fun collectPlayButtonCandidates(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        if (node.isClickable && node.isVisibleToUser && node.isEnabled) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val w = bounds.width()
            val h = bounds.height()

            // Relaxed dimensions in DP for standard buttons/FABs
            val minSizePx = dpToPx(32)
            val maxSizePx = dpToPx(95)
            val isCorrectSize = w in minSizePx..maxSizePx && h in minSizePx..maxSizePx
            val isSquareOrRound = Math.abs(w - h) < dpToPx(15)

            if (isCorrectSize && isSquareOrRound) {
                list.add(node)
                return
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectPlayButtonCandidates(child, list)
        }
    }

    private fun findSpotifyPlayPause(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val descs = listOf("Play", "play", "Pause", "pause", "प्ले", "પ્લે")
        findNodeByDescriptions(root, descs)?.let { return it }
        val ids = listOf(
            "com.spotify.music:id/btn_play_pause",
            "com.spotify.music:id/play_pause_button",
            "com.spotify.music:id/player_button"
        )
        for (id in ids) {
            val found = root.findAccessibilityNodeInfosByViewId(id)
                .firstOrNull { it.isClickable && it.isVisibleToUser }
            if (found != null) return found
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

    // ═══════════════════════════════════════════════════════════════════════
    // UTILS
    // ═══════════════════════════════════════════════════════════════════════

    private fun delay(block: () -> Unit) {
        Handler(Looper.getMainLooper()).postDelayed(block, POLL_INTERVAL_MS)
    }

    private fun checkAccessibilityService(context: Context): Boolean {
        if (MJAccessibilityService.instance == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            notifyUser("Accessibility service off hai Boss! Maine disclosure open kar diya hai, 'Agree & Continue' karke Settings se Vash AI Voice Assistant ON kar dein.")
            return false
        }
        return true
    }

    fun sendMediaControl(context: Context, action: String): Boolean {
        return try {
            val keyCode = when (action) {
                "play"        -> KeyEvent.KEYCODE_MEDIA_PLAY
                "pause"       -> KeyEvent.KEYCODE_MEDIA_PAUSE
                "togglepause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                "next"        -> KeyEvent.KEYCODE_MEDIA_NEXT
                "previous"    -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else          -> return false
            }
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            if (audioManager != null) {
                audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                Log.d(TAG, "✅ Media control via AudioManager: $action")
                true
            } else {
                val down = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                }
                val up = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_UP, keyCode))
                }
                context.sendBroadcast(down)
                context.sendBroadcast(up)
                Log.d(TAG, "✅ Media control via broadcast fallback: $action")
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Media control failed: ${e.message}")
            false
        }
    }

    private fun tryDeepLinkSearch(context: Context, songName: String): Boolean {
        return try {
            val encoded = Uri.encode(songName)
            val uri = Uri.parse("spotify:search:$encoded")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                `package` = SPOTIFY_PACKAGE
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Deep link failed: ${e.message}")
            false
        }
    }

    private fun tryOpenSpotify(context: Context): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) { false }
    }

    private fun openSpotifyAndSearch(context: Context, songName: String) {
        if (!tryOpenSpotify(context)) notifyUser("Boss, Spotify install nahi hai.")
    }

    private fun notifyUser(message: String) {
        val cb = activeCallback
        activeCallback = null
        activeTaskId = null
        Handler(Looper.getMainLooper()).post {
            if (cb != null) {
                cb(false, message)
            } else {
                WakeWordService.activeInstance?.injectReminderMessage(message)
            }
        }
    }

    private fun notifyUserSuccess(message: String) {
        val cb = activeCallback
        activeCallback = null
        activeTaskId = null
        Handler(Looper.getMainLooper()).post {
            if (cb != null) {
                cb(true, message)
            } else {
                WakeWordService.activeInstance?.injectReminderMessage(message)
            }
        }
    }
}