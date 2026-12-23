package com.max.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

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
            Regex("\\s+(?:google maps?|maps?)\\s*(?:pe|par)?\\s*(?:open karke|open kar ke|khol ke)?\\s*(?:direction|directions|rasta|raasta|route|root|location)?\\s*(?:batao|dikhao|kholo|set karo|set kar do|chahiye|dekhna hai)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ki location|ka location|location)\\s*(?:google maps?|maps?)?\\s*(?:pe|par)?\\s*(?:open karke|open kar ke|khol ke)?\\s*(?:direction|directions|rasta|raasta|route|root)?\\s*(?:batao|dikhao|set karo|set kar do)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka|ki|ke)?\\s*(?:rasta|raasta|direction|directions|route|root|location|navigation)\\s*(?:batao|dikhao|kholo|set karo|set kar do|chahiye|dekhna hai|karo|kar do)?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:le chalo|le chal|jana hai|jaana hai|kaise jaye|kaise jayein|kaise jaun|kaise jaate hain|chalo|chal|tak)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka dikhao|ka batao|ka karo|ka kar do|dikhao|batao|kholo|open karo|set karo|set kar do|please|karo|kar do)$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:ka|ki|ke)$", RegexOption.IGNORE_CASE)
        )
        for (r in trailingRegexes) {
            q = q.replace(r, "")
        }

        val cleaned = q.replace(Regex("[,!?.()]"), " ").replace(Regex("\\s+"), " ").trim()
        return if (cleaned.length >= 2) cleaned else raw.trim()
    }

    private fun isCurrentLocationPhrase(text: String): Boolean {
        val t = text.lowercase().trim()
        return t.isBlank() || t in setOf(
            "my location", "mere location", "meri location", "current location",
            "apni location", "apne location", "mera location", "my place",
            "here", "yahan", "yaha", "idhar", "current", "me", "mere", "meri", "mera",
            "mere se", "meri jagah", "my current location", "live location"
        ) || t.contains("my location") || t.contains("mere location") ||
            t.contains("meri location") || t.contains("current location") ||
            t.contains("mera location") || t.contains("apni location")
    }

    /**
     * Parses raw navigation query into (originOrNull, destination).
     * Supports:
     *   - "Origin:Destination" (explicit colon format from Gemini)
     *   - "from Origin to Destination"
     *   - "Origin se Destination"
     *   - "Origin to Destination"
     * Returns origin = null when route should start from user's live GPS location.
     */
    fun parseOriginAndDestination(raw: String): Pair<String?, String> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null to ""

        // 1. Explicit colon format: [TOOL:maps_nav:ORIGIN:DESTINATION]
        if (trimmed.contains(":")) {
            val parts = trimmed.split(":", limit = 2)
            val left = cleanDestinationQuery(parts[0])
            val right = cleanDestinationQuery(parts[1])
            if (right.isNotBlank()) {
                val origin = if (isCurrentLocationPhrase(left)) null else left
                return origin to right
            }
        }

        // 2. "from X to Y"
        val fromToMatch = Regex("^from\\s+(.+?)\\s+to\\s+(.+)$", RegexOption.IGNORE_CASE).find(trimmed)
        if (fromToMatch != null) {
            val left = cleanDestinationQuery(fromToMatch.groupValues[1])
            val right = cleanDestinationQuery(fromToMatch.groupValues[2])
            if (right.isNotBlank()) {
                val origin = if (isCurrentLocationPhrase(left)) null else left
                return origin to right
            }
        }

        // 3. "X se Y" (Hinglish: e.g. "mere location se railway station", "Vadodara se Ahmedabad ka route")
        val seMatch = Regex("^(.+?)\\s+se\\s+(.+)$", RegexOption.IGNORE_CASE).find(trimmed)
        if (seMatch != null) {
            val left = cleanDestinationQuery(seMatch.groupValues[1])
            val right = cleanDestinationQuery(seMatch.groupValues[2])
            if (right.isNotBlank() && left.isNotBlank()) {
                val origin = if (isCurrentLocationPhrase(left)) null else left
                return origin to right
            }
        }

        // 4. "X to Y"
        val toMatch = Regex("^(.+?)\\s+to\\s+(.+)$", RegexOption.IGNORE_CASE).find(trimmed)
        if (toMatch != null) {
            val left = cleanDestinationQuery(toMatch.groupValues[1])
            val right = cleanDestinationQuery(toMatch.groupValues[2])
            if (right.isNotBlank() && left.isNotBlank()) {
                val origin = if (isCurrentLocationPhrase(left)) null else left
                return origin to right
            }
        }

        return null to cleanDestinationQuery(trimmed)
    }

    private suspend fun getBestCurrentLocationCoords(context: Context): String? {
        return try {
            var loc = WeatherManager.getLastKnownLocation(context)
            // Try a fast fresh GPS fix (up to 3.5s) so route origin is always accurate to right now
            val freshLoc = withTimeoutOrNull(3500L) {
                suspendCancellableCoroutine { cont ->
                    WeatherManager.getFreshLocation(context) { fresh ->
                        if (cont.isActive) cont.resumeWith(Result.success(fresh))
                    }
                }
            }
            if (freshLoc != null) {
                loc = freshLoc
            }
            val prefs = AppPreferences(context)
            val lat = loc?.latitude ?: prefs.lastSavedLatitude.toDoubleOrNull()
            val lon = loc?.longitude ?: prefs.lastSavedLongitude.toDoubleOrNull()
            if (lat != null && lon != null) {
                String.format(Locale.US, "%.6f,%.6f", lat, lon)
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "Unable to fetch live GPS origin: ${e.message}")
            null
        }
    }

    private fun toEnglishPlace(place: String): String {
        return if (place.any { it in '\u0900'..'\u097F' }) {
            HindiTransliterator.manualTransliterate(place)
        } else place
    }

    // ══════════════════════════════════════════════════════
    // NAVIGATION & DIRECTIONS — "mere location se delhi", "vadodara se ahmedabad ka route"
    // ══════════════════════════════════════════════════════

    /**
     * Kisi jagah ka navigation / directions Google Maps par open karo.
     * Supports live GPS origin (when origin is omitted / "my location") AND custom A -> B routes.
     */
    suspend fun navigateToLive(context: Context, query: String): String {
        val (rawOrigin, rawDest) = parseOriginAndDestination(query)
        Log.d(TAG, "🗺 navigateToLive: origin='$rawOrigin' dest='$rawDest' (raw='$query')")

        if (rawDest.isBlank() || rawDest.length < 2) {
            return "Boss, destination samajh nahi aaya — kahan jana hai?"
        }

        val resolvedOrigin: String? = if (rawOrigin != null) {
            toEnglishPlace(rawOrigin)
        } else {
            // Explicitly pin user's live GPS coordinates as origin so Google Maps never picks a stale/wrong origin!
            getBestCurrentLocationCoords(context)
        }

        return launchDirections(context, resolvedOrigin, rawOrigin, rawDest)
    }

    fun navigateTo(context: Context, query: String): String {
        val (rawOrigin, rawDest) = parseOriginAndDestination(query)
        if (rawDest.isBlank() || rawDest.length < 2) {
            return "Boss, jagah ka naam samajh nahi aaya — kahan jana hai?"
        }
        val resolvedOrigin: String? = if (rawOrigin != null) {
            toEnglishPlace(rawOrigin)
        } else {
            val loc = WeatherManager.getLastKnownLocation(context)
            val prefs = AppPreferences(context)
            val lat = loc?.latitude ?: prefs.lastSavedLatitude.toDoubleOrNull()
            val lon = loc?.longitude ?: prefs.lastSavedLongitude.toDoubleOrNull()
            if (lat != null && lon != null) String.format(Locale.US, "%.6f,%.6f", lat, lon) else null
        }
        return launchDirections(context, resolvedOrigin, rawOrigin, rawDest)
    }

    private fun launchDirections(
        context: Context,
        resolvedOrigin: String?,
        displayOrigin: String?,
        cleanDest: String
    ): String {
        val isChange = lastNavigatedPlace != null && !lastNavigatedPlace.equals(cleanDest, ignoreCase = true)
        val prevPlace = lastNavigatedPlace
        val englishDestination = toEnglishPlace(cleanDest)

        val originParam = if (!resolvedOrigin.isNullOrBlank()) {
            "&origin=${Uri.encode(resolvedOrigin)}"
        } else ""
        val mapsUri = Uri.parse(
            "https://www.google.com/maps/dir/?api=1$originParam&destination=${Uri.encode(englishDestination)}&travelmode=driving&hl=en"
        )
        Log.d(TAG, "🗺 Opening Google Maps Directions URI: $mapsUri")

        val mapsIntent = Intent(Intent.ACTION_VIEW, mapsUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

        val success = try {
            context.startActivity(mapsIntent)
            Log.d(TAG, "✅ Google Maps app directions opened: origin='$resolvedOrigin' -> dest='$englishDestination'")
            true
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Google Maps app intent failed: ${e.message}, falling back to generic/browser")
            try {
                val genericIntent = Intent(Intent.ACTION_VIEW, mapsUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                context.startActivity(genericIntent)
                true
            } catch (e2: Exception) {
                Log.e(TAG, "❌ All maps intents failed: ${e2.message}")
                false
            }
        }

        lastNavigatedPlace = cleanDest
        lastNavigatedTimestamp = System.currentTimeMillis()
        ActiveContextManager.recordTaskCompleted("maps_nav:$cleanDest", "Google Maps directions opened for $cleanDest")
        ActiveContextManager.activeObjective = "maps_nav:$cleanDest"
        ActiveContextManager.entities["destination"] = cleanDest

        return if (success) {
            when {
                !displayOrigin.isNullOrBlank() ->
                    "Google Maps par '$displayOrigin' se '$cleanDest' ka route khol diya hai Boss!"
                isChange && !prevPlace.isNullOrBlank() ->
                    "Location change karke aapki live location se '$cleanDest' ke directions khol diye hain Boss!"
                else ->
                    "Aapki live location se '$cleanDest' ke directions Google Maps par khol diye hain Boss!"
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