package com.max.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.android.billingclient.api.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.max

enum class PlanTier(
    val id: String,
    val title: String,
    val shortBadge: String,
    val priceDisplay: String,
    val period: String,
    val amountInr: Int,
    val tagline: String,
    val badge: String?,
    val perks: List<String>,
    val unlockedSummary: String
) {
    FREE(
        id = "free",
        title = "Free Plan",
        shortBadge = "Free Plan",
        priceDisplay = "0",
        period = "Forever Free",
        amountInr = 0,
        tagline = "100 Daily Credits • Calls, Torch, Screenshot & Search",
        badge = "STARTER",
        perks = listOf(
            "100 daily Vash voice credits (resets every night at 12 AM IST)",
            "Essential tools: Phone Calls, Flashlight (Torch), Screenshot & Web Search",
            "Natural voice & text chat (requires your own Google Gemini API key)",
            "Upgrade anytime to remove Vash's daily credit cap & unlock more tools"
        ),
        unlockedSummary = "Your Free Plan is active with 100 daily Vash credits and essential tools (Phone Calls, Torch, Screenshot & Web Search)."
    ),
    BASIC(
        id = "basic_89",
        title = "Basic Plan",
        shortBadge = "⚡ Basic",
        priceDisplay = "59",
        period = "/month",
        amountInr = 59,
        tagline = "No Vash Credit Cap • Core Phone, Apps & Media Tools",
        badge = null,
        perks = listOf(
            "No daily Vash credit cap (uses your own Gemini API key; Google limits apply)",
            "Apps, Home/Back/Notifications, Volume, Brightness, Call Controls & Torch",
            "SMS draft composer (you tap Send), WhatsApp chat/calls, Spotify & YouTube",
            "Weather, Location, Alarms, Reminders, News, Web Search & Smart Scroll"
        ),
        unlockedSummary = "No daily Vash credit cap + core phone, apps, WhatsApp, Spotify & YouTube tools are now unlocked on your Basic Plan!"
    ),
    STANDARD(
        id = "standard_149",
        title = "Standard Plan",
        shortBadge = "👑 Standard",
        priceDisplay = "149",
        period = "/month",
        amountInr = 149,
        tagline = "All Active Max Features • No Vash Credit Cap",
        badge = "MOST POPULAR",
        perks = listOf(
            "No daily Vash credit cap (uses your own Gemini API key; Google limits apply)",
            "All active Max tools including Live Vision, Screen AI & Camera Scene analysis",
            "2-Way Interpreter, WhatsApp, Spotify & YouTube",
            "Maps navigation, reminders, weather & persistent local memory"
        ),
        unlockedSummary = "All active Max features are now unlocked on your Standard Plan (no daily Vash credit cap)!"
    ),
    MAX(
        id = "max_239",
        title = "Max Plan",
        shortBadge = "✨ Max + Nova",
        priceDisplay = "239",
        period = "/month",
        amountInr = 239,
        tagline = "Max + Nova + Voice Lock • No Vash Credit Cap",
        badge = "MAX + NOVA",
        perks = listOf(
            "Unlock BOTH Max & Nova personalities together",
            "Voice Lock Authentication (only your voice unlocks Hello Max / Nova)",
            "No daily Vash credit cap (uses your own Gemini API key; Google limits apply)",
            "All active tools: Vision, Screen AI, Interpreter, Safety & Local Memory"
        ),
        unlockedSummary = "Both Max & Nova and Voice Lock are now unlocked with no daily Vash credit cap!"
    );

    val isPaid: Boolean get() = this != FREE
    val serverPlanId: String
        get() = when (this) {
            FREE -> "free"
            BASIC -> "basic"
            STANDARD -> "standard"
            MAX -> "max"
        }

    companion object {
        fun fromId(planId: String?): PlanTier {
            return when (val clean = planId?.trim()?.lowercase().orEmpty()) {
                "pro_129", "standard", "standard_149" -> STANDARD
                "duo_219", "max", "max_239" -> MAX
                "basic", "basic_89" -> BASIC
                "free" -> FREE
                else -> entries.firstOrNull { it.id == clean } ?: FREE
            }
        }
    }
}

data class RazorpayTestCheckoutRequest(
    val plan: PlanTier,
    val orderId: String,
    val amountInr: Int,
    val email: String,
    val userName: String
)

