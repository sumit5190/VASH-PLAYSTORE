package com.max.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.Executors
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

object WeatherManager {

    private const val TAG = "WeatherManager"
    private const val BASE_URL = "https://api.openweathermap.org/data/2.5/weather"
    private const val OPEN_METEO_URL = "https://api.open-meteo.com/v1/forecast"
    private const val OPEN_METEO_GEOCODE_URL = "https://geocoding-api.open-meteo.com/v1/search"

    // ══════════════════════════════════════════════════════
    // WEATHER FETCH (Open-Meteo — 100% Free, No API Key Required)
    // ══════════════════════════════════════════════════════

    fun getWeather(context: Context, daysAhead: Int = 0, onResult: (String) -> Unit) {
        val prefs = AppPreferences(context)
        val safeDays = daysAhead.coerceIn(0, 15)

        // Fresh location lo — cached nahi toh wait karo
        getFreshLocation(context) { location ->
            val executor = Executors.newSingleThreadExecutor()
            executor.execute {
                try {
                    val lat: Double
                    val lon: Double
                    val cityLabel: String

                    if (location != null) {
                        lat = location.latitude
                        lon = location.longitude
                        cityLabel = getCityNameFromLocation(context, lat, lon)
                        Log.d(TAG, "📍 Using GPS location: $lat, $lon ($cityLabel) daysAhead=$safeDays")
                    } else {
                        val fallbackCity = prefs.weatherCity.substringBefore(",").trim().ifBlank { "Ahmedabad" }
                        Log.d(TAG, "📍 No GPS location — geocoding city via Open-Meteo: $fallbackCity")
                        val geo = geocodeCityOpenMeteo(fallbackCity)
                        if (geo == null) {
                            onResult("Boss, location nahi mili — GPS on karo ya Internet check karo!")
                            return@execute
                        }
                        lat = geo.first
                        lon = geo.second
                        cityLabel = geo.third
                    }

                    onResult(fetchOpenMeteoWeather(lat, lon, cityLabel, safeDays))
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Weather fetch failed: ${e.message}")
                    onResult("Boss, weather abhi nahi mil raha — internet check karo!")
                }
            }
        }
    }

    // ══════════════════════════════════════════════════════
    // CURRENT LOCATION WEATHER (Open-Meteo — No API Key Required)
    // ══════════════════════════════════════════════════════

    fun getCurrentLocationWeather(context: Context, daysAhead: Int = 0, onResult: (String) -> Unit) {
        val safeDays = daysAhead.coerceIn(0, 15)
        getFreshLocation(context) { location ->
            if (location == null) {
                // Fallback to saved city so forecast still works even if GPS is slow
                getWeather(context, safeDays, onResult)
                return@getFreshLocation
            }

            val executor = Executors.newSingleThreadExecutor()
            executor.execute {
                try {
                    val cityLabel = getCityNameFromLocation(context, location.latitude, location.longitude)
                    onResult(fetchOpenMeteoWeather(location.latitude, location.longitude, cityLabel, safeDays))
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Current location weather failed: ${e.message}")
                    onResult("Boss, weather nahi mila — internet check karo!")
                }
            }
        }
    }

