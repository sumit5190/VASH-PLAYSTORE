package com.max.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

object MapsManager {

    private const val TAG = "MapsManager"

    var lastNavigatedPlace: String? = null
        private set
    var lastNavigatedTimestamp: Long = 0L
        private set

    fun isRecentNavigationActive(): Boolean {
        return !lastNavigatedPlace.isNullOrBlank() && (System.currentTimeMillis() - lastNavigatedTimestamp) < 45_000L
    }

    /**
     * Clean query string so Google Maps receives the pure destination name.
     * Uses start-of-string (^) and end-of-string ($) anchors with word boundaries
     * so that letters or words inside place names (e.g. Karol Bagh, Abu Dhabi, Punjab) are NEVER corrupted.
     */
    fun cleanDestinationQuery(raw: String): String {
        var q = raw.trim()
        if (q.isBlank()) return ""

        // Leading removals (from start only)
        val leadingRegexes = listOf(
            Regex("^(?:kisi (?:aur|or) (?:place|jagah) (?:ka karna hai|ka|ki)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:(?:dusri|doosri|dusre|doosre) (?:place|jagah) (?:ka karna hai|ka|ki)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:location change (?:karke|kar ke|karo|kar do)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:change (?:karke|kar ke|karo|kar do|location to|place to|destination to|to)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:badal (?:karke|kar ke|ke|do)?)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:nahi ab|nahi wahan nahi|nahi waha nahi|wahan nahi|waha nahi|nahi|ab)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:google maps?|maps?) (?:pe|par)? (?:open karke|open kar ke|khol ke|kholo)?\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:navigate to|directions? to|route to|take me to|show directions? to|show route to|show way to)\\s+", RegexOption.IGNORE_CASE)
        )
        for (r in leadingRegexes) {
            q = q.replace(r, "")
        }

        // Trailing removals (from end only)
        val trailingRegexes = listOf(
            Regex("\\s+(?:google maps?|maps?)\\s*(?:pe|par)?\\s*(?:open karke|open kar ke|khol ke)?\\s*(?:direction|directions|rasta|raasta|route|location)?\\s*(?:batao|dikhao|kholo|chahiye|dekhna hai)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ki location|ka location|location)\\s*(?:google maps?|maps?)?\\s*(?:pe|par)?\\s*(?:open karke|open kar ke|khol ke)?\\s*(?:direction|directions|rasta|raasta)?\\s*(?:batao|dikhao)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka|ki|ke)?\\s*(?:rasta|raasta|direction|directions|route|location|navigation)\\s*(?:batao|dikhao|kholo|chahiye|dekhna hai|karo|kar do)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:le chalo|le chal|jana hai|jaana hai|kaise jaye|kaise jayein|kaise jaun|kaise jaate hain|chalo|chal)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka dikhao|ka batao|ka karo|ka kar do|dikhao|batao|kholo|open karo|please|karo|kar do)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka|ki|ke)$", RegexOption.IGNORE_CASE)
        )
        for (r in trailingRegexes) {
            q = q.replace(r, "")
        }

        val cleaned = q.replace(Regex("[,!?.()]"), " ").replace(Regex("\\s+"), " ").trim()
        return if (cleaned.length >= 2) cleaned else raw.trim()
    }

    // ══════════════════════════════════════════════════════
    // NAVIGATION & DIRECTIONS — "delhi ka rasta", "taj mahal le chalo", "change karke jaipur karo"
    // ══════════════════════════════════════════════════════

