package com.max.assistant

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * ═══════════════════════════════════════════════════════════════════════
 * ACTIVE CONTEXT MANAGER — MULTI-TURN TASK & ENTITY TRACKING (PHASE 4)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Preserves evolving working context across conversational turns:
 * • Objective & Constraints (e.g., "Delhi" ➔ "under 5k" ➔ "near airport")
 * • Entity Referents (e.g., "Rahul" ➔ "him", "Spotify" ➔ "it")
 * • Follow-up Resolution (e.g., "What's the weather" ➔ "Tomorrow?" ➔ "Weather tomorrow")
 * • Task Corrections (e.g., "Alarm 8 baje" ➔ "No, 9 baje" ➔ modifies active alarm)
 * • Topic Shift Detection (clears stale context when user changes subject)
 * • 30s Post-Completion Follow-up Window for chained actions
 */
object ActiveContextManager {
    private const val TAG = "ActiveContextManager"
    private const val FOLLOW_UP_WINDOW_MS = 30_000L

    @Volatile var activeObjective: String = ""
    @Volatile var activeTopic: String = ""
    @Volatile var selectedItem: String? = null
    @Volatile var lastToolOutput: String? = null
    @Volatile var lastUpdatedTime: Long = System.currentTimeMillis()

    @Volatile var lastCompletedTaskObjective: String = ""
    @Volatile var lastCompletedTaskTimestamp: Long = 0L
    @Volatile var lastPersonTimestamp: Long = 0L
    private const val LAST_PERSON_TTL_MS = 60_000L

    val constraints = ConcurrentHashMap<String, String>()
    val entities = ConcurrentHashMap<String, String>()
    val candidateItems = CopyOnWriteArrayList<String>()

    fun isWithinFollowUpWindow(): Boolean {
        val now = System.currentTimeMillis()
        return (now - lastCompletedTaskTimestamp) < FOLLOW_UP_WINDOW_MS && lastCompletedTaskObjective.isNotEmpty()
    }

    @Synchronized
    fun recordTaskCompleted(objective: String, resultSummary: String = "") {
        lastCompletedTaskObjective = objective
        lastCompletedTaskTimestamp = System.currentTimeMillis()
        if (resultSummary.isNotEmpty()) {
            lastToolOutput = resultSummary
        }
        try {
            MemoryManager.recordCompletedTask(objective, lastToolOutput ?: "", resultSummary)
        } catch (e: Exception) {
            Log.w(TAG, "Error recording task in MemoryManager: ${e.message}")
        }
        Log.d(TAG, "🏁 [TASK_COMPLETED_WINDOW_STARTED] objective='$objective' summary='$resultSummary'")
    }

    /**
     * Checks if the incoming query represents a topic shift away from the active/recent context.
     */
    fun detectTopicShift(query: String): Boolean {
        val lower = query.lowercase().trim()
        val currentObj = if (activeObjective.isNotEmpty()) activeObjective.lowercase() else lastCompletedTaskObjective.lowercase()

        if (currentObj.isEmpty()) return false

        // Explicit reset keywords
        if (lower.startsWith("actually ") || lower.startsWith("forget that") || lower.startsWith("by the way") ||
            lower.startsWith("waise ") || lower.startsWith("chhod ") || lower.startsWith("leave it")) {
            return true
        }

        // Domain classification checks
        val isQueryWeather = lower.contains("weather") || lower.contains("mausam") || lower.contains("temperature") || lower.contains("rain")
        val isQueryMusic = lower.contains("spotify") || lower.contains("song") || lower.contains("gaana") || lower.contains("music") || lower.contains("playlist")
        val isQueryAlarm = lower.contains("alarm") || lower.contains("wake me") || lower.contains("utha dena")
        val isQueryCall = lower.contains("call") || lower.contains("phone") || lower.contains("milao") || lower.contains("lagao")
        val isQuerySearch = lower.contains("search") || lower.contains("kya hota") || lower.contains("who is") || lower.contains("bitcoin") || lower.contains("news")

        val isObjWeather = currentObj.contains("weather") || currentObj.contains("mausam")
        val isObjMusic = currentObj.contains("spotify") || currentObj.contains("music") || currentObj.contains("song") || currentObj.contains("gaana")
        val isObjAlarm = currentObj.contains("alarm")
        val isObjCall = currentObj.contains("call") || currentObj.contains("phone")

        if (isQueryWeather && !isObjWeather && currentObj.isNotEmpty()) return true
        if (isQueryMusic && !isObjMusic && currentObj.isNotEmpty()) return true
        if (isQueryAlarm && !isObjAlarm && currentObj.isNotEmpty()) return true
        if (isQueryCall && !isObjCall && currentObj.isNotEmpty()) return true
        if (isQuerySearch && (isObjWeather || isObjMusic || isObjAlarm || isObjCall)) return true

        return false
    }