    private fun fetchOpenMeteoWeather(lat: Double, lon: Double, cityName: String, daysAhead: Int = 0): String {
        val url = "$OPEN_METEO_URL?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=16"
        Log.d(TAG, "🌤 Fetching Open-Meteo (daysAhead=$daysAhead): $url")
        val response = URL(url).readText()
        val json = JSONObject(response)
        val cityPart = if (cityName.isNotBlank()) "$cityName mein " else ""

        // Forecast for kal / parso / up to 15 days ahead
        if (daysAhead in 1..15) {
            val daily = json.optJSONObject("daily")
                ?: throw IllegalStateException("Missing 'daily' field in Open-Meteo response")
            val times = daily.optJSONArray("time")
            val codes = daily.optJSONArray("weather_code")
            val maxArr = daily.optJSONArray("temperature_2m_max")
            val minArr = daily.optJSONArray("temperature_2m_min")
            val rainArr = daily.optJSONArray("precipitation_probability_max")

            val idx = daysAhead.coerceAtMost((times?.length() ?: 1) - 1)
            val dateStr = times?.optString(idx, "") ?: ""
            val maxTemp = maxArr?.optDouble(idx, 0.0)?.toInt() ?: 0
            val minTemp = minArr?.optDouble(idx, 0.0)?.toInt() ?: 0
            val code = codes?.optInt(idx, 0) ?: 0
            val rainProb = rainArr?.optInt(idx, 0) ?: 0

            val dayLabel = when (daysAhead) {
                1 -> "kal ($dateStr)"
                2 -> "parso ($dateStr)"
                else -> "$daysAhead din baad ($dateStr)"
            }
            val desc = mapWmoCodeToHinglish(code)
            val rainPart = if (rainProb >= 20) ", baarish ka chance $rainProb% hai" else ""
            return "Boss, ${cityPart}$dayLabel ko max $maxTemp degree aur min $minTemp degree rahega, $desc$rainPart."
        }

        val current = json.optJSONObject("current")
            ?: throw IllegalStateException("Missing 'current' field in Open-Meteo response")

        val temp = current.optDouble("temperature_2m", 0.0).toInt()
        val feelsLike = current.optDouble("apparent_temperature", temp.toDouble()).toInt()
        val humidity = current.optInt("relative_humidity_2m", 0)
        val weatherCode = current.optInt("weather_code", 0)
        val windSpeed = current.optDouble("wind_speed_10m", 0.0).toInt()

        val description = mapWmoCodeToHinglish(weatherCode)
        val windPart = if (windSpeed > 15) ", hawa $windSpeed km/h chal rahi hai" else ""
        val humidPart = when {
            humidity > 75 -> ", umass bhi kaafi hai"
            humidity < 30 -> ", hawa dry hai"
            else -> ""
        }
        val feelsPart = if (Math.abs(feelsLike - temp) >= 3) " — feel hoga $feelsLike degree jaisa" else ""

        // Add today's rain chance if significant
        val todayRain = json.optJSONObject("daily")?.optJSONArray("precipitation_probability_max")?.optInt(0, 0) ?: 0
        val rainPart = if (todayRain >= 30) ", aaj baarish ka chance $todayRain% hai" else ""

        return "Boss, ${cityPart}abhi $temp degree hai, $description$feelsPart$windPart$humidPart$rainPart."
    }