data class PlanUnlockCelebration(
    val plan: PlanTier,
    val paymentId: String,
    val email: String
)

enum class BrowserCheckoutPhase {
    IDLE, WAITING, CANCELLED, FAILED, TIMEOUT
}

data class BrowserCheckoutState(
    val phase: BrowserCheckoutPhase = BrowserCheckoutPhase.IDLE,
    val plan: PlanTier? = null,
    val sessionId: String = "",
    val checkoutUrl: String = "",
    val message: String = ""
)

/**
 * Manages the 4 monthly tiers (Free, Basic ₹59, Standard ₹149, Max ₹239),
 * Free daily talk credits, Razorpay Test/SDK Checkout, and Firebase sync.
 */
object SubscriptionManager : PurchasesUpdatedListener {
    private const val TAG = "SubscriptionManager"
    const val FREE_DAILY_CREDITS_LIMIT = 100
    private const val THIRTY_DAYS_MILLIS = 30L * 24L * 60L * 60L * 1000L
    private const val ONE_YEAR_MILLIS = 365L * 24L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var billingClient: BillingClient? = null
    private var appContext: Context? = null
    private val productDetailsMap = mutableMapOf<String, ProductDetails>()

    private val _playFormattedPrices = MutableStateFlow<Map<String, String>>(emptyMap())
    val playFormattedPrices: StateFlow<Map<String, String>> = _playFormattedPrices.asStateFlow()

    private val _playBillingReady = MutableStateFlow(false)
    val playBillingReady: StateFlow<Boolean> = _playBillingReady.asStateFlow()

    private val _activePlan = MutableStateFlow(PlanTier.FREE)
    val activePlan: StateFlow<PlanTier> = _activePlan.asStateFlow()

    private val _isSubscribed = MutableStateFlow(false)
    val isSubscribed: StateFlow<Boolean> = _isSubscribed.asStateFlow()

    private val _freeCreditsUsed = MutableStateFlow(0)
    val freeCreditsUsed: StateFlow<Int> = _freeCreditsUsed.asStateFlow()

    private val _freeCreditsLimit = MutableStateFlow(FREE_DAILY_CREDITS_LIMIT)
    val freeCreditsLimit: StateFlow<Int> = _freeCreditsLimit.asStateFlow()

    private val _freeTalkSecondsUsed = MutableStateFlow(0)
    val freeTalkSecondsUsed: StateFlow<Int> = _freeTalkSecondsUsed.asStateFlow()

    private val _remotePlanPrices = MutableStateFlow<Map<String, Int>>(emptyMap())
    val remotePlanPrices: StateFlow<Map<String, Int>> = _remotePlanPrices.asStateFlow()

    private val _yearlyPrice = MutableStateFlow(AppConfig.DEFAULT_YEARLY_PRICE_DISPLAY)
    val yearlyPrice: StateFlow<String> = _yearlyPrice.asStateFlow()

    private val _planExpiredNotice = MutableStateFlow<String?>(null)
    val planExpiredNotice: StateFlow<String?> = _planExpiredNotice.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _loadingPlanId = MutableStateFlow<String?>(null)
    val loadingPlanId: StateFlow<String?> = _loadingPlanId.asStateFlow()

    private val _pendingTestCheckout = MutableStateFlow<RazorpayTestCheckoutRequest?>(null)
    val pendingTestCheckout: StateFlow<RazorpayTestCheckoutRequest?> = _pendingTestCheckout.asStateFlow()

    private val _unlockedCelebration = MutableStateFlow<PlanUnlockCelebration?>(null)
    val unlockedCelebration: StateFlow<PlanUnlockCelebration?> = _unlockedCelebration.asStateFlow()

    private val _popupAlert = MutableStateFlow<Pair<String, String>?>(null)
    val popupAlert: StateFlow<Pair<String, String>?> = _popupAlert.asStateFlow()

    private val _browserCheckoutState = MutableStateFlow(BrowserCheckoutState())
    val browserCheckoutState: StateFlow<BrowserCheckoutState> = _browserCheckoutState.asStateFlow()

    @Volatile private var checkoutPollJob: Job? = null
    @Volatile private var pendingLivePlan: PlanTier? = null
    @Volatile private var pendingLiveSubscriptionId: String = ""
    @Volatile private var pendingSpeechSecondsBucket: Int = 0
    private val inFlightVerifyTokens = Collections.synchronizedSet(mutableSetOf<String>())

