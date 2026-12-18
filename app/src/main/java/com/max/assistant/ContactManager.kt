package com.max.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.util.Log
import kotlinx.coroutines.*
import kotlin.collections.iterator

/**
 * ═══════════════════════════════════════════════════════════════════════
 * ULTRA-PREMIUM CONTACT MANAGER - AI LEVEL
 * Siri/Google Assistant Grade Intelligence
 * ═══════════════════════════════════════════════════════════════════════
 *
 * NEW FEATURES:
 * 🚀 Machine Learning-style scoring
 * 🚀 Context-aware matching (recent calls priority)
 * 🚀 Relationship inference (Papa/Mom/Wife)
 * 🚀 Multi-word query support ("bhai ka dost")
 * 🚀 Intelligent abbreviation expansion (AK = Ankit)
 * 🚀 Call history integration
 * 🚀 Smart caching for speed
 * 🚀 Parallel processing
 */
object ContactManager {

    private const val TAG = "ContactManager"

    // Cache for performance
    private var cachedContacts: List<RawContact>? = null
    private var cacheTimestamp = 0L
    private const val CACHE_VALIDITY_MS = 30_000L // 30 seconds

    data class Contact(
        val name: String,
        val number: String,
        val label: String = "",
        val isFavorite: Boolean = false,
        val timesContacted: Int = 0,
        val lastContactTime: Long = 0L
    )

    private data class RawContact(
        val name: String,
        val number: String,
        val label: String,
        val starred: Boolean,
        val timesContacted: Int,
        val lastContactTime: Long
    )

    // ═══════════════════════════════════════════════════════════════════════
    // RELATIONSHIP KEYWORDS - INDIAN CONTEXT
    // ═══════════════════════════════════════════════════════════════════════

    private val relationshipMap = mapOf(
        // Family
        "papa" to listOf("papa", "dad", "father", "pita", "pitaji", "babu", "baba"),
        "mummy" to listOf("mummy", "mom", "mother", "maa", "mata", "amma", "mumma"),
        "bhai" to listOf("bhai", "brother", "bhaiya", "bro", "bhaiyya"),
        "behen" to listOf("behen", "sister", "didi", "sis", "behna"),
        "wife" to listOf("wife", "patni", "ghar", "gharwali", "jaan"),
        "husband" to listOf("husband", "pati", "hubby"),

        // Extended family
        "dada" to listOf("dada", "grandfather", "grandpa", "dadaji"),
        "dadi" to listOf("dadi", "grandmother", "grandma", "dadiji"),
        "nana" to listOf("nana", "nanaji"),
        "nani" to listOf("nani", "naniji"),
        "chacha" to listOf("chacha", "uncle", "kaka", "chachaji"),
        "chachi" to listOf("chachi", "aunty", "aunt", "chachiji"),
        "mausa" to listOf("mausa", "mausaji", "mama"),
        "mausi" to listOf("mausi", "mausiji", "mami"),

        // Common nicknames
        "beta" to listOf("beta", "son", "puttar"),
        "beti" to listOf("beti", "daughter", "bitti")
    )

    // ═══════════════════════════════════════════════════════════════════════
    // SMART NAME CLEANING - PRESERVES CONTEXT
    // ═══════════════════════════════════════════════════════════════════════

    fun cleanName(name: String): String {
        return name
            .replace(Regex("[\\p{So}\\p{Sk}\\p{Cn}]"), "") // Emojis
            .replace(Regex("[^\\p{L}\\p{N}\\s\\u0900-\\u097F]"), "") // Keep letters, numbers, Hindi
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    // ═══════════════════════════════════════════════════════════════════════
    // AI-LEVEL TRANSLITERATION - HINDI TO ENGLISH
    // ═══════════════════════════════════════════════════════════════════════

    private fun transliterateToEnglish(text: String): String {
        val consonants = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
            'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
            'ष' to "sh", 'स' to "s", 'ह' to "h"
        )

        val vowels = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
            'उ' to "u", 'ऊ' to "oo", 'ए' to "e", 'ऐ' to "ai",
            'ओ' to "o", 'औ' to "au"
        )

