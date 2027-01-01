package com.max.assistant

import android.content.Context

/**
 * Central configuration for Play Store release.
 * All Firebase & Razorpay credentials live strictly on the backend server.
 */
object AppConfig {
    const val APP_DISPLAY_NAME = "Vash AI"

    // Dedicated Vash Activation & Playstore Backend Server (HTTPS)
    const val SERVER_BASE_URL = "https://api.novavoiceassistant.com"

    // Public Google Sign-In OAuth 2.0 Web Client ID (token verified on server)
    private const val FALLBACK_WEB_CLIENT_ID =
        "32014905471-cqv7jfli25jr67cc8t997u4uujimhn98.apps.googleusercontent.com"

    const val GEMINI_KEY_TUTORIAL_YOUTUBE_URL = "https://www.youtube.com/results?search_query=how+to+get+google+gemini+api+key+free"
    const val GOOGLE_AI_STUDIO_URL = "https://aistudio.google.com/apikey"

    // Google Play Console -> Monetize -> Subscriptions (Play Billing ONLY)
    // Product ID -> Base Plan ID mapping (exact Play Console IDs)
    val PLAY_PRODUCT_BASE_PLANS = mapOf(
        "basic_89" to "basic-89",
        "standard_149" to "standard-149",
        "max_239" to "max-239"
    )
    val PLAY_PRODUCT_IDS = PLAY_PRODUCT_BASE_PLANS.keys.toList()
    const val MANAGE_SUBSCRIPTIONS_URL = "https://play.google.com/store/account/subscriptions?package=com.max.assistant"

    fun getExpectedBasePlanId(productId: String): String? = PLAY_PRODUCT_BASE_PLANS[productId]

    // Legacy fallback alias retained only for compatibility checks
    const val SUBSCRIPTION_PRODUCT_ID = "max_239"
    const val SUBSCRIPTION_BASE_PLAN_ID = "max-239"
    const val DEFAULT_YEARLY_PRICE_DISPLAY = ""

    // Privacy Policy, Terms & Web Account Deletion URLs (required for Google Play Store)
    const val PRIVACY_POLICY_URL = "https://novavoiceassistant.com/privacy-policy"
    const val TERMS_OF_SERVICE_URL = "https://novavoiceassistant.com/terms"
    const val DELETE_ACCOUNT_URL = "https://novavoiceassistant.com/delete-account"

    fun getWebClientId(context: Context): String {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val fromRes = if (resId != 0) context.getString(resId).trim() else ""
        return fromRes.ifBlank { FALLBACK_WEB_CLIENT_ID }
    }
}
