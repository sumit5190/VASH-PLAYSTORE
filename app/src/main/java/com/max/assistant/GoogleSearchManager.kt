package com.max.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

object GoogleSearchManager {

    private const val TAG = "GoogleSearchManager"

    /**
     * Google pe search karo.
     *
     * Strategy 1 — Chrome direct URL:
     *   Chrome open hoga already-typed query ke saath, results turant aayenge.
     *
     * Strategy 2 — Generic browser fallback:
     *   Agar Chrome install nahi hai toh default browser use hoga.
     *
     * Strategy 3 — Accessibility typing (optional):
     *   Agar sirf Google/Chrome open karna ho aur phir wahan type karna ho
     *   to MJAccessibilityService.searchInChrome() call karo (neeche dekho).
     */
    fun search(context: Context, query: String): Boolean {
        // Transliterate Devanagari Hindi if present to English Latin characters
        val cleanQuery = if (query.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(query)
        } else {
            query
        }
        val encodedQuery = Uri.encode(cleanQuery.trim())
        // Append &hl=en to guarantee Google renders and returns search results in English
        val searchUrl = "https://www.google.com/search?q=$encodedQuery&hl=en"

        // Strategy 1: Chrome explicit
        val chromeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
            setPackage("com.android.chrome")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (chromeIntent.resolveActivity(context.packageManager) != null) {
            Log.d(TAG, "✅ Chrome se search: $cleanQuery (raw: $query)")
            context.startActivity(chromeIntent)
            return true
        }

        // Strategy 2: Default browser fallback
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return try {
            context.startActivity(browserIntent)
            Log.d(TAG, "✅ Default browser se search: $cleanQuery (raw: $query)")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Search nahi ho saki: ${e.message}")
            false
        }
    }

    /**
     * Sirf Chrome / Google app kholo (blank), phir accessibility service
     * se address bar mein type karao — agar aapko animated typing chahiye.
     */
    fun openAndTypeInChrome(context: Context, query: String) {
        val cleanQuery = if (query.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(query)
        } else {
            query
        }

        // Chrome kholo
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage("com.android.chrome")
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        if (launchIntent != null) {
            context.startActivity(launchIntent)
            Log.d(TAG, "🌐 Chrome khol diya, accessibility typing shuru hogi")
            // Thoda wait do Chrome load hone ke liye, phir accessibility se type karo
            Handler(Looper.getMainLooper()).postDelayed({
                MJAccessibilityService.instance?.searchInChrome(cleanQuery)
            }, 2000L)
        } else {
            // Chrome nahi mila — seedha search kar do
            search(context, cleanQuery)
        }
    }
}