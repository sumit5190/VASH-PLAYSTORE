package com.max.assistant

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.*

/**
 * ═══════════════════════════════════════════════════════════════════════
 * ULTRA-STRONG NETWORK TOGGLE MANAGER
 * ═══════════════════════════════════════════════════════════════════════
 *
 * ✅ Works on ALL devices (Samsung, OnePlus, Xiaomi, Oppo, Vivo, etc)
 * ✅ Multiple detection strategies
 * ✅ Smart button scoring
 * ✅ Auto-retry logic
 * ✅ Fallback mechanisms
 */
object NetworkToggleManager {

    private const val TAG = "NetworkToggle"

    // ══════════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ══════════════════════════════════════════════════════════════════════════

    fun toggleWifi(context: Context, desiredState: Boolean? = null, onResult: ((Boolean) -> Unit)? = null) {
        Log.d(TAG, "🔄 Toggle WiFi (desired=$desiredState) — universal Settings page strategy")
        // On Android < 10, direct WifiManager toggle works silently with zero UI
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                if (wm != null) {
                    val target = desiredState ?: !wm.isWifiEnabled
                    @Suppress("DEPRECATION")
                    val ok = wm.setWifiEnabled(target)
                    if (ok) {
                        onResult?.invoke(true)
                        return
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Direct WifiManager toggle failed: ${e.message}")
            }
        }
        // Universal Android 10–16 strategy: go straight to Wi-Fi Settings (no Quick Settings shade)
        openSettingAndToggle(
            context = context,
            settingsAction = Settings.ACTION_WIFI_SETTINGS,
            toggleKeywords = listOf("wi-fi", "wifi", "wlan", "use wi-fi", "वाई-फाई"),
            onResult = onResult
        )
    }

    fun toggleMobileData(context: Context, desiredState: Boolean? = null, onResult: ((Boolean) -> Unit)? = null) {
        Log.d(TAG, "🔄 Toggle Mobile Data (desired=$desiredState) — universal Settings page strategy")
        // Go straight to Mobile Data Settings (works across Samsung, Vivo, Xiaomi, Oppo, Realme, OnePlus, Pixel)
        openMobileDataAndToggle(context, onResult)
    }