    /**
     * Merges incomplete follow-up fragments with the active context.
     * Example: "Tomorrow?" following "What's the weather in Delhi" ➔ "What's the weather in Delhi tomorrow?"
     */
    fun resolveFollowUpQuery(fragment: String): String {
        val baseObjective = if (activeObjective.isNotEmpty()) activeObjective else lastCompletedTaskObjective
        if (baseObjective.isEmpty()) return fragment

        val lowerFrag = fragment.lowercase().trim()

        // Weather temporal follow-ups
        if (baseObjective.contains("weather", ignoreCase = true) || baseObjective.contains("mausam", ignoreCase = true)) {
            val isTemporal = lowerFrag.contains("tomorrow") || lowerFrag.contains("kal") || lowerFrag.contains("weekend") ||
                    lowerFrag.contains("friday") || lowerFrag.contains("sunday") || lowerFrag.contains("aaj") || lowerFrag.contains("today")
            if (isTemporal) {
                return "$baseObjective $fragment"
            }
        }

        // Chained search / media follow-ups (e.g. "Open YouTube" -> "Search MrBeast")
        if (baseObjective.contains("youtube", ignoreCase = true) && (lowerFrag.startsWith("search ") || lowerFrag.startsWith("play "))) {
            return "YouTube pe $fragment"
        }

        // Chained Spotify follow-ups (e.g. "Open Spotify" -> "Play my workout playlist")
        if (baseObjective.contains("spotify", ignoreCase = true) && (lowerFrag.startsWith("play ") || lowerFrag.startsWith("chalao "))) {
            return "Spotify pe $fragment"
        }

        return "$baseObjective $fragment"
    }

    /**
     * Applies real-time user correction to the active task (e.g., "Alarm 8 baje" -> "No, 9 baje").
     */
    fun applyCorrection(correction: String) {
        val lower = correction.lowercase().trim()
        lastUpdatedTime = System.currentTimeMillis()

        // Extract clean correction content (strip leading "no", "nahi", "actually")
        val clean = lower.replace(Regex("^(?:no[,\\s]+|nahi[,\\s]+|na[,\\s]+|actually[,\\s]+|i meant[,\\s]+)"), "").trim()

        // Time / Alarm correction
        val timeMatch = Regex("(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm|baje)?)").find(clean)
        if (timeMatch != null) {
            val newTime = timeMatch.groupValues[1]
            constraints["time"] = newTime
            if (activeObjective.contains("alarm", ignoreCase = true)) {
                activeObjective = "Set alarm for $newTime"
            }
            Log.d(TAG, "🔧 [CORRECTION_APPLIED] time = $newTime | updated objective='$activeObjective'")
        }
    }

