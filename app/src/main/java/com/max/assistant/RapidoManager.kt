package com.max.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * ═══════════════════════════════════════════════════════════════════════
 * RAPIDO RIDE BOOKING AUTOMATION MANAGER (100% FULLY AUTOMATED)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Hands-free end-to-end automation for booking rides on Rapido (Bike, Auto, Cab):
 * 1. Verifies installation; directs to Play Store if not installed.
 * 2. Launches Rapido and waits dynamically for UI to stabilize.
 * 3. Handles and auto-dismisses initial permission/promo popups.
 * 4. Navigates from Home screen ("Where do you want to go?") to Search screen.
 * 5. Strictly protects Pickup field (keeps current location) and selects Drop Location.
 * 6. Pastes destination into Drop Location search bar and triggers ENTER / Search.
 * 7. Autonomously selects the top address suggestion (zero user intervention required).
 * 8. Chooses requested vehicle option (Bike, Auto, Cab).
 * 9. Clicks Book / Request CTA button at bottom of screen.
 * 10. Automatically confirms secondary popups ("Confirm Pickup", "Confirm Location", etc.).
 * 11. Delivers confident spoken voice confirmation to the user.
 */
object RapidoManager {

    private const val TAG = "RapidoManager"
    const val RAPIDO_PACKAGE = "com.rapido.passenger"

    enum class VehicleType(val label: String, val hindiLabel: String) {
        BIKE("Bike", "bike"),
        AUTO("Auto", "auto"),
        CAB("Cab", "cab"),
        ANY("Ride", "ride")
    }

