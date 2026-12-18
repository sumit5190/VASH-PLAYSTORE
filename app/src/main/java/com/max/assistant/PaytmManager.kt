package com.max.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * ═══════════════════════════════════════════════════════════════════════
 * PAYTM CONTACT PAYMENT AUTOMATION MANAGER
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Automates Paytm up to the UPI PIN entry screen (never enters or reads PIN):
 * 1. Verifies Paytm installation (opens Play Store if missing).
 * 2. Resolves payee contact name -> 10-digit phone number via ContactManager.
 * 3. Launches Paytm and dismisses initial promo/update popups.
 * 4. Opens "To Mobile or Contact" (or Search), enters contact/number, selects match.
 * 5. Opens payment amount screen, fills requested amount, and taps Pay / Proceed
 *    so the user lands directly on the UPI PIN screen.
 */
object PaytmManager {

    private const val TAG = "PaytmManager"
    const val PAYTM_PACKAGE = "net.one97.paytm"
    private const val NPCI_PACKAGE = "in.org.npci.upiapp"

    fun isPaytmInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(PAYTM_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun openPlayStore(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PAYTM_PACKAGE")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PAYTM_PACKAGE")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        }
    }

    fun launchPaytm(context: Context): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(PAYTM_PACKAGE) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Paytm: ${e.message}", e)
            false
        }
    }

    suspend fun payContact(
        context: Context,
        rawPayee: String,
        rawAmount: String,
        taskId: String = ""
    ): String = withContext(Dispatchers.IO) {
        val payeeInput = rawPayee.trim()
        if (payeeInput.isBlank()) {
            return@withContext "Kisko pay karna hai Boss? Contact ka naam ya mobile number batayein."
        }

        val cleanAmount = sanitizeAmount(rawAmount)

        if (!isPaytmInstalled(context)) {
            openPlayStore(context)
            return@withContext "Phone mein Paytm install nahi hai Boss. Play Store khol diya hai."
        }

        val service = MJAccessibilityService.instance
        if (service == null) {
            MJAccessibilityService.openAccessibilitySettings(context)
            return@withContext "Accessibility Service off hai Boss, maine Accessibility Settings khol di hai — use ON kar dein."
        }

        // Resolve contact name -> 10-digit mobile number if possible
        val resolved = resolvePayee(context, payeeInput)
        val searchQuery = resolved.searchQuery
        val displayName = resolved.displayName
        val phone10 = resolved.phone10
        Log.i(TAG, "💸 Paytm Pay: input='$payeeInput', display='$displayName', search='$searchQuery', amount='$cleanAmount'")

        if (TaskCancellationManager.isCancelled(taskId)) {
            return@withContext "Paytm payment cancel kar diya Boss."
        }

        // 1. Launch Paytm & wait for window
        if (!launchPaytm(context)) {
            return@withContext "Paytm open nahi ho paya Boss."
        }

        val enteredPaytm = waitForPaytmWindow(service, timeoutMs = 10000L)
        if (!enteredPaytm) {
            val amountPart = if (cleanAmount.isNotBlank()) " ko ₹$cleanAmount" else ""
            return@withContext "Paytm khol diya hai Boss, lekin uski screen access nahi ho pa rahi (app lock ya security ki wajah se) — aap manually $displayName$amountPart pay kar dein."
        }
        delay(800)

        if (TaskCancellationManager.isCancelled(taskId)) {
            return@withContext "Paytm payment cancel kar diya Boss."
        }

        // Wait briefly for Paytm UI nodes to become readable (splash/security check)
        val nodesReadable = waitForReadablePaytmUi(service, timeoutMs = 3500L)
        dumpPaytmWidgets(service, "AFTER_LAUNCH")
        if (!nodesReadable) {
            val amountPart = if (cleanAmount.isNotBlank()) " ko ₹$cleanAmount" else ""
            return@withContext "Paytm khol diya hai Boss, lekin Paytm ki security policy ki wajah se main uski screen dekh nahi pa rahi hoon — aap manually $displayName$amountPart pay kar dein."
        }

        // 2. Dismiss initial promo / update / notification popups if any
        dismissPopupsIfPresent(service)
        delay(350)

        // 3. Check if already on "To Mobile / Contact" search screen; otherwise navigate to it
        var searchField = findContactSearchField(service)
        if (searchField == null) {
            val navigated = openToMobileOrSearch(service)
            if (navigated) {
                searchField = waitForNode(timeoutMs = 3500L) {
                    if (TaskCancellationManager.isCancelled(taskId)) return@waitForNode null
                    findContactSearchField(service)
                }
            }
        }
        dumpPaytmWidgets(service, "SEARCH_SCREEN")

        if (TaskCancellationManager.isCancelled(taskId)) {
            return@withContext "Paytm payment cancel kar diya Boss."
        }

        if (searchField == null) {
            return@withContext "Paytm khol diya hai Boss, lekin 'To Mobile' search box nahi mila. Aap manually $displayName select kar lein."
        }

        // 4. Type contact number or name into search box
        val typed = setNodeText(searchField, searchQuery)
        if (!typed) {
            return@withContext "Paytm search box mein '$displayName' type nahi ho paya Boss."
        }

        // 5. Wait for matching contact/UPI row and click it
        val clickedContact = waitAndClickContactResult(
            service = service,
            phone10 = phone10,
            displayName = displayName,
            rawPayee = payeeInput,
            taskId = taskId,
            timeoutMs = 4000L
        )

        if (!clickedContact) {
            return@withContext "Paytm par '$displayName' search kar diya hai Boss, list mein se contact select kar lein."
        }

        delay(900)
        if (TaskCancellationManager.isCancelled(taskId)) {
            return@withContext "Paytm payment cancel kar diya Boss."
        }
        dumpPaytmWidgets(service, "CONTACT_THREAD")

        // 6. On contact thread: check if amount EditText is already visible, else click "Pay"
        var amountField = findAmountInputField(service)
        if (amountField == null) {
            val clickedPay = clickThreadPayButton(service)
            if (clickedPay) {
                amountField = waitForNode(timeoutMs = 3500L) {
                    if (TaskCancellationManager.isCancelled(taskId)) return@waitForNode null
                    findAmountInputField(service)
                }
            }
        }

        if (cleanAmount.isBlank()) {
            return@withContext "Paytm par $displayName ka payment screen khol diya hai Boss, bas amount aur UPI PIN daal dein."
        }

        if (amountField == null) {
            return@withContext "Paytm par $displayName ka chat khol diya hai Boss, lekin amount box nahi mila. Aap ₹$cleanAmount manually daal kar pay kar dein."
        }

        // 7. Enter amount
        val amountEntered = setNodeText(amountField, cleanAmount)
        if (!amountEntered) {
            return@withContext "Paytm par $displayName khol diya hai Boss, lekin ₹$cleanAmount type nahi ho paya."
        }

        delay(500)
        if (TaskCancellationManager.isCancelled(taskId)) {
            return@withContext "Paytm payment cancel kar diya Boss."
        }

        // 8. Click Pay / Proceed button to open UPI PIN screen (NEVER enter PIN)
        val proceeded = clickProceedToPayButton(service, cleanAmount)
        if (proceeded) {
            // Wait briefly for NPCI / UPI PIN screen to appear
            val startWait = System.currentTimeMillis()
            while (System.currentTimeMillis() - startWait < 2000L) {
                val pkg = service.rootInActiveWindow?.packageName?.toString() ?: ""
                if (pkg == NPCI_PACKAGE) break
                delay(250)
            }
            return@withContext "Paytm par $displayName ke liye ₹$cleanAmount ka payment screen khol diya hai Boss, bas apna UPI PIN daal kar pay kar dein."
        }

        return@withContext "Paytm par $displayName ke liye ₹$cleanAmount daal diya hai Boss, bas Pay dabakar apna UPI PIN daal dein."
    }

    private data class ResolvedPayee(
        val searchQuery: String,
        val displayName: String,
        val phone10: String?
    )

    private suspend fun resolvePayee(context: Context, payeeInput: String): ResolvedPayee {
        val digitsOnly = payeeInput.replace(Regex("[^0-9]"), "")
        if (digitsOnly.length >= 10 && payeeInput.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }) {
            val last10 = digitsOnly.takeLast(10)
            return ResolvedPayee(searchQuery = last10, displayName = last10, phone10 = last10)
        }

        val hasContactsPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasContactsPerm) {
            try {
                val contacts = ContactManager.searchContactsAsync(context, payeeInput)
                if (contacts.isNotEmpty()) {
                    val exact = contacts.firstOrNull {
                        it.name.trim().equals(payeeInput.trim(), ignoreCase = true) ||
                            ContactManager.normalize(it.name) == ContactManager.normalize(payeeInput)
                    } ?: contacts.first()

                    val numDigits = exact.number.replace(Regex("[^0-9]"), "")
                    val last10 = if (numDigits.length >= 10) numDigits.takeLast(10) else null
                    val query = last10 ?: exact.name
                    return ResolvedPayee(
                        searchQuery = query,
                        displayName = exact.name,
                        phone10 = last10
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Contact lookup failed for '$payeeInput': ${e.message}")
            }
        }

        return ResolvedPayee(searchQuery = payeeInput, displayName = payeeInput, phone10 = null)
    }

    private fun sanitizeAmount(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^0-9.]"), "")
        if (cleaned.isBlank()) return ""
        val value = cleaned.toDoubleOrNull() ?: return ""
        if (value <= 0.0) return ""
        return if (value % 1.0 == 0.0) value.toLong().toString() else cleaned
    }

    private fun dumpPaytmWidgets(service: MJAccessibilityService, stage: String) {
        try {
            val activePkg = service.rootInActiveWindow?.packageName?.toString()
            val allWindowPkgs = service.getAllInteractiveRoots().map { it.packageName?.toString() ?: "null" }
            val nodes = collectPaytmNodes(service)
            Log.i(TAG, "🔍 [$stage] activePkg=$activePkg | allWindows=$allWindowPkgs | paytmNodes=${nodes.size}")
            var logged = 0
            for (node in nodes) {
                val text = node.text?.toString()?.trim()?.replace("\n", " ") ?: ""
                val desc = node.contentDescription?.toString()?.trim()?.replace("\n", " ") ?: ""
                val hint = node.hintText?.toString()?.trim()?.replace("\n", " ") ?: ""
                val id = node.viewIdResourceName?.substringAfter(":id/") ?: ""
                val cls = node.className?.toString()?.substringAfterLast(".") ?: ""
                if (text.isNotEmpty() || desc.isNotEmpty() || hint.isNotEmpty() || node.isEditable || node.isClickable) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    Log.i(
                        TAG,
                        "  [$stage] <$cls> id='$id' text='$text' desc='$desc' hint='$hint' click=${node.isClickable} edit=${node.isEditable} bounds=$rect"
                    )
                    logged++
                    if (logged >= 80) {
                        Log.i(TAG, "  [$stage] ... truncated after 80 widgets (total=${nodes.size})")
                        break
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "dumpPaytmWidgets error at $stage: ${e.message}")
        }
    }

    private fun getPaytmRoots(service: MJAccessibilityService): List<AccessibilityNodeInfo> {
        val allRoots = service.getAllInteractiveRoots()
        val paytmRoots = allRoots.filter {
            it.packageName?.toString()?.equals(PAYTM_PACKAGE, ignoreCase = true) == true
        }
        if (paytmRoots.isNotEmpty()) return paytmRoots

        val activeRoot = service.rootInActiveWindow
        return if (activeRoot?.packageName?.toString()?.equals(PAYTM_PACKAGE, ignoreCase = true) == true) {
            listOf(activeRoot)
        } else {
            emptyList()
        }
    }

    private fun collectPaytmNodes(service: MJAccessibilityService): List<AccessibilityNodeInfo> {
        val roots = getPaytmRoots(service)
        if (roots.isEmpty()) return emptyList()
        val result = mutableListOf<AccessibilityNodeInfo>()
        for (root in roots) {
            result.addAll(collectAllNodes(root))
        }
        return result
    }

    private suspend fun waitForPaytmWindow(service: MJAccessibilityService, timeoutMs: Long): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (getPaytmRoots(service).isNotEmpty()) return true
            delay(250)
        }
        return false
    }

    private suspend fun waitForReadablePaytmUi(service: MJAccessibilityService, timeoutMs: Long): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val nodes = collectPaytmNodes(service)
            if (nodes.size > 2) return true
            delay(250)
        }
        return false
    }

    private suspend fun <T> waitForNode(timeoutMs: Long, finder: () -> T?): T? {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val found = finder()
            if (found != null) return found
            delay(200)
        }
        return null
    }

    private fun dismissPopupsIfPresent(service: MJAccessibilityService) {
        val dismissLabels = listOf(
            "later", "maybe later", "skip", "not now", "no thanks", "close", "dismiss"
        )
        val nodes = collectPaytmNodes(service)
        for (node in nodes) {
            val text = node.text?.toString()?.trim()?.lowercase() ?: ""
            val desc = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
            val label = text.ifBlank { desc }
            if (label in dismissLabels) {
                if (clickNodeOrParent(node, service)) {
                    Log.d(TAG, "Dismissed popup with '$label'")
                    return
                }
            }
        }
    }

    private fun openToMobileOrSearch(service: MJAccessibilityService): Boolean {
        val nodes = collectPaytmNodes(service)
        if (nodes.isEmpty()) return false

        val primaryKeywords = listOf(
            "to mobile or contact",
            "to mobile",
            "pay to mobile",
            "send money to mobile",
            "mobile number"
        )

        for (kw in primaryKeywords) {
            val match = nodes.firstOrNull { node ->
                val text = node.text?.toString()?.lowercase()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.lowercase()?.trim() ?: ""
                text == kw || desc == kw || text.contains(kw) || desc.contains(kw)
            }
            if (match != null && clickNodeOrParent(match, service)) {
                Log.d(TAG, "Clicked To Mobile entry: '${match.text ?: match.contentDescription}'")
                return true
            }
        }

        // Fallback: tap top Search bar ("Pay anyone", "Search", etc.)
        val searchHintKeywords = listOf(
            "pay anyone", "search", "name, phone", "mobile number or name", "upi id"
        )
        for (kw in searchHintKeywords) {
            val match = nodes.firstOrNull { node ->
                val text = node.text?.toString()?.lowercase()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.lowercase()?.trim() ?: ""
                val hint = node.hintText?.toString()?.lowercase()?.trim() ?: ""
                text.contains(kw) || desc.contains(kw) || hint.contains(kw)
            }
            if (match != null && clickNodeOrParent(match, service)) {
                Log.d(TAG, "Clicked Paytm search bar fallback: '${match.text ?: match.hintText}'")
                return true
            }
        }

        return false
    }

    private fun findContactSearchField(service: MJAccessibilityService): AccessibilityNodeInfo? {
        val nodes = collectPaytmNodes(service)
        return nodes.firstOrNull { node ->
            if (!node.isEditable && node.className?.toString()?.contains("EditText") != true) return@firstOrNull false
            val combined = listOfNotNull(
                node.text?.toString(),
                node.hintText?.toString(),
                node.contentDescription?.toString(),
                node.viewIdResourceName
            ).joinToString(" ").lowercase()

            // Avoid matching amount field as search field
            val looksLikeAmount = combined.contains("amount") || combined.contains("rupee") || combined.contains("₹")
            if (looksLikeAmount) return@firstOrNull false

            combined.contains("mobile") || combined.contains("number") ||
                combined.contains("name") || combined.contains("contact") ||
                combined.contains("upi") || combined.contains("search") ||
                combined.contains("pay anyone") || combined.contains("enter")
        }
    }

    private suspend fun waitAndClickContactResult(
        service: MJAccessibilityService,
        phone10: String?,
        displayName: String,
        rawPayee: String,
        taskId: String,
        timeoutMs: Long
    ): Boolean {
        val start = System.currentTimeMillis()
        val nameLower = displayName.lowercase().trim()
        val rawLower = rawPayee.lowercase().trim()

        while (System.currentTimeMillis() - start < timeoutMs) {
            if (TaskCancellationManager.isCancelled(taskId)) return false
            val nodes = collectPaytmNodes(service)
            if (nodes.isNotEmpty()) {
                val candidates = mutableListOf<AccessibilityNodeInfo>()

                for (node in nodes) {
                    if (node.isEditable || node.className?.toString()?.contains("EditText") == true) continue
                    val text = node.text?.toString()?.trim() ?: ""
                    val desc = node.contentDescription?.toString()?.trim() ?: ""
                    val combined = "$text $desc".lowercase().trim()
                    if (combined.isBlank()) continue
                    if (combined.contains("invite") || combined == "back" || combined == "search") continue

                    val digits = combined.replace(Regex("[^0-9]"), "")
                    val matchesPhone = !phone10.isNullOrBlank() && digits.contains(phone10)
                    val matchesName = (nameLower.length >= 2 && combined.contains(nameLower)) ||
                        (rawLower.length >= 2 && combined.contains(rawLower))

                    if (matchesPhone || matchesName) {
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        // Skip top header / search bar area (top 220px)
                        if (rect.top > 200) {
                            candidates.add(node)
                        }
                    }
                }

                // Prefer exact phone match first, otherwise first name match
                val best = candidates.firstOrNull { node ->
                    val combined = "${node.text ?: ""} ${node.contentDescription ?: ""}"
                    !phone10.isNullOrBlank() && combined.replace(Regex("[^0-9]"), "").contains(phone10)
                } ?: candidates.firstOrNull()

                if (best != null && clickNodeOrParent(best, service)) {
                    Log.d(TAG, "Selected contact row: '${best.text ?: best.contentDescription}'")
                    return true
                }
            }
            delay(300)
        }
        return false
    }

    private fun findAmountInputField(service: MJAccessibilityService): AccessibilityNodeInfo? {
        val nodes = collectPaytmNodes(service)
        return nodes.firstOrNull { node ->
            val isEdit = node.isEditable || node.className?.toString()?.contains("EditText") == true
            if (!isEdit) return@firstOrNull false

            val combined = listOfNotNull(
                node.text?.toString(),
                node.hintText?.toString(),
                node.contentDescription?.toString(),
                node.viewIdResourceName
            ).joinToString(" ").lowercase()

            val isNumericType = (node.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER
            combined.contains("amount") || combined.contains("₹") ||
                combined.contains("rupee") || combined == "0" ||
                isNumericType
        }
    }

    private fun clickThreadPayButton(service: MJAccessibilityService): Boolean {
        val nodes = collectPaytmNodes(service)
        val payButton = nodes.firstOrNull { node ->
            val text = node.text?.toString()?.trim()?.lowercase() ?: ""
            val desc = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
            val label = text.ifBlank { desc }
            label == "pay" || label == "pay now" || label == "send money"
        }
        if (payButton != null && clickNodeOrParent(payButton, service)) {
            Log.d(TAG, "Clicked thread Pay button: '${payButton.text ?: payButton.contentDescription}'")
            return true
        }
        return false
    }

    private fun clickProceedToPayButton(service: MJAccessibilityService, cleanAmount: String): Boolean {
        val nodes = collectPaytmNodes(service)
        val amountNoDecimal = cleanAmount.substringBefore(".")

        val candidates = nodes.filter { node ->
            val text = node.text?.toString()?.trim()?.lowercase() ?: ""
            val desc = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
            val label = text.ifBlank { desc }
            if (label.isBlank() || label.contains("paytm")) return@filter false
            label == "pay" ||
                label == "proceed" ||
                label == "proceed to pay" ||
                label.startsWith("pay ₹") ||
                label.startsWith("pay rs") ||
                (label.startsWith("pay ") && label.contains(amountNoDecimal))
        }

        // Prefer button containing amount (e.g. "Pay ₹100") or "Proceed to Pay"
        val best = candidates.firstOrNull { node ->
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").lowercase()
            label.contains(amountNoDecimal) || label.contains("proceed")
        } ?: candidates.lastOrNull()

        if (best != null && clickNodeOrParent(best, service)) {
            Log.d(TAG, "Clicked Proceed/Pay button: '${best.text ?: best.contentDescription}'")
            return true
        }
        return false
    }

    private fun setNodeText(node: AccessibilityNodeInfo, text: String): Boolean {
        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (e: Exception) {
            Log.e(TAG, "setNodeText failed: ${e.message}")
            false
        }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo, service: MJAccessibilityService): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            current = current.parent
            depth++
        }
        // Fallback: tap center of node bounds
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            return service.performTapGesture(rect.exactCenterX(), rect.exactCenterY())
        }
        return false
    }

    private fun collectAllNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null) return
            result.add(node)
            for (i in 0 until node.childCount) {
                traverse(node.getChild(i))
            }
        }
        traverse(root)
        return result
    }
}