    fun clearPopupAlert() {
        _popupAlert.value = null
    }

    private fun todayKey(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        return sdf.format(Date())
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
        syncFromPrefs(context)

        if (billingClient != null) {
            queryActiveSubscriptions()
            return
        }

        billingClient = BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            )
            .build()

        connectAndQuery()
    }

    fun syncFromPrefs(context: Context) {
        val prefs = AppPreferences(context)
        val hasSub = prefs.hasActiveSubscription()
        val resolvedTier = if (hasSub) {
            val fromId = PlanTier.fromId(prefs.activePlanId)
            if (fromId.isPaid) fromId else PlanTier.STANDARD
        } else {
            PlanTier.FREE
        }
        _isSubscribed.value = hasSub
        _activePlan.value = resolvedTier
        _planExpiredNotice.value = if (!hasSub && prefs.expiredPlanNoticePending) {
            prefs.expiredPreviousPlanName.ifBlank { "Paid Plan" }
        } else {
            null
        }

        val limit = prefs.freeCreditsLimit.coerceAtLeast(1)
        _freeCreditsLimit.value = limit

        val today = todayKey()
        if (prefs.freeCreditsDate != today) {
            prefs.freeCreditsDate = today
            prefs.freeCreditsUsed = 0
            prefs.freeTalkSecondsUsed = 0
        }
        _freeCreditsUsed.value = prefs.freeCreditsUsed.coerceIn(0, limit)
        _freeTalkSecondsUsed.value = prefs.freeTalkSecondsUsed.coerceAtLeast(0)
    }

    fun getFreeCreditsLimit(context: Context): Int {
        syncFromPrefs(context)
        return _freeCreditsLimit.value
    }

    fun updateRemoteAppConfig(context: Context, freeLimit: Int?, planPrices: Map<String, Int>) {
        if (freeLimit != null && freeLimit > 0) {
            val prefs = AppPreferences(context)
            prefs.freeCreditsLimit = freeLimit
            _freeCreditsLimit.value = freeLimit
            _freeCreditsUsed.value = prefs.freeCreditsUsed.coerceIn(0, freeLimit)
        }
        if (planPrices.isNotEmpty()) {
            _remotePlanPrices.value = planPrices
        }
    }

    fun getEffectiveAmountInr(plan: PlanTier): Int {
        return (_remotePlanPrices.value[plan.id] ?: _remotePlanPrices.value[plan.name.lowercase()])
            ?.takeIf { it > 0 }
            ?: plan.amountInr
    }

    fun formatTalkDuration(totalSeconds: Int): String {
        val sec = totalSeconds.coerceAtLeast(0)
        val hrs = sec / 3600
        val mins = (sec % 3600) / 60
        val remSec = sec % 60
        return when {
            hrs > 0 -> "${hrs}h ${mins}m"
            mins > 0 && remSec > 0 -> "${mins}m ${remSec}s"
            mins > 0 -> "${mins}m"
            else -> "${remSec}s"
        }
    }

    /**
     * Checks if Free Plan daily Vash credits are exhausted. Paid plans have no daily Vash credit cap.
     */
    fun isFreeCreditExhausted(context: Context): Boolean {
        syncFromPrefs(context)
        if (_activePlan.value.isPaid || _isSubscribed.value) return false
        return _freeCreditsUsed.value >= _freeCreditsLimit.value
    }

    fun getRemainingFreeCredits(context: Context): Int {
        syncFromPrefs(context)
        return (_freeCreditsLimit.value - _freeCreditsUsed.value).coerceAtLeast(0)
    }

    /**
     * Consumes Free Plan daily credits at ~1 credit per 15 seconds of Max speaking
     * (100 credits ≈ 25 min of pure Max voice = 30–40+ min natural two-way conversation/day).
     * No-op for Basic, Standard, and Max paid plans (no daily Vash credit cap; own Gemini API key limits apply).
     */
    @Synchronized
    fun recordSpokenCredits(context: Context, spokenText: String = "", audioBytes: Int = 0) {
        val appCtx = context.applicationContext
        syncFromPrefs(appCtx)
        if (_activePlan.value.isPaid || _isSubscribed.value) return

        // 24kHz 16-bit mono PCM = 48,000 bytes/sec; fallback to ~15 chars/sec for text replies
        val secondsDelta = when {
            audioBytes > 0 -> max(1, (audioBytes + 24000) / 48000)
            spokenText.isNotBlank() -> max(1, spokenText.trim().length / 15)
            else -> 0
        }
        if (secondsDelta <= 0) return

        pendingSpeechSecondsBucket += secondsDelta
        val delta = pendingSpeechSecondsBucket / 15
        pendingSpeechSecondsBucket %= 15

        val prefs = AppPreferences(appCtx)
        val today = todayKey()
        val limit = prefs.freeCreditsLimit.coerceAtLeast(1)
        val updated = (prefs.freeCreditsUsed + delta).coerceIn(0, limit)
        val updatedSeconds = (prefs.freeTalkSecondsUsed + secondsDelta).coerceAtLeast(0)
        prefs.freeCreditsDate = today
        prefs.freeCreditsUsed = updated
        prefs.freeTalkSecondsUsed = updatedSeconds
        _freeCreditsLimit.value = limit
        _freeCreditsUsed.value = updated
        _freeTalkSecondsUsed.value = updatedSeconds

        scope.launch {
            OnboardingSyncManager.consumeFreeCreditsOnServer(
                context = appCtx,
                deltaCredits = delta,
                deltaSeconds = secondsDelta
            )
        }
    }

    /**
     * Activates the Free Plan on the backend server and updates local cache from server snapshot.
     */
    suspend fun activateFreePlan(context: Context): Boolean {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        val today = todayKey()
        val limit = prefs.freeCreditsLimit.coerceAtLeast(1)

        val resp = ServerApiClient.post(
            context = appCtx,
            path = "/api/playstore/subscription/activate-free",
            authenticated = true
        )
        if (resp.ok && resp.json != null) {
            OnboardingSyncManager.applyServerPayload(
                context = appCtx,
                snapshot = resp.json.optJSONObject("snapshot"),
                appConfig = resp.json.optJSONObject("appConfig")
            )
            _statusMessage.value = "Free Plan is active."
            return true
        }

        // Offline fallback cache
        prefs.activePlanId = PlanTier.FREE.id
        prefs.activePlanName = PlanTier.FREE.title
        prefs.hasSelectedInitialPlan = true
        prefs.isSubscribed = false
        prefs.subscriptionExpiryMs = 0L
        if (prefs.freeCreditsDate != today) {
            prefs.freeCreditsDate = today
            prefs.freeCreditsUsed = 0
            prefs.freeTalkSecondsUsed = 0
        }
        _activePlan.value = PlanTier.FREE
        _isSubscribed.value = false
        _freeCreditsLimit.value = limit
        _freeCreditsUsed.value = prefs.freeCreditsUsed.coerceIn(0, limit)
        _freeTalkSecondsUsed.value = prefs.freeTalkSecondsUsed.coerceAtLeast(0)
        _statusMessage.value = resp.errorMessage ?: "Free Plan activated locally."
        return true
    }

    /**
     * Creates a live Razorpay Monthly Subscription (`sub_...`) on the backend server
     * (never a one-time order) with User UID & email embedded in its description,
     * and launches the in-app RazorpayCheckoutActivity.
     */
    /**
     * Tamper-proof Server-Authoritative Chrome Checkout:
     * 1. App sends ONLY `plan_id` (server resolves authoritative price from Firebase RTDB).
     * 2. Server returns HMAC-signed checkout URL bound to uid + email + session_id.
     * 3. App immediately shows live WAITING loading dialog & opens Chrome browser.
     * 4. 2-second poller unlocks plan on verified `paid` OR immediately shows Retry/Cancel on cancel/close/timeout.
     */
    /**
     * Launches Google Play Billing ONLY (basic_89 -> basic-89, standard_149 -> standard-149, max_239 -> max-239).
     * Paid access is NEVER granted on the client alone — backend verifies purchaseToken first.
     */
    fun startPaidPlanPurchase(activity: Activity, plan: PlanTier) {
        appContext = activity.applicationContext
        if (!plan.isPaid) {
            scope.launch { activateFreePlan(activity) }
            return
        }

        val client = billingClient
        if (client == null || !client.isReady) {
            _statusMessage.value = "Connecting to Google Play Billing... Please try again in a moment."
            connectAndQuery()
            return
        }

        val details = productDetailsMap[plan.id]
        if (details == null) {
            _statusMessage.value = "Plan price unavailable from Google Play right now. Please retry."
            querySubscriptionProducts()
            return
        }

        val expectedBasePlanId = AppConfig.getExpectedBasePlanId(plan.id)
        if (expectedBasePlanId.isNullOrBlank()) {
            val msg = "Unsupported Play subscription product ID: '${plan.id}'."
            Log.e(TAG, msg)
            _statusMessage.value = msg
            _popupAlert.value = "Plan Configuration Error" to msg
            return
        }

        val offers = details.subscriptionOfferDetails.orEmpty()
        val matchedOffer = offers.firstOrNull { it.basePlanId == expectedBasePlanId }

        if (matchedOffer == null) {
            val foundIds = offers.map { it.basePlanId }.distinct().joinToString(", ").ifBlank { "none" }
            val msg = "Base plan '$expectedBasePlanId' not found in Google Play for ${plan.title} (found: $foundIds)."
            Log.e(TAG, msg)
            _statusMessage.value = msg
            _popupAlert.value = "Plan Configuration Error" to msg
            return
        }

        pendingLivePlan = plan
        _isLoading.value = true
        _loadingPlanId.value = plan.id
        _statusMessage.value = "Opening Google Play checkout..."

        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(matchedOffer.offerToken)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParams))
            .build()

        val result = client.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _isLoading.value = false
            _loadingPlanId.value = null
            _statusMessage.value = "Unable to open Google Play checkout (code ${result.responseCode})."
        }
    }

    fun reopenBrowserCheckout(activity: Activity) { /* Removed: Play Billing only */ }
    fun retryBrowserCheckout(activity: Activity) {
        val plan = _browserCheckoutState.value.plan ?: pendingLivePlan ?: PlanTier.STANDARD
        startPaidPlanPurchase(activity, plan)
    }
    fun cancelBrowserCheckout() {
        checkoutPollJob?.cancel()
        checkoutPollJob = null
        _browserCheckoutState.value = BrowserCheckoutState(phase = BrowserCheckoutPhase.IDLE)
    }

    fun getFormattedPlayPrice(plan: PlanTier): String? = _playFormattedPrices.value[plan.id]

    fun openManageSubscriptions(context: Context) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.MANAGE_SUBSCRIPTIONS_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private fun startCheckoutStatusPoller(
        context: Context,
        plan: PlanTier,
        sessionId: String,
        checkoutUrl: String
    ) {
        checkoutPollJob?.cancel()
        checkoutPollJob = scope.launch {
            val maxTicks = 90 // 90 * 2s = 3 minutes
            for (tick in 0 until maxTicks) {
                delay(2000L)
                val resp = ServerApiClient.get(
                    context = context,
                    path = "/api/playstore/billing/checkout-status?sessionId=$sessionId",
                    authenticated = true
                )
                val json = resp.json ?: continue
                val status = json.optString("status", "pending").lowercase(Locale.US)
                val reason = json.optString("reason", "")

                when (status) {
                    "paid" -> {
                        val subObj = json.optJSONObject("subscription")
                        val activePlanId = json.optString("plan_id", plan.serverPlanId)
                        val activeTier = PlanTier.fromId(activePlanId)
                        val payId = subObj?.optString("razorpayPaymentId", "").orEmpty()
                        pendingLivePlan = null
                        _activePlan.value = activeTier
                        _isSubscribed.value = true
                        _browserCheckoutState.value = BrowserCheckoutState(phase = BrowserCheckoutPhase.IDLE)
                        _unlockedCelebration.value = PlanUnlockCelebration(
                            plan = activeTier,
                            paymentId = payId,
                            email = AppPreferences(context).userEmail
                        )
                        try { OnboardingSyncManager.fetchLiveAppConfig(context) } catch (_: Exception) {}
                        return@launch
                    }
                    "cancelled" -> {
                        _browserCheckoutState.value = BrowserCheckoutState(
                            phase = BrowserCheckoutPhase.CANCELLED,
                            plan = plan,
                            sessionId = sessionId,
                            checkoutUrl = checkoutUrl,
                            message = reason.ifBlank { "Payment was cancelled or Chrome tab was closed." }
                        )
                        return@launch
                    }
                    "failed" -> {
                        _browserCheckoutState.value = BrowserCheckoutState(
                            phase = BrowserCheckoutPhase.FAILED,
                            plan = plan,
                            sessionId = sessionId,
                            checkoutUrl = checkoutUrl,
                            message = reason.ifBlank { "Payment failed. Please retry." }
                        )
                        return@launch
                    }
                    "timeout" -> {
                        _browserCheckoutState.value = BrowserCheckoutState(
                            phase = BrowserCheckoutPhase.TIMEOUT,
                            plan = plan,
                            sessionId = sessionId,
                            checkoutUrl = checkoutUrl,
                            message = reason.ifBlank { "Payment session timed out." }
                        )
                        return@launch
                    }
                }
            }
            // Local 3-minute timeout reached
            _browserCheckoutState.value = BrowserCheckoutState(
                phase = BrowserCheckoutPhase.TIMEOUT,
                plan = plan,
                sessionId = sessionId,
                checkoutUrl = checkoutUrl,
                message = "Payment timed out. If money was deducted, your plan will unlock automatically."
            )
        }
    }

    fun verifyAndCompleteLiveRazorpayPayment(
        context: Context,
        paymentId: String,
        subscriptionId: String,
        signature: String
    ) {
        val appCtx = context.applicationContext
        val plan = pendingLivePlan ?: PlanTier.STANDARD
        val resolvedSubId = subscriptionId.ifBlank { pendingLiveSubscriptionId }

        _isLoading.value = true
        _loadingPlanId.value = plan.id
        _statusMessage.value = "Verifying subscription with server..."

        scope.launch {
            val body = JSONObject().apply {
                put("plan_id", plan.serverPlanId)
                put("razorpay_subscription_id", resolvedSubId)
                put("razorpay_payment_id", paymentId)
                put("razorpay_signature", signature)
            }
            val resp = ServerApiClient.post(
                context = appCtx,
                path = "/api/playstore/subscriptions/verify",
                body = body,
                authenticated = true
            )
            val json = resp.json
            _isLoading.value = false
            _loadingPlanId.value = null

            if (resp.ok && json != null) {
                pendingLivePlan = null
                pendingLiveSubscriptionId = ""
                OnboardingSyncManager.applyServerPayload(
                    context = appCtx,
                    snapshot = json.optJSONObject("snapshot"),
                    appConfig = json.optJSONObject("appConfig")
                )
                val activeTier = PlanTier.fromId(json.optString("plan_id", plan.id))
                _activePlan.value = activeTier
                _isSubscribed.value = true
                _statusMessage.value = "${activeTier.title} unlocked successfully!"
                _unlockedCelebration.value = PlanUnlockCelebration(
                    plan = activeTier,
                    paymentId = paymentId,
                    email = AppPreferences(appCtx).userEmail
                )
            } else {
                val msg = resp.errorMessage ?: "Payment verification failed. Contact support with ID: $paymentId"
                _statusMessage.value = msg
                _popupAlert.value = "Verification Failed" to msg
            }
        }
    }

    private fun cancelPendingSubscriptionOnServer() {
        val subId = pendingLiveSubscriptionId
        val ctx = appContext
        pendingLiveSubscriptionId = ""
        pendingLivePlan = null
        if (subId.isBlank() || ctx == null) return

        scope.launch {
            runCatching {
                ServerApiClient.post(
                    context = ctx,
                    path = "/api/playstore/subscriptions/cancel-pending",
                    body = JSONObject().apply { put("subscription_id", subId) },
                    authenticated = true
                )
            }
        }
    }

    fun onLiveCheckoutDismissed() {
        cancelPendingSubscriptionOnServer()
        _isLoading.value = false
        _loadingPlanId.value = null
        val msg = "Payment cancel ho gaya. Jab chahein dobara try kar sakte hain."
        _statusMessage.value = msg
        _popupAlert.value = "Payment Cancelled" to msg
    }

    fun onLiveCheckoutFailed(message: String) {
        cancelPendingSubscriptionOnServer()
        _isLoading.value = false
        _loadingPlanId.value = null
        val msg = message.ifBlank { "Payment failed. Please try again." }
        _statusMessage.value = msg
        _popupAlert.value = "Payment Failed" to msg
    }

    fun completeTestRazorpayPayment(context: Context, paymentMethod: String = "UPI") {
        // Legacy test hook replaced by real server-backed Razorpay checkout
        _pendingTestCheckout.value = null
    }

    fun cancelTestRazorpayPayment() {
        _pendingTestCheckout.value = null
        _isLoading.value = false
        _statusMessage.value = "Payment cancelled."
    }

    fun clearCelebration() {
        _unlockedCelebration.value = null
    }

    fun dismissPlanExpiredNotice(context: Context) {
        AppPreferences(context).expiredPlanNoticePending = false
        _planExpiredNotice.value = null
    }

    private fun connectAndQuery() {
        val client = billingClient ?: return
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "Play Billing connected")
                    _playBillingReady.value = true
                    querySubscriptionProducts()
                    queryActiveSubscriptions()
                } else {
                    _playBillingReady.value = false
                    Log.w(TAG, "Billing setup warning: ${billingResult.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                _playBillingReady.value = false
                Log.w(TAG, "Play Billing disconnected")
            }
        })
    }

    private fun querySubscriptionProducts() {
        val client = billingClient ?: return
        val productList = AppConfig.PLAY_PRODUCT_IDS.map { pid ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(pid)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
            val list = productDetailsResult.productDetailsList
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && list.isNotEmpty()) {
                val formattedMap = mutableMapOf<String, String>()
                list.forEach { details ->
                    productDetailsMap[details.productId] = details
                    val expectedBasePlanId = AppConfig.getExpectedBasePlanId(details.productId)
                    val offers = details.subscriptionOfferDetails.orEmpty()
                    val offer = expectedBasePlanId?.let { target ->
                        offers.firstOrNull { it.basePlanId == target }
                    }
                    if (offer == null) {
                        val foundIds = offers.map { it.basePlanId }.distinct().joinToString(", ").ifBlank { "none" }
                        Log.w(TAG, "Product ${details.productId} missing base plan '$expectedBasePlanId' (found: $foundIds)")
                    }
                    val price = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                    if (!price.isNullOrBlank()) {
                        formattedMap[details.productId] = price
                    }
                }
                _playFormattedPrices.value = formattedMap
                Log.d(TAG, "Loaded Play subscription prices: $formattedMap")
            } else {
                Log.w(TAG, "querySubscriptionProducts empty/error: code=${billingResult.responseCode}")
            }
        }
    }

    fun queryActiveSubscriptions() {
        val client = billingClient ?: return
        if (!client.isReady) {
            connectAndQuery()
            return
        }
        _statusMessage.value = "Checking Google Play purchases..."
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchasesList(purchases, fromRestore = true)
            } else {
                _statusMessage.value = "Could not restore purchases from Google Play."
            }
        }
    }

    fun launchYearlySubscription(activity: Activity) {
        startPaidPlanPurchase(activity, PlanTier.STANDARD)
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        _isLoading.value = false
        _loadingPlanId.value = null
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    handlePurchasesList(purchases, fromRestore = false)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _statusMessage.value = "Purchase cancelled."
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryActiveSubscriptions()
            }
            else -> {
                _statusMessage.value = "Google Play purchase failed (code ${billingResult.responseCode})."
            }
        }
    }

    private fun handlePurchasesList(purchases: List<Purchase>, fromRestore: Boolean = false) {
        val ctx = appContext ?: return
        val pendingPurchase = purchases.firstOrNull {
            it.purchaseState == Purchase.PurchaseState.PENDING &&
                it.products.any { p -> p in AppConfig.PLAY_PRODUCT_IDS }
        }
        if (pendingPurchase != null) {
            _statusMessage.value = "Payment pending in Google Play. Your plan will unlock automatically once confirmed."
        }

        val activePurchase = purchases.firstOrNull {
            it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                it.products.any { p -> p in AppConfig.PLAY_PRODUCT_IDS }
        }

        if (activePurchase == null) {
            if (fromRestore && pendingPurchase == null) {
                // Keep existing server-side paid plans (e.g. legacy paid or reviewer) intact!
                scope.launch {
                    OnboardingSyncManager.syncUserProfileAndRestoreOnboarding(ctx)
                }
                _statusMessage.value = if (_isSubscribed.value) {
                    "${_activePlan.value.title} is active on your account."
                } else {
                    "No active Google Play subscription found for this account."
                }
            } else {
                syncFromPrefs(ctx)
            }
            return
        }

        val productId = activePurchase.products.firstOrNull { it in AppConfig.PLAY_PRODUCT_IDS } ?: return
        val expectedBasePlanId = AppConfig.getExpectedBasePlanId(productId)
        if (expectedBasePlanId.isNullOrBlank()) {
            val err = "Unsupported subscription product ID: '$productId'."
            Log.e(TAG, err)
            _statusMessage.value = err
            _popupAlert.value = "Verification Failed" to err
            return
        }
        val purchaseToken = activePurchase.purchaseToken
        if (!inFlightVerifyTokens.add(purchaseToken)) {
            Log.d(TAG, "Verification already in progress for token prefix=${purchaseToken.take(8)}")
            return
        }

        val targetTier = PlanTier.fromId(productId)
        _isLoading.value = true
        _loadingPlanId.value = productId
        _statusMessage.value = "Verifying Google Play purchase with server..."

        scope.launch {
            try {
                val body = JSONObject().apply {
                    put("product_id", productId)
                    put("base_plan_id", expectedBasePlanId)
                    put("purchase_token", purchaseToken)
                    put("package_name", ctx.packageName)
                }
                val resp = ServerApiClient.post(
                    context = ctx,
                    path = "/api/playstore/billing/play/verify",
                    body = body,
                    authenticated = true
                )
                val json = resp.json
                if (resp.ok && json != null && json.optBoolean("verified", false)) {
                    val entitled = json.optBoolean("isEntitled", false)
                    val serverAcked = json.optBoolean("acknowledged", false)
                    val snapshot = json.optJSONObject("snapshot")
                    val serverSubActive = snapshot?.optJSONObject("subscription")?.optBoolean("isSubscribed", false) ?: false

                    // Acknowledge purchase only after server verification succeeds (await + retry once)
                    var clientAcked = activePurchase.isAcknowledged || serverAcked
                    if (entitled && !clientAcked) {
                        clientAcked = acknowledgePurchaseWithRetry(purchaseToken)
                        if (!clientAcked) {
                            Log.e(TAG, "Failed to acknowledge Play purchase for $productId — Google Play may auto-refund if unacknowledged.")
                        }
                    }

                    // Apply ONLY server-confirmed state — never grant paid access on client alone
                    OnboardingSyncManager.applyServerPayload(
                        context = ctx,
                        snapshot = snapshot,
                        appConfig = json.optJSONObject("appConfig")
                    )
                    syncFromPrefs(ctx)

                    if (entitled && serverSubActive) {
                        _statusMessage.value = if (clientAcked) {
                            "${targetTier.title} verified and active!"
                        } else {
                            "${targetTier.title} verified! Finalizing Google Play confirmation..."
                        }
                        if (!fromRestore) {
                            _unlockedCelebration.value = PlanUnlockCelebration(
                                plan = _activePlan.value,
                                paymentId = activePurchase.orderId.orEmpty(),
                                email = AppPreferences(ctx).userEmail
                            )
                        }
                    } else {
                        _unlockedCelebration.value = null
                        _statusMessage.value = "Subscription status: ${json.optString("status", "inactive")}."
                    }
                } else {
                    // Never grant paid access on the client alone!
                    _unlockedCelebration.value = null
                    val err = resp.errorMessage ?: "Server could not verify your Google Play purchase."
                    Log.e(TAG, "Play purchase verification rejected for $productId: $err")
                    _statusMessage.value = err
                    _popupAlert.value = "Verification Failed" to err
                }
            } finally {
                inFlightVerifyTokens.remove(purchaseToken)
                _isLoading.value = false
                _loadingPlanId.value = null
            }
        }
    }

    private suspend fun acknowledgePurchaseWithRetry(purchaseToken: String): Boolean {
        repeat(2) { attempt ->
            val ok = acknowledgePurchaseOnce(purchaseToken)
            if (ok) return true
            if (attempt == 0) delay(1200L)
        }
        return false
    }

    private suspend fun acknowledgePurchaseOnce(purchaseToken: String): Boolean =
        suspendCancellableCoroutine { cont ->
            val client = billingClient
            if (client == null || !client.isReady) {
                cont.resume(false)
                return@suspendCancellableCoroutine
            }
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchaseToken)
                .build()
            client.acknowledgePurchase(ackParams) { ackRes ->
                val ok = ackRes.responseCode == BillingClient.BillingResponseCode.OK
                Log.d(TAG, "Play purchase acknowledge result: code=${ackRes.responseCode} msg=${ackRes.debugMessage}")
                if (cont.isActive) cont.resume(ok)
            }
        }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
