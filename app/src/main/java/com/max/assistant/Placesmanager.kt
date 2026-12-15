package com.max.assistant

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.collections.iterator
import kotlin.math.*

object PlacesManager {

    private const val TAG = "PlacesManager"

    // Overpass API — 100% free, no key needed
    private const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"

    // ── Place type → OSM tags mapping ─────────────────────────────────
    private val PLACE_TAGS = mapOf(
        // Fuel
        "petrol pump" to """["amenity"="fuel"]""",
        "petrol"      to """["amenity"="fuel"]""",
        "fuel"        to """["amenity"="fuel"]""",
        "cng"         to """["amenity"="fuel"]["fuel:cng"="yes"]""",

        // Medical
        "hospital"    to """["amenity"="hospital"]""",
        "clinic"      to """["amenity"="clinic"]""",
        "pharmacy"    to """["amenity"="pharmacy"]""",
        "chemist"     to """["amenity"="pharmacy"]""",
        "doctor"      to """["amenity"="doctors"]""",

        // Finance
        "atm"         to """["amenity"="atm"]""",
        "bank"        to """["amenity"="bank"]""",

        // Food
        "restaurant"  to """["amenity"="restaurant"]""",
        "hotel"       to """["tourism"="hotel"]""",
        "cafe"        to """["amenity"="cafe"]""",
        "dhaba"       to """["amenity"="restaurant"]["cuisine"="indian"]""",
        "food"        to """["amenity"~"restaurant|fast_food|cafe"]""",

        // Transport
        "bus stop"    to """["highway"="bus_stop"]""",
        "parking"     to """["amenity"="parking"]""",
        "ev charging" to """["amenity"="charging_station"]""",

        // Services
        "police"      to """["amenity"="police"]""",
        "post office" to """["amenity"="post_office"]""",
        "school"      to """["amenity"="school"]""",
        "college"     to """["amenity"="college"]""",
        "gym"         to """["leisure"="fitness_centre"]""",
        "park"        to """["leisure"="park"]""",
        "temple"      to """["amenity"="place_of_worship"]["religion"="hindu"]""",
        "mosque"      to """["amenity"="place_of_worship"]["religion"="muslim"]""",
        "church"      to """["amenity"="place_of_worship"]["religion"="christian"]""",
        "supermarket" to """["shop"~"supermarket|grocery"]""",
        "mall"        to """["shop"="mall"]""",
    )

    // ══════════════════════════════════════════════════════
    // MAIN FUNCTION — nearby places dhundo aur text mein batao
    // ══════════════════════════════════════════════════════

    fun searchNearby(
        context: Context,
        query: String,
        radiusMeters: Int = 3000,
        maxResults: Int = 5,
        onResult: (String) -> Unit
    ) {
        WeatherManager.getFreshLocation(context) { location ->
            if (location == null) {
                onResult("Boss, location nahi mili — GPS on karo!")
                return@getFreshLocation
            }

            Log.d(TAG, "🔍 Searching '$query' near ${location.latitude}, ${location.longitude}")

            val executor = Executors.newSingleThreadExecutor()
            executor.execute {
                try {
                    val osmTag = findOsmTag(query)
                    val result = if (osmTag != null) {
                        searchByTag(location.latitude, location.longitude, osmTag, radiusMeters, maxResults, query)
                    } else {
                        // Generic name search
                        searchByName(location.latitude, location.longitude, query, radiusMeters, maxResults)
                    }
                    onResult(result)
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Search failed: ${e.message}")
                    onResult("Boss, search nahi hua — internet check karo!")
                }
            }
        }
    }

    // ══════════════════════════════════════════════════════
    // TAG-BASED SEARCH
    // ══════════════════════════════════════════════════════