    fun toggleBluetooth(context: Context, desiredState: Boolean? = null, onResult: ((Boolean) -> Unit)? = null) {
        Log.d(TAG, "🔄 Toggle Bluetooth (desired=$desiredState) — universal Settings page strategy")
        // On Android < 13, direct BluetoothAdapter toggle works when permission is granted
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try {
                val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
                val adapter = bm?.adapter
                if (adapter != null) {
                    val target = desiredState ?: !adapter.isEnabled
                    @Suppress("MissingPermission")
                    val ok = if (target) adapter.enable() else adapter.disable()
                    if (ok) {
                        onResult?.invoke(true)
                        return
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Direct BluetoothAdapter toggle failed: ${e.message}")
            }
        }
        // Universal Android 13–16 strategy: go straight to Bluetooth Settings (no Quick Settings shade)
        openSettingAndToggle(
            context = context,
            settingsAction = Settings.ACTION_BLUETOOTH_SETTINGS,
            toggleKeywords = listOf("bluetooth", "use bluetooth", "ब्लूटूथ", "bt"),
            onResult = onResult
        )
    }

    fun toggleHotspot(context: Context, desiredState: Boolean? = null, onResult: ((Boolean) -> Unit)? = null) {
        Log.d(TAG, "🔄 Toggle Hotspot (desired=$desiredState) — universal Settings page strategy")
        // Same universal Settings page strategy as Wi-Fi / Mobile Data / Bluetooth
        openHotspotAndToggle(context, onResult)
    }

    fun toggleAirplaneMode(context: Context, desiredState: Boolean? = null, onResult: ((Boolean) -> Unit)? = null) {
        Log.d(TAG, "🔄 Toggle Airplane Mode (desired=$desiredState)")
        toggleViaQuickSettingsThenFallback(
            context = context,
            qsKeywords = listOf("airplane", "flight", "aeroplane", "एयरप्लेन"),
            desiredState = desiredState,
            onResult = onResult
        ) {
            openSettingAndToggle(
                context = context,
                settingsAction = Settings.ACTION_AIRPLANE_MODE_SETTINGS,
                toggleKeywords = listOf("airplane", "flight", "aeroplane", "एयरप्लेन", "हवाई जहाज"),
                onResult = onResult
            )
        }
    }

    fun toggle(context: Context, query: String, onResult: ((Boolean) -> Unit)? = null) {
        val q = query.lowercase()
        val desiredState = when {
            q.contains("on") || q.contains("enable") || q.contains("chalu") -> true
            q.contains("off") || q.contains("disable") || q.contains("band") -> false
            else -> null
        }
        when {
            q.contains("wifi") || q.contains("wi-fi") -> toggleWifi(context, desiredState, onResult)
            q.contains("bluetooth") || q.contains("bt") -> toggleBluetooth(context, desiredState, onResult)
            q.contains("hotspot") -> toggleHotspot(context, desiredState, onResult)
            q.contains("airplane") || q.contains("flight") -> toggleAirplaneMode(context, desiredState, onResult)
            q.contains("data") || q.contains("mobile") || q.contains("internet") || q.contains("net") -> toggleMobileData(context, desiredState, onResult)
            else -> toggleWifi(context, desiredState, onResult)
        }
    }

    private fun toggleViaQuickSettingsThenFallback(
        context: Context,
        qsKeywords: List<String>,
        desiredState: Boolean?,
        onResult: ((Boolean) -> Unit)?,
        fallback: () -> Unit
    ) {
        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ Accessibility service not available")
            onResult?.invoke(false)
            return
        }

        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        scope.launch {
            var qsSucceeded = false
            try {
                val openedQs = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                if (openedQs) {
                    delay(550)
                    for (attempt in 0 until 4) {
                        val roots = buildList {
                            service.rootInActiveWindow?.let { add(it) }
                            try {
                                service.windows?.forEach { w -> w.root?.let { add(it) } }
                            } catch (_: Exception) {}
                        }
                        var handled = false
                        for (root in roots) {
                            val tile = findQuickSettingsTile(root, qsKeywords)
                            if (tile != null) {
                                val currentOn = inferTileState(tile)
                                if (desiredState != null && currentOn != null && currentOn == desiredState) {
                                    Log.d(TAG, "✅ Quick Settings tile already in desired state ($desiredState)")
                                    qsSucceeded = true
                                    handled = true
                                } else {
                                    val clicked = clickNodeOrParent(tile)
                                    if (clicked) {
                                        Log.d(TAG, "✅ Quick Settings tile clicked successfully")
                                        qsSucceeded = true
                                        handled = true
                                    }
                                }
                                break
                            }
                        }
                        roots.forEach { try { it.recycle() } catch (_: Exception) {} }
                        if (handled) break
                        delay(250)
                    }

                    if (qsSucceeded) {
                        delay(300)
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                        onResult?.invoke(true)
                        return@launch
                    } else {
                        // Close Quick Settings before launching fallback Settings page
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                        delay(250)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Quick Settings toggle attempt failed: ${e.message}")
            } finally {
                scope.cancel()
            }

            if (!qsSucceeded) {
                Log.d(TAG, "↪️ Quick Settings tile not matched, using Settings page fallback")
                fallback()
            }
        }
    }

    private fun findQuickSettingsTile(root: AccessibilityNodeInfo, keywords: List<String>): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString()?.lowercase()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.lowercase()?.trim() ?: ""
            val combined = "$text $desc"
            if (keywords.any { kw -> combined.contains(kw) } && (node.isClickable || node.parent?.isClickable == true)) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun inferTileState(node: AccessibilityNodeInfo): Boolean? {
        if (node.isCheckable) return node.isChecked
        val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.stateDescription?.toString()?.lowercase() ?: ""
        } else ""
        val desc = "${node.contentDescription?.toString()?.lowercase() ?: ""} $stateDesc"
        return when {
            desc.contains(" off") || desc.contains("disabled") || desc.contains("disconnected") || desc == "off" -> false
            desc.contains(" on") || desc.contains("enabled") || desc.contains("connected") || desc.contains("active") || desc == "on" -> true
            else -> null
        }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var curr: AccessibilityNodeInfo? = node
        var depth = 0
        while (curr != null && depth < 4) {
            if (curr.isClickable && curr.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            curr = curr.parent
            depth++
        }
        return false
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MOBILE DATA - ULTRA-STRONG
    // ══════════════════════════════════════════════════════════════════════════

    private fun openMobileDataAndToggle(context: Context, onResult: ((Boolean) -> Unit)?) {
        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ Accessibility service not available")
            onResult?.invoke(false)
            return
        }

        val intents = buildMobileDataIntents()

        var launched = false
        for (intent in intents) {
            try {
                context.startActivity(intent)
                launched = true
                Log.d(TAG, "✅ Launched: ${intent.action}")
                break
            } catch (e: Exception) {
                Log.d(TAG, "⚠️ Failed: ${intent.action}")
            }
        }

        if (!launched) {
            Log.e(TAG, "❌ All intents failed")
            onResult?.invoke(false)
            return
        }

        val keywords = listOf(
            "mobile data", "use mobile data", "cellular data", "मोबाइल डेटा",
            "data connection", "packet data", "enable data", "mobile network",
            "data", "cellular", "डेटा"
        )

        findToggleAfterOpen(service, keywords, onResult)
    }

    private fun buildMobileDataIntents(): List<Intent> {
        val intents = mutableListOf<Intent>()

        // 1. Android 10+ OFFICIAL universal Internet Panel (shows real Mobile Data toggle on Vivo/iQOO, Pixel, Oppo, OnePlus, Xiaomi, Moto, Samsung)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            intents.add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }

        // 2. Data Usage Summary (often has the main Mobile Data toggle on older/OEM builds)
        intents.add(Intent().apply {
            setClassName(
                "com.android.settings",
                "com.android.settings.Settings\$DataUsageSummaryActivity"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        // 3. Generic Wireless / Network & Internet Settings
        intents.add(Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        // 4. Last-resort fallbacks
        intents.add(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        intents.add(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        return intents
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HOTSPOT - ULTRA-STRONG
    // ══════════════════════════════════════════════════════════════════════════

    private fun openHotspotAndToggle(context: Context, onResult: ((Boolean) -> Unit)?) {
        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ Accessibility service not available")
            onResult?.invoke(false)
            return
        }

        val intents = buildHotspotIntents()

        var launched = false
        for (intent in intents) {
            try {
                context.startActivity(intent)
                launched = true
                Log.d(TAG, "✅ Launched: ${intent.action}")
                break
            } catch (e: Exception) {
                Log.d(TAG, "⚠️ Failed: ${intent.action}")
            }
        }

        if (!launched) {
            Log.e(TAG, "❌ All intents failed")
            onResult?.invoke(false)
            return
        }

        val keywords = listOf(
            "hotspot", "tethering", "हॉटस्पॉट",
            "portable hotspot", "mobile hotspot",
            "personal hotspot", "wi-fi hotspot",
            "internet sharing", "wifi hotspot",
            "tether", "share internet"
        )

        findToggleAfterOpen(service, keywords, onResult)
    }

    private fun buildHotspotIntents(): List<Intent> {
        val intents = mutableListOf<Intent>()

        // Stock Android / Pixel
        intents.add(Intent("android.settings.TETHER_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        // Samsung OneUI
        intents.add(Intent().apply {
            setClassName(
                "com.android.settings",
                "com.android.settings.TetherSettings"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        // Xiaomi MIUI
        intents.add(Intent().apply {
            setClassName(
                "com.android.settings",
                "com.android.settings.Settings\$TetherSettingsActivity"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        // Generic wireless
        intents.add(Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        return intents
    }

    // ══════════════════════════════════════════════════════════════════════════
    // GENERIC TOGGLE - ULTRA-STRONG
    // ══════════════════════════════════════════════════════════════════════════

    private fun openSettingAndToggle(
        context: Context,
        settingsAction: String,
        toggleKeywords: List<String>,
        onResult: ((Boolean) -> Unit)?
    ) {
        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "❌ Accessibility service not available")
            onResult?.invoke(false)
            return
        }

        try {
            context.startActivity(Intent(settingsAction).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            Log.d(TAG, "✅ Launched: $settingsAction")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Launch failed: ${e.message}")
            onResult?.invoke(false)
            return
        }

        findToggleAfterOpen(service, toggleKeywords, onResult)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ULTRA-STRONG TOGGLE FINDER - WORKS ON ALL DEVICES
    // ══════════════════════════════════════════════════════════════════════════

    private fun findToggleAfterOpen(
        service: MJAccessibilityService,
        keywords: List<String>,
        onResult: ((Boolean) -> Unit)?
    ) {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

        scope.launch {
            try {
                // Wait for settings to load (packageName should not be our own app)
                var isTargetActive = false
                var attempts = 0
                while (!isTargetActive && attempts < 15) {
                    val root = service.rootInActiveWindow
                    if (root != null) {
                        val pkg = root.packageName?.toString() ?: ""
                        root.recycle()
                        if (pkg.isNotEmpty() && !pkg.contains("com.max.assistant")) {
                            isTargetActive = true
                            break
                        }
                    }
                    attempts++
                    delay(150)
                }
                delay(300) // extra padding for rendering settings UI

                var clicked = false
                var attemptCount = 0
                val maxAttempts = 15 // More attempts for reliability

                while (!clicked && attemptCount < maxAttempts) {
                    val root = service.rootInActiveWindow

                    if (root != null) {
                        // Try multiple strategies in order
                        clicked = findAndClickToggleUltraStrong(root, keywords)
                        root.recycle()

                        if (clicked) {
                            Log.d(TAG, "✅ Toggle clicked successfully!")
                            break
                        }
                    }

                    attemptCount++
                    delay(400) // Faster polling
                }

                // Give Android/OEM Settings time to actually apply the toggle before returning home
                delay(700)
                service.performGlobalAction(
                    AccessibilityService.GLOBAL_ACTION_HOME
                )

                if (!clicked) {
                    Log.w(TAG, "⚠️ Toggle not found after $maxAttempts attempts")
                }

                onResult?.invoke(clicked)

            } catch (e: Exception) {
                Log.e(TAG, "❌ Error: ${e.message}")
                onResult?.invoke(false)
            } finally {
                scope.cancel()
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ULTRA-STRONG BUTTON DETECTION - 5 STRATEGIES
    // ══════════════════════════════════════════════════════════════════════════

    private fun findAndClickToggleUltraStrong(
        root: AccessibilityNodeInfo,
        keywords: List<String>
    ): Boolean {

        Log.d(TAG, "🔍 Searching for toggle with keywords: ${keywords.joinToString()}")

        // Strategy 1: Direct switch with keyword (most common)
        val directSwitch = findSwitchByKeywordDirect(root, keywords)
        if (directSwitch != null) {
            Log.d(TAG, "✅ Strategy 1: Direct switch found")
            val result = clickNode(directSwitch)
            directSwitch.recycle()
            if (result) return true
        }

        // Strategy 2: Keyword label → switch in same row (Settings structure)
        val labelSwitch = findSwitchByLabel(root, keywords)
        if (labelSwitch != null) {
            Log.d(TAG, "✅ Strategy 2: Label-based switch found")
            val result = clickNode(labelSwitch)
            labelSwitch.recycle()
            if (result) return true
        }

        // Strategy 3: Clickable row with keyword (MIUI, OneUI)
        val clickableRow = findClickableRowWithKeyword(root, keywords)
        if (clickableRow != null) {
            Log.d(TAG, "✅ Strategy 3: Clickable row found")
            val result = clickNode(clickableRow)
            clickableRow.recycle()
            if (result) return true
        }

        // Strategy 4: Smart scoring - score ALL toggles and pick best
        val scoredToggle = findToggleByScoring(root, keywords)
        if (scoredToggle != null) {
            Log.d(TAG, "✅ Strategy 4: Scored toggle found")
            val result = clickNode(scoredToggle)
            scoredToggle.recycle()
            if (result) return true
        }

        // Strategy 5: First visible switch (dedicated settings page)
        val firstSwitch = findFirstVisibleSwitch(root)
        if (firstSwitch != null) {
            Log.d(TAG, "✅ Strategy 5: First switch found (fallback)")
            val result = clickNode(firstSwitch)
            firstSwitch.recycle()
            if (result) return true
        }

        Log.w(TAG, "⚠️ All strategies failed")
        return false
    }

    // ──────────────────────────────────────────────────────────────────────────
    // STRATEGY 1: Direct Switch with Keyword
    // ──────────────────────────────────────────────────────────────────────────

    private fun findSwitchByKeywordDirect(
        node: AccessibilityNodeInfo,
        keywords: List<String>
    ): AccessibilityNodeInfo? {

        val excludedSubSettings = listOf(
            "roaming", "saver", "limit", "warning", "usage", "during calls",
            "volte", "vowifi", "wi-fi calling", "wifi calling", "smart ", "backup", "background",
            "turn on automatically", "notify for public", "auto-switch", "hotspot password"
        )
        if (isSwitchNode(node) && node.isEnabled) {
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
            val text = node.text?.toString()?.lowercase() ?: ""
            val combined = "$desc $text"

            val isExcluded = excludedSubSettings.any { combined.contains(it) }
            if (!isExcluded && keywords.any { combined.contains(it) }) {
                return node
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findSwitchByKeywordDirect(child, keywords)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    // ──────────────────────────────────────────────────────────────────────────
    // STRATEGY 2: Label → Switch in Same Row
    // ──────────────────────────────────────────────────────────────────────────

    private fun findSwitchByLabel(
        root: AccessibilityNodeInfo,
        keywords: List<String>
    ): AccessibilityNodeInfo? {

        val label = findNodeWithKeyword(root, keywords)
        if (label == null) return null

        // Try parent
        var parent = label.parent
        if (parent != null) {
            val switchInParent = findSwitchInSubtree(parent)
            if (switchInParent != null) {
                parent.recycle()
                label.recycle()
                return switchInParent
            }
            parent.recycle()
        }

        // Try grandparent
        parent = label.parent
        if (parent != null) {
            val grandparent = parent.parent
            if (grandparent != null) {
                val switchInGrand = findSwitchInSubtree(grandparent)
                if (switchInGrand != null) {
                    grandparent.recycle()
                    parent.recycle()
                    label.recycle()
                    return switchInGrand
                }
                grandparent.recycle()
            }
            parent.recycle()
        }

        label.recycle()
        return null
    }

    // ──────────────────────────────────────────────────────────────────────────
    // STRATEGY 3: Clickable Row with Keyword
    // ──────────────────────────────────────────────────────────────────────────

    private fun findClickableRowWithKeyword(
        node: AccessibilityNodeInfo,
        keywords: List<String>
    ): AccessibilityNodeInfo? {

        if (node.isClickable && node.isEnabled) {
            if (hasKeywordInSubtree(node, keywords)) {
                return node
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findClickableRowWithKeyword(child, keywords)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    // ──────────────────────────────────────────────────────────────────────────
    // STRATEGY 4: Smart Scoring
    // ──────────────────────────────────────────────────────────────────────────

    private fun findToggleByScoring(
        root: AccessibilityNodeInfo,
        keywords: List<String>
    ): AccessibilityNodeInfo? {

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectAllToggles(root, candidates)

        if (candidates.isEmpty()) return null

        Log.d(TAG, "🎯 Scoring ${candidates.size} toggle candidates")

        val scored = candidates.map { toggle ->
            toggle to scoreToggle(toggle, keywords)
        }

        // Log top 3
        scored.sortedByDescending { it.second }
            .take(3)
            .forEachIndexed { idx, (toggle, score) ->
                val desc = toggle.contentDescription ?: toggle.text ?: "unknown"
                Log.d(TAG, "  #${idx + 1} score=$score desc=$desc")
            }

        val best = scored.maxByOrNull { it.second }

        // Only return if score is good enough
        return if (best != null && best.second >= 10) best.first else null
    }

    private fun collectAllToggles(
        node: AccessibilityNodeInfo,
        list: MutableList<AccessibilityNodeInfo>
    ) {
        if (isSwitchNode(node) && node.isEnabled) {
            list.add(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectAllToggles(child, list)
        }
    }

    private fun scoreToggle(toggle: AccessibilityNodeInfo, keywords: List<String>): Int {
        var score = 0

        val desc = toggle.contentDescription?.toString()?.lowercase() ?: ""
        val text = toggle.text?.toString()?.lowercase() ?: ""

        // Keyword in toggle itself (+50)
        if (keywords.any { desc.contains(it) || text.contains(it) }) {
            score += 50
        }

        // Keyword in parent (+30)
        val parent = toggle.parent
        if (parent != null) {
            if (hasKeywordInSubtree(parent, keywords)) {
                score += 30
            }
            parent.recycle()
        }

        // Visible (+10)
        if (toggle.isVisibleToUser) {
            score += 10
        }

        // Enabled (+10)
        if (toggle.isEnabled) {
            score += 10
        }

        return score
    }

    // ──────────────────────────────────────────────────────────────────────────
    // STRATEGY 5: First Visible Switch (Fallback)
    // ──────────────────────────────────────────────────────────────────────────

    private fun findFirstVisibleSwitch(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (isSwitchNode(node) && node.isEnabled && node.isVisibleToUser) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstVisibleSwitch(child)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HELPER FUNCTIONS
    // ══════════════════════════════════════════════════════════════════════════

    private fun isSwitchNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isCheckable) return true

        val className = node.className?.toString() ?: ""
        val resourceId = node.viewIdResourceName?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""

        // Match only REAL toggle/switch widgets — NEVER match plain TextViews containing "on"/"off" (like "connection"/"information")
        return node.isCheckable ||
                className.contains("Switch", ignoreCase = true) ||
                className.contains("Toggle", ignoreCase = true) ||
                className.contains("CheckBox", ignoreCase = true) ||
                className.contains("CompoundButton", ignoreCase = true) ||
                className.contains("Checkable", ignoreCase = true) ||
                resourceId.contains("switch_widget", ignoreCase = true) ||
                resourceId.contains("switch_bar", ignoreCase = true) ||
                resourceId.contains("toggle", ignoreCase = true)
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        // 1. Try to click the node itself directly via ACTION_CLICK
        if (node.isClickable) {
            val clickedDirect = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (clickedDirect) {
                Log.d(TAG, "✅ Clicked Switch node directly via ACTION_CLICK")
                return true
            }
        }

        // 2. Always try coordinate-based physical tap gesture on the exact bounds of the switch node!
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() > 0 && bounds.height() > 0) {
            val service = MJAccessibilityService.instance
            if (service != null) {
                val tapX = bounds.centerX().toFloat()
                val tapY = bounds.centerY().toFloat()
                Log.d(TAG, "👆 Executing tap gesture on Switch bounds: ($tapX, $tapY)")
                val clickedGesture = service.performTapGesture(tapX, tapY)
                if (clickedGesture) {
                    Log.d(TAG, "✅ Toggle clicked directly via Tap Gesture at ($tapX, $tapY)")
                    return true
                }
            }
        }

        // 3. Fallback: Climb up to find clickable row container and click it
        var currentNode: AccessibilityNodeInfo? = node.parent
        var clicked = false
        var depth = 1
        while (currentNode != null && depth < 4) {
            if (currentNode.isClickable) {
                clicked = currentNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    Log.d(TAG, "✅ Clicked parent row at depth $depth: Class=${currentNode.className}")
                    break
                }
            }
            currentNode = currentNode.parent
            depth++
        }

        return clicked
    }

    private fun findNodeWithKeyword(
        node: AccessibilityNodeInfo,
        keywords: List<String>
    ): AccessibilityNodeInfo? {

        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""

        if (keywords.any { desc.contains(it) || text.contains(it) }) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeWithKeyword(child, keywords)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    private fun findSwitchInSubtree(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (isSwitchNode(node) && node.isEnabled) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findSwitchInSubtree(child)
            if (found != null) return found
            child.recycle()
        }

        return null
    }

    private fun hasKeywordInSubtree(
        node: AccessibilityNodeInfo,
        keywords: List<String>
    ): Boolean {

        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""

        if (keywords.any { desc.contains(it) || text.contains(it) }) {
            return true
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = hasKeywordInSubtree(child, keywords)
            child.recycle()
            if (found) return true
        }

        return false
    }
}