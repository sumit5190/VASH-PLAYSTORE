package com.max.assistant.entity

import kotlin.math.max
import kotlin.math.min

/**
 * Reusable hybrid text & entity matching engine.
 * Combines:
 * - Exact & partial/substring matching
 * - Bracket-aware token extraction: "Hero (Harsh)" -> ["hero", "harsh"]
 * - Word-order-independent token matching
 * - Abbreviation / short-form canonicalization ("clg" <-> "college", "ofc" <-> "office")
 * - Ordered consonant-skeleton subsequence matching for unseen abbreviations
 * - Hindi Devanagari transliteration + phonetic normalization
 * - Damerau-Levenshtein typo-tolerant matching
 * - Natural-language follow-up parsing (ordinals, "last wala", negation/correction, digits, labels)
 */
object HybridMatcher {

    data class TokenBreakdown(
        val allTokens: List<String>,
        val primaryTokens: List<String>,
        val bracketTokens: List<String>,
        val canonicalAll: List<String>,
        val normalizedCompact: String
    )

    // Common short-forms & Indian/Gen-Z contact abbreviations mapped to canonical forms
    private val abbreviationMap: Map<String, String> = mapOf(
        // Education & Campus
        "clg" to "college", "cllg" to "college", "clz" to "college", "colg" to "college", "coll" to "college",
        "schl" to "school", "scl" to "school", "skl" to "school", "skool" to "school",
        "univ" to "university", "uni" to "university",
        "hstl" to "hostel", "hst" to "hostel",
        "dept" to "department", "dep" to "department",
        "cch" to "coaching", "tuit" to "tuition", "tution" to "tuition",
        "cm" to "classmate", "rm" to "roommate", "roomie" to "roommate",
        // Work & Places
        "ofc" to "office", "offc" to "office", "off" to "office", "ofis" to "office",
        "wrk" to "work", "wfh" to "work",
        "hm" to "home", "ghar" to "home", "hom" to "home",
        "comp" to "company", "co" to "company",
        "mgr" to "manager", "mngr" to "manager",
        "engg" to "engineer", "eng" to "engineer",
        "biz" to "business", "bsns" to "business",
        "acc" to "account", "ac" to "account",
        "stn" to "station", "hosp" to "hospital", "hsptl" to "hospital",
        "bldg" to "building", "apt" to "apartment", "flr" to "floor",
        "mkt" to "market", "shp" to "shop", "str" to "store",
        "bnk" to "bank", "srvc" to "service", "srv" to "service",
        // People, Titles & Relationships
        "frnd" to "friend", "frd" to "friend", "frend" to "friend", "dost" to "friend",
        "bro" to "bhai", "bhaiya" to "bhai", "bhaiyya" to "bhai", "brother" to "bhai",
        "sis" to "behen", "didi" to "behen", "sister" to "behen", "behna" to "behen",
        "dad" to "papa", "father" to "papa", "pitaji" to "papa", "pita" to "papa", "baba" to "papa",
        "mom" to "mummy", "mother" to "mummy", "maa" to "mummy", "mumma" to "mummy", "amma" to "mummy",
        "patni" to "wife", "gharwali" to "wife", "hubby" to "husband", "pati" to "husband",
        "dr" to "doctor", "doc" to "doctor",
        "sr" to "sir", "mam" to "madam", "maam" to "madam",
        "adv" to "advocate", "prof" to "professor",
        // Services & Miscellaneous
        "drv" to "driver", "drvr" to "driver",
        "plmb" to "plumber", "elec" to "electrician", "mech" to "mechanic",
        "dlvry" to "delivery", "del" to "delivery",
        "no" to "number", "num" to "number", "nbr" to "number",
        "alt" to "alternate", "sec" to "second", "2nd" to "second", "1st" to "first", "3rd" to "third",
        "jim" to "gym", "cntn" to "canteen"
    )