    private fun searchByTag(
        lat: Double, lon: Double,
        osmTag: String,
        radius: Int,
        maxResults: Int,
        query: String
    ): String {
        val overpassQuery = """
            [out:json][timeout:10];
            (
              node$osmTag(around:$radius,$lat,$lon);
              way$osmTag(around:$radius,$lat,$lon);
            );
            out center $maxResults;
        """.trimIndent()

        Log.d(TAG, "📡 Overpass query: $overpassQuery")

        val encoded = URLEncoder.encode(overpassQuery, "UTF-8")
        val url = "$OVERPASS_URL?data=$encoded"
        val response = URL(url).readText()
        val json = JSONObject(response)
        val elements = json.optJSONArray("elements")

        if (elements == null || elements.length() == 0) {
            return "Boss, aas-paas koi $query nahi mila ${radius / 1000} km mein!"
        }

        val places = mutableListOf<Triple<String, Double, String>>() // name, distance, extra

        for (i in 0 until elements.length()) {
            val el = elements.getJSONObject(i)
            val tags = el.optJSONObject("tags") ?: continue

            val name = tags.optString("name", "").ifBlank {
                tags.optString("brand", "").ifBlank { query.replaceFirstChar { it.uppercase() } }
            }

            // Coordinates
            val elLat = when {
                el.has("lat") -> el.getDouble("lat")
                el.has("center") -> el.getJSONObject("center").getDouble("lat")
                else -> continue
            }
            val elLon = when {
                el.has("lon") -> el.getDouble("lon")
                el.has("center") -> el.getJSONObject("center").getDouble("lon")
                else -> continue
            }

            val distM = haversineDistance(lat, lon, elLat, elLon)

            // Extra info
            val extra = buildString {
                tags.optString("opening_hours").takeIf { it.isNotBlank() }?.let { append("⏰ $it") }
                tags.optString("phone").takeIf { it.isNotBlank() }?.let {
                    if (isNotEmpty()) append(", ")
                    append("📞 $it")
                }
            }

            places.add(Triple(name, distM, extra))
        }

        if (places.isEmpty()) return "Boss, aas-paas koi $query nahi mila!"

        // Distance se sort karo
        places.sortBy { it.second }

        return buildString {
            append("Boss, aas-paas ${places.size} $query mile:\n")
            places.take(maxResults).forEachIndexed { idx, (name, dist, extra) ->
                val distStr = if (dist < 1000) "${dist.toInt()} meter" else "${"%.1f".format(dist / 1000)} km"
                append("${idx + 1}. $name — $distStr door")
                if (extra.isNotBlank()) append(" ($extra)")
                append("\n")
            }
        }.trim()
    }

    // ══════════════════════════════════════════════════════
    // NAME-BASED SEARCH (generic)
    // ══════════════════════════════════════════════════════

    private fun searchByName(
        lat: Double, lon: Double,
        query: String,
        radius: Int,
        maxResults: Int
    ): String {
        val overpassQuery = """
            [out:json][timeout:10];
            (
              node["name"~"$query",i](around:$radius,$lat,$lon);
              way["name"~"$query",i](around:$radius,$lat,$lon);
            );
            out center $maxResults;
        """.trimIndent()

        val encoded = URLEncoder.encode(overpassQuery, "UTF-8")
        val url = "$OVERPASS_URL?data=$encoded"
        val response = URL(url).readText()
        val json = JSONObject(response)
        val elements = json.optJSONArray("elements")

        if (elements == null || elements.length() == 0) {
            return "Boss, '$query' naam se kuch nahi mila aas-paas!"
        }

        val places = mutableListOf<Pair<String, Double>>()

        for (i in 0 until elements.length()) {
            val el = elements.getJSONObject(i)
            val name = el.optJSONObject("tags")?.optString("name", query) ?: query
            val elLat = if (el.has("lat")) el.getDouble("lat")
            else el.optJSONObject("center")?.getDouble("lat") ?: continue
            val elLon = if (el.has("lon")) el.getDouble("lon")
            else el.optJSONObject("center")?.getDouble("lon") ?: continue
            places.add(Pair(name, haversineDistance(lat, lon, elLat, elLon)))
        }

        places.sortBy { it.second }

        return buildString {
            append("Boss, '$query' ke liye ${places.size} results mile:\n")
            places.take(maxResults).forEachIndexed { idx, (name, dist) ->
                val distStr = if (dist < 1000) "${dist.toInt()} meter" else "${"%.1f".format(dist / 1000)} km"
                append("${idx + 1}. $name — $distStr door\n")
            }
        }.trim()
    }

    // ══════════════════════════════════════════════════════
    // HELPERS
    // ══════════════════════════════════════════════════════

    private fun findOsmTag(query: String): String? {
        val lower = query.lowercase().trim()
        for ((key, tag) in PLACE_TAGS) {
            if (lower.contains(key)) return tag
        }
        return null
    }

    // Haversine formula — straight-line distance in meters
    private fun haversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val R = 6371000.0 // Earth radius meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        return R * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}