    /**
     * Kisi jagah ka navigation / directions Google Maps par open karo.
     * Uses Google Maps Universal Directions URL scheme with FLAG_ACTIVITY_CLEAR_TASK
     * which directly opens the route overview and switches destinations without ANY "Exit navigation" popup dialog!
     */
    fun navigateTo(context: Context, query: String): String {
        val cleanQuery = cleanDestinationQuery(query)
        Log.d(TAG, "🗺 Navigate to: '$cleanQuery' (raw: '$query')")

        if (cleanQuery.isBlank() || cleanQuery.length < 2) {
            return "Boss, jagah ka naam samajh nahi aaya — kahan jana hai?"
        }

        val isChange = lastNavigatedPlace != null && !lastNavigatedPlace.equals(cleanQuery, ignoreCase = true)
        val prevPlace = lastNavigatedPlace

        val englishDestination = if (cleanQuery.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(cleanQuery)
        } else {
            cleanQuery
        }

        // Universal Google Maps Directions URI:
        // Automatically takes user's current GPS location as origin and calculates driving route to cleanQuery.
        // CLEAR_TASK + NEW_TASK resets any active navigation session in Maps so NO "Exit navigation?" popup blocks it!
        val mapsUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(englishDestination)}&travelmode=driving&hl=en")
        val mapsIntent = Intent(Intent.ACTION_VIEW, mapsUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

        val success = try {
            context.startActivity(mapsIntent)
            Log.d(TAG, "✅ Google Maps app directions opened directly for '$englishDestination' (raw: '$query')")
            true
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Google Maps app intent failed: ${e.message}, falling back to generic/browser")
            try {
                val genericIntent = Intent(Intent.ACTION_VIEW, mapsUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                context.startActivity(genericIntent)
                Log.d(TAG, "✅ Fallback directions opened for '$englishDestination'")
                true
            } catch (e2: Exception) {
                Log.e(TAG, "❌ All maps intents failed: ${e2.message}")
                false
            }
        }

        lastNavigatedPlace = cleanQuery
        lastNavigatedTimestamp = System.currentTimeMillis()
        ActiveContextManager.recordTaskCompleted("maps_nav:$cleanQuery", "Google Maps directions opened for $cleanQuery")
        ActiveContextManager.activeObjective = "maps_nav:$cleanQuery"
        ActiveContextManager.entities["destination"] = cleanQuery

        return if (success) {
            if (isChange && !prevPlace.isNullOrBlank()) {
                "Location change karke '$cleanQuery' ke directions Google Maps par khol diye hain Boss!"
            } else {
                "Google Maps par '$cleanQuery' ke directions khol diye hain Boss!"
            }
        } else {
            "Google Maps open nahi ho paya Boss — internet ya maps app check karo."
        }
    }

    // ══════════════════════════════════════════════════════
    // SHOW ON MAP — "map pe dikhao", "location dikhao"
    // ══════════════════════════════════════════════════════

    /**
     * Map pe koi jagah dikhao aur directions shuru karo
     */
    fun showOnMap(context: Context, query: String): String {
        return navigateTo(context, query)
    }

    // ══════════════════════════════════════════════════════
    // PLACES SEARCH — "best hotel dhundo", "nearby petrol pump"
    // ══════════════════════════════════════════════════════

    /**
     * Google Maps mein places search karo
     * Maps apna result list dikhayega — Max ko naam nahi batane
     */
    fun searchPlaces(context: Context, query: String): String {
        val englishQuery = if (query.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(query)
        } else {
            query
        }
        Log.d(TAG, "🔍 Places search: '$englishQuery' (raw: '$query')")

        // Maps search intent
        val uri = Uri.parse("https://www.google.com/maps/search/${Uri.encode(englishQuery)}?hl=en")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            Log.d(TAG, "✅ Places search opened: $englishQuery")
            "Google Maps pe '$englishQuery' search kar diya Boss — dekho results!"
        } catch (e: Exception) {
            Log.e(TAG, "❌ Maps search failed: ${e.message}")
            // Browser fallback
            openMapsSearch(context, englishQuery)
            "Maps mein '$englishQuery' khola Boss!"
        }
    }

    // ══════════════════════════════════════════════════════
    // NEARBY SEARCH — "nearby petrol pump / hospital / ATM"
    // ══════════════════════════════════════════════════════

    fun searchNearby(context: Context, placeType: String): String {
        val englishPlace = if (placeType.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(placeType)
        } else {
            placeType
        }
        Log.d(TAG, "📍 Nearby search: $englishPlace (raw: $placeType)")

        val query = "nearby $englishPlace"
        val uri = Uri.parse("https://www.google.com/maps/search/${Uri.encode(query)}?hl=en")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            "Aas-paas ke '$englishPlace' Maps pe dikha diye Boss!"
        } catch (e: Exception) {
            openMapsSearch(context, query)
            "Maps pe '$englishPlace' dhundha Boss!"
        }
    }

    // ── Browser fallback ───────────────────────────────────
    private fun openMapsSearch(context: Context, query: String) {
        try {
            val uri = Uri.parse("https://maps.google.com/maps?q=${Uri.encode(query)}&hl=en")
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: Exception) {
            Log.e(TAG, "❌ Browser fallback also failed: ${e.message}")
        }
    }
}