    private val conversationalFillers: Set<String> = setOf(
        "ko", "ka", "ki", "ke", "se", "pe", "par", "mein", "me", "wale", "wala", "wali",
        "jo", "hai", "hain", "ho", "woh", "wo", "ye", "yeh", "is", "us", "jis", "jiska", "jiski",
        "call", "calling", "phone", "ring", "dial", "lagao", "laga", "lagana", "milao", "mila",
        "karo", "kar", "karna", "kardo", "karo", "do", "de", "dena", "bhejo", "bhej", "message",
        "whatsapp", "sms", "please", "pls", "plz", "bhai", "yaar", "boss", "max", "nova",
        "select", "choose", "pick", "contact", "name", "naam", "option"
    )

    private val cancelPhrases: Set<String> = setOf(
        "cancel", "cancel karo", "cancel kar", "cancel kar do", "cancel kardo",
        "rehne do", "rehndo", "chhodo", "chhod do", "mat karo", "mat lagao", "mat call karo",
        "nahi karna", "nahi lagana", "band karo", "stop", "ruk jao", "nevermind", "never mind",
        "abort", "skip", "dismiss", "chodo", "koi nahi", "kisi ko nahi"
    )

    private val negationPrefixes: List<String> = listOf(
        "nahi,", "nahi ", "nhi,", "nhi ", "no,", "no ", "not that,", "not that ",
        "woh nahi,", "woh nahi ", "wo nahi,", "wo nahi ", "ye nahi,", "ye nahi ",
        "yeh nahi,", "yeh nahi ", "dusra,", "dusra ", "doosra,", "doosra ",
        "iska nahi,", "iska nahi ", "usko nahi,", "usko nahi "
    )

    private val bracketGroupRegex = Regex("[(\\[{]([^)\\]}]+)[)\\]}]")
    private val camelBoundaryRegex = Regex("([a-z])([A-Z])")
    private val alphaDigitBoundaryRegex = Regex("([a-zA-Z])([0-9])|([0-9])([a-zA-Z])")

