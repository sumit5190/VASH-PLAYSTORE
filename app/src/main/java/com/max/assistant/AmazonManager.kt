package com.max.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.GestureDescription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * ═══════════════════════════════════════════════════════════════════════
 * AMAZON SHOPPING & SEARCH AUTOMATION MANAGER (100% HANDS-FREE)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Full-scale autonomous Amazon controller:
 * 1. Checks app installation (in.amazon.mShop.android.shopping & com.amazon.mShop.android.shopping).
 * 2. Launches Amazon and stabilizes window.
 * 3. Dismisses any initial popups/location/promo prompts.
 * 4. Finds search bar, enters query via accessibility, and triggers search.
 * 5. Parses product cards directly from the live screen (Title, Price, Rating, Bounds).
 * 6. Reads product details aloud to user and asks: "Order karna hai, cart me add karna hai ya dusra dikhau?"
 * 7. Hands-free Next/Previous navigation with autonomous dynamic scrolling.
 * 8. Hands-free Add-to-Cart and Buy-Now execution without requiring any screen touch.
 */
object AmazonManager {

    private const val TAG = "AmazonManager"

    const val AMAZON_IN_PACKAGE = "in.amazon.mShop.android.shopping"
    const val AMAZON_GLOBAL_PACKAGE = "com.amazon.mShop.android.shopping"
    val AMAZON_PACKAGES = setOf(AMAZON_IN_PACKAGE, AMAZON_GLOBAL_PACKAGE)

    data class AmazonProduct(
        val title: String,
        val price: String,
        val rating: String = "",
        val delivery: String = "",
        val bounds: Rect = Rect(),
        val cardNode: AccessibilityNodeInfo? = null,
        val addToCartNode: AccessibilityNodeInfo? = null
    )

    private val cachedProducts = mutableListOf<AmazonProduct>()
    private var currentProductIndex: Int = 0
    private var lastQuery: String = ""
    private var isSessionActive: Boolean = false

    /**
     * Check if Amazon app is installed.
     */
    fun isAmazonInstalled(context: Context): Boolean {
        return getInstalledPackage(context) != null
    }