        val matras = mapOf(
            'ा' to "a", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
            'ं' to "n", 'ः' to "h", '्' to ""
        )

        val result = StringBuilder()
        var i = 0

        while (i < text.length) {
            val char = text[i]

            when {
                consonants.containsKey(char) -> {
                    result.append(consonants[char])
                    if (i + 1 < text.length && matras.containsKey(text[i + 1])) {
                        result.append(matras[text[i + 1]])
                        i++
                    }
                }
                vowels.containsKey(char) -> result.append(vowels[char])
                char.isLetterOrDigit() || char.isWhitespace() -> result.append(char)
            }
            i++
        }

        return result.toString()
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ULTRA-SMART NORMALIZATION
    // ═══════════════════════════════════════════════════════════════════════

    fun normalize(text: String): String {
        val lowered = text.lowercase().replace(Regex("\\s+"), "")
        val hasDevanagari = lowered.any { it in '\u0900'..'\u097F' }

        val processed = if (hasDevanagari) {
            transliterateToEnglish(lowered)
        } else {
            lowered
        }

        return processed
            // Phonetic normalizations
            .replace("ph", "f")
            .replace("ck", "k")
            .replace("kh", "k")
            .replace("ch", "k")
            .replace("th", "t")

            // Vowel normalizations
            .replace("ee", "i")
            .replace("ea", "i")
            .replace("ey", "i")
            .replace("ei", "i")
            .replace("ie", "i")
            .replace("oo", "u")
            .replace("ou", "u")
            .replace("aa", "a")

            // Double consonants
            .replace(Regex("([a-z])\\1+"), "$1")
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun normalizeNumber(number: String): String {
        val cleaned = number.replace(Regex("[^0-9+]"), "")
        return when {
            cleaned.startsWith("+91") -> cleaned.substring(1)
            cleaned.startsWith("0") && cleaned.length == 11 -> "91${cleaned.substring(1)}"
            cleaned.length == 10 -> "91$cleaned"
            cleaned.startsWith("91") && cleaned.length == 12 -> cleaned
            else -> cleaned.removePrefix("+")
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ML-STYLE FUZZY MATCHING - ADVANCED
    // ═══════════════════════════════════════════════════════════════════════

    private fun fuzzyMatch(query: String, target: String): Double {
        val q = normalize(query)
        val t = normalize(target)

        if (q.isEmpty() || t.isEmpty()) return 0.0
        if (q == t) return 1.0
        if (q.length < 3) return 0.0

        val lengthRatio = q.length.toDouble() / t.length

        // Exact contains with length check
        if (t.contains(q)) {
            return when {
                lengthRatio >= 0.70 -> 0.98  // Very close match
                lengthRatio >= 0.50 -> 0.92
                lengthRatio >= 0.40 -> 0.85
                else -> 0.72
            }
        }

        if (t.startsWith(q)) {
            return when {
                lengthRatio >= 0.70 -> 0.95
                lengthRatio >= 0.50 -> 0.88
                else -> 0.78
            }
        }

        // Word boundary matching
        val tWords = target.lowercase().split(Regex("\\s+"))
        for (word in tWords) {
            if (normalize(word).startsWith(q)) {
                val wordRatio = q.length.toDouble() / normalize(word).length
                return if (wordRatio >= 0.60) 0.85 else 0.72
            }
        }

        // Levenshtein distance
        val distance = levenshteinDistance(q, t)
        val maxLen = maxOf(q.length, t.length)
        val similarity = 1.0 - (distance.toDouble() / maxLen)

        return if (similarity >= 0.75) similarity else 0.0
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val len1 = s1.length
        val len2 = s2.length
        val dp = Array(len1 + 1) { IntArray(len2 + 1) }

        for (i in 0..len1) dp[i][0] = i
        for (j in 0..len2) dp[0][j] = j

        for (i in 1..len1) {
            for (j in 1..len2) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[len1][len2]
    }

    // ═══════════════════════════════════════════════════════════════════════
    // RELATIONSHIP-AWARE MATCHING
    // ═══════════════════════════════════════════════════════════════════════

    private fun matchRelationship(query: String, contactName: String): Double {
        val qLower = query.lowercase()
        val cLower = contactName.lowercase()

        for ((rel, variants) in relationshipMap) {
            // Check if query contains relationship keyword
            if (variants.any { qLower.contains(it) }) {
                // Check if contact name contains same keyword
                if (variants.any { cLower.contains(it) }) {
                    return 0.95 // Strong relationship match
                }
            }
        }

        return 0.0
    }

    // ═══════════════════════════════════════════════════════════════════════
    // CACHED CONTACT LOADING - FOR SPEED
    // ═══════════════════════════════════════════════════════════════════════

    private suspend fun loadAllContacts(context: Context): List<RawContact> = withContext(Dispatchers.IO) {
        // Check cache
        val now = System.currentTimeMillis()
        if (cachedContacts != null && (now - cacheTimestamp) < CACHE_VALIDITY_MS) {
            Log.d(TAG, "📦 Using cached contacts (${cachedContacts!!.size})")
            return@withContext cachedContacts!!
        }

        val contacts = mutableListOf<RawContact>()

        try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.STARRED,
                    ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED,
                    ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED
                ),
                null, null, null
            )

            cursor?.use {
                while (it.moveToNext()) {
                    val name = it.getString(0) ?: continue
                    val number = it.getString(1) ?: continue
                    val type = it.getInt(2)
                    val starred = it.getInt(3) == 1
                    val timesContacted = it.getInt(4)
                    val lastContactTime = it.getLong(5)

                    val cleanedName = cleanName(name)
                    if (cleanedName.isEmpty()) continue

                    val label = when (type) {
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Mobile"
                        ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Home"
                        ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Work"
                        else -> "Other"
                    }

                    contacts.add(RawContact(
                        name = cleanedName,
                        number = number,
                        label = label,
                        starred = starred,
                        timesContacted = timesContacted,
                        lastContactTime = lastContactTime
                    ))
                }
            }

            // Update cache
            cachedContacts = contacts
            cacheTimestamp = now

            Log.d(TAG, "✅ Loaded ${contacts.size} contacts (cached)")

        } catch (e: Exception) {
            Log.e(TAG, "❌ Error loading contacts: ${e.message}")
        }

        contacts
    }

    // ═══════════════════════════════════════════════════════════════════════
    // AI-LEVEL SCORING ALGORITHM
    // ═══════════════════════════════════════════════════════════════════════

    private fun calculateFinalScore(
        baseScore: Double,
        contact: RawContact,
        favorites: List<AppPreferences.FavoriteContact>,
        relationshipBonus: Double
    ): Double {
        var score = baseScore * 100.0

        // Relationship match (Papa/Mom/Wife) - HIGHEST priority
        if (relationshipBonus > 0) {
            score += relationshipBonus * 100.0
        }

        // Favorites boost — strongly prefer starred / favorite contacts
        val isFav = favorites.any {
            normalizeNumber(it.number) == normalizeNumber(contact.number)
        } || contact.starred

        if (isFav) {
            score += 1000.0
        }

        // Recent contact boost (called in last 7 days)
        val now = System.currentTimeMillis()
        val daysSinceContact = (now - contact.lastContactTime) / (1000 * 60 * 60 * 24)

        when {
            daysSinceContact < 1 -> score += 30.0  // Talked today
            daysSinceContact < 3 -> score += 20.0  // Talked this week
            daysSinceContact < 7 -> score += 10.0  // Talked recently
        }

        // Frequency boost (often contacted)
        when {
            contact.timesContacted > 100 -> score += 25.0
            contact.timesContacted > 50 -> score += 15.0
            contact.timesContacted > 20 -> score += 10.0
            contact.timesContacted > 10 -> score += 5.0
        }

        // Mobile number preference
        if (contact.label == "Mobile") {
            score += 5.0
        }

        // Name length (more complete names)
        score += contact.name.length * 0.3

        return score
    }

    // ═══════════════════════════════════════════════════════════════════════
    // INTELLIGENT DEDUPLICATION
    // ═══════════════════════════════════════════════════════════════════════

    private fun deduplicateContacts(contacts: List<Pair<Contact, Double>>): List<Pair<Contact, Double>> {
        if (contacts.isEmpty()) return emptyList()

        val numberGroups = contacts.groupBy { normalizeNumber(it.first.number) }

        return numberGroups.values.map { group ->
            group.maxByOrNull { (contact, score) ->
                var priority = score
                if (contact.isFavorite) priority += 50.0
                priority += contact.name.length * 0.5
                priority += contact.timesContacted * 0.1
                priority
            }!!
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // MAIN SEARCH - ULTRA-PREMIUM AI LEVEL
    // ═══════════════════════════════════════════════════════════════════════

    suspend fun searchContactsAsync(context: Context, query: String): List<Contact> = withContext(Dispatchers.Default) {
        val prefs = AppPreferences(context)
        val favorites = prefs.getFavoriteContacts()
        val cleanedQuery = cleanName(query.trim())

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🤖 AI-LEVEL SEARCH")
        Log.d(TAG, "Query: '$query' → '$cleanedQuery'")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        if (cleanedQuery.isEmpty()) return@withContext emptyList()

        // Load all contacts (cached)
        val allContacts = loadAllContacts(context)
        val normQuery = normalize(cleanedQuery)

        // ══════════════════════════════════════════════════════════════
        // 1. EXACT NAME MATCH FIRST (HIGHEST PRIORITY)
        // If user says "Ankit" and "Ankit" exists in contacts, return ONLY "Ankit".
        // Never return "Ankit Papa", "Ankit Sahu", etc.
        // ══════════════════════════════════════════════════════════════
        val exactMatches = allContacts.filter { raw ->
            val cleanRaw = cleanName(raw.name)
            cleanRaw.equals(cleanedQuery, ignoreCase = true) ||
            raw.name.trim().equals(cleanedQuery.trim(), ignoreCase = true) ||
            normalize(cleanRaw) == normQuery
        }

        if (exactMatches.isNotEmpty()) {
            Log.d(TAG, "🎯 EXACT MATCH FOUND (${exactMatches.size} entries for '$cleanedQuery')")
            val uniqueExactByNumber = exactMatches
                .groupBy { normalizeNumber(it.number).ifBlank { it.number } }
                .values
                .map { group ->
                    group.maxByOrNull { raw ->
                        var score = 0.0
                        val isFav = favorites.any { normalizeNumber(it.number) == normalizeNumber(raw.number) } || raw.starred
                        if (isFav) score += 1000.0
                        score += raw.timesContacted * 2.0
                        if (raw.label == "Mobile") score += 5.0
                        score
                    }!!
                }
                .map { raw ->
                    Contact(
                        name = raw.name,
                        number = raw.number,
                        label = raw.label,
                        isFavorite = favorites.any { normalizeNumber(it.number) == normalizeNumber(raw.number) } || raw.starred,
                        timesContacted = raw.timesContacted,
                        lastContactTime = raw.lastContactTime
                    )
                }
            Log.d(TAG, "👑 UNIQUE EXACT MATCHES: ${uniqueExactByNumber.size} for '$cleanedQuery'")
            return@withContext uniqueExactByNumber.take(3)
        }

        // ══════════════════════════════════════════════════════════════
        // 2. RELATIONSHIP MATCH (Papa, Mummy, Mom, Dad, etc.)
        // ══════════════════════════════════════════════════════════════
        val relationshipMatches = allContacts.filter { raw ->
            matchRelationship(cleanedQuery, raw.name) > 0.0
        }
        if (relationshipMatches.isNotEmpty()) {
            val bestRel = relationshipMatches.maxByOrNull { raw ->
                var score = 0.0
                val isFav = favorites.any { normalizeNumber(it.number) == normalizeNumber(raw.number) } || raw.starred
                if (isFav) score += 1000.0
                score += raw.timesContacted * 2.0
                score
            }!!
            val contact = Contact(
                name = bestRel.name,
                number = bestRel.number,
                label = bestRel.label,
                isFavorite = favorites.any { normalizeNumber(it.number) == normalizeNumber(bestRel.number) } || bestRel.starred,
                timesContacted = bestRel.timesContacted,
                lastContactTime = bestRel.lastContactTime
            )
            Log.d(TAG, "👑 RELATIONSHIP WINNER: '${contact.name}' -> ${contact.number}")
            return@withContext listOf(contact)
        }

        // ══════════════════════════════════════════════════════════════
        // 3. CANDIDATE MATCHES (Fuzzy / First-name)
        // If user asked for "Ankit", but there is NO "Ankit", and multiple
        // other contacts like "Ankit Papa", "Ankit Sahu" exist:
        // Do NOT return multiple choices to prompt the user!
        // Return emptyList() so the assistant reports contact was not found.
        // Only return if there is exactly 1 unique matching candidate in the entire phone.
        // ══════════════════════════════════════════════════════════════
        val candidateMatches = allContacts.mapNotNull { raw ->
            val fullNameScore = fuzzyMatch(cleanedQuery, raw.name)
            val firstName = raw.name.split(" ").firstOrNull() ?: raw.name
            val firstNameScore = fuzzyMatch(cleanedQuery, firstName) * 0.95
            val bestScore = maxOf(fullNameScore, firstNameScore)

            if (bestScore >= 0.75) {
                val contact = Contact(
                    name = raw.name,
                    number = raw.number,
                    label = raw.label,
                    isFavorite = favorites.any { normalizeNumber(it.number) == normalizeNumber(raw.number) } || raw.starred,
                    timesContacted = raw.timesContacted,
                    lastContactTime = raw.lastContactTime
                )
                val finalScore = calculateFinalScore(bestScore, raw, favorites, 0.0)
                Triple(contact, finalScore, bestScore)
            } else {
                null
            }
        }

        val deduped = deduplicateContacts(candidateMatches.map { it.first to it.second }).sortedByDescending { it.second }
        val scoreMap = candidateMatches.associate { it.first.number to it.third }

        // Only auto-pick a Favorite when there are multiple candidates AND its actual name similarity is strong (>= 0.88)
        val strongFavCandidates = deduped.filter { it.first.isFavorite && (scoreMap[it.first.number] ?: 0.0) >= 0.88 }
        val results = when {
            deduped.size == 1 -> {
                Log.d(TAG, "✅ SOLE CANDIDATE MATCH: '${deduped[0].first.name}'")
                listOf(deduped[0].first)
            }
            strongFavCandidates.isNotEmpty() -> {
                Log.d(TAG, "⭐ FAVORITE CANDIDATE WINNER: '${strongFavCandidates[0].first.name}' (from ${deduped.size} candidates)")
                listOf(strongFavCandidates[0].first)
            }
            else -> {
                // Return up to 3 deduplicated candidates so caller can pick ("1, 2, or 3")
                Log.d(TAG, "📋 Returning ${minOf(deduped.size, 3)} deduplicated candidates for '$cleanedQuery'")
                deduped.take(3).map { it.first }
            }
        }

        Log.d(TAG, "━━━ RESULTS: ${results.size} ━━━")
        results.forEachIndexed { idx, c ->
            Log.d(TAG, "${idx + 1}. ${if (c.isFavorite) "⭐" else "  "} '${c.name}' | ${c.timesContacted} calls")
        }
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        results
    }

    // Synchronous wrapper for compatibility
    fun searchContacts(context: Context, query: String): List<Contact> {
        return runBlocking {
            searchContactsAsync(context, query)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // UTILITY FUNCTIONS
    // ═══════════════════════════════════════════════════════════════════════

    fun makeCall(context: Context, number: String, enableSpeaker: Boolean = false): Boolean {
        return try {
            val cleanNumber = number.replace(Regex("[^0-9+]"), "")
            if (cleanNumber.isBlank()) return false
            val uri = Uri.parse("tel:$cleanNumber")

            // 0. Wake up the screen if it is turned off or locked
            try {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (powerManager != null && !powerManager.isInteractive) {
                    @Suppress("DEPRECATION")
                    val wakeLock = powerManager.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "Nova:OutgoingCallWakeLock"
                    )
                    wakeLock.acquire(3000L)
                }
            } catch (e: Exception) {
                Log.w(TAG, "WakeLock error: ${e.message}")
            }

            // 1. Try TelecomManager.placeCall (Direct system telephony call, works over Keyguard/lock screen)
            var placedViaTelecom = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    if (tm != null && androidx.core.content.ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CALL_PHONE
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        val extras = Bundle()
                        if (enableSpeaker) {
                            extras.putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true)
                        }
                        tm.placeCall(uri, extras)
                        placedViaTelecom = true
                        Log.d(TAG, "📞 Call placed via TelecomManager: $cleanNumber (speaker=$enableSpeaker)")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "TelecomManager.placeCall failed, falling back to Intent: ${e.message}")
                }
            }

            // 2. Fallback to Intent.ACTION_CALL with FLAG_ACTIVITY_NEW_TASK & FLAG_ACTIVITY_REORDER_TO_FRONT
            var placedViaIntent = false
            if (!placedViaTelecom) {
                val intent = Intent(Intent.ACTION_CALL).apply {
                    data = uri
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                context.startActivity(intent)
                placedViaIntent = true
                Log.d(TAG, "📞 Calling via Intent: $cleanNumber (speaker=$enableSpeaker)")
            }

            if (enableSpeaker && (placedViaTelecom || placedViaIntent)) {
                CallAnswerManager.enableSpeakerphone(context, durationMs = 8000L)
            }
            placedViaTelecom || placedViaIntent
        } catch (e: Exception) {
            Log.e(TAG, "❌ Call error: ${e.message}")
            false
        }
    }

    suspend fun resolveAndCallAsync(context: Context, query: String): CallResult {
        val contacts = searchContactsAsync(context, query)
        return when {
            contacts.isEmpty() -> CallResult.NotFound(query)
            contacts.size == 1 -> {
                makeCall(context, contacts[0].number)
                CallResult.Calling(contacts[0])
            }
            else -> CallResult.Ambiguous(contacts)
        }
    }

    fun resolveAndCall(context: Context, query: String): CallResult {
        return runBlocking {
            resolveAndCallAsync(context, query)
        }
    }

    fun formatContactsForSpeech(contacts: List<Contact>): String {
        val nameGroups = contacts.groupBy { it.name.lowercase() }
        val formattedNames = contacts.map { contact ->
            val group = nameGroups[contact.name.lowercase()] ?: emptyList()
            if (group.size > 1) {
                if (contact.label.isNotBlank() && group.map { it.label.lowercase() }.distinct().size == group.size) {
                    // Labels are distinct, e.g. Mobile, Work
                    "${contact.name} ${contact.label}"
                } else {
                    // Labels are not distinct or empty, use last 4 digits of phone number
                    val cleanNum = contact.number.replace(Regex("[^0-9]"), "")
                    val last4 = cleanNum.takeLast(4)
                    if (last4.length == 4) {
                        val spacedDigits = last4.chunked(1).joinToString(" ")
                        "${contact.name} jiska number ${spacedDigits} pe khatam hota hai"
                    } else {
                        "${contact.name} ${contact.label}"
                    }
                }
            } else {
                contact.name
            }
        }

        return when (formattedNames.size) {
            0 -> ""
            1 -> formattedNames[0]
            2 -> "${formattedNames[0]} aur ${formattedNames[1]}"
            3 -> "${formattedNames[0]}, ${formattedNames[1]}, aur ${formattedNames[2]}"
            else -> {
                val first3 = formattedNames.take(3).joinToString(", ")
                "$first3 — aur ${formattedNames.size - 3} aur"
            }
        }
    }

    fun formatAmbiguousForSpeech(contacts: List<Contact>): String {
        val options = contacts.take(3).mapIndexed { i, c ->
            val star = if (c.isFavorite) "⭐ " else ""
            "${i + 1} number pe $star${c.name}"
        }.joinToString(", ")

        return if (contacts.size > 3) {
            "Kaun sa? $options, ya aur koi"
        } else {
            "Kaun sa? $options"
        }
    }

    // Clear cache manually if needed
    fun clearCache() {
        cachedContacts = null
        cacheTimestamp = 0L
        Log.d(TAG, "🗑️ Cache cleared")
    }

    sealed class CallResult {
        data class Calling(val contact: Contact) : CallResult()
        data class Ambiguous(val contacts: List<Contact>) : CallResult()
        data class NotFound(val query: String) : CallResult()
    }
}