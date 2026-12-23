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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
        tagline = "Daily Voice Credits • Calls, Torch & Search",
        badge = "STARTER",
        perks = listOf(
            "100 daily voice credits (resets every night at 12 AM)",
            "Essential tools: Phone Calls, Flashlight (Torch) & Web Search",
            "Natural voice & text conversation until daily limit",
            "Upgrade anytime for unlimited talk & all smart tools"
        ),
        unlockedSummary = "Your Free Plan is active with 100 daily talk credits and essential tools (Phone Calls, Torch & Web Search)."
    ),
    BASIC(
        id = "basic_89",
        title = "Basic Plan",
        shortBadge = "⚡ Basic",
        priceDisplay = "59",
        period = "/month",
        amountInr = 59,
        tagline = "Unlimited Talk • 50% Max Tools Unlocked",
        badge = null,
        perks = listOf(
            "Unlimited daily voice & text talk with Max (no credit cap)",
            "50% Max tools: Apps, Calls, SMS, Torch & Phone Controls",
            "WhatsApp messaging/calls, Spotify & YouTube playback",
            "Weather, Alarms, Reminders, News, Search & Smart Scroll"
        ),
        unlockedSummary = "Unlimited Talk + 50% of Max's tools are now unlocked on your Basic Plan!"
    ),
    STANDARD(
        id = "standard_149",
        title = "Standard Plan",
        shortBadge = "👑 Standard",
        priceDisplay = "149",
        period = "/month",
        amountInr = 149,
        tagline = "Unlimited Talk • 100% Max Features",
        badge = "MOST POPULAR",
        perks = listOf(
            "Unlimited talk + 100% of Max's features unlocked",
            "Live Vision, Screen AI & Camera Scene analysis",
            "2-Way Interpreter, WhatsApp, Spotify & YouTube",
            "Amazon Shopping, Rapido, UPI QR Pay & Smart Security"
        ),
        unlockedSummary = "100% of Max's features and Unlimited Talk are now unlocked on your Standard Plan!"
    ),
    MAX(
        id = "max_239",
        title = "Max Plan",
        shortBadge = "✨ Max + Nova",
        priceDisplay = "239",
        period = "/month",
        amountInr = 239,
        tagline = "Max & Nova Full Features Together • Unlimited",
        badge = "MAX + NOVA",
        perks = listOf(
            "Unlock BOTH Max & Nova full features together",
            "Voice Lock Authentication (Only your voice unlocks Hello Max / Nova)",
            "Unlimited talk + 100% power on both assistants",
            "Vision, Interpreter, Shopping, Safety & Persistent Memory",
            "Switch between Max & Nova personalities anytime"
        ),
        unlockedSummary = "Both Max & Nova are now unlocked at 100% full power with Unlimited Talk!"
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
    private var yearlyProductDetails: ProductDetails? = null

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
     * Checks if Free Plan daily talk credits are exhausted. Paid plans have unlimited talk.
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
     * No-op for Basic, Standard, and Max paid plans (unlimited talk).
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
    fun startPaidPlanPurchase(activity: Activity, plan: PlanTier) {
        appContext = activity.applicationContext
        if (!plan.isPaid) {
            scope.launch { activateFreePlan(activity) }
            return
        }

        checkoutPollJob?.cancel()
        pendingLivePlan = plan
        _isLoading.value = true
        _loadingPlanId.value = plan.id
        _browserCheckoutState.value = BrowserCheckoutState(
            phase = BrowserCheckoutPhase.WAITING,
            plan = plan,
            message = "Opening secure checkout in Chrome..."
        )

        scope.launch {
            val body = JSONObject().apply { put("plan_id", plan.serverPlanId) }
            val resp = ServerApiClient.post(
                context = activity.applicationContext,
                path = "/api/playstore/billing/create-checkout-link",
                body = body,
                authenticated = true
            )
            val json = resp.json
            val checkoutUrl = json?.optString("checkout_url", "").orEmpty()
            val sessionId = json?.optString("session_id", "").orEmpty()

            _isLoading.value = false
            _loadingPlanId.value = null

            if (!resp.ok || checkoutUrl.isBlank() || sessionId.isBlank()) {
                val msg = resp.errorMessage ?: "Could not start secure checkout."
                _browserCheckoutState.value = BrowserCheckoutState(
                    phase = BrowserCheckoutPhase.FAILED,
                    plan = plan,
                    message = msg
                )
                return@launch
            }

            _browserCheckoutState.value = BrowserCheckoutState(
                phase = BrowserCheckoutPhase.WAITING,
                plan = plan,
                sessionId = sessionId,
                checkoutUrl = checkoutUrl,
                message = "Waiting for payment in Chrome... Unlock happens automatically once verified."
            )

            withContext(Dispatchers.Main) {
                openUrlInChrome(activity, checkoutUrl)
            }

            startCheckoutStatusPoller(activity.applicationContext, plan, sessionId, checkoutUrl)
        }
    }

    private fun openUrlInChrome(activity: Activity, url: String) {
        val uri = Uri.parse(url)
        val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.android.chrome")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            activity.startActivity(chromeIntent)
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch browser checkout: ${e.message}")
            }
        }
    }

    fun reopenBrowserCheckout(activity: Activity) {
        val url = _browserCheckoutState.value.checkoutUrl
        if (url.isNotBlank()) openUrlInChrome(activity, url)
    }

    fun retryBrowserCheckout(activity: Activity) {
        val plan = _browserCheckoutState.value.plan ?: pendingLivePlan ?: PlanTier.STANDARD
        startPaidPlanPurchase(activity, plan)
    }

    fun cancelBrowserCheckout() {
        checkoutPollJob?.cancel()
        checkoutPollJob = null
        _browserCheckoutState.value = BrowserCheckoutState(phase = BrowserCheckoutPhase.IDLE)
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
                    querySubscriptionProduct()
                    queryActiveSubscriptions()
                } else {
                    Log.w(TAG, "Billing setup warning: ${billingResult.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Play Billing disconnected")
            }
        })
    }

    private fun querySubscriptionProduct() {
        val client = billingClient ?: return
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(AppConfig.SUBSCRIPTION_PRODUCT_ID)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
            val productDetailsList = productDetailsResult.productDetailsList
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                val details = productDetailsList.first()
                yearlyProductDetails = details
                val offer = details.subscriptionOfferDetails?.firstOrNull()
                val formattedPrice = offer?.pricingPhases?.pricingPhaseList?.firstOrNull()?.formattedPrice
                if (!formattedPrice.isNullOrBlank()) {
                    _yearlyPrice.value = "$formattedPrice / year"
                }
            }
        }
    }

    fun queryActiveSubscriptions() {
        val client = billingClient ?: return
        if (!client.isReady) {
            connectAndQuery()
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchasesList(purchases)
            }
        }
    }

    fun launchYearlySubscription(activity: Activity) {
        startPaidPlanPurchase(activity, PlanTier.STANDARD)
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        _isLoading.value = false
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    handlePurchasesList(purchases)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _statusMessage.value = "Purchase cancelled."
            }
            else -> {
                _statusMessage.value = "Purchase failed: ${billingResult.debugMessage}"
            }
        }
    }

    private fun handlePurchasesList(purchases: List<Purchase>) {
        val ctx = appContext ?: return
        val activePurchase = purchases.firstOrNull {
            it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                it.products.contains(AppConfig.SUBSCRIPTION_PRODUCT_ID)
        }

        if (activePurchase != null) {
            if (!activePurchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(activePurchase.purchaseToken)
                    .build()
                billingClient?.acknowledgePurchase(ackParams) { ackResult ->
                    Log.d(TAG, "Purchase acknowledged: ${ackResult.responseCode}")
                }
            }

            val expiryMs = activePurchase.purchaseTime + ONE_YEAR_MILLIS
            val prefs = AppPreferences(ctx)
            prefs.activePlanId = PlanTier.STANDARD.id
            prefs.activePlanName = PlanTier.STANDARD.title
            prefs.hasSelectedInitialPlan = true
            _activePlan.value = PlanTier.STANDARD
            _isSubscribed.value = true
            _statusMessage.value = "Standard Plan is active!"
        } else {
            syncFromPrefs(ctx)
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