    private fun geocodeCityOpenMeteo(city: String): Triple<Double, Double, String>? {
        return try {
            val encoded = java.net.URLEncoder.encode(city, "UTF-8")
            val url = "$OPEN_METEO_GEOCODE_URL?name=$encoded&count=1&language=en&format=json"
            val response = URL(url).readText()
            val results = JSONObject(response).optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val first = results.getJSONObject(0)
            Triple(
                first.getDouble("latitude"),
                first.getDouble("longitude"),
                first.optString("name", city)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Open-Meteo geocode failed: ${e.message}")
            null
        }
    }

    private fun getCityNameFromLocation(context: Context, lat: Double, lon: Double): String {
        return try {
            val geocoder = android.location.Geocoder(context, java.util.Locale.getDefault())
            @Suppress("DEPRECATION")
            val list = geocoder.getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull()
            addr?.locality ?: addr?.subAdminArea ?: addr?.adminArea ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun mapWmoCodeToHinglish(code: Int): String = when (code) {
        0 -> "aasmaan saaf hai"
        1 -> "zyadatar saaf mausam hai"
        2 -> "halke baadal hain"
        3 -> "baadal chhaye hue hain"
        45, 48 -> "kohra hai"
        51, 53, 55, 56, 57 -> "halki boonda-baandi ho rahi hai"
        61, 63, 66 -> "baarish ho rahi hai"
        65, 67 -> "tez baarish ho rahi hai"
        71, 73, 75, 77 -> "barf gir rahi hai"
        80, 81, 82 -> "baarish ke chhinte pad rahe hain"
        85, 86 -> "barf ki bauchhar hai"
        95, 96, 99 -> "garaj aur bijli ke saath tez toofan hai"
        else -> "normal mausam hai"
    }

    // ══════════════════════════════════════════════════════
    // PARSE WEATHER RESPONSE
    // ══════════════════════════════════════════════════════

    private fun parseWeather(json: JSONObject): String {
        val cityName    = json.optString("name", "")
        val main        = json.optJSONObject("main")
        val weatherArr  = json.optJSONArray("weather")
        val wind        = json.optJSONObject("wind")

        val temp        = main?.optDouble("temp", 0.0)?.toInt() ?: 0
        val feelsLike   = main?.optDouble("feels_like", 0.0)?.toInt() ?: 0
        val humidity    = main?.optInt("humidity", 0) ?: 0
        val description = weatherArr?.optJSONObject(0)?.optString("description", "") ?: ""
        val windSpeed   = wind?.optDouble("speed", 0.0)?.let { it * 3.6 }?.toInt() ?: 0 // m/s to km/h

        val cityPart   = if (cityName.isNotEmpty()) "$cityName mein " else ""
        val windPart   = if (windSpeed > 15) ", hawa $windSpeed km/h chal rahi hai" else ""
        val humidPart  = if (humidity > 75) ", umass bhi kaafi hai" else if (humidity < 30) ", hawa dry hai" else ""
        val feelsPart  = if (Math.abs(feelsLike - temp) >= 3) " — feel hoga $feelsLike degree jaisa" else ""

        return "Boss, ${cityPart}abhi $temp degree hai, $description$feelsPart$windPart$humidPart."
    }

    // ══════════════════════════════════════════════════════
    // LOCATION HELPER
    // ══════════════════════════════════════════════════════

    fun getLastKnownLocation(context: Context): Location? {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            Log.w(TAG, "⚠️ No location permission")
            return null
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

        return try {
            val enabledProviders = buildList {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    add(LocationManager.GPS_PROVIDER)
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                    add(LocationManager.NETWORK_PROVIDER)
                if (lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER))
                    add(LocationManager.PASSIVE_PROVIDER)
            }

            Log.d(TAG, "📍 Enabled providers: $enabledProviders")

            // Pehle cached location try karo
            var best: Location? = null
            for (provider in enabledProviders) {
                try {
                    val loc = lm.getLastKnownLocation(provider)
                    if (loc != null) {
                        Log.d(TAG, "📍 Cached from $provider: ${loc.latitude}, ${loc.longitude} age=${(System.currentTimeMillis() - loc.time) / 1000}s")
                        if (best == null || loc.accuracy < best.accuracy) {
                            best = loc
                        }
                    }
                } catch (e: Exception) { /* skip */ }
            }

            Log.d(TAG, if (best != null) "📍 Best cached: ${best.latitude}, ${best.longitude}" else "📍 No cached location")
            best
        } catch (e: Exception) {
            Log.e(TAG, "❌ Location error: ${e.message}")
            null
        }
    }

    /**
     * Fresh location lo — callback based.
     * Cached/Fused client base try karega, fallback to legacy.
     */
    fun getFreshLocation(context: Context, onResult: (Location?) -> Unit) {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            Log.w(TAG, "⚠️ No location permission")
            onResult(null)
            return
        }

        try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            fusedClient.lastLocation.addOnSuccessListener { cachedLoc ->
                if (cachedLoc != null && (System.currentTimeMillis() - cachedLoc.time) < 2 * 60 * 1000) {
                    Log.d(TAG, "📍 Using fresh cached location from FusedLocation (age: ${(System.currentTimeMillis() - cachedLoc.time) / 1000}s)")
                    
                    // Save to backup
                    val prefs = AppPreferences(context)
                    prefs.lastSavedLatitude = cachedLoc.latitude.toString()
                    prefs.lastSavedLongitude = cachedLoc.longitude.toString()
                    prefs.lastSavedLocationTime = System.currentTimeMillis()

                    onResult(cachedLoc)
                } else {
                    Log.d(TAG, "📍 Fused cached location null or too old, requesting fresh location from FusedLocationProviderClient...")
                    var resultSent = false

                    // Timeout handler for fused client
                    val handler = Handler(Looper.getMainLooper())
                    val timeoutRunnable = Runnable {
                        if (!resultSent) {
                            resultSent = true
                            Log.w(TAG, "⏱ FusedLocation getCurrentLocation timeout — falling back to legacy LocationManager")
                            getLegacyFreshLocation(context, cachedLoc, onResult)
                        }
                    }
                    handler.postDelayed(timeoutRunnable, 5000)

                    fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                        .addOnSuccessListener { freshLoc ->
                            handler.removeCallbacks(timeoutRunnable)
                            if (!resultSent) {
                                resultSent = true
                                if (freshLoc != null) {
                                    Log.d(TAG, "✅ Fresh location from FusedLocation: ${freshLoc.latitude}, ${freshLoc.longitude}")
                                    
                                    // Save to backup
                                    val prefs = AppPreferences(context)
                                    prefs.lastSavedLatitude = freshLoc.latitude.toString()
                                    prefs.lastSavedLongitude = freshLoc.longitude.toString()
                                    prefs.lastSavedLocationTime = System.currentTimeMillis()

                                    onResult(freshLoc)
                                } else {
                                    Log.w(TAG, "⚠️ FusedLocation returned null, falling back to legacy LocationManager")
                                    getLegacyFreshLocation(context, cachedLoc, onResult)
                                }
                            }
                        }
                        .addOnFailureListener { e ->
                            handler.removeCallbacks(timeoutRunnable)
                            if (!resultSent) {
                                resultSent = true
                                Log.e(TAG, "❌ FusedLocation getCurrentLocation failed: ${e.message} — falling back to legacy LocationManager")
                                getLegacyFreshLocation(context, cachedLoc, onResult)
                            }
                        }
                }
            }.addOnFailureListener { e ->
                Log.e(TAG, "❌ FusedLocation lastLocation failed: ${e.message} — falling back to legacy LocationManager")
                getLegacyFreshLocation(context, null, onResult)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "❌ Error using FusedLocationProviderClient: ${e.message} — falling back to legacy LocationManager")
            getLegacyFreshLocation(context, null, onResult)
        }
    }