    /**
     * Returns installed Amazon package name or null.
     */
    fun getInstalledPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in AMAZON_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0)
                return pkg
            } catch (_: PackageManager.NameNotFoundException) {}
        }
        return null
    }

    /**
     * Open Amazon page on Google Play Store.
     */
    fun openPlayStore(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$AMAZON_IN_PACKAGE")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$AMAZON_IN_PACKAGE")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        }
    }

    /**
     * Launch Amazon app directly.
     */
    fun launchAmazon(context: Context): Boolean {
        val pkg = getInstalledPackage(context) ?: return false
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Amazon: ${e.message}", e)
            false
        }
    }

    /**
     * Launch Amazon directly on the search results page via deep link.
     */
    fun launchAmazonSearch(context: Context, query: String): Boolean {
        val pkg = getInstalledPackage(context) ?: return false
        val domain = if (pkg == AMAZON_GLOBAL_PACKAGE) "www.amazon.com" else "www.amazon.in"
        val searchUri = Uri.parse("https://$domain/s?k=${Uri.encode(query)}")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, searchUri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
            Log.d(TAG, "🔗 Launched Amazon deep-link search: $searchUri ($pkg)")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Deep-link search failed (${e.message}), falling back to launchAmazon")
            launchAmazon(context)
        }
    }

    /**
     * Open a specific Amazon URL inside the Amazon app without closing it.
     */
    private fun openAmazonUrl(context: Context, path: String): Boolean {
        val pkg = getInstalledPackage(context) ?: return false
        val domain = if (pkg == AMAZON_GLOBAL_PACKAGE) "www.amazon.com" else "www.amazon.in"
        val uri = Uri.parse("https://$domain$path")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed opening Amazon path $path: ${e.message}")
            false
        }
    }

    private fun isCurrentlyInAmazon(service: MJAccessibilityService): Boolean {
        val currentPkg = service.rootInActiveWindow?.packageName?.toString() ?: ""
        return currentPkg in AMAZON_PACKAGES || currentPkg.contains("amazon", ignoreCase = true)
    }

    /**
     * Clean raw voice query to get the core product search phrase.
     */
    fun cleanSearchQuery(raw: String): String {
        var clean = raw.trim()
        val removePrefixes = listOf(
            Regex("^(?:amazon|amazon pe|amazon par|amazon se|amazon me|amazon mein|amazon app|amazon app pe|amazon app par)\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:search karo|search kar do|search kardo|search|dhundo|dikhao|batao|find|mujhe|humko)\\s*", RegexOption.IGNORE_CASE),
            Regex("^(?:amazon|amazon pe|amazon par|amazon se)\\s*", RegexOption.IGNORE_CASE)
        )
        for (pattern in removePrefixes) {
            clean = clean.replace(pattern, "").trim()
        }

        val removeSuffixes = listOf(
            Regex("\\s+(?:amazon|amazon pe|amazon par|amazon se|amazon me|amazon mein)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:search karo|search kar do|search kardo|search|dhundo|dikhao|dikha do|batao|bata do|chahiye|mangwao|mangwa do|order karo|buy karo|kharidna hai|kharido)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:please|karo|kar do|kijiye|jaldi)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in removeSuffixes) {
            clean = clean.replace(pattern, "").trim()
        }

        return clean.ifBlank { raw.trim() }
    }

    /**
     * 🔍 MAIN SEARCH & PRODUCT EXTRACTION PIPELINE
     */
    suspend fun searchAndReadProduct(
        context: Context,
        rawQuery: String,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName

        if (!isAmazonInstalled(context)) {
            openPlayStore(context)
            return@withContext "$callName, aapke phone mein Amazon app install nahi hai. Maine Play Store khol diya hai!"
        }

        val service = MJAccessibilityService.instance
        if (service == null) {
            launchAmazon(context)
            MJAccessibilityService.openAccessibilitySettings(context)
            return@withContext "Amazon launch kar diya hai $callName! Screen control ke liye Accessibility permission on kar dijiye."
        }

        if (MJAccessibilityService.isPhoneLocked(context)) {
            MJAccessibilityService.notifyUnlockRequired("Amazon Search")
            return@withContext "Phone unlock karo $callName, screen lock hai toh Amazon par search nahi kar sakti."
        }

        val query = cleanSearchQuery(rawQuery)
        lastQuery = query
        cachedProducts.clear()
        currentProductIndex = 0
        isSessionActive = true

        Log.i(TAG, "🚀 [AMAZON_START] Query: '$query' (raw: '$rawQuery')")

        val alreadyInAmazon = isCurrentlyInAmazon(service)
        var usedInAppSearch = false

        // 1. If already inside Amazon, try typing directly into the existing search bar so Amazon stays open seamlessly
        if (alreadyInAmazon && query.isNotBlank()) {
            val root = service.rootInActiveWindow
            val searchBar = root?.let { findAmazonSearchBar(it) }
            if (searchBar != null) {
                Log.d(TAG, "🔄 Already in Amazon — using in-app search bar for '$query'")
                clickNode(service, searchBar)
                delay(500L)
                val sw = service.resources.displayMetrics.widthPixels
                val sh = service.resources.displayMetrics.heightPixels
                if (enterSearchText(service, query, sw, sh)) {
                    usedInAppSearch = true
                }
            }
        }

        // 2. Otherwise launch Amazon directly with search deep-link (stays in same app task)
        if (!usedInAppSearch) {
            val launched = if (query.isNotBlank()) {
                launchAmazonSearch(context, query)
            } else {
                launchAmazon(context)
            }
            if (!launched) {
                return@withContext "$callName, Amazon app launch nahi ho paya."
            }

            val pkg = getInstalledPackage(context) ?: AMAZON_IN_PACKAGE
            var windowReady = service.waitForWindow(pkg, timeoutMs = 12000L)
            if (!windowReady) {
                windowReady = service.waitForWindow("amazon", timeoutMs = 3000L)
            }
            if (!windowReady) {
                Log.w(TAG, "⚠️ waitForWindow timed out for $pkg, checking live screen anyway...")
            }
            delay(1000L)
        } else {
            delay(1500L)
        }

        service.rootInActiveWindow?.let { dismissPopupsIfAny(service, it) }

        if (TaskCancellationManager.isCancelled(taskId ?: "")) return@withContext "Amazon search cancelled."

        val screenWidth = service.resources.displayMetrics.widthPixels
        val screenHeight = service.resources.displayMetrics.heightPixels

        // 2. Check if deep-link already loaded products on screen
        var resultsFound = false
        val deepLinkDeadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deepLinkDeadline && !resultsFound) {
            if (TaskCancellationManager.isCancelled(taskId ?: "")) return@withContext "Amazon search cancelled."
            val root = service.rootInActiveWindow
            if (root != null) {
                dismissPopupsIfAny(service, root)
                val products = parseProductsFromScreen(root, screenWidth, screenHeight)
                if (products.isNotEmpty()) {
                    cachedProducts.clear()
                    cachedProducts.addAll(products)
                    resultsFound = true
                    Log.i(TAG, "📦 Deep-link loaded ${products.size} products directly!")
                    break
                }
            }
            delay(500L)
        }

        // 3. Fallback: If deep-link didn't show results yet, locate search bar and type query
        if (!resultsFound && query.isNotBlank()) {
            var searchInputFocused = false
            for (attempt in 1..4) {
                val root = service.rootInActiveWindow ?: continue
                val searchBar = findAmazonSearchBar(root)
                if (searchBar != null) {
                    Log.d(TAG, "🔍 Found Amazon search bar (attempt $attempt), clicking...")
                    clickNode(service, searchBar)
                    delay(600L)
                    searchInputFocused = true
                    break
                } else {
                    Log.d(TAG, "👆 Fallback tapping top Amazon search bar area (attempt $attempt)")
                    service.performTapGesture(screenWidth * 0.5f, screenHeight * 0.08f)
                    delay(600L)
                    val checkRoot = service.rootInActiveWindow
                    if (checkRoot != null && findFocusedEditText(checkRoot) != null) {
                        searchInputFocused = true
                        break
                    }
                }
            }

            if (TaskCancellationManager.isCancelled(taskId ?: "")) return@withContext "Amazon search cancelled."

            if (searchInputFocused) {
                val typedOk = enterSearchText(service, query, screenWidth, screenHeight)
                Log.d(TAG, "✍️ Entered text '$query' into Amazon: $typedOk")
            }

            val scanDeadline = System.currentTimeMillis() + 12000L
            while (System.currentTimeMillis() < scanDeadline && !resultsFound) {
                if (TaskCancellationManager.isCancelled(taskId ?: "")) return@withContext "Amazon search cancelled."
                delay(500L)

                val root = service.rootInActiveWindow ?: continue
                dismissPopupsIfAny(service, root)

                val products = parseProductsFromScreen(root, screenWidth, screenHeight)
                if (products.isNotEmpty()) {
                    cachedProducts.clear()
                    cachedProducts.addAll(products)
                    resultsFound = true
                    Log.i(TAG, "📦 Found ${products.size} products on search results page!")
                    break
                }
            }
        }

        if (TaskCancellationManager.isCancelled(taskId ?: "")) return@withContext "Amazon search cancelled."

        // 5. Present Top Product + Smart Personal Shopper Recommendation
        if (cachedProducts.isNotEmpty()) {
            currentProductIndex = 0
            val top = cachedProducts[0]
            val bestPick = pickBestProduct(cachedProducts)
            val ratingTxt = if (top.rating.isNotBlank()) ", Rating ${top.rating}" else ""
            val deliveryTxt = if (top.delivery.isNotBlank()) " (${top.delivery})" else ""
            val bestHint = if (bestPick != null && bestPick.first != 0) {
                " Waise #${bestPick.first + 1} (${bestPick.second.title.take(35)}..., ${bestPick.second.price}, Rating ${bestPick.second.rating}) ki rating sabse acchi hai."
            } else ""

            return@withContext "$callName, Amazon par ${cachedProducts.size} options mile hain. Pehla hai: ${top.title} — Price ${top.price}$ratingTxt$deliveryTxt.$bestHint Kya main isko khol kar iska look aur customer reviews bataun, ya dusra option dikhau?"
        } else {
            return@withContext "$callName, Amazon par '$query' ke results khul gaye hain. Ek baar screen dekh lijiye, ya 'dusra product dikhao' boliye toh main scroll karke bataungi."
        }
    }

    /**
     * ⏩ "Dusra dikhao" / Next Product
     */
    suspend fun nextProduct(
        context: Context,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        if (currentProductIndex + 1 < cachedProducts.size) {
            currentProductIndex++
            val prod = cachedProducts[currentProductIndex]
            val ratingTxt = if (prod.rating.isNotBlank()) ", Rating ${prod.rating}" else ""

            // Ensure product is in view
            val screenHeight = service.resources.displayMetrics.heightPixels
            if (prod.bounds.bottom > screenHeight * 0.85f) {
                scrollAmazon(context, forward = true, taskId = taskId)
            }

            return@withContext "Agla product (#${currentProductIndex + 1}) hai: ${prod.title} — Price ${prod.price}$ratingTxt. Kya iska review aur look dekhein, ya ye pasand nahi aaya toh aur dusra dikhau?"
        }

        // Scroll down to load more products
        Log.d(TAG, "📜 End of cached products reached — scrolling down for more products...")
        val scrolled = performScroll(service, forward = true)
        delay(700L)

        val screenWidth = service.resources.displayMetrics.widthPixels
        val screenHeight = service.resources.displayMetrics.heightPixels
        val root = service.rootInActiveWindow
        if (root != null) {
            val newProds = parseProductsFromScreen(root, screenWidth, screenHeight)
            val filtered = newProds.filter { n -> cachedProducts.none { c -> c.title == n.title || (c.price == n.price && c.title.take(15) == n.title.take(15)) } }
            if (filtered.isNotEmpty()) {
                cachedProducts.addAll(filtered)
                currentProductIndex++
                val prod = cachedProducts.getOrNull(currentProductIndex) ?: filtered.first()
                val ratingTxt = if (prod.rating.isNotBlank()) ", Rating ${prod.rating}" else ""
                return@withContext "Agla product (#${currentProductIndex + 1}) hai: ${prod.title} — Price ${prod.price}$ratingTxt. Kya iska review aur look dekhein, ya dusra option dikhau?"
            }
        }

        return@withContext "$callName, is page par yahi results the. Kya pichla product order karna hai ya kuch naya search karu?"
    }

    /**
     * ⏪ "Pichla dikhao" / Previous Product
     */
    suspend fun previousProduct(
        context: Context,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        if (currentProductIndex > 0) {
            currentProductIndex--
            val prod = cachedProducts[currentProductIndex]
            val ratingTxt = if (prod.rating.isNotBlank()) ", Rating ${prod.rating}" else ""
            return@withContext "Pichla product hai: ${prod.title}, Price hai ${prod.price}$ratingTxt. Order karna hai ya agla dikhau?"
        }

        // Already at first product
        performScroll(service, forward = false)
        return@withContext "$callName, ye list ka sabse pehla product hai: ${cachedProducts.firstOrNull()?.title ?: ""}. Ise order karna hai ya agla dikhau?"
    }

    /**
     * 📖 "Details batao" / Open Product Page
     */
    suspend fun openProductDetails(
        context: Context,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        val prod = cachedProducts.getOrNull(currentProductIndex)
        if (prod != null) {
            Log.d(TAG, "👆 Opening product details for: ${prod.title}")
            var clicked = false
            if (prod.cardNode != null) {
                clicked = clickNode(service, prod.cardNode)
            }
            if (!clicked && prod.bounds.width() > 0 && prod.bounds.height() > 0) {
                service.performTapGesture(prod.bounds.centerX().toFloat(), prod.bounds.centerY().toFloat())
                clicked = true
            }

            delay(2000L)
            val root = service.rootInActiveWindow
            val details = extractProductPageDetails(root)

            return@withContext "Product open kar diya hai $callName! $details. Kya ise Buy Now karein ya Cart mein add karein?"
        }

        return@withContext "$callName, pehle koi product search karein ya select karein."
    }

    /**
     * 🛒 "Cart mein daalo" / Add to Cart
     */
    suspend fun addToCart(
        context: Context,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        var added = false
        val prodTitle = cachedProducts.getOrNull(currentProductIndex)?.title ?: "Product"

        // Step 1: Look for direct "Add to Cart" button on active screen
        for (attempt in 1..3) {
            val root = service.rootInActiveWindow ?: continue
            val cartBtn = findAddToCartButton(root)
            if (cartBtn != null) {
                clickNode(service, cartBtn)
                Log.d(TAG, "🛒 Clicked 'Add to Cart' button!")
                added = true
                delay(1200L)
                break
            } else {
                // Scroll down slightly to reveal Add to Cart button on product page
                performScroll(service, forward = true, ratio = 0.35f)
                delay(500L)
            }
        }

        // Step 2: If still not added and on search results, click product first then add
        if (!added && cachedProducts.isNotEmpty()) {
            val prod = cachedProducts[currentProductIndex]
            if (prod.bounds.width() > 0 && prod.bounds.height() > 0) {
                service.performTapGesture(prod.bounds.centerX().toFloat(), prod.bounds.centerY().toFloat())
                delay(2000L)
                val freshRoot = service.rootInActiveWindow
                val btn = freshRoot?.let { findAddToCartButton(it) }
                if (btn != null) {
                    clickNode(service, btn)
                    added = true
                    delay(1200L)
                }
            }
        }

        if (added) {
            return@withContext "$callName, '$prodTitle' aapke Amazon cart mein add kar diya hai! Kya checkout proceed karein ya aur products dekhna hai?"
        } else {
            return@withContext "$callName, 'Add to Cart' button nahi mila. Ek baar screen dekh lijiye ya product open karne ko boliye."
        }
    }

    /**
     * ⚡ "Buy Now" / Order Product
     */
    suspend fun buyNow(
        context: Context,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        var buyClicked = false
        val prodTitle = cachedProducts.getOrNull(currentProductIndex)?.title ?: "Product"

        // Search for Buy Now button on current screen
        for (attempt in 1..4) {
            val root = service.rootInActiveWindow ?: continue
            val buyBtn = findBuyNowButton(root)
            if (buyBtn != null) {
                clickNode(service, buyBtn)
                Log.d(TAG, "⚡ Clicked 'Buy Now' button!")
                buyClicked = true
                delay(1500L)
                break
            } else {
                // Scroll down to locate Buy Now button
                performScroll(service, forward = true, ratio = 0.35f)
                delay(500L)
            }
        }

        // If not found and on search result, open product details first
        if (!buyClicked && cachedProducts.isNotEmpty()) {
            val prod = cachedProducts[currentProductIndex]
            if (prod.bounds.width() > 0 && prod.bounds.height() > 0) {
                service.performTapGesture(prod.bounds.centerX().toFloat(), prod.bounds.centerY().toFloat())
                delay(2200L)

                // Try finding Buy Now on product page
                for (subAttempt in 1..3) {
                    val pageRoot = service.rootInActiveWindow ?: continue
                    val buyBtn = findBuyNowButton(pageRoot)
                    if (buyBtn != null) {
                        clickNode(service, buyBtn)
                        buyClicked = true
                        delay(1500L)
                        break
                    } else {
                        performScroll(service, forward = true, ratio = 0.35f)
                        delay(500L)
                    }
                }
            }
        }

        if (buyClicked) {
            return@withContext "$callName, '$prodTitle' ke liye Buy Now click kar diya hai aur order checkout screen khul gayi hai! Ek baar payment aur address check karke swipe/confirm kar lijiye."
        } else {
            return@withContext "$callName, Buy Now button nahi mila. Maine product page khol diya hai, aap screen par dekh sakte hain."
        }
    }

    /**
     * 📜 Scroll inside Amazon hands-free
     */
    suspend fun scrollAmazon(
        context: Context,
        forward: Boolean = true,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility band hai."
        performScroll(service, forward = forward, ratio = 0.45f)
        delay(600L)

        val screenWidth = service.resources.displayMetrics.widthPixels
        val screenHeight = service.resources.displayMetrics.heightPixels
        val root = service.rootInActiveWindow
        if (root != null) {
            val prods = parseProductsFromScreen(root, screenWidth, screenHeight)
            if (prods.isNotEmpty()) {
                val newProd = prods.first()
                return@withContext "Scroll kar diya! Ab screen par ye product hai: ${newProd.title}, Price: ${newProd.price}. Order karein ya dusra dikhau?"
            }
        }
        return@withContext "Amazon screen scroll kar di hai Boss!"
    }

    /**
     * 👗 "Aur dikhao" / Smoothly scroll & list multiple new products (great for clothes/shopping)
     */
    suspend fun showMoreProducts(
        context: Context,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        performScroll(service, forward = true, ratio = 0.65f)
        delay(850L)

        val screenWidth = service.resources.displayMetrics.widthPixels
        val screenHeight = service.resources.displayMetrics.heightPixels
        val root = service.rootInActiveWindow ?: return@withContext "Screen read nahi ho payi $callName."
        val newProds = parseProductsFromScreen(root, screenWidth, screenHeight)
        val fresh = newProds.filter { n ->
            cachedProducts.none { c -> c.title == n.title || (c.price == n.price && c.title.take(15) == n.title.take(15)) }
        }

        if (fresh.isNotEmpty()) {
            val startIdx = cachedProducts.size
            cachedProducts.addAll(fresh)
            currentProductIndex = startIdx
            val summary = fresh.take(3).mapIndexed { i, p ->
                val num = startIdx + i + 1
                val r = if (p.rating.isNotBlank()) " (${p.rating})" else ""
                "$num) ${p.title.take(45)} - ${p.price}$r"
            }.joinToString(". ")
            return@withContext "$callName, aur options mile hain: $summary. Kaunsa number kholu ya aur dikhau?"
        }

        return@withContext "$callName, neeche scroll kar diya hai. Agar koi pasand aaye toh number ya naam boliye, ya kuch naya search karne ko boliye."
    }

    /**
     * 👆 Select and open a specific product by number ("1", "2", "pehla", "dusra") or keyword
     */
    suspend fun selectProduct(
        context: Context,
        selector: String,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        if (cachedProducts.isEmpty()) {
            val sw = service.resources.displayMetrics.widthPixels
            val sh = service.resources.displayMetrics.heightPixels
            service.rootInActiveWindow?.let { cachedProducts.addAll(parseProductsFromScreen(it, sw, sh)) }
        }
        if (cachedProducts.isEmpty()) {
            return@withContext "$callName, screen par koi product list nahi mili. Pehle kuch search karein."
        }

        val clean = selector.lowercase().trim()
        val index = when {
            clean.contains("1") || clean.contains("pehla") || clean.contains("first") -> 0
            clean.contains("2") || clean.contains("dusra") || clean.contains("second") -> 1
            clean.contains("3") || clean.contains("teesra") || clean.contains("third") -> 2
            clean.contains("4") || clean.contains("chautha") || clean.contains("fourth") -> 3
            clean.contains("5") || clean.contains("panchwa") || clean.contains("fifth") -> 4
            else -> {
                val num = Regex("\\d+").find(clean)?.value?.toIntOrNull()
                if (num != null && num in 1..cachedProducts.size) {
                    num - 1
                } else {
                    cachedProducts.indexOfFirst { it.title.contains(clean, ignoreCase = true) }
                        .takeIf { it >= 0 } ?: currentProductIndex
                }
            }
        }

        currentProductIndex = index.coerceIn(0, cachedProducts.lastIndex)
        return@withContext openProductDetails(context, taskId)
    }

    /**
     * 👕 Select size or color variant on the product page (e.g. "M", "L", "XL", "Black", "Blue")
     */
    suspend fun selectVariant(
        context: Context,
        variant: String,
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        val target = variant.trim()
        if (target.isBlank()) return@withContext "$callName, kaunsa size ya color select karna hai?"

        for (attempt in 1..3) {
            val root = service.rootInActiveWindow ?: continue
            val node = findExactOrContainsNode(root, target)
            if (node != null) {
                clickNode(service, findClickableParent(node) ?: node)
                delay(700L)
                return@withContext "$callName, '$target' select kar diya hai! Ab cart mein daalu ya buy now karein?"
            }
            performScroll(service, forward = true, ratio = 0.30f)
            delay(500L)
        }
        return@withContext "$callName, screen par '$target' option nahi mila. Ek baar product page open karke try karein."
    }

    /**
     * 📸👁️ Visual + Text Product Review ("ye kaisa hai? dekh ke review do")
     * Captures the screen for Gemini Live Vision AND reads rating/customer reviews from the page.
     */
    suspend fun reviewProduct(
        context: Context,
        question: String = "",
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."
        val wakeService = WakeWordService.activeInstance

        val root = service.rootInActiveWindow
        val pageDetails = extractProductPageDetails(root)

        // Capture live screen and send to Gemini Vision so Max can actually SEE the clothes/product
        var visionSent = false
        val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
        service.captureScreen { bitmap ->
            if (bitmap != null && CameraVisionManager.isValidNonBlackBitmap(bitmap)) {
                val pkg = root?.packageName?.toString() ?: AMAZON_IN_PACKAGE
                val vf = CurrentVisualContext.updateScreenFrame(bitmap, packageName = pkg)
                val base64 = vf?.base64Jpeg
                bitmap.recycle()
                if (wakeService != null && wakeService.isGeminiActive() && !base64.isNullOrBlank()) {
                    wakeService.sendScreenFrameDirectly(base64)
                    visionSent = true
                }
            } else {
                bitmap?.recycle()
            }
            deferred.complete(visionSent)
        }
        deferred.await()

        val qHint = if (question.isNotBlank()) " User ka sawal: '$question'." else ""
        return@withContext if (visionSent) {
            "[SYSTEM] Live Amazon product screen capture Gemini Vision ko bhej diya gaya hai. Page details & reviews: [$pageDetails].$qHint $callName ko ek personal shopping assistant ki tarah batao: (1) Product ka look/color/design kaisa lag raha hai, (2) Customer reviews aur rating kya kehte hain, (3) Kya ye $callName par suit karega ya dusra option better rahega, aur end mein pyar se poochho ki ise cart mein daalein ya koi aur option dekhein."
        } else {
            "$callName, is product ke details aur reviews yeh hain: $pageDetails. Kya ye aapko pasand aaya, ya main isse better option suggest karun?"
        }
    }

    /**
     * 💡 Smart Personal Shopper Suggestion ("mere liye konsa best rahega?")
     */
    suspend fun suggestBestProduct(
        context: Context,
        preference: String = "",
        taskId: String? = null
    ): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility service band hai $callName."

        val screenWidth = service.resources.displayMetrics.widthPixels
        val screenHeight = service.resources.displayMetrics.heightPixels
        val root = service.rootInActiveWindow
        if (cachedProducts.isEmpty() && root != null) {
            cachedProducts.addAll(parseProductsFromScreen(root, screenWidth, screenHeight))
        }

        val best = pickBestProduct(cachedProducts)
        if (best != null) {
            val (idx, prod) = best
            currentProductIndex = idx
            val ratingTxt = if (prod.rating.isNotBlank()) ", Rating ${prod.rating}" else ""
            val prefNote = if (preference.isNotBlank()) " ('$preference' ke hisaab se)" else ""
            return@withContext "$callName, abhi ke options mein$prefNote #${idx + 1} '${prod.title}' sabse best lag raha hai — Price ${prod.price}$ratingTxt. Kya main isko open karke iska look aur customer reviews dikhau, ya aap apna budget/style batayenge taaki aur better suggest karun?"
        }

        val pageDetails = extractProductPageDetails(root)
        return@withContext "$callName, screen par abhi yeh details dikh rahi hain: $pageDetails. Bataiye aapko kis price range ya style mein chahiye, main best option dhundh ke suggest karti hoon!"
    }

    private fun pickBestProduct(products: List<AmazonProduct>): Pair<Int, AmazonProduct>? {
        if (products.isEmpty()) return null
        return products.mapIndexed { idx, prod ->
            val ratingVal = Regex("(\\d\\.\\d)").find(prod.rating)?.groupValues?.get(1)?.toDoubleOrNull() ?: 3.5
            val priceVal = prod.price.replace(Regex("[^0-9]"), "").toDoubleOrNull() ?: 99999.0
            // Favor higher rating first, then reasonable price
            val score = (ratingVal * 100.0) - (priceVal * 0.001)
            Triple(idx, prod, score)
        }.maxByOrNull { it.third }?.let { it.first to it.second }
    }

    /**
     * 🛒 Open Amazon Cart
     */
    suspend fun openCart(context: Context): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val ok = openAmazonUrl(context, "/gp/cart/view.html")
        return@withContext if (ok) {
            "$callName, Amazon Cart khol diya hai! Checkout ya Buy Now karna ho toh boliye."
        } else {
            "$callName, Amazon Cart nahi khul paya."
        }
    }

    /**
     * 📦 Open Amazon Orders
     */
    suspend fun openOrders(context: Context): String = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val callName = prefs.callName
        val ok = openAmazonUrl(context, "/gp/css/order-history")
        return@withContext if (ok) {
            "$callName, aapke Amazon Orders khol diye hain!"
        } else {
            "$callName, Amazon Orders nahi khul paye."
        }
    }

    /**
     * ⬅️ Go back inside Amazon
     */
    suspend fun goBack(context: Context): String = withContext(Dispatchers.Default) {
        val service = MJAccessibilityService.instance ?: return@withContext "Accessibility band hai."
        service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        delay(500L)
        return@withContext "Peeche aa gaya Boss!"
    }

    private fun findExactOrContainsNode(root: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var partialMatch: AccessibilityNodeInfo? = null
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.trim() ?: ""
            if (text.equals(target, ignoreCase = true) || desc.equals(target, ignoreCase = true)) {
                return node
            }
            if (partialMatch == null && target.length >= 2 &&
                (text.contains(target, ignoreCase = true) || desc.contains(target, ignoreCase = true))
            ) {
                partialMatch = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return partialMatch
    }

    // ══════════════════════════════════════════════════════
    // INTERNAL SCREEN PARSING & GESTURE UTILITIES
    // ══════════════════════════════════════════════════════

    private fun findAmazonSearchBar(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val idKeywords = listOf(
            "rs_search_src_text",
            "chrome_search_hint_view",
            "chrome_action_bar_search_typeahead",
            "search_src_text",
            "search_edit_text",
            "twotabsearchtextbox"
        )
        for (idKw in idKeywords) {
            val matched = findNodeByIdKeyword(root, idKw)
            if (matched != null) return matched
        }

        val textKeywords = listOf(
            "Search Amazon.in", "Search in Amazon.in", "Search Amazon",
            "Search in Amazon", "Search", "What are you looking for?"
        )
        for (textKw in textKeywords) {
            val matched = findNodeByTextOrDesc(root, textKw)
            if (matched != null) return matched
        }

        return null
    }

    private fun findFocusedEditText(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focus != null && (focus.isEditable || focus.className?.toString()?.contains("EditText", ignoreCase = true) == true)) {
            return focus
        }
        return findEditableChild(root)
    }

    private fun findEditableChild(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableChild(child)
            if (found != null) return found
        }
        return null
    }

    private suspend fun enterSearchText(
        service: MJAccessibilityService,
        query: String,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        delay(400L)
        val root = service.rootInActiveWindow ?: return false
        val editNode = findFocusedEditText(root) ?: findAmazonSearchBar(root)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
            putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
        }

        var textSet = false
        if (editNode != null) {
            textSet = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (!textSet) {
                editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                editNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                textSet = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }

        delay(300L)

        // Trigger ENTER / Search key
        try {
            editNode?.performAction(16908372) // ACTION_IME_ENTER
        } catch (_: Exception) {}

        service.pressEnterOnFocusedNode()

        // Physical tap on soft keyboard search icon (bottom-right)
        val keyboardEnterX = screenWidth * 0.90f
        val keyboardEnterY = screenHeight * 0.94f
        service.performTapGesture(keyboardEnterX, keyboardEnterY)

        return textSet
    }

    /**
     * Parses product cards visible on the live Amazon search results screen.
     */
    private fun parseProductsFromScreen(
        root: AccessibilityNodeInfo,
        screenWidth: Int,
        screenHeight: Int
    ): List<AmazonProduct> {
        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        collectAllTextNodes(root, allNodes)

        val products = mutableListOf<AmazonProduct>()
        val priceRegex = Regex("(?:₹|Rs\\.?|INR)\\s*([\\d,]+(?:\\.\\d{2})?)", RegexOption.IGNORE_CASE)

        val topBarThreshold = screenHeight * 0.12f
        val bottomBarThreshold = screenHeight * 0.92f

        // 1. Find price nodes
        val priceNodes = allNodes.filter { node ->
            val txt = (node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")
            val b = Rect()
            node.getBoundsInScreen(b)
            b.top >= topBarThreshold && b.bottom <= bottomBarThreshold && priceRegex.containsMatchIn(txt)
        }

        for (pNode in priceNodes) {
            val pText = (pNode.text?.toString() ?: "") + " " + (pNode.contentDescription?.toString() ?: "")
            val match = priceRegex.find(pText) ?: continue
            val rawPrice = match.value.trim()

            val pRect = Rect()
            pNode.getBoundsInScreen(pRect)

            // Look for product title located above or near this price node within the same card rect
            val cardRect = Rect(0, (pRect.top - 250).coerceAtLeast(0), screenWidth, (pRect.bottom + 180).coerceAtMost(screenHeight))

            val candidateTitles = allNodes.filter { node ->
                if (node == pNode) return@filter false
                val txt = (node.text?.toString() ?: "").trim()
                val b = Rect()
                node.getBoundsInScreen(b)
                b.top >= (pRect.top - 280) && b.top <= (pRect.top + 60) &&
                        txt.length > 8 &&
                        !txt.contains("Filter", ignoreCase = true) &&
                        !txt.contains("Prime", ignoreCase = true) &&
                        !txt.contains("Sort", ignoreCase = true) &&
                        !txt.contains("M.R.P", ignoreCase = true) &&
                        !txt.contains("Sponsored", ignoreCase = true) &&
                        !priceRegex.containsMatchIn(txt)
            }

            val bestTitleNode = candidateTitles.maxByOrNull { it.text?.length ?: 0 }
            val title = bestTitleNode?.text?.toString()?.trim() ?: continue

            // Look for rating in this card
            val ratingNode = allNodes.find { node ->
                val txt = (node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")
                val b = Rect()
                node.getBoundsInScreen(b)
                cardRect.contains(b.centerX(), b.centerY()) &&
                        (txt.contains("out of 5 stars", ignoreCase = true) || txt.contains("★") || txt.matches(Regex(".*\\d\\.\\d.*stars.*", RegexOption.IGNORE_CASE)))
            }
            val rating = ratingNode?.let { (it.text?.toString() ?: it.contentDescription?.toString() ?: "").take(18).trim() } ?: ""

            // Look for delivery badge
            val deliveryNode = allNodes.find { node ->
                val txt = (node.text?.toString() ?: "")
                val b = Rect()
                node.getBoundsInScreen(b)
                cardRect.contains(b.centerX(), b.centerY()) && (txt.contains("Delivery", ignoreCase = true) || txt.contains("Prime", ignoreCase = true))
            }
            val delivery = deliveryNode?.text?.toString()?.trim() ?: ""

            // Clickable card node
            val cardNode = findClickableParent(bestTitleNode) ?: findClickableParent(pNode) ?: bestTitleNode
            val cBounds = Rect()
            cardNode.getBoundsInScreen(cBounds)

            if (cBounds.width() <= 0 || cBounds.height() <= 0) {
                cBounds.set(pRect.left, pRect.top - 120, pRect.right, pRect.bottom + 60)
            }

            if (products.none { it.title == title || (it.price == rawPrice && it.title.take(15) == title.take(15)) }) {
                products.add(
                    AmazonProduct(
                        title = title,
                        price = rawPrice,
                        rating = rating,
                        delivery = delivery,
                        bounds = cBounds,
                        cardNode = cardNode
                    )
                )
            }
        }

        return products.sortedBy { it.bounds.top }
    }

    private fun collectAllTextNodes(node: AccessibilityNodeInfo?, outList: MutableList<AccessibilityNodeInfo>) {
        if (node == null) return
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        if (!text.isNullOrBlank() || !desc.isNullOrBlank()) {
            outList.add(node)
        }
        for (i in 0 until node.childCount) {
            collectAllTextNodes(node.getChild(i), outList)
        }
    }

    private fun extractProductPageDetails(root: AccessibilityNodeInfo?): String {
        if (root == null) return "Product page load ho gaya hai"
        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        collectAllTextNodes(root, allNodes)

        val allTexts = allNodes.mapNotNull { it.text?.toString()?.trim() }
            .filter { it.length > 3 && !it.equals("Amazon", ignoreCase = true) }
            .distinct()

        val ratingAndReviews = allTexts.filter { t ->
            val l = t.lowercase()
            l.contains("out of 5") || l.contains("rating") || l.contains("review") ||
                l.contains("customer") || l.contains("star") || l.contains("bought in") ||
                t.contains("★") || t.contains("₹")
        }.take(5)

        val generalSnippets = allTexts.filter { it.length > 8 && it !in ratingAndReviews }.take(6)
        val combined = (ratingAndReviews + generalSnippets).distinct()

        return if (combined.isNotEmpty()) combined.joinToString(" | ") else "Product page load ho gaya hai"
    }

    private fun findAddToCartButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val keywords = listOf(
            "add to cart", "add to basket", "कार्ट में डालें",
            "add to shopping cart", "add to cart button"
        )
        for (kw in keywords) {
            val matched = findNodeByTextOrDesc(root, kw)
            if (matched != null) return findClickableParent(matched) ?: matched
        }
        val idKw = listOf("add-to-cart-button", "addToCart", "btn_add_to_cart")
        for (kw in idKw) {
            val matched = findNodeByIdKeyword(root, kw)
            if (matched != null) return findClickableParent(matched) ?: matched
        }
        return null
    }

    private fun findBuyNowButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val keywords = listOf(
            "buy now", "अभी खरीदें", "proceed to buy",
            "buy now with 1-click", "proceed to checkout"
        )
        for (kw in keywords) {
            val matched = findNodeByTextOrDesc(root, kw)
            if (matched != null) return findClickableParent(matched) ?: matched
        }
        val idKw = listOf("buy-now-button", "buyNow", "btn_buy_now")
        for (kw in idKw) {
            val matched = findNodeByIdKeyword(root, kw)
            if (matched != null) return findClickableParent(matched) ?: matched
        }
        return null
    }

    private fun performScroll(
        service: MJAccessibilityService,
        forward: Boolean = true,
        ratio: Float = 0.45f
    ): Boolean {
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val screenH = metrics.heightPixels.toFloat()

        val safeX = screenW * 0.50f
        val (startY, endY) = if (forward) {
            val sY = screenH * 0.75f
            val eY = sY - (screenH * ratio)
            Pair(sY, eY)
        } else {
            val sY = screenH * 0.30f
            val eY = sY + (screenH * ratio)
            Pair(sY, eY)
        }

        val path = Path().apply {
            moveTo(safeX, startY)
            lineTo(safeX, endY)
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return service.dispatchGesture(gesture, null, null)
    }

    private fun dismissPopupsIfAny(service: MJAccessibilityService, root: AccessibilityNodeInfo) {
        val dismissKws = listOf(
            "not now", "cancel", "dismiss", "skip", "close", "बाद में", "रद्द करें",
            "no thanks", "later", "continue shopping", "continue"
        )
        for (kw in dismissKws) {
            val node = findNodeByTextOrDesc(root, kw)
            if (node != null && node.isClickable) {
                Log.d(TAG, "Dismissing promo/popup: '$kw'")
                clickNode(service, node)
                return
            }
        }
    }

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

    private fun findNodeByIdKeyword(root: AccessibilityNodeInfo, idKeyword: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val viewId = node.viewIdResourceName ?: ""
            if (viewId.contains(idKeyword, ignoreCase = true)) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }
}
