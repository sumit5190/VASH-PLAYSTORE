package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

object AppLaunchManager {
    private const val TAG = "AppLaunchManager"

    data class AppEntry(
        val label: String,
        val normalizedLabel: String,
        val packageName: String,
        val isSystemApp: Boolean
    )

    private val cache = CopyOnWriteArrayList<AppEntry>()
    private var isInitialized = false
    private var receiverRegistered = false

    private val speechAliases = mapOf(
        "whatsapp" to listOf("whatsapp", "whats app", "what's app", "what sap", "whatsap", "व्हाट्सएप", "व्हाट्सऐप", "व्हाट्स एप"),
        "youtube" to listOf("youtube", "you tube", "you-tube", "yt", "यूट्यूब", "यू ट्यूब"),
        "instagram" to listOf("instagram", "insta gram", "insta", "इन्स्टाग्राम", "इंस्टाग्राम"),
        "facebook" to listOf("facebook", "face book", "fb", "फेसबुक"),
        "chrome" to listOf("chrome", "google chrome", "क्रोम"),
        "maps" to listOf("maps", "google maps", "google map", "map", "नक्शा", "गूगल मैप", "गूगल मैपs", "गूगल मैप्स", "नक्शे"),
        "gmail" to listOf("gmail", "g mail", "जीमेल"),
        "spotify" to listOf("spotify", "spotifying"),
        "settings" to listOf("settings", "setting", "सेटिंग", "सेटिंगs", "सेटिंग्स"),
        "calculator" to listOf("calculator", "calc", "कैलकुलेटर"),
        "camera" to listOf("camera", "कैमरा"),
        "photos" to listOf("photos", "gallery", "google photos", "photo", "गैलरी"),
        "phone" to listOf("phone", "dialer", "calls", "फ़ोन", "फोन", "डायलर"),
        "contacts" to listOf("contacts"),
        "messages" to listOf("messages", "sms", "message", "मैसेज", "मैसेजेस", "संदेश"),
        "clock" to listOf("clock", "घड़ी"),
        "files" to listOf("files", "file manager", "फाइलें", "फाइल्स")
    )

    fun init(context: Context) {
        val appContext = context.applicationContext
        // Synchronously load cache on first init to avoid race conditions
        // where launchApp() is called before the async cache is ready
        if (!isInitialized) {
            isInitialized = true
            refreshCache(appContext)
            // Register receiver in background (does not affect app launching)
            CoroutineScope(Dispatchers.IO).launch {
                registerPackageReceiver(appContext)
            }
        }
    }

