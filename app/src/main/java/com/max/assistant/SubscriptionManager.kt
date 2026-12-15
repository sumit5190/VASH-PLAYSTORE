package com.max.assistant

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages the 1-Year MAX Pro Subscription via Google Play Billing Library
 * and syncs active entitlements with Firebase + AppPreferences.
 */
object SubscriptionManager : PurchasesUpdatedListener {
    private const val TAG = "SubscriptionManager"
    private const val ONE_YEAR_MILLIS = 365L * 24L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var billingClient: BillingClient? = null
    private var appContext: Context? = null
    private var yearlyProductDetails: ProductDetails? = null

    private val _isSubscribed = MutableStateFlow(false)
    val isSubscribed: StateFlow<Boolean> = _isSubscribed.asStateFlow()

    private val _yearlyPrice = MutableStateFlow(AppConfig.DEFAULT_YEARLY_PRICE_DISPLAY)
    val yearlyPrice: StateFlow<String> = _yearlyPrice.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun initialize(context: Context) {
        appContext = context.applicationContext
        _isSubscribed.value = AppPreferences(context).hasActiveSubscription()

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

        client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                val details = productDetailsList.first()
                yearlyProductDetails = details
                val offer = details.subscriptionOfferDetails?.firstOrNull()
                val formattedPrice = offer?.pricingPhases?.pricingPhaseList?.firstOrNull()?.formattedPrice
                if (!formattedPrice.isNullOrBlank()) {
                    _yearlyPrice.value = "$formattedPrice / year"
                }
            } else {
                Log.w(TAG, "Product details not found yet (configure in Play Console): ${billingResult.debugMessage}")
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
        val client = billingClient
        val details = yearlyProductDetails
        val offerToken = details?.subscriptionOfferDetails?.firstOrNull()?.offerToken

        if (client == null || !client.isReady || details == null || offerToken == null) {
            _statusMessage.value = "Play Store subscription is not available on this build yet. Configure '${AppConfig.SUBSCRIPTION_PRODUCT_ID}' in Google Play Console."
            connectAndQuery()
            return
        }

        _isLoading.value = true
        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .setOfferToken(offerToken)
                .build()
        )
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        val result = client.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _isLoading.value = false
            _statusMessage.value = "Unable to open Google Play checkout (${result.debugMessage})."
        }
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
            _isSubscribed.value = true
            _statusMessage.value = "MAX Pro 1-Year Subscription is active!"
            scope.launch {
                AuthManager.updateSubscriptionStatus(
                    context = ctx,
                    isSubscribed = true,
                    expiryMs = expiryMs,
                    productId = AppConfig.SUBSCRIPTION_PRODUCT_ID,
                    purchaseToken = activePurchase.purchaseToken
                )
            }
        } else {
            // Keep Firebase-synced subscription if already active there
            _isSubscribed.value = AppPreferences(ctx).hasActiveSubscription()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