    private fun getLegacyFreshLocation(context: Context, cached: Location?, onResult: (Location?) -> Unit) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

        var bestCached = cached
        if (bestCached == null) {
            bestCached = getLastKnownLocation(context)
        }

        val providers = buildList {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
        }

        if (providers.isEmpty()) {
            Log.e(TAG, "❌ No legacy providers enabled — using cached")
            onResult(bestCached)
            return
        }

        Log.d(TAG, "📍 Requesting fresh legacy location from enabled providers: $providers...")
        var resultSent = false

        Handler(Looper.getMainLooper()).post {
            try {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (resultSent) return
                        resultSent = true
                        Log.d(TAG, "✅ Fresh legacy location from ${location.provider}: ${location.latitude}, ${location.longitude}")
                        
                        // Save to backup
                        val prefs = AppPreferences(context)
                        prefs.lastSavedLatitude = location.latitude.toString()
                        prefs.lastSavedLongitude = location.longitude.toString()
                        prefs.lastSavedLocationTime = System.currentTimeMillis()

                        lm.removeUpdates(this)
                        onResult(location)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                    override fun onProviderDisabled(p: String) {}
                    override fun onProviderEnabled(p: String) {}
                }

                val hasLocationPerm = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasLocationPerm) {
                    resultSent = true
                    onResult(bestCached)
                    return@post
                }

                for (provider in providers) {
                    lm.requestLocationUpdates(
                        provider, 0L, 0f, listener,
                        Looper.getMainLooper()
                    )
                }

                // 8 sec timeout
                Handler(Looper.getMainLooper()).postDelayed({
                    if (resultSent) return@postDelayed
                    resultSent = true
                    try { lm.removeUpdates(listener) } catch (e: Exception) {}
                    Log.w(TAG, "⏱ Timeout legacy — using cached: ${bestCached?.latitude}, ${bestCached?.longitude}")
                    onResult(bestCached)
                }, 8000)

            } catch (e: Exception) {
                if (resultSent) return@post
                resultSent = true
                Log.e(TAG, "❌ requestLocationUpdates legacy failed: ${e.message}")
                onResult(bestCached)
            }
        }
    }
}