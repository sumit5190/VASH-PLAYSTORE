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

    // ══════════════════════════════════════════════════════
    // WEATHER FETCH
    // ══════════════════════════════════════════════════════

    fun getWeather(context: Context, onResult: (String) -> Unit) {
        val prefs = AppPreferences(context)
        val apiKey = prefs.openWeatherApiKey.trim()

        if (apiKey.isBlank()) {
            onResult("Boss, weather ke liye OpenWeatherMap API key set karo Settings mein!")
            return
        }

        // Fresh location lo — cached nahi toh wait karo
        getFreshLocation(context) { location ->
            val executor = Executors.newSingleThreadExecutor()
            executor.execute {
                try {
                    val url = if (location != null) {
                        Log.d(TAG, "📍 Using GPS location: ${location.latitude}, ${location.longitude}")
                        "$BASE_URL?lat=${location.latitude}&lon=${location.longitude}&appid=$apiKey&units=metric&lang=en"
                    } else {
                        // Fallback: prefs city
                        val city = prefs.weatherCity.ifBlank { "Ahmedabad,IN" }
                        Log.d(TAG, "📍 No location — using city: $city")
                        "$BASE_URL?q=$city&appid=$apiKey&units=metric&lang=en"
                    }

                    Log.d(TAG, "🌤 Fetching: $url")
                    val response = URL(url).readText()
                    val json = JSONObject(response)

                    val cod = json.optInt("cod", 200)
                    if (cod != 200) {
                        val errMsg = json.optString("message", "unknown error")
                        onResult("Boss, weather nahi mila — $errMsg")
                        return@execute
                    }

                    onResult(parseWeather(json))
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Weather fetch failed: ${e.message}")
                    onResult("Boss, weather abhi nahi mil raha — internet check karo!")
                }
            }
        }
    }

    // ══════════════════════════════════════════════════════
    // CURRENT LOCATION WEATHER
    // ══════════════════════════════════════════════════════

    fun getCurrentLocationWeather(context: Context, onResult: (String) -> Unit) {
        val prefs = AppPreferences(context)
        val apiKey = prefs.openWeatherApiKey.trim()
        if (apiKey.isBlank()) {
            onResult("Boss, weather ke liye OpenWeatherMap API key set karo Settings mein!")
            return
        }

        // Fresh location lo — cached nahi toh wait karo
        getFreshLocation(context) { location ->
            if (location == null) {
                onResult("Boss, location nahi mili — GPS on hai? Ek baar Google Maps kholo phir try karo.")
                return@getFreshLocation
            }

            val executor = Executors.newSingleThreadExecutor()
            executor.execute {
                try {
                    val url = "$BASE_URL?lat=${location.latitude}&lon=${location.longitude}&appid=$apiKey&units=metric&lang=en"
                    Log.d(TAG, "📍 Current location weather: $url")
                    val response = URL(url).readText()
                    val json = JSONObject(response)
                    onResult(parseWeather(json))
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Current location weather failed: ${e.message}")
                    onResult("Boss, weather nahi mila — internet check karo!")
                }
            }
        }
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