    @Synchronized
    fun updateFromUserTurn(speech: String) {
        val lower = speech.lowercase().trim()
        lastUpdatedTime = System.currentTimeMillis()

        // If topic shift detected, cleanly reset prior task constraints
        if (detectTopicShift(speech)) {
            Log.d(TAG, "🔀 [TOPIC_SHIFT_DETECTED] Resetting previous working context for new topic: '$speech'")
            clearWorkingContext()
        }

        // If user starts a fresh call/message command with an explicit target (not a pronoun), clear stale last_person
        val isCommCommand = lower.contains("call") || lower.contains("phone") || lower.contains("milao") ||
                lower.contains("lagao") || lower.contains("whatsapp") || lower.contains("sms")
        val usesPronoun = listOf("him", "her", "usko", "usse", "unhe", "isko", "ise", "is person", "this person", "is bande").any {
            Regex("\\b$it\\b").containsMatchIn(lower)
        }
        if (isCommCommand && !usesPronoun) {
            entities.remove("last_person")
            if (lastCompletedTaskObjective.lowercase().let { it.contains("call") || it.contains("phone") || it.contains("whatsapp") }) {
                lastCompletedTaskObjective = ""
            }
        }

        // 1. Detect budget / price constraint
        val budgetMatch = Regex("(?:under|below|less than|kam|tak|budget)\\s*(?:₹|rs\\.?|inr)?\\s*(\\d+k?|\\d+,?\\d*)").find(lower)
        if (budgetMatch != null) {
            val amount = budgetMatch.groupValues[1]
            constraints["budget"] = "<= $amount"
            Log.d(TAG, "🎯 [CONSTRAINT_RECORDED] budget = <= $amount")
        }

        // 2. Detect location / proximity constraint
        val locationMatch = Regex("(?:in|at|near|around|paas|mein)\\s+([a-zA-Z0-9\\s]{3,20})(?:\\s+hotel|\\s+restaurant|\\s+area|\\s+city)?").find(lower)
        if (locationMatch != null) {
            val loc = locationMatch.groupValues[1].trim()
            if (!listOf("the", "this", "my", "phone", "youtube", "spotify", "chrome").contains(loc)) {
                constraints["location_constraint"] = loc
                entities["location"] = loc
                Log.d(TAG, "📍 [ENTITY_RECORDED] location = $loc")
            }
        }

        // 3. Detect brand / specific filter constraint
        if (lower.contains("only ") || lower.contains("sirf ")) {
            val filter = lower.substringAfter("only ").substringAfter("sirf ").trim().split(" ").firstOrNull() ?: ""
            if (filter.isNotEmpty()) {
                constraints["filter"] = filter
                Log.d(TAG, "🔍 [FILTER_RECORDED] filter = $filter")
            }
        }

        // 4. Update objective if starting a new topic
        val isNewTopic = lower.startsWith("find ") || lower.startsWith("search ") ||
                lower.startsWith("dhundo") || lower.startsWith("show me ") ||
                lower.startsWith("kholo ") || lower.startsWith("open ")
        if (isNewTopic && activeObjective.isEmpty()) {
            activeObjective = speech
            Log.d(TAG, "🎯 [OBJECTIVE_SET] '$activeObjective'")
        }
    }

    @Synchronized
    fun updateFromToolExecution(toolName: String, result: String) {
        lastToolOutput = result
        lastUpdatedTime = System.currentTimeMillis()

        val lowerTool = toolName.lowercase().trim()
        val toolClean = toolName.trim()

        // Track contact entities
        if (lowerTool.startsWith("call:") || lowerTool.startsWith("call_speaker:") ||
            lowerTool.startsWith("whatsapp:") || lowerTool.startsWith("whatsapp_call:") ||
            lowerTool.startsWith("whatsapp_video:") || lowerTool.startsWith("sms:")
        ) {
            val contactName = toolClean.substringAfter(":").substringBefore(":").trim()
            if (contactName.isNotEmpty()) {
                entities["last_person"] = contactName
                lastPersonTimestamp = System.currentTimeMillis()
                Log.d(TAG, "👤 [PERSON_ENTITY_RECORDED] last_person = $contactName")
            }
        }

        // Track app entities
        if (lowerTool.startsWith("open_app:") || lowerTool.startsWith("launch_app:")) {
            val appName = toolClean.substringAfter(":").trim()
            if (appName.isNotEmpty()) {
                entities["last_app"] = appName
                Log.d(TAG, "📱 [APP_ENTITY_RECORDED] last_app = $appName")
            }
        }

        // Track candidate lists from multi-contact or search results
        if (result.startsWith("[MULTI_CONTACT]") || result.startsWith("[MULTI_WHATSAPP_CONTACT]") ||
            result.startsWith("[MULTI_SMS_CONTACT]")
        ) {
            val listStr = result.substringAfter("]").trim()
            val parsedList = listStr.split(Regex(",\\s*|\\s+ya\\s+|\\s+or\\s+"))
            candidateItems.clear()
            candidateItems.addAll(parsedList.map { it.trim() }.filter { it.isNotEmpty() })
            Log.d(TAG, "📋 [CANDIDATES_RECORDED] count=${candidateItems.size}")
        }
    }