    private fun registerPackageReceiver(context: Context) {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            context.registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent?) {
                    Log.d(TAG, "📦 Package broadcast received: ${intent?.action}. Refreshing app cache...")
                    CoroutineScope(Dispatchers.IO).launch {
                        refreshCache(ctx)
                    }
                }
            }, filter)
            receiverRegistered = true
            Log.d(TAG, "✅ Registered dynamic package broadcast receiver")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to register package receiver: ${e.message}")
        }
    }

    @Synchronized
    private fun refreshCache(context: Context) {
        Log.d(TAG, "🔄 Refreshing installed apps cache...")
        val pm = context.packageManager

        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).ifEmpty {
            pm.queryIntentActivities(intent, 0)
        }

        val entries = mutableListOf<AppEntry>()
        for (info in resolveInfos) {
            val packageName = info.activityInfo.packageName
            val label = info.loadLabel(pm).toString()
            val isSystemApp = (info.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0

            val normalized = normalizeLabel(label)
            entries.add(AppEntry(label, normalized, packageName, isSystemApp))
        }

        cache.clear()
        cache.addAll(entries)
        Log.d(TAG, "✅ App cache refreshed. Total apps: ${cache.size}")
    }

    fun normalizeLabel(label: String): String {
        return label.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), "") // Strip punctuation
            .replace(Regex("\\s+"), " ")        // Single spaces
            .trim()
    }

    private fun resolveSpeechAlias(query: String): String {
        val q = query.trim().lowercase()
        for ((canonical, aliases) in speechAliases) {
            if (aliases.any { it.equals(q, ignoreCase = true) || normalizeLabel(it) == normalizeLabel(q) || normalizeLabel(it).replace(" ", "") == normalizeLabel(q).replace(" ", "") }) {
                return canonical
            }
        }
        return q
    }

    fun findMatchingApps(context: Context, rawQuery: String): List<AppEntry> {
        init(context)

        val normalizedQuery = normalizeLabel(rawQuery)
        val aliasResolvedQuery = normalizeLabel(resolveSpeechAlias(rawQuery))

        val allQueries = listOf(normalizedQuery, aliasResolvedQuery).distinct()

        val tier1 = mutableListOf<AppEntry>()
        val tier2 = mutableListOf<AppEntry>()
        val tier3 = mutableListOf<AppEntry>()

        for (entry in cache) {
            for (q in allQueries) {
                if (q.isEmpty()) continue

                val labelNoSpace = entry.normalizedLabel.replace(" ", "")
                val qNoSpace = q.replace(" ", "")

                // Tier 1: Exact Match (with or without spaces)
                if (entry.normalizedLabel == q || labelNoSpace == qNoSpace) {
                    if (!tier1.contains(entry)) tier1.add(entry)
                }
                // Tier 2: Starts with or Ends with
                else if (entry.normalizedLabel.startsWith(q) || 
                         entry.normalizedLabel.endsWith(q) || 
                         labelNoSpace.startsWith(qNoSpace) || 
                         labelNoSpace.endsWith(qNoSpace)) {
                    if (!tier2.contains(entry)) tier2.add(entry)
                }
                // Tier 3: Substring
                else if (entry.normalizedLabel.contains(q) || q.contains(entry.normalizedLabel)) {
                    if (!tier3.contains(entry)) tier3.add(entry)
                }
            }
        }

        return when {
            tier1.isNotEmpty() -> tier1
            tier2.isNotEmpty() -> tier2
            else -> tier3
        }
    }

    fun launchApp(context: Context, appName: String): String {
        var rawQuery = appName.trim()
        Log.d(TAG, "[OPEN_APP_REQUEST]\nRequested App: $rawQuery")
        Log.d(TAG, "[APP_RESOLUTION_STARTED]")

        // Support Hindi / Non-ASCII translation fallback
        val hasNonAscii = rawQuery.any { it.code > 127 }
        if (hasNonAscii) {
            Log.d(TAG, "Query contains non-ASCII characters, translating to English...")
            try {
                val translated = runBlocking {
                    TranslationManager.translate(rawQuery, sourceLang = "auto", targetLang = "en")
                }.lowercase().trim()
                Log.d(TAG, "Translated query: '$translated'")
                if (translated.isNotEmpty()) {
                    rawQuery = translated
                }
            } catch (e: Exception) {
                Log.e(TAG, "Translation fallback error: ${e.message}")
            }
        }

        val normalizedQuery = normalizeLabel(rawQuery)
        if (normalizedQuery.isEmpty()) {
            Log.w(TAG, "[APP_RESOLUTION_FAILED]\nRequested: $rawQuery\nReason: Query is empty")
            return JSONObject().apply {
                put("success", false)
                put("requestedName", appName)
                put("reason", "Query is empty")
            }.toString()
        }

        // Ensure cache is loaded (synchronous if first call was from a background thread
        // that completed before init set isInitialized=true, do a safety check here)
        if (cache.isEmpty()) {
            Log.w(TAG, "Cache is empty — running synchronous refresh before lookup")
            refreshCache(context)
        }

        // Find matches
        val matches = findMatchingApps(context, rawQuery)

        if (matches.isEmpty()) {
            // Try system intent fallback
            Log.d(TAG, "No match in installed apps cache. Trying system intents...")
            val systemIntentResult = trySystemIntent(context, rawQuery)
            if (systemIntentResult != null) {
                return systemIntentResult
            }

            Log.w(TAG, "[APP_RESOLUTION_FAILED]\nRequested: $rawQuery\n[APP_NOT_INSTALLED]")
            return JSONObject().apply {
                put("success", false)
                put("requestedName", appName)
                put("reason", "Application not found")
            }.toString()
        }

        if (matches.size > 1) {
            val matchNames = matches.map { it.label }
            Log.w(TAG, "[APP_RESOLUTION_FAILED]\nRequested: $rawQuery\nReason: Ambiguous matches: $matchNames")
            return JSONObject().apply {
                put("success", false)
                put("requestedName", appName)
                put("reason", "ambiguous")
                put("matches", JSONArray(matchNames))
            }.toString()
        }

        // Exactly one match
        val match = matches[0]
        Log.d(TAG, "[INSTALLED_APP_MATCH]\nRequested: $rawQuery\nResolved: ${match.label}\nPackage: ${match.packageName}")

        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(match.packageName)
        if (launchIntent == null) {
            Log.w(TAG, "[LAUNCH_INTENT_NOT_FOUND]")
            return JSONObject().apply {
                put("success", false)
                put("requestedName", appName)
                put("reason", "Launch intent not found")
            }.toString()
        }

        Log.d(TAG, "[LAUNCH_INTENT_FOUND]")

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        return try {
            Log.d(TAG, "[APP_LAUNCH_STARTED]")
            context.startActivity(launchIntent)
            Log.d(TAG, "[APP_LAUNCH_SUCCESS]")
            JSONObject().apply {
                put("success", true)
                put("requestedName", appName)
                put("resolvedAppName", match.label)
                put("packageName", match.packageName)
                put("action", "opened")
            }.toString()
        } catch (e: Exception) {
            Log.e(TAG, "[APP_LAUNCH_FAILED]\nReason: ${e.message}")
            JSONObject().apply {
                put("success", false)
                put("requestedName", appName)
                put("reason", "Launch failed: ${e.message}")
            }.toString()
        }
    }

    private fun trySystemIntent(context: Context, rawQuery: String): String? {
        val name = rawQuery.lowercase().trim()
        val intent = when {
            name.contains("camera")                                -> Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            name.contains("setting")                               -> Intent(Settings.ACTION_SETTINGS)
            name.contains("gallery") || name.contains("photo")     -> Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
            name.contains("dial") || name == "phone"               -> Intent(Intent.ACTION_DIAL)
            name.contains("contact")                               -> Intent(Intent.ACTION_VIEW).apply { data = Uri.parse("content://contacts/people/") }
            name.contains("message") || name == "sms"              -> Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_MESSAGING) }
            name.contains("browser") || name.contains("internet")  -> Intent(Intent.ACTION_VIEW).apply { data = Uri.parse("http://") }
            else                                                   -> return null
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        val pm = context.packageManager
        val resolveInfo = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        if (resolveInfo != null) {
            val resolvedName = when {
                name.contains("camera") -> "Camera"
                name.contains("setting") -> "Settings"
                name.contains("gallery") || name.contains("photo") -> "Photos"
                name.contains("dial") || name == "phone" -> "Phone"
                name.contains("contact") -> "Contacts"
                name.contains("message") || name == "sms" -> "Messages"
                else -> resolveInfo.loadLabel(pm).toString()
            }

            return try {
                Log.d(TAG, "[APP_LAUNCH_STARTED] (System Intent)")
                context.startActivity(intent)
                Log.d(TAG, "[APP_LAUNCH_SUCCESS] (System Intent)")
                JSONObject().apply {
                    put("success", true)
                    put("requestedName", rawQuery)
                    put("resolvedAppName", resolvedName)
                    put("packageName", resolveInfo.activityInfo.packageName)
                    put("action", "opened")
                }.toString()
            } catch (e: Exception) {
                Log.e(TAG, "[APP_LAUNCH_FAILED] (System Intent)\nReason: ${e.message}")
                null
            }
        }
        return null
    }

    fun clearCache() {
        cache.clear()
    }
}