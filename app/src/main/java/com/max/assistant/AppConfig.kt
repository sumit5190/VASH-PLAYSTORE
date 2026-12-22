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

    const val RAZORPAY_MERCHANT_NAME = "Vash AI Technologies"

    // Google Play Console -> Monetize -> Subscriptions fallback metadata
    const val SUBSCRIPTION_PRODUCT_ID = "max_pro_yearly"
    const val SUBSCRIPTION_BASE_PLAN_ID = "yearly-plan"
    const val DEFAULT_YEARLY_PRICE_DISPLAY = "499 / year"

    // Privacy Policy & Terms URLs (required for Google Play Store)
    const val PRIVACY_POLICY_URL = "https://novavoiceassistant.com/privacy-policy"
    const val TERMS_OF_SERVICE_URL = "https://novavoiceassistant.com/terms"

    fun getWebClientId(context: Context): String {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val fromRes = if (resId != 0) context.getString(resId).trim() else ""
        return fromRes.ifBlank { FALLBACK_WEB_CLIENT_ID }
    }
}
