package com.max.assistant

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

/**
 * In-app Live Razorpay Checkout host using WebView + UPI Intent handler + Server-verified signature.
 * Avoids AGP 9 manifest namespace collisions while running official Razorpay Checkout.js live.
 */
class RazorpayCheckoutActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CHECKOUT_URL = "extra_checkout_url"
        const val EXTRA_PLAN_TITLE = "extra_plan_title"
        private const val TAG = "RazorpayCheckoutAct"
        private val ALLOWED_PAYMENT_SCHEMES = setOf("upi", "tez", "phonepe", "paytmmp", "paytm", "bhim", "credpay", "intent")
        private val ALLOWED_WEB_HOST_SUFFIXES = listOf(
            "novavoiceassistant.com",
            "razorpay.com"
        )

        private fun isAllowedHttpsUrl(rawUrl: String?): Boolean {
            if (rawUrl.isNullOrBlank()) return false
            val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase().orEmpty()
            return host.isNotBlank() && ALLOWED_WEB_HOST_SUFFIXES.any { suffix ->
                host == suffix || host.endsWith(".$suffix")
            }
        }
    }

    private lateinit var webView: WebView
    private var completedOrDismissed = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val checkoutUrl = intent.getStringExtra(EXTRA_CHECKOUT_URL).orEmpty()
        val planTitle = intent.getStringExtra(EXTRA_PLAN_TITLE).orEmpty().ifBlank { "Vash AI Checkout" }
        if (checkoutUrl.isBlank() || !isAllowedHttpsUrl(checkoutUrl)) {
            Log.e(TAG, "Blocked invalid or untrusted checkout URL")
            SubscriptionManager.onLiveCheckoutFailed("Invalid checkout URL.")
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AndroidColor.parseColor("#07090E"))
            fitsSystemWindows = true
        }

        // Top luxury dark-gold bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(AndroidColor.parseColor("#0E121A"))
            val padH = (16 * resources.displayMetrics.density).toInt()
            val padV = (14 * resources.displayMetrics.density).toInt()
            setPadding(padH, padV, padH, padV)
        }

        val titleView = TextView(this).apply {
            text = "Razorpay Secure • $planTitle"
            textSize = 15f
            setTextColor(AndroidColor.parseColor("#F7F7F5"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeView = TextView(this).apply {
            text = "Cancel"
            textSize = 14f
            setTextColor(AndroidColor.parseColor("#E9C46A"))
            val pad = (8 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener {
                if (!completedOrDismissed) {
                    completedOrDismissed = true
                    SubscriptionManager.onLiveCheckoutDismissed()
                }
                finish()
            }
        }
        header.addView(titleView)
        header.addView(closeView)

        val contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val progressBar = ProgressBar(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(AndroidColor.parseColor("#07090E"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Remove WebView marker ("; wv") so Razorpay Checkout.js renders mobile UPI Intent/QR options
            // instead of falling back to card-only mode inside embedded Android WebView.
            settings.userAgentString = settings.userAgentString
                .replace("; wv", "")
                .replace(Regex("""Version/\d+\.\d+\s+"""), "")
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = false
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(RazorpayBridge(), "AndroidRazorpay")

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progressBar.visibility = if (newProgress >= 95) View.GONE else View.VISIBLE
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    return handleCustomScheme(uri)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    val uri = url?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
                    return handleCustomScheme(uri)
                }
            }
        }

        contentFrame.addView(
            webView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        contentFrame.addView(progressBar)

        root.addView(header)
        root.addView(contentFrame)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::webView.isInitialized && webView.canGoBack()) {
                    webView.goBack()
                } else {
                    if (!completedOrDismissed) {
                        completedOrDismissed = true
                        SubscriptionManager.onLiveCheckoutDismissed()
                    }
                    finish()
                }
            }
        })

        webView.loadUrl(checkoutUrl)
    }

    private fun handleCustomScheme(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "https" || scheme == "about" || scheme == "data" || scheme == "blob") {
            return false
        }
        if (scheme == "http") {
            Log.w(TAG, "Blocked cleartext HTTP navigation inside checkout WebView")
            return true
        }
        if (scheme !in ALLOWED_PAYMENT_SCHEMES) {
            Log.w(TAG, "Blocked disallowed URL scheme inside checkout WebView: $scheme")
            return true
        }

        var fallbackUrl: String? = null
        return try {
            val intent = if (scheme == "intent") {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).also {
                    fallbackUrl = it.getStringExtra("browser_fallback_url")
                    it.addCategory(Intent.CATEGORY_BROWSABLE)
                    it.component = null
                    it.selector = null
                }
            } else {
                Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            }
            startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch external payment URI ($scheme): ${e.message}")
            if (isAllowedHttpsUrl(fallbackUrl)) {
                runCatching { webView.loadUrl(fallbackUrl!!) }
            }
            true
        }
    }

    override fun onDestroy() {
        if (!completedOrDismissed && isFinishing) {
            completedOrDismissed = true
            SubscriptionManager.onLiveCheckoutDismissed()
        }
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }

    inner class RazorpayBridge {
        @JavascriptInterface
        fun onSuccess(paymentId: String, subscriptionId: String, signature: String) {
            runOnUiThread {
                if (completedOrDismissed) return@runOnUiThread
                completedOrDismissed = true
                SubscriptionManager.verifyAndCompleteLiveRazorpayPayment(
                    context = applicationContext,
                    paymentId = paymentId,
                    subscriptionId = subscriptionId,
                    signature = signature
                )
                finish()
            }
        }

        @JavascriptInterface
        fun onDismiss() {
            runOnUiThread {
                if (completedOrDismissed) return@runOnUiThread
                completedOrDismissed = true
                SubscriptionManager.onLiveCheckoutDismissed()
                finish()
            }
        }

        @JavascriptInterface
        fun onError(message: String) {
            runOnUiThread {
                if (completedOrDismissed) return@runOnUiThread
                completedOrDismissed = true
                SubscriptionManager.onLiveCheckoutFailed(message)
                finish()
            }
        }
    }
}