    /**
     * Resolves pronouns and ordinal references against the active context.
     */
    fun resolveReferent(reference: String): String? {
        val lower = reference.lowercase().trim()

        // Pronoun resolution (only valid within LAST_PERSON_TTL_MS so stale contacts don't repeat)
        if (lower == "him" || lower == "her" || lower == "usko" || lower == "usse" || lower == "unhe" ||
            lower == "is person" || lower == "this person" || lower == "isko" || lower == "ise" ||
            lower == "is bande" || lower == "is bande ko" || lower == "is person ko"
        ) {
            val isFresh = (System.currentTimeMillis() - lastPersonTimestamp) < LAST_PERSON_TTL_MS
            if (!isFresh) {
                entities.remove("last_person")
                return null
            }
            return entities["last_person"] ?: entities["last_entity"]
        }
        if (lower == "it" || lower == "that" || lower == "this" || lower == "use" || lower == "yeh") {
            return selectedItem ?: entities["last_app"] ?: entities["last_entity"]
        }

        // Ordinal resolution
        val index = when {
            lower.contains("first") || lower.contains("1st") || lower.contains("pehla") || lower == "1" -> 0
            lower.contains("second") || lower.contains("2nd") || lower.contains("dusra") || lower == "2" -> 1
            lower.contains("third") || lower.contains("3rd") || lower.contains("teesra") || lower == "3" -> 2
            lower.contains("fourth") || lower.contains("4th") || lower.contains("chautha") || lower == "4" -> 3
            lower.contains("fifth") || lower.contains("5th") || lower.contains("panchwa") || lower == "5" -> 4
            else -> -1
        }

        if (index in candidateItems.indices) {
            val item = candidateItems[index]
            selectedItem = item
            return item
        }

        return null
    }

    /**
     * Generates a compact summary of active context for prompt injection.
     */
    fun buildContextSummaryForPrompt(): String {
        val sb = StringBuilder()
        var hasContent = false

        if (activeObjective.isNotEmpty()) {
            sb.append("- Active Objective: $activeObjective\n")
            hasContent = true
        } else if (isWithinFollowUpWindow()) {
            sb.append("- Recent Completed Task: $lastCompletedTaskObjective\n")
            hasContent = true
        }

        if (constraints.isNotEmpty()) {
            val constrStr = constraints.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            sb.append("- Active Constraints: $constrStr\n")
            hasContent = true
        }

        if (entities.isNotEmpty()) {
            val isFreshPerson = (System.currentTimeMillis() - lastPersonTimestamp) < LAST_PERSON_TTL_MS
            val validEntities = entities.entries.filter { (k, _) ->
                k != "last_person" || isFreshPerson
            }
            if (validEntities.isNotEmpty()) {
                val entStr = validEntities.joinToString(", ") { "${it.key}: ${it.value}" }
                sb.append("- Known Referents: $entStr\n")
                hasContent = true
            }
        }

        if (candidateItems.isNotEmpty()) {
            val candStr = candidateItems.mapIndexed { idx, it -> "${idx + 1}. $it" }.joinToString(", ")
            sb.append("- Available Candidates: $candStr\n")
            hasContent = true
        }

        if (selectedItem != null) {
            sb.append("- Currently Selected: $selectedItem\n")
            hasContent = true
        }

        return if (hasContent) {
            "\n[ACTIVE TASK CONTEXT]\n$sb"
        } else ""
    }

    @Synchronized
    fun clearWorkingContext() {
        activeObjective = ""
        activeTopic = ""
        selectedItem = null
        lastToolOutput = null
        lastPersonTimestamp = 0L
        entities.remove("last_person")
        constraints.clear()
        candidateItems.clear()
        Log.d(TAG, "🧹 [WORKING_CONTEXT_CLEARED]")
    }

    @Synchronized
    fun resetAll() {
        clearWorkingContext()
        lastCompletedTaskObjective = ""
        lastCompletedTaskTimestamp = 0L
        entities.clear()
        Log.d(TAG, "🔄 [ACTIVE_CONTEXT_RESET_ALL]")
    }
}
