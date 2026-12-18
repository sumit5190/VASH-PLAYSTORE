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
import com.max.assistant.entity.EntityCandidate
import com.max.assistant.entity.EntityType
import com.max.assistant.entity.HybridMatcher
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
        val lastContactTime: Long = 0L,
        val contactId: String = "",
        val lookupKey: String = "",
        val rawName: String = name,
        val relevanceScore: Double = 0.0
    )

    private data class RawContact(
        val name: String,
        val rawName: String,
        val number: String,
        val label: String,
        val starred: Boolean,
        val timesContacted: Int,
        val lastContactTime: Long,
        val contactId: String,
        val lookupKey: String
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
                    ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED,
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY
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
                    val contactId = it.getString(6) ?: ""
                    val lookupKey = it.getString(7) ?: ""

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
                        rawName = name.trim(),
                        number = number,
                        label = label,
                        starred = starred,
                        timesContacted = timesContacted,
                        lastContactTime = lastContactTime,
                        contactId = contactId,
                        lookupKey = lookupKey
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
        val rawQuery = query.trim()
        val cleanedQuery = cleanName(rawQuery)

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🤖 HYBRID BROAD CONTACT SEARCH")
        Log.d(TAG, "Query: '$rawQuery' → '$cleanedQuery'")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        if (rawQuery.isEmpty() && cleanedQuery.isEmpty()) return@withContext emptyList()

        val allContacts = loadAllContacts(context)
        val effectiveQuery = rawQuery.ifBlank { cleanedQuery }

        // 1. Score ALL contacts using HybridMatcher + relationship awareness (no early short-circuit)
        val scoredCandidates = allContacts.mapNotNull { raw ->
            val (hybridScore, _) = HybridMatcher.scoreForDiscovery(effectiveQuery, raw.rawName)
            val relScore = matchRelationship(effectiveQuery, raw.rawName)
            val bestBaseScore = maxOf(hybridScore, relScore)

            if (bestBaseScore >= 0.65) {
                val isFav = favorites.any { normalizeNumber(it.number) == normalizeNumber(raw.number) } || raw.starred
                val contact = Contact(
                    name = raw.name,
                    number = raw.number,
                    label = raw.label,
                    isFavorite = isFav,
                    timesContacted = raw.timesContacted,
                    lastContactTime = raw.lastContactTime,
                    contactId = raw.contactId,
                    lookupKey = raw.lookupKey,
                    rawName = raw.rawName,
                    relevanceScore = bestBaseScore
                )
                // Ranking score prioritizes text relevance first, then favorite/recency tie-breakers
                val rankScore = (bestBaseScore * 1000.0) +
                    (if (isFav) 25.0 else 0.0) +
                    (minOf(raw.timesContacted, 100) * 0.15) +
                    (if (raw.label == "Mobile") 3.0 else 0.0)
                Triple(contact, rankScore, bestBaseScore)
            } else {
                null
            }
        }

        if (scoredCandidates.isEmpty()) {
            Log.d(TAG, "❌ No matching contacts found for '$effectiveQuery'")
            return@withContext emptyList()
        }

        // 2. Deduplicate by normalized phone number, keeping highest-ranked entry
        val deduped = deduplicateContacts(scoredCandidates.map { it.first to it.second })
            .sortedByDescending { it.second }
            .map { it.first }

        // 3. If user gave a full multi-token query (e.g. "Harsh Patel") and there's a unique 1.0 exact match
        //    while others are significantly weaker (< 0.80), don't bother asking; return the unique exact winner.
        //    Conversely, for "Harsh" when "Harsh", "Harsh Calling", "Hero (Harsh)", etc. all score >= 0.80,
        //    return ALL relevant matches so the user can choose!
        val queryTokenCount = HybridMatcher.extractTokens(effectiveQuery).canonicalAll.size
        val topScore = deduped.first().relevanceScore
        val secondScore = deduped.getOrNull(1)?.relevanceScore ?: 0.0
        val results = if (queryTokenCount >= 2 && topScore >= 0.96 && secondScore < 0.80) {
            listOf(deduped.first())
        } else {
            deduped.take(12)
        }

        Log.d(TAG, "━━━ HYBRID RESULTS: ${results.size} ━━━")
        results.forEachIndexed { idx, c ->
            Log.d(TAG, "${idx + 1}. ${if (c.isFavorite) "⭐" else "  "} '${c.rawName}' [${String.format("%.2f", c.relevanceScore)}] | ${c.label}")
        }
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        results
    }

    fun toEntityCandidates(contacts: List<Contact>): List<EntityCandidate> {
        return contacts.mapIndexed { idx, c ->
            EntityCandidate(
                id = c.contactId.ifBlank { "${c.rawName}_${normalizeNumber(c.number)}_$idx" },
                displayName = c.name,
                rawDisplayName = c.rawName.ifBlank { c.name },
                primaryValue = c.number,
                secondaryLabel = c.label,
                entityType = EntityType.CONTACT,
                relevanceScore = c.relevanceScore,
                metadata = mapOf(
                    "lookupKey" to c.lookupKey,
                    "isFavorite" to c.isFavorite.toString(),
                    "timesContacted" to c.timesContacted.toString()
                )
            )
        }
    }

    // Synchronous wrapper for compatibility
    fun searchContacts(context: Context, query: String): List<Contact> {
        return runBlocking {
            searchContactsAsync(context, query)
        }
    }

    /**
     * Returns ALL matching contacts for a query (for counting / listing contacts like "kitne harsh hai").
     */
    suspend fun findAllMatchingContacts(context: Context, query: String): List<Contact> = withContext(Dispatchers.Default) {
        val cleanedQuery = cleanName(query.trim())
        if (cleanedQuery.isEmpty()) return@withContext emptyList()
        val normQuery = normalize(cleanedQuery)
        val allContacts = loadAllContacts(context)

        val matches = allContacts.mapNotNull { raw ->
            val cleanRaw = cleanName(raw.name)
            val normRaw = normalize(cleanRaw)
            val isDirectContain = cleanRaw.contains(cleanedQuery, ignoreCase = true) ||
                (normQuery.length >= 2 && normRaw.contains(normQuery))
            val sim = maxOf(
                fuzzyMatch(cleanedQuery, raw.name),
                fuzzyMatch(cleanedQuery, raw.name.split(" ").firstOrNull() ?: raw.name) * 0.95
            )
            if (isDirectContain || sim >= 0.78) {
                Contact(
                    name = raw.name,
                    number = raw.number,
                    label = raw.label,
                    isFavorite = raw.starred,
                    timesContacted = raw.timesContacted,
                    lastContactTime = raw.lastContactTime
                ) to (if (isDirectContain) 1.0 else sim)
            } else null
        }

        deduplicateContacts(matches).sortedByDescending { it.second }.map { it.first }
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
        val nameGroups = contacts.groupBy { it.rawName.lowercase() }
        val formattedNames = contacts.map { contact ->
            val display = contact.rawName.ifBlank { contact.name }
            val group = nameGroups[contact.rawName.lowercase()] ?: emptyList()
            if (group.size > 1) {
                if (contact.label.isNotBlank() && group.map { it.label.lowercase() }.distinct().size == group.size) {
                    "$display (${contact.label})"
                } else {
                    val cleanNum = contact.number.replace(Regex("[^0-9]"), "")
                    val last4 = cleanNum.takeLast(4)
                    if (last4.length == 4) {
                        val spacedDigits = last4.chunked(1).joinToString(" ")
                        "$display (${spacedDigits})"
                    } else {
                        "$display (${contact.label})"
                    }
                }
            } else {
                display
            }
        }

        if (formattedNames.isEmpty()) return ""
        if (formattedNames.size == 1) return formattedNames[0]
        val numbered = formattedNames.take(10).mapIndexed { idx, n -> "${idx + 1}. $n" }.joinToString(", ")
        return if (formattedNames.size > 10) {
            "$numbered, aur ${formattedNames.size - 10} aur"
        } else {
            numbered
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