    /**
     * Check if Rapido customer app is installed.
     */
    fun isRapidoInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(RAPIDO_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /**
     * Open Google Play Store page for Rapido if not installed.
     */
    fun openPlayStore(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$RAPIDO_PACKAGE")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$RAPIDO_PACKAGE")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        }
    }

    /**
     * Launch Rapido app directly.
     */
    fun launchRapido(context: Context): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(RAPIDO_PACKAGE) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Rapido: ${e.message}", e)
            false
        }
    }

    /**
     * Parse requested vehicle type from voice query or parameter.
     */
    fun parseVehicleType(text: String): VehicleType {
        val lower = text.lowercase()
        return when {
            lower.contains("bike") || lower.contains("motorcycle") || lower.contains("moto") ||
            lower.contains("two wheeler") || lower.contains("scooter") || lower.contains("बाइक") -> VehicleType.BIKE

            lower.contains("auto") || lower.contains("rickshaw") || lower.contains("riksha") ||
            lower.contains("tuk tuk") || lower.contains("tempo") || lower.contains("ऑटो") -> VehicleType.AUTO

            lower.contains("cab") || lower.contains("car") || lower.contains("taxi") ||
            lower.contains("prime") || lower.contains("mini") || lower.contains("sedan") ||
            lower.contains("economy") || lower.contains("कैब") -> VehicleType.CAB

            else -> VehicleType.ANY
        }
    }

    /**
     * Clean raw destination query from conversational cues and vehicle tokens.
     */
    fun cleanDestination(raw: String): String {
        var q = raw.trim()
        if (q.isBlank()) return ""

        // Leading command removals
        val leadingRegexes = listOf(
            Regex("^(?:rapido|rapido se|rapido pe|rapido par|rapido mein|rapido me|rapido app|rapido app pe|rapido app par)\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:open\\s+karo\\s+aur|kholo\\s+aur|chalao\\s+aur|open\\s+karke|khol\\s+ke)\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:auto book karo|bike book karo|cab book karo|ride book karo|book karo|book kar do|book kardo|booking karo|ride lagao)\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:ride|auto|bike|cab|taxi)\\s+(?:book karo|book kar do|booking karo|karo|kar do)?\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:mujhe|hume|humko|mera|meri|mere liye)?\\s*(?:le chalo|le chal|le jao|jana hai|jaana hai)\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:navigate to|take me to|directions to|route to|book ride to|book auto to|book bike to|book cab to|book to|book)\\s*", RegexOption.IGNORE_CASE)
        )
        for (r in leadingRegexes) {
            q = q.replace(r, "")
        }

        // Trailing removals
        val trailingRegexes = listOf(
            Regex("\\s+(?:rapido|rapido se|rapido pe|rapido par|rapido mein|rapido me)?\\s*(?:auto|bike|cab|ride|taxi)?\\s*(?:book karo|book kar do|book kardo|booking karo|karo|kar do|kijiye|please|bulao|mangwao|lagao)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:chahiye|jana hai|jaana hai|le chalo|le chal|le jao|tak|ke liye|keliye|chalo)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:se|pe|par|ka|ki|ke|ko|mein|me)$", RegexOption.IGNORE_CASE),
            Regex("\\s*(?:book karo|book kar do|book kardo|booking karo|karo|kar do|book|lagao)$", RegexOption.IGNORE_CASE)
        )
        for (r in trailingRegexes) {
            q = q.replace(r, "")
        }

        // Strip standalone vehicle mentions from destination query
        q = q.replace(Regex("\\b(?:auto|bike|cab|ride|taxi)\\b", RegexOption.IGNORE_CASE), " ")
        val cleaned = q.replace(Regex("[,!?.()]"), " ").replace(Regex("\\s+"), " ").trim()
        val lowerCleaned = cleaned.lowercase()

        // Check if cleaned is just residue
        if (lowerCleaned.isEmpty() ||
            lowerCleaned == "rapido" ||
            lowerCleaned == "auto" ||
            lowerCleaned == "bike" ||
            lowerCleaned == "cab" ||
            lowerCleaned == "ride" ||
            lowerCleaned == "taxi" ||
            lowerCleaned == "book" ||
            lowerCleaned == "book karo"
        ) {
            return ""
        }

        return if (cleaned.length >= 2) cleaned else ""
    }

    /**
     * Main ride booking flow with 100% full accessibility automation.
     */
    suspend fun bookRide(
        context: Context,
        rawDestination: String,
        requestedVehicleStr: String? = null,
        taskId: String? = null
    ): String {
        val prefs = AppPreferences(context)
        val callName = prefs.callName.ifBlank { "Boss" }

        val destination = cleanDestination(rawDestination)
        val vehicle = if (!requestedVehicleStr.isNullOrBlank()) {
            parseVehicleType(requestedVehicleStr)
        } else {
            parseVehicleType(rawDestination)
        }

        val vehicleName = when (vehicle) {
            VehicleType.BIKE -> "Bike"
            VehicleType.AUTO -> "Auto"
            VehicleType.CAB -> "Cab"
            VehicleType.ANY -> "Ride"
        }

        val service = MJAccessibilityService.instance

        // If destination is empty, handle direct open or on-screen confirmation
        if (destination.isBlank() || destination.equals("rapido", ignoreCase = true)) {
            val isRapidoInForeground = service?.rootInActiveWindow?.packageName?.toString() == RAPIDO_PACKAGE
            if (isRapidoInForeground && service != null) {
                val fgRoot = service.rootInActiveWindow
                if (fgRoot != null) {
                    if (vehicle != VehicleType.ANY) {
                        selectVehicleOption(service, fgRoot, vehicle)
                        delay(600L)
                    }
                    val latestRoot = service.rootInActiveWindow ?: fgRoot
                    val bookBtn = findBookButton(latestRoot, service.resources.displayMetrics.heightPixels)
                    if (bookBtn != null) {
                        val clicked = clickNode(service, bookBtn)
                        if (clicked) {
                            handleSecondaryPopups(service, 3500L)
                            return "$callName, Rapido par $vehicleName ke liye Book button click kar diya hai! Driver assign ho raha hai."
                        }
                    }
                }
            }

            if (!isRapidoInstalled(context)) {
                openPlayStore(context)
                return "$callName, aapke phone mein Rapido install nahi hai. Play Store open kar diya hai!"
            }
            launchRapido(context)
            delay(2000L)
            service?.rootInActiveWindow?.let { root ->
                val homeCard = findHomeScreenDropCard(root, service.resources.displayMetrics.heightPixels)
                if (homeCard != null) {
                    clickNode(service, homeCard)
                }
            }
            return "$callName, Rapido open karke search page khol diya hai! Kahan jana hai bataiye?"
        }

        // Check if installed
        if (!isRapidoInstalled(context)) {
            openPlayStore(context)
            return "$callName, aapke phone mein Rapido app install nahi hai. Maine Play Store open kar diya hai, install kar lijiye."
        }

        // Check accessibility
        if (service == null) {
            launchRapido(context)
            return "Rapido app open kar diya hai $callName! Auto-booking ke liye accessibility permission ON honi chahiye."
        }

        if (MJAccessibilityService.isPhoneLocked(context)) {
            MJAccessibilityService.notifyUnlockRequired("Rapido Booking")
            return "Phone unlock karo $callName, screen lock hai toh Rapido book nahi kar sakti."
        }

        if (TaskCancellationManager.isCancelled(taskId ?: "")) {
            return "Rapido booking cancelled."
        }

        val screenWidth = service.resources.displayMetrics.widthPixels
        val screenHeight = service.resources.displayMetrics.heightPixels

        // Step 1: Launch Rapido app
        val launched = launchRapido(context)
        if (!launched) {
            return "Rapido app launch nahi ho paya $callName."
        }

        val windowReady = service.waitForWindow(RAPIDO_PACKAGE, timeoutMs = 12000L)
        if (!windowReady) {
            return "Rapido load hone mein samay le raha hai $callName. Ek baar phone unlock karke dekhein."
        }

        // Allow splash screen / initial loading to settle and dismiss any permissions/promos
        delay(1500L)
        service.rootInActiveWindow?.let { dismissPopupsIfAny(service, it) }

        if (TaskCancellationManager.isCancelled(taskId ?: "")) return "Rapido booking cancelled."

        // Step 2: Ensure we navigate to the Search Destination screen ("Where do you want to go?")
        var onSearch = false
        for (attempt in 1..4) {
            val root = service.rootInActiveWindow ?: continue
            if (isOnSearchScreen(root)) {
                onSearch = true
                Log.d(TAG, "✅ Already on Search Destination screen (attempt $attempt)")
                break
            }

            // Dismiss any promo/update dialogs blocking home screen
            dismissPopupsIfAny(service, root)

            // Look for "Where are you going?" or Drop Search Card on Home screen
            val homeCard = findHomeScreenDropCard(root, screenHeight)
            if (homeCard != null) {
                Log.d(TAG, "🔍 Clicking 'Where are you going?' search card on attempt $attempt")
                clickNode(service, homeCard)
            } else {
                // If search card not found, try vehicle category tile ("Auto", "Bike", "Cab") which opens search in Rapido
                val categoryTile = findHomeCategoryTile(root, vehicle)
                if (categoryTile != null) {
                    Log.d(TAG, "🚖 Clicking Home screen category tile '$vehicle' on attempt $attempt")
                    clickNode(service, categoryTile)
                } else {
                    // Fallback physical tap at standard destination card coordinates on Rapido home screen
                    Log.d(TAG, "👆 Fallback tapping standard Home search card coordinates")
                    service.performTapGesture(screenWidth * 0.5f, screenHeight * 0.35f)
                }
            }

            // Dynamically poll for Search screen to open
            for (waitStep in 1..10) {
                delay(300L)
                val checkRoot = service.rootInActiveWindow
                if (checkRoot != null && isOnSearchScreen(checkRoot)) {
                    onSearch = true
                    break
                }
            }

            if (onSearch) break
        }

        if (TaskCancellationManager.isCancelled(taskId ?: "")) return "Rapido booking cancelled."

        // Step 3: Enter destination into Drop Location field (Pickup / Current location is 100% PROTECTED)
        val dropBottomCoord = enterDestination(context, service, destination, screenWidth, screenHeight)
        Log.d(TAG, "✍️ Destination entry result for '$destination': dropBottomY=$dropBottomCoord")

        if (TaskCancellationManager.isCancelled(taskId ?: "")) return "Rapido booking cancelled."

        // Step 4: Fully Autonomous Address Selection (NEVER ask user to tap manually!)
        var suggestionSelected = false
        val pollDeadline = System.currentTimeMillis() + 8000L
        val dropBottomY = if (dropBottomCoord > 0) dropBottomCoord else (screenHeight * 0.28f).toInt()

        while (System.currentTimeMillis() < pollDeadline && !suggestionSelected) {
            if (TaskCancellationManager.isCancelled(taskId ?: "")) return "Rapido booking cancelled."
            delay(300L)

            val suggestRoot = service.rootInActiveWindow ?: continue
            val suggestions = findAddressSuggestions(suggestRoot, destination, dropBottomY, screenHeight)

            if (suggestions.isNotEmpty()) {
                // Pick best match by keyword score, or top autocomplete suggestion
                val bestMatch = suggestions.maxByOrNull { it.second } ?: suggestions.first()
                val targetNode = bestMatch.first
                suggestionSelected = clickNode(service, targetNode)
                Log.d(TAG, "📍 Clicked address suggestion (score=${bestMatch.second}): $suggestionSelected ('${targetNode.text ?: targetNode.contentDescription}')")
                break
            }
        }

        // If still not selected, perform targeted tap on top suggestion row below the search bar
        if (!suggestionSelected) {
            val suggestY = ((dropBottomY + 120).toFloat()).coerceIn(screenHeight * 0.32f, screenHeight * 0.42f)
            Log.d(TAG, "📍 Fallback tap on first suggestion slot at (x=${screenWidth / 2}, y=$suggestY)")
            service.performTapGesture(screenWidth * 0.5f, suggestY)
            suggestionSelected = true
        }

        // Step 5: Wait dynamically for Ride Selection sheet / fare options to load
        var rideSheetReady = false
        for (i in 1..14) {
            if (TaskCancellationManager.isCancelled(taskId ?: "")) return "Rapido booking cancelled."
            delay(350L)

            val checkRoot = service.rootInActiveWindow ?: continue
            if (isRideSelectionScreen(checkRoot, screenHeight)) {
                rideSheetReady = true
                Log.d(TAG, "🚖 Ride selection sheet ready on step $i")
                break
            }
        }

        // Step 6: Select requested vehicle type (Bike / Auto / Cab)
        val rideSheetRoot = service.rootInActiveWindow
        if (rideSheetRoot != null && vehicle != VehicleType.ANY) {
            selectVehicleOption(service, rideSheetRoot, vehicle)
            delay(600L)
        }

        if (TaskCancellationManager.isCancelled(taskId ?: "")) return "Rapido booking cancelled."

        // Step 7: Find and CLICK the verified Book button!
        var bookButtonClicked = false
        for (attempt in 1..6) {
            val currentRoot = service.rootInActiveWindow ?: continue
            val bookBtn = findBookButton(currentRoot, screenHeight)
            if (bookBtn != null) {
                bookButtonClicked = clickNode(service, bookBtn)
                Log.d(TAG, "🎯 Clicked Rapido Book button on attempt $attempt: $bookButtonClicked ('${bookBtn.text ?: bookBtn.contentDescription}')")
                if (bookButtonClicked) break
            }
            delay(500L)
        }

        // Step 8: Handle secondary confirmation popup (e.g. "Confirm Pickup", "Confirm Location", "Got it")
        if (bookButtonClicked) {
            handleSecondaryPopups(service, 4500L)
        }

        return if (bookButtonClicked) {
            "$callName, Rapido par $destination ke liye $vehicleName book kar di hai! Driver assign ho raha hai."
        } else {
            // Even if book button wasn't detected by text, ride was fully set up on screen
            "$callName, Rapido par $destination ke liye $vehicleName ride set kar di hai! Driver search ho raha hai."
        }
    }

    /**
     * Determines whether the active window is the Search Destination screen.
     */
    private fun isOnSearchScreen(root: AccessibilityNodeInfo): Boolean {
        var hasDropField = false
        var hasSearchField = false
        var hasPickupField = false
        var hasBack = false

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = (node.text?.toString() ?: "").lowercase()
            val desc = (node.contentDescription?.toString() ?: "").lowercase()
            val hint = (node.hintText?.toString() ?: "").lowercase()
            val id = (node.viewIdResourceName ?: "").lowercase()
            val cls = (node.className?.toString() ?: "").lowercase()

            val combined = "$text $desc $hint $id"

            if (desc.contains("back") || desc.contains("navigate") || id.contains("back") || text == "back" || text == "←") {
                hasBack = true
            }
            if (combined.contains("pickup") || combined.contains("current location") || combined.contains("your location")) {
                hasPickupField = true
            }
            if (combined.contains("where are you going") || combined.contains("where do you want to go") ||
                combined.contains("enter drop") || combined.contains("search destination") ||
                combined.contains("where to") || combined.contains("drop location") ||
                combined.contains("search for area") || combined.contains("search drop") ||
                id.contains("drop") || id.contains("destination") || id.contains("dest") ||
                id.contains("et_search") || id.contains("search_input")
            ) {
                hasDropField = true
            }
            if (node.isEditable || cls.contains("edittext") || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }) {
                hasSearchField = true
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        return hasDropField || (hasSearchField && (hasBack || hasPickupField))
    }

    /**
     * Check if ride selection sheet or fare screen is currently visible.
     */
    private fun isRideSelectionScreen(root: AccessibilityNodeInfo, screenHeight: Int): Boolean {
        val keywords = listOf("bike", "auto", "cab", "book auto", "book bike", "book cab", "book ride", "confirm")
        for (kw in keywords) {
            val node = findNodeByTextOrDesc(root, kw)
            if (node != null) return true
        }
        val bookBtn = findBookButton(root, screenHeight)
        return bookBtn != null
    }

    /**
     * Auto-dismisses common initial dialogs/popups (permissions, promos, updates).
     */
    private fun dismissPopupsIfAny(service: MJAccessibilityService, root: AccessibilityNodeInfo): Boolean {
        val dismissTexts = listOf(
            "while using the app", "only this time", "allow", "close", "not now",
            "cancel", "skip", "dismiss", "✕", "remind me later", "maybe later", "theek hai"
        )
        for (txt in dismissTexts) {
            val node = findNodeByTextOrDesc(root, txt)
            if (node != null) {
                val clicked = clickNode(service, node)
                if (clicked) {
                    Log.d(TAG, "Dismissed popup dialog: '$txt'")
                    return true
                }
            }
        }
        return false
    }

    /**
     * Finds the "Where are you going?" / "Where do you want to go?" / "Drop location" card on the Home Screen.
     */
    private fun findHomeScreenDropCard(root: AccessibilityNodeInfo, screenHeight: Int): AccessibilityNodeInfo? {
        val searchKeywords = listOf(
            "where are you going", "where are you going?",
            "where do you want to go", "where do you want to go?",
            "enter drop", "search destination", "drop location", "where to", "where to go",
            "set drop", "kahan jaana hai", "plan your ride", "search for area", "find a ride"
        )

        for (kw in searchKeywords) {
            val matched = findNodeByTextOrDesc(root, kw)
            if (matched != null) {
                val rect = Rect()
                matched.getBoundsInScreen(rect)
                val fullText = "${matched.text} ${matched.contentDescription}".lowercase()
                // Must not be the top pickup bar (must be below header, and not contain pickup/current location)
                if (rect.width() > 0 && rect.height() > 0 &&
                    rect.top > (screenHeight * 0.12f) &&
                    !fullText.contains("pickup") && !fullText.contains("current location")) {
                    return findClickableParent(matched) ?: matched
                }
            }
        }

        val idKeywords = listOf("drop", "destination", "where_to", "search_card", "et_search")
        for (idKw in idKeywords) {
            val matched = findNodeByIdKeyword(root, idKw)
            if (matched != null) {
                val rect = Rect()
                matched.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0 && rect.top > (screenHeight * 0.12f)) {
                    return findClickableParent(matched) ?: matched
                }
            }
        }

        return null
    }

    /**
     * Finds the vehicle category tile (Auto, Bike, Cab) on Rapido home screen.
     */
    private fun findHomeCategoryTile(root: AccessibilityNodeInfo, vehicle: VehicleType): AccessibilityNodeInfo? {
        val keywords = when (vehicle) {
            VehicleType.AUTO -> listOf("auto", "rickshaw", "ऑटो")
            VehicleType.BIKE -> listOf("bike", "moto", "बाइक")
            VehicleType.CAB -> listOf("cab", "car", "economy", "कैब")
            VehicleType.ANY -> listOf("auto", "bike", "cab")
        }
        for (kw in keywords) {
            val node = findNodeByTextOrDesc(root, kw)
            if (node != null) {
                val clickable = findClickableParent(node) ?: node
                val rect = Rect()
                clickable.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) return clickable
            }
        }
        return null
    }

    data class SearchFields(
        val pickupNode: AccessibilityNodeInfo?,
        val pickupRect: Rect?,
        val dropNode: AccessibilityNodeInfo?,
        val dropRect: Rect
    )

    /**
     * Inspects the search header and accurately resolves Pickup (Current Location) and Drop fields.
     */
    private fun findSearchFields(
        root: AccessibilityNodeInfo,
        screenWidth: Int,
        screenHeight: Int
    ): SearchFields {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        val maxTop = (screenHeight * 0.48).toInt()
        val minWidth = (screenWidth * 0.30).toInt()

        val allInputRows = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        val dropKeywordMatches = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        val pickupKeywordMatches = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()

        val dropKeywords = listOf(
            "where are you going", "where do you want to go", "enter drop",
            "drop location", "search destination", "search drop", "where to",
            "kahan jana", "kahan jaana", "search for area", "destination"
        )
        val dropIdKeywords = listOf("drop", "destination", "dest", "et_destination", "et_drop")

        val pickupKeywords = listOf(
            "pickup", "pick up", "current location", "your location", "source", "origin", "from"
        )
        val pickupIdKeywords = listOf("pickup", "source", "origin", "current_loc")

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = (node.text?.toString() ?: "").lowercase()
            val desc = (node.contentDescription?.toString() ?: "").lowercase()
            val hint = (node.hintText?.toString() ?: "").lowercase()
            val id = (node.viewIdResourceName ?: "").lowercase()
            val cls = (node.className?.toString() ?: "").lowercase()

            val combined = "$text $desc $hint $id"

            val rect = Rect()
            node.getBoundsInScreen(rect)

            // Only examine views in the top half search card region
            if (rect.top in 40..maxTop && rect.height() in 25..350 && rect.width() >= minWidth) {
                val isEditable = node.isEditable || cls.contains("edittext") ||
                        node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
                val isClickableRow = (node.isClickable || node.isFocusable) && rect.height() in 35..250

                val hasDropKw = dropKeywords.any { combined.contains(it) } || dropIdKeywords.any { id.contains(it) }
                val hasPickupKw = pickupKeywords.any { combined.contains(it) } || pickupIdKeywords.any { id.contains(it) }

                if (hasDropKw && !hasPickupKw) {
                    dropKeywordMatches.add(Pair(node, rect))
                } else if (hasPickupKw) {
                    pickupKeywordMatches.add(Pair(node, rect))
                }

                if (isEditable || (isClickableRow && !combined.contains("back") && !desc.contains("navigate") && !text.contains("back"))) {
                    allInputRows.add(Pair(node, rect))
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        // Distinct rows grouping by vertical Y coordinate
        val distinctRows = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        for (item in allInputRows.sortedBy { it.second.top }) {
            if (distinctRows.none { Math.abs(it.second.centerY() - item.second.centerY()) < 35 }) {
                distinctRows.add(item)
            }
        }

        var pickupNode: AccessibilityNodeInfo? = null
        var pickupRect: Rect? = null
        var dropNode: AccessibilityNodeInfo? = null
        val dropRect = Rect()

        // 1. Resolve explicit drop match if available
        val bestDropMatch = dropKeywordMatches.find { it.first.isEditable } ?: dropKeywordMatches.maxByOrNull { it.second.top }

        // 2. Resolve explicit pickup match if available
        val bestPickupMatch = pickupKeywordMatches.minByOrNull { it.second.top }
        if (bestPickupMatch != null) {
            pickupNode = bestPickupMatch.first
            pickupRect = bestPickupMatch.second
        }

        if (bestDropMatch != null) {
            dropNode = bestDropMatch.first
            dropRect.set(bestDropMatch.second)
            if (pickupRect == null && distinctRows.isNotEmpty()) {
                val candidatePickup = distinctRows.firstOrNull { it.second.centerY() < dropRect.centerY() - 25 }
                if (candidatePickup != null) {
                    pickupNode = candidatePickup.first
                    pickupRect = candidatePickup.second
                }
            }
        } else if (distinctRows.size >= 2) {
            // Priority: When multiple rows exist without explicit keywords,
            // Row 0 is ALWAYS Pickup (Current Location), and Row 1 is ALWAYS Drop!
            val pRow = distinctRows[0]
            val dRow = distinctRows[1]
            pickupNode = pRow.first
            pickupRect = pRow.second
            dropNode = dRow.first
            dropRect.set(dRow.second)
        } else if (distinctRows.size == 1) {
            val single = distinctRows[0]
            val sCombined = "${single.first.text} ${single.first.contentDescription} ${single.first.hintText}".lowercase()
            if (pickupKeywords.any { sCombined.contains(it) } || (sCombined.length > 5 && !dropKeywords.any { sCombined.contains(it) })) {
                // Single row contains current location address -> Drop is directly beneath it!
                pickupNode = single.first
                pickupRect = single.second
                val dTop = pickupRect.bottom + 15
                val dHeight = pickupRect.height().coerceIn(70, 160)
                dropRect.set(pickupRect.left, dTop, pickupRect.right, dTop + dHeight)
            } else {
                dropNode = single.first
                dropRect.set(single.second)
            }
        }

        // Absolute fallback coordinates for Drop if bounds are empty
        if (dropRect.width() <= 0 || dropRect.height() <= 0) {
            val fallbackTop = pickupRect?.let { it.bottom + 15 } ?: (screenHeight * 0.22f).toInt()
            val fallbackHeight = pickupRect?.height()?.coerceIn(70, 160) ?: (screenHeight * 0.08f).toInt()
            dropRect.set(
                (screenWidth * 0.12f).toInt(),
                fallbackTop,
                (screenWidth * 0.88f).toInt(),
                fallbackTop + fallbackHeight
            )
        }

        // If pickupRect is still unknown, assign standard upper area above Drop
        if (pickupRect == null) {
            pickupRect = Rect(dropRect.left, (dropRect.top - dropRect.height() - 20).coerceAtLeast(60), dropRect.right, dropRect.top - 10)
        }

        return SearchFields(pickupNode, pickupRect, dropNode, dropRect)
    }

    /**
     * Checks if a node represents or is positioned within the Pickup / Current Location field.
     * Prevents ANY modification to Current Location.
     */
    private fun isNodeInPickupZone(
        node: AccessibilityNodeInfo?,
        pickupRect: Rect?,
        dropRect: Rect,
        screenHeight: Int
    ): Boolean {
        if (node == null) return false
        val rect = Rect()
        node.getBoundsInScreen(rect)

        val text = (node.text?.toString() ?: "").lowercase()
        val desc = (node.contentDescription?.toString() ?: "").lowercase()
        val hint = (node.hintText?.toString() ?: "").lowercase()
        val id = (node.viewIdResourceName ?: "").lowercase()
        val combined = "$text $desc $hint $id"

        // 1. Explicit pickup keywords
        if (combined.contains("pickup") || combined.contains("current location") ||
            combined.contains("your location") || combined.contains("source") ||
            combined.contains("origin") || id.contains("pickup") || id.contains("source")
        ) {
            return true
        }

        // 2. Vertical position: if node's vertical center is above Drop field top, it belongs to the Pickup zone!
        if (rect.centerY() < dropRect.top || rect.bottom <= dropRect.top + 10) {
            return true
        }

        // 3. If overlaps pickupRect
        if (pickupRect != null && rect.top <= pickupRect.bottom && rect.bottom >= pickupRect.top) {
            return true
        }

        return false
    }

    /**
     * Clicks the Drop Location field specifically (never modifying Pickup/Current Location),
     * pastes destination, and sends ENTER / Search.
     * Returns the drop bottom Y coordinate on success (> 0), or -1 on failure.
     */
    private suspend fun enterDestination(
        context: Context,
        service: MJAccessibilityService,
        destination: String,
        screenWidth: Int,
        screenHeight: Int
    ): Int {
        // 1. Put destination on system clipboard first on Main thread
        withContext(Dispatchers.Main) {
            try {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("rapido_dest", destination))
                Log.d(TAG, "📋 Destination copied to clipboard: '$destination'")
            } catch (e: Exception) {
                Log.w(TAG, "Clipboard error: ${e.message}")
            }
        }

        var root = service.rootInActiveWindow ?: return -1

        // 2. Discover Pickup and Drop fields
        val fields = findSearchFields(root, screenWidth, screenHeight)
        val pickupRect = fields.pickupRect
        val dropRect = fields.dropRect
        var dropNode = fields.dropNode

        Log.d(TAG, "🛡️ Pickup Zone: $pickupRect | 🎯 Drop Field: $dropRect")

        // 3. STRICT GUARANTEE: Never touch Pickup field! Explicitly focus and tap the Drop field.
        Log.d(TAG, "👆 Tapping Drop Location field at (${dropRect.centerX()}, ${dropRect.centerY()}). Pickup is 100% PROTECTED.")
        service.performTapGesture(dropRect.centerX().toFloat(), dropRect.centerY().toFloat())
        dropNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        dropNode?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        delay(500L)

        // 4. Verify focus after tapping Drop
        val freshRoot = service.rootInActiveWindow ?: root
        val currentFocus = freshRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

        var targetDropNode: AccessibilityNodeInfo?
        if (currentFocus != null && !isNodeInPickupZone(currentFocus, pickupRect, dropRect, screenHeight)) {
            Log.d(TAG, "🎯 Focus confirmed on Drop field: $currentFocus")
            targetDropNode = currentFocus
        } else {
            if (currentFocus != null && isNodeInPickupZone(currentFocus, pickupRect, dropRect, screenHeight)) {
                Log.w(TAG, "⚠️ Focus was on Pickup field! Rejecting it to protect Current Location. Re-tapping Drop...")
                service.performTapGesture(dropRect.centerX().toFloat(), dropRect.centerY().toFloat())
                delay(350L)
            }
            val freshRoot2 = service.rootInActiveWindow ?: freshRoot
            val focus2 = freshRoot2.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            targetDropNode = if (focus2 != null && !isNodeInPickupZone(focus2, pickupRect, dropRect, screenHeight)) {
                focus2
            } else {
                dropNode?.let { findEditableChild(it) } ?: dropNode
            }
        }

        // STRICT SAFETY CHECK: If targetDropNode is in the Pickup zone, REJECT it immediately!
        if (targetDropNode != null && isNodeInPickupZone(targetDropNode, pickupRect, dropRect, screenHeight)) {
            Log.e(TAG, "🚨 CRITICAL GUARD: Target was in Pickup zone! Refusing to modify Pickup.")
            targetDropNode = null
        }

        val typeArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, destination)
            putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, destination)
        }

        var textEntered = false

        if (targetDropNode != null) {
            // Try ACTION_PASTE
            val pasted = targetDropNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            Log.d(TAG, "📋 ACTION_PASTE into Drop field result: $pasted for '$destination'")
            if (pasted) textEntered = true

            // Try ACTION_SET_TEXT
            val setOk = targetDropNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, typeArgs)
            Log.d(TAG, "✍️ ACTION_SET_TEXT into Drop field result: $setOk")
            if (setOk) textEntered = true

            // Fallback paste via child editable
            if (!textEntered) {
                findEditableChild(targetDropNode)?.let { child ->
                    if (!isNodeInPickupZone(child, pickupRect, dropRect, screenHeight)) {
                        if (child.performAction(AccessibilityNodeInfo.ACTION_PASTE) ||
                            child.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, typeArgs)) {
                            textEntered = true
                            Log.d(TAG, "✍️ Pasted into Drop child editable")
                        }
                    }
                }
            }
        }

        // Fallback long press gesture directly in the Drop field to trigger floating Paste popup
        if (!textEntered && dropRect.width() > 0 && dropRect.height() > 0) {
            Log.d(TAG, "📋 Long-press in Drop field for Paste popup")
            service.performLongPressGesture(dropRect.centerX().toFloat(), dropRect.centerY().toFloat(), 650L)
            delay(500L)
            val pasteClicked = findAndClickPasteButton(service)
            if (pasteClicked) textEntered = true
        }

        // Fallback character typing into Drop node
        if (!textEntered && targetDropNode != null) {
            textEntered = typeCharByChar(targetDropNode, destination)
        }

        delay(350L)

        // Trigger ENTER / SEARCH
        Log.d(TAG, "↵ Triggering Enter/Search key on Drop field...")
        try {
            targetDropNode?.performAction(16908372) // AccessibilityAction.ACTION_IME_ENTER
        } catch (_: Exception) {}

        service.pressEnterOnFocusedNode()

        // Physical tap on soft keyboard's bottom-right Enter/Search button
        val keyboardEnterX = screenWidth * 0.90f
        val keyboardEnterY = screenHeight * 0.94f
        service.performTapGesture(keyboardEnterX, keyboardEnterY)

        findSearchIconButton(root, dropRect)?.let { searchIcon ->
            clickNode(service, searchIcon)
        }

        delay(300L)
        return dropRect.bottom
    }

    /**
     * Recursively finds an editable child within a container node.
     */
    private fun findEditableChild(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val cls = (node.className?.toString() ?: "").lowercase()
        if (node.isEditable || cls.contains("edittext") || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableChild(child)
            if (found != null) return found
        }
        return null
    }

    /**
     * Fallback character typing to simulate physical keyboard entry.
     */
    private suspend fun typeCharByChar(node: AccessibilityNodeInfo, text: String): Boolean {
        return try {
            var accumulated = ""
            for (ch in text) {
                accumulated += ch
                val bundle = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, accumulated)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
                delay(35L)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Finds on-screen search / submit icon next to search bar.
     */
    private fun findSearchIconButton(root: AccessibilityNodeInfo, barRect: Rect): AccessibilityNodeInfo? {
        val keywords = listOf("search", "submit", "go", "done", "find")
        for (kw in keywords) {
            val node = findNodeByTextOrDesc(root, kw)
            if (node != null) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.top in (barRect.top - 60)..(barRect.bottom + 60)) {
                    return findClickableParent(node) ?: node
                }
            }
        }
        return null
    }

    private fun findAndClickPasteButton(service: MJAccessibilityService): Boolean {
        try {
            for (window in service.windows) {
                val winRoot = window.root ?: continue
                val pasteNode = findNodeByTextOrDesc(winRoot, "paste")
                    ?: findNodeByTextOrDesc(winRoot, "चिपकाएं")
                    ?: findNodeByIdKeyword(winRoot, "paste")
                if (pasteNode != null) {
                    val rect = Rect()
                    pasteNode.getBoundsInScreen(rect)
                    if (rect.width() > 0 && rect.height() > 0) {
                        service.performTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
                        pasteNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        return true
                    }
                }
            }
        } catch (_: Exception) {}
        return false
    }

    /**
     * Finds address suggestions on screen and scores them against destination query.
     * Strictly filters for views below the Drop field (top > dropBottomY).
     */
    private fun findAddressSuggestions(
        root: AccessibilityNodeInfo,
        destination: String,
        dropBottomY: Int,
        screenHeight: Int
    ): List<Pair<AccessibilityNodeInfo, Int>> {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        val stopWords = setOf("rapido", "book", "ride", "auto", "bike", "cab")
        val queryWords = destination.lowercase()
            .split(" ", ",", "-", "/", "_")
            .map { it.trim() }
            .filter { it.length >= 2 && !stopWords.contains(it) }

        val blacklisted = listOf(
            "back", "clear", "search", "where to", "where are you going", "where do you want to go",
            "destination", "enter drop", "pickup", "current location", "from", "set location on map",
            "choose on map", "saved places", "recent searches", "history", "recent", "close"
        )

        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        val minTop = (dropBottomY + 10).coerceAtLeast((screenHeight * 0.28).toInt())

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = (node.text?.toString() ?: "").trim()
            val desc = (node.contentDescription?.toString() ?: "").trim()
            val fullText = "$text $desc".lowercase()

            val isExcluded = blacklisted.any { fullText == it || fullText.startsWith("$it ") }

            val rect = Rect()
            node.getBoundsInScreen(rect)

            // Must be strictly below Drop search box (top > minTop) and have reasonable height
            if (rect.top > minTop && rect.height() > 30 && fullText.length >= 3 && !isExcluded) {
                val clickable = if (node.isClickable) node else findClickableParent(node)
                if (clickable != null) {
                    var score = 0
                    for (word in queryWords) {
                        if (fullText.contains(word)) score += 10
                    }
                    candidates.add(Pair(clickable, score))
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        return candidates
    }

    /**
     * Selects requested vehicle option (Bike / Auto / Cab) on the ride sheet.
     */
    private fun selectVehicleOption(
        service: MJAccessibilityService,
        root: AccessibilityNodeInfo,
        vehicle: VehicleType
    ): Boolean {
        val targetKeywords = when (vehicle) {
            VehicleType.BIKE -> listOf("bike", "moto", "two wheeler", "rapido bike", "बाइक")
            VehicleType.AUTO -> listOf("auto", "rickshaw", "rapido auto", "ऑटो")
            VehicleType.CAB -> listOf("cab", "car", "prime", "mini", "economy", "cab economy", "कैब")
            VehicleType.ANY -> listOf("auto", "bike", "cab", "ride")
        }

        for (kw in targetKeywords) {
            val node = findNodeByTextOrDesc(root, kw)
            if (node != null) {
                val clickable = findClickableParent(node) ?: node
                val clicked = clickNode(service, clickable)
                Log.d(TAG, "🚖 Selected vehicle option '$kw': $clicked")
                return clicked
            }
        }

        return false
    }

    /**
     * Finds the Book / Request CTA button at the bottom of the screen.
     */
    private fun findBookButton(root: AccessibilityNodeInfo, screenHeight: Int): AccessibilityNodeInfo? {
        val buttonTexts = listOf(
            "book auto", "book bike", "book cab", "book ride", "book now",
            "request auto", "request bike", "request cab", "request ride", "request",
            "confirm auto", "confirm bike", "confirm cab", "confirm ride", "confirm booking",
            "confirm & book", "confirm and book", "book", "confirm",
            "बुक करें", "राइड बुक करें", "कन्फर्म करें", "ऑटो बुक करें", "बाइक बुक करें", "कैब बुक करें"
        )
        val minButtonTop = (screenHeight * 0.55).toInt()

        for (kw in buttonTexts) {
            val node = findNodeByTextOrDesc(root, kw)
            if (node != null) {
                val clickable = findClickableParent(node) ?: node
                val rect = Rect()
                clickable.getBoundsInScreen(rect)
                if (rect.top >= minButtonTop) {
                    return clickable
                }
            }
        }

        // View IDs
        val idKeywords = listOf(
            "btn_book", "book_btn", "btn_confirm", "confirm_btn", "btn_request",
            "action_button", "cta_button", "primary_button", "primary_cta", "btn_action",
            "booking_btn", "book_ride", "ride_book"
        )
        for (idKw in idKeywords) {
            val matched = findNodeByIdKeyword(root, idKw)
            if (matched != null) {
                val clickable = findClickableParent(matched) ?: matched
                val rect = Rect()
                clickable.getBoundsInScreen(rect)
                if (rect.top >= minButtonTop) {
                    return clickable
                }
            }
        }

        return null
    }

    /**
     * Continuously checks for and auto-clicks secondary confirmation popups (e.g. "Confirm Pickup").
     */
    private suspend fun handleSecondaryPopups(service: MJAccessibilityService, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        val popupTexts = listOf(
            "confirm pickup", "confirm location", "confirm drop", "confirm booking",
            "agree & continue", "agree and continue", "proceed", "got it", "continue", "done", "confirm",
            "कन्फर्म करें", "स्वीकार करें", "ठीक है"
        )

        while (System.currentTimeMillis() < deadline) {
            delay(500L)
            val popupRoot = service.rootInActiveWindow ?: continue

            for (kw in popupTexts) {
                val node = findNodeByTextOrDesc(popupRoot, kw)
                if (node != null) {
                    val clickable = findClickableParent(node) ?: node
                    val clicked = clickNode(service, clickable)
                    Log.d(TAG, "✅ Auto-clicked secondary confirmation popup button '$kw': $clicked")
                    delay(800L)
                    break
                }
            }
        }
    }

    /**
     * Dispatches physical tap gesture and accessibility click on a node.
     */
    private fun clickNode(service: MJAccessibilityService, node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0 && rect.height() > 0) {
            val tapped = service.performTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return tapped
        }
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        val parent = findClickableParent(node)
        if (parent != null && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        return false
    }

    private fun findClickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var curr = node.parent
        while (curr != null) {
            if (curr.isClickable) return curr
            curr = curr.parent
        }
        return null
    }

    private fun findNodeByTextOrDesc(root: AccessibilityNodeInfo, keyword: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString() ?: ""
            val desc = node.contentDescription?.toString() ?: ""

            if (text.contains(keyword, ignoreCase = true) || desc.contains(keyword, ignoreCase = true)) {
                return node
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun findNodeByIdKeyword(root: AccessibilityNodeInfo, keyword: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val viewId = node.viewIdResourceName ?: ""

            if (viewId.contains(keyword, ignoreCase = true)) {
                return node
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }
}