    fun transliterateToEnglish(text: String): String {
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

        val result = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                consonants.containsKey(ch) -> {
                    result.append(consonants[ch])
                    if (i + 1 < text.length && matras.containsKey(text[i + 1])) {
                        result.append(matras[text[i + 1]])
                        i++
                    }
                }
                vowels.containsKey(ch) -> result.append(vowels[ch])
                else -> result.append(ch)
            }
            i++
        }
        return result.toString()
    }

    fun phoneticNormalize(token: String): String {
        val raw = if (token.any { it in '\u0900'..'\u097F' }) transliterateToEnglish(token) else token
        return raw.lowercase()
            .replace("ph", "f")
            .replace("ck", "k")
            .replace("kh", "k")
            .replace("th", "t")
            .replace("ee", "i")
            .replace("ea", "i")
            .replace("ey", "i")
            .replace("ei", "i")
            .replace("ie", "i")
            .replace("oo", "u")
            .replace("ou", "u")
            .replace("aa", "a")
            .replace(Regex("([a-z])\\1+"), "$1")
            .replace(Regex("[^a-z0-9]"), "")
    }

    fun canonicalizeToken(token: String): String {
        val clean = token.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (clean.isEmpty()) return ""
        return abbreviationMap[clean] ?: clean
    }

    /**
     * Splits text into primary tokens (outside brackets) and bracket/alias tokens (inside (), [], {}),
     * also breaking camelCase ("HarshCalling" -> "harsh", "calling") and letter-digit boundaries ("Harsh2" -> "harsh", "2").
     */
    fun extractTokens(text: String): TokenBreakdown {
        val normalizedInput = if (text.any { it in '\u0900'..'\u097F' }) {
            transliterateToEnglish(text)
        } else {
            text
        }

        val bracketParts = mutableListOf<String>()
        val outside = bracketGroupRegex.replace(normalizedInput) { match ->
            bracketParts.add(match.groupValues[1])
            " "
        }

        fun splitSubTokens(segment: String): List<String> {
            val splitCamel = camelBoundaryRegex.replace(segment, "$1 $2")
            val splitAlphaDigit = alphaDigitBoundaryRegex.replace(splitCamel) { m ->
                if (m.groupValues[1].isNotEmpty()) "${m.groupValues[1]} ${m.groupValues[2]}"
                else "${m.groupValues[3]} ${m.groupValues[4]}"
            }
            return splitAlphaDigit
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
        }

        val primary = splitSubTokens(outside)
        val bracket = bracketParts.flatMap { splitSubTokens(it) }
        val all = (primary + bracket).distinct()
        val canonicalAll = all.map { canonicalizeToken(it) }.filter { it.isNotEmpty() }.distinct()
        val compact = canonicalAll.joinToString("")

        return TokenBreakdown(
            allTokens = all,
            primaryTokens = primary,
            bracketTokens = bracket,
            canonicalAll = canonicalAll,
            normalizedCompact = compact
        )
    }

    fun damerauLevenshtein(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        if (n == 0) return m
        if (m == 0) return n
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j

        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + cost)
                }
                dp[i][j] = best
            }
        }
        return dp[n][m]
    }

    /**
     * Checks if [shortTok] is an ordered consonant-skeleton / abbreviation of [longTok],
     * e.g. "clg" -> "college", "hstl" -> "hostel", "ofc" -> "office", "knpr" -> "kanpur".
     */
    fun isAbbreviationSubsequence(shortTok: String, longTok: String): Boolean {
        if (shortTok.length !in 3..6 || longTok.length <= shortTok.length) return false
        if (shortTok[0] != longTok[0]) return false

        var si = 0
        var li = 0
        while (si < shortTok.length && li < longTok.length) {
            if (shortTok[si] == longTok[li]) si++
            li++
        }
        if (si != shortTok.length) return false

        // Require the abbreviation to capture most consonants of the full word to avoid noisy hits
        val vowels = setOf('a', 'e', 'i', 'o', 'u')
        val longConsonants = longTok.count { it !in vowels }
        val shortConsonants = shortTok.count { it !in vowels }
        return shortConsonants >= 2 && shortConsonants.toDouble() / max(1, longConsonants) >= 0.50
    }

    /**
     * Computes similarity in [0.0, 1.0] between two individual tokens.
     */
    fun tokenSimilarity(queryTok: String, targetTok: String): Double {
        val qRaw = queryTok.lowercase().replace(Regex("[^a-z0-9]"), "")
        val tRaw = targetTok.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (qRaw.isEmpty() || tRaw.isEmpty()) return 0.0
        if (qRaw == tRaw) return 1.0

        val qCanon = canonicalizeToken(qRaw)
        val tCanon = canonicalizeToken(tRaw)
        if (qCanon == tCanon) return 0.96

        val qPhon = phoneticNormalize(qCanon)
        val tPhon = phoneticNormalize(tCanon)
        if (qPhon.isNotEmpty() && qPhon == tPhon) return 0.94

        // Ordered abbreviation subsequence in either direction ("clg" <-> "college")
        if (isAbbreviationSubsequence(qRaw, tRaw) || isAbbreviationSubsequence(tRaw, qRaw) ||
            isAbbreviationSubsequence(qCanon, tCanon) || isAbbreviationSubsequence(tCanon, qCanon)
        ) {
            return 0.90
        }

        // Prefix / suffix on meaningful tokens (len >= 3)
        if (qRaw.length >= 3 && tRaw.startsWith(qRaw)) {
            val ratio = qRaw.length.toDouble() / tRaw.length
            return (0.76 + 0.18 * ratio).coerceAtMost(0.94)
        }
        if (tRaw.length >= 3 && qRaw.startsWith(tRaw)) {
            val ratio = tRaw.length.toDouble() / qRaw.length
            return (0.74 + 0.16 * ratio).coerceAtMost(0.90)
        }
        if (qRaw.length >= 3 && tRaw.endsWith(qRaw)) {
            return 0.78
        }
        if (qRaw.length >= 3 && tRaw.contains(qRaw)) {
            return 0.74
        }

        // Typo-tolerant Damerau-Levenshtein
        if (qPhon.length >= 3 && tPhon.length >= 3) {
            val maxLen = max(qPhon.length, tPhon.length)
            val dist = damerauLevenshtein(qPhon, tPhon)
            val sim = 1.0 - (dist.toDouble() / maxLen)
            if (sim >= 0.74) return sim * 0.92
        }

        return 0.0
    }

    /**
     * Scores a candidate for initial broad discovery (e.g., query "Harsh" or "Harsh College").
     * Returns score in [0.0, 1.0] and human-readable match reasons.
     */
    fun scoreForDiscovery(query: String, candidateRawName: String): Pair<Double, List<String>> {
        val qTokens = extractTokens(query)
        val tTokens = extractTokens(candidateRawName)
        if (qTokens.canonicalAll.isEmpty() || tTokens.canonicalAll.isEmpty()) return 0.0 to emptyList()

        val reasons = mutableListOf<String>()

        // 1. Exact full string (ignoring case/whitespace/brackets)
        if (qTokens.normalizedCompact == tTokens.normalizedCompact) {
            reasons.add("exact_full")
            return 1.0 to reasons
        }

        // 2. Token-by-token best match across primary & bracket tokens (word-order independent)
        val tokenScores = qTokens.canonicalAll.map { qTok ->
            var best = 0.0
            var hitBracket = false
            for (tTok in tTokens.primaryTokens) {
                val s = tokenSimilarity(qTok, canonicalizeToken(tTok))
                if (s > best) {
                    best = s
                    hitBracket = false
                }
            }
            for (bTok in tTokens.bracketTokens) {
                val s = tokenSimilarity(qTok, canonicalizeToken(bTok))
                if (s > best) {
                    best = s
                    hitBracket = true
                }
            }
            Triple(best, hitBracket, qTok)
        }

        val matchedCount = tokenScores.count { it.first >= 0.72 }
        val avgTokenScore = tokenScores.sumOf { it.first } / qTokens.canonicalAll.size

        if (matchedCount == 0) {
            // Last chance: compact substring/fuzzy check for merged names ("harshpatel" vs "harsh")
            val qComp = qTokens.normalizedCompact
            val tComp = tTokens.normalizedCompact
            if (qComp.length >= 3 && tComp.contains(qComp)) {
                reasons.add("compact_substring")
                return 0.74 to reasons
            }
            if (qComp.length >= 4 && tComp.length >= 4) {
                val sim = 1.0 - damerauLevenshtein(qComp, tComp).toDouble() / max(qComp.length, tComp.length)
                if (sim >= 0.76) {
                    reasons.add("compact_fuzzy")
                    return (sim * 0.85) to reasons
                }
            }
            return 0.0 to emptyList()
        }

        val queryCoverage = matchedCount.toDouble() / qTokens.canonicalAll.size
        val bracketHits = tokenScores.count { it.second && it.first >= 0.72 }
        if (bracketHits > 0) reasons.add("bracket_match")
        if (queryCoverage == 1.0) reasons.add("all_query_tokens")
        else reasons.add("partial_tokens_${matchedCount}/${qTokens.canonicalAll.size}")

        // Target coverage bonus differentiates "Harsh" (1/1) vs "Harsh Calling" (1/2)
        val targetCoverage = matchedCount.toDouble() / max(1, tTokens.canonicalAll.size)

        // Base score ensures single-token query "Harsh" retrieves "Harsh Office Bhai" (~0.84+) without length penalty killing it
        var finalScore = when {
            queryCoverage == 1.0 && qTokens.canonicalAll.size > 1 ->
                0.76 + (avgTokenScore * 0.14) + (targetCoverage * 0.09)
            queryCoverage == 1.0 ->
                0.74 + (avgTokenScore * 0.14) + (targetCoverage * 0.10)
            else ->
                // Multi-word query where only a subset of tokens matched (e.g. "Harsh Sharma" vs "Harsh Patel")
                (avgTokenScore * 0.55) + (queryCoverage * 0.25)
        }

        // Prefix boost if candidate starts with first query token
        val firstQ = qTokens.canonicalAll.first()
        val firstT = tTokens.canonicalAll.first()
        if (tokenSimilarity(firstQ, firstT) >= 0.90) {
            finalScore += 0.02
            reasons.add("prefix_token")
        }

        return finalScore.coerceIn(0.0, 0.99) to reasons
    }

    // ═══════════════════════════════════════════════════════════════════════
    // FOLLOW-UP NLU & CANDIDATE-SCOPED SCORING
    // ═══════════════════════════════════════════════════════════════════════

    fun isCancelUtterance(utterance: String): Boolean {
        val clean = utterance.lowercase().trim().replace(Regex("[.!?]"), "")
        return cancelPhrases.any { clean == it || clean.startsWith("$it ") || clean.endsWith(" $it") }
    }

    fun stripNegationPrefix(utterance: String): Pair<Boolean, String> {
        val trimmed = utterance.trim()
        val lower = trimmed.lowercase()
        for (prefix in negationPrefixes) {
            if (lower.startsWith(prefix)) {
                return true to trimmed.substring(prefix.length).trim()
            }
        }
        return false to trimmed
    }

    fun stripConversationalFillers(utterance: String): String {
        val (_, withoutNegation) = stripNegationPrefix(utterance)
        val tokens = withoutNegation
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s\\u0900-\\u097F]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() && !conversationalFillers.contains(it) }
        return tokens.joinToString(" ")
    }

    /**
     * Parses ordinal index from English/Hindi/Hinglish follow-up ("first wala", "last wala", "number 3").
     * Returns 0-based index, or null if not an ordinal selection.
     */
    fun parseOrdinalIndex(utterance: String, candidateCount: Int): Int? {
        if (candidateCount <= 0) return null
        val lower = utterance.lowercase().trim()

        // "last wala" / "aakhri" / "antim" / "sabse last"
        if (lower.contains("second last") || lower.contains("2nd last")) {
            return if (candidateCount >= 2) candidateCount - 2 else null
        }
        if (Regex("\\b(last|aakhri|akhri|antim|end)\\b").containsMatchIn(lower) ||
            lower.contains("आखिरी") || lower.contains("अंतिम") || lower.contains("लास्ट")
        ) {
            if (!lower.contains("last 4") && !lower.contains("last four")) {
                return candidateCount - 1
            }
        }

        val explicitNum = Regex("(?:number|no\\.?|option|#|नंबर)\\s*(\\d{1,2})").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        if (explicitNum != null && explicitNum in 1..candidateCount) {
            return explicitNum - 1
        }
        val numWala = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s*(?:wala|wale|waala|waale|wali|number|no\\.?|नंबर|वाला|वाले|वाली|को)\\b").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        if (numWala != null && numWala in 1..candidateCount) {
            return numWala - 1
        }
        val bareOrSuffixNum = Regex("^\\s*(\\d{1,2})(?:st|nd|rd|th)?(?:\\s*(?:ko|pe|wala|wale|waala|waale|wali))?\\s*$").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        if (bareOrSuffixNum != null && bareOrSuffixNum in 1..candidateCount) {
            return bareOrSuffixNum - 1
        }

        val ordinalMap: List<Pair<Regex, Int>> = listOf(
            Regex("\\b(first|1st|pehla|pahla|pehle|pahle|pehli|ek number|ek wala|ek wale|one)\\b") to 0,
            Regex("\\b(second|2nd|dusra|doosra|dusre|doosre|dusri|do number|do wala|do wale|two)\\b") to 1,
            Regex("\\b(third|3rd|teesra|tisra|teesre|tisre|teesri|teen number|teen wala|teen wale|three)\\b") to 2,
            Regex("\\b(fourth|4th|chautha|chauthe|char number|chaar number|four)\\b") to 3,
            Regex("\\b(fifth|5th|panchwa|paanchwa|panchve|paanch number|five)\\b") to 4,
            Regex("\\b(sixth|6th|chhatha|chhatwa|chhe number|six)\\b") to 5,
            Regex("\\b(seventh|7th|saatwa|satwa|saat number|seven)\\b") to 6,
            Regex("\\b(eighth|8th|aathwa|athwa|aath number|eight)\\b") to 7,
            Regex("\\b(ninth|9th|nauwa|nau number|nine)\\b") to 8,
            Regex("\\b(tenth|10th|daswa|das number|ten)\\b") to 9
        )
        for ((regex, idx) in ordinalMap) {
            if (regex.containsMatchIn(lower) && idx < candidateCount) {
                return idx
            }
        }
        val devanagariOrdinals = listOf(
            listOf("पहला", "पहले", "पहली", "एक नंबर", "एक वाला", "एक वाले") to 0,
            listOf("दूसरा", "दूसरे", "दूसरी", "दो नंबर", "दो वाला", "दो वाले") to 1,
            listOf("तीसरा", "तीसरे", "तीसरी", "तीन नंबर", "तीन वाला", "तीन वाले") to 2,
            listOf("चौथा", "चौथे", "चार नंबर", "चार वाला", "चार वाले") to 3,
            listOf("पांचवा", "पाँचवा", "पांचवें", "पांच नंबर") to 4
        )
        for ((words, idx) in devanagariOrdinals) {
            if (idx < candidateCount && words.any { lower.contains(it) }) {
                return idx
            }
        }
        return null
    }

    /**
     * Scores a pending candidate against a natural-language follow-up utterance
     * (e.g., "Hero Harsh ko call lagao", "Jo office wala hai", "Nahi, ghar wale ko").
     */
    fun scoreCandidateForFollowUp(
        utterance: String,
        candidate: EntityCandidate,
        originalQuery: String
    ): Pair<Double, List<String>> {
        val reasons = mutableListOf<String>()
        val cleanPhrase = stripConversationalFillers(utterance)
        val rawLower = utterance.lowercase()

        // 1. Last-4-digit match
        val digits = rawLower.replace(Regex("[^0-9]"), "")
        if (digits.length >= 4) {
            val candDigits = candidate.primaryValue.replace(Regex("[^0-9]"), "")
            if (candDigits.endsWith(digits.takeLast(4))) {
                reasons.add("last4_digits")
                return 0.99 to reasons
            }
        }

        val queryToScore = cleanPhrase.ifBlank { utterance.trim() }

        // 0. Exact full display-name match (e.g. user chose "Ankit" over "Ankit Office" / "Ankit Jio")
        val normQuery = queryToScore.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        val normCand = candidate.rawDisplayName.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        if (normQuery.isNotEmpty() && normQuery == normCand) {
            reasons.add("exact_display_name")
            return 1.0 to reasons
        }

        val (baseScore, baseReasons) = scoreForDiscovery(queryToScore, candidate.rawDisplayName)
        reasons.addAll(baseReasons)

        var finalScore = baseScore

        // 2. Phone/Secondary label boost (e.g., "ghar wale ko" -> Home, "office wala" -> Work/Office)
        val qTokens = extractTokens(queryToScore).canonicalAll
        val labelTokens = extractTokens(candidate.secondaryLabel).canonicalAll
        if (labelTokens.isNotEmpty() && qTokens.any { qt -> labelTokens.any { lt -> tokenSimilarity(qt, lt) >= 0.85 } }) {
            finalScore = max(finalScore, 0.88)
            reasons.add("label_match")
        }

        // 3. Distinguishing-token bonus:
        // If original query was "Harsh" and follow-up is "Harsh Patel" or "Hero Harsh",
        // matching the NEW distinguishing token ("patel" / "hero") should strongly separate it from other "Harsh *" candidates!
        val origTokens = extractTokens(originalQuery).canonicalAll.toSet()
        val distinguishingQueryTokens = qTokens.filter { qt -> origTokens.none { ot -> tokenSimilarity(qt, ot) >= 0.85 } }
        if (distinguishingQueryTokens.isNotEmpty()) {
            val candTokens = extractTokens(candidate.rawDisplayName).canonicalAll
            val distHits = distinguishingQueryTokens.count { dt ->
                candTokens.any { ct -> tokenSimilarity(dt, ct) >= 0.78 } ||
                    labelTokens.any { lt -> tokenSimilarity(dt, lt) >= 0.85 }
            }
            if (distHits == distinguishingQueryTokens.size) {
                finalScore = max(finalScore, 0.95)
                reasons.add("distinguishing_tokens_all")
            } else if (distHits == 0) {
                // Penalize candidates that only matched "Harsh" and missed the distinguishing word "Hero"/"Office"/"Patel"
                finalScore *= 0.45
            }
        }

        return finalScore.coerceIn(0.0, 1.0) to reasons
    }
}
