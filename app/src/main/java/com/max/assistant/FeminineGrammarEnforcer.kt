package com.max.assistant

import java.util.regex.Pattern

/**
 * ═══════════════════════════════════════════════════════════════════════
 * FEMININE GRAMMAR ENFORCER — STRICT FEMALE PERSONA (MAX)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Enforces feminine Hindi / Hinglish verb conjugations whenever MAX refers to herself:
 * • "main ... raha hoon" ➔ "main ... rahi hoon"
 * • "main ... kar dunga" ➔ "main ... kar dungi"
 * • "main ... bata dunga" ➔ "main ... bata dungi"
 * • "main ... chala dunga" ➔ "main ... chala dungi"
 * • "main ... karunga" ➔ "main ... karungi"
 * • "main ... bataunga" ➔ "main ... bataungi"
 * • "main ... samajh gaya" ➔ "main ... samajh gayi"
 * • "main ... ready ho raha hoon" ➔ "main ... ready ho rahi hoon"
 * • "main ... nahi kar sakta" ➔ "main ... nahi kar sakti"
 * • "main ... sakta hoon" ➔ "main ... sakti hoon"
 * • "main ... raha tha" ➔ "main ... rahi thi"
 * • "main ... gaya tha" ➔ "main ... gayi thi"
 *
 * NOTE: Strictly preserves user/third-party phrases (e.g. "Boss aa raha hai", "Rahul kar raha hai").
 */
object FeminineGrammarEnforcer {

    private data class ReplacementRule(
        val pattern: Pattern,
        val replacement: String
    )

    private val RULES = listOf(
        // 1. "main ... raha hoon / rha hu / raha hu" ➔ "main ... rahi hoon"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,4}?)(kar|dekh|check|soch|bhej|laga|chala|dhoond|dhoondh|wait\\s+kar|kaam\\s+kar|try\\s+kar|sun|koshish\\s+kar|bata|batao|bol|pata\\s+lagao|pata\\s+laga)\\s+(?:raha|rha)\\s+(?:hoon|hu|hun)\\b"),
            "$1 $2$3 rahi hoon"
        ),
        // Generic "main ... raha hoon"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:raha|rha)\\s+(?:hoon|hu|hun)\\b"),
            "$1 $2rahi hoon"
        ),
        // 2. "main ... kar dunga / doonga / duga" ➔ "main ... kar dungi"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(kar|dekh|check|bata|chala|laga|bhej|dhoond|dhoondh|kar\\s+ke)\\s+(?:dunga|doonga|duga|dunga)\\b"),
            "$1 $2$3 dungi"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:dunga|doonga|duga)\\b"),
            "$1 $2dungi"
        ),
        // 3. "main ... karunga / dekhunga / bataunga / chalaunga" ➔ "karungi / dekhungi / bataungi / chalaungi"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)karunga\\b"),
            "$1 $2karungi"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)dekhunga\\b"),
            "$1 $2dekhungi"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)bataunga\\b"),
            "$1 $2bataungi"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)chalaunga\\b"),
            "$1 $2chalaungi"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)bhejunga\\b"),
            "$1 $2bhejungi"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)sochunga\\b"),
            "$1 $2sochungi"
        ),
        // 4. "main ... samajh gaya / samjh gaya" ➔ "main ... samajh gayi"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:samajh|samjh)\\s+(?:gaya|gya)\\b"),
            "$1 $2samajh gayi"
        ),
        // 5. "main ... ready ho raha hoon" ➔ "main ... ready ho rahi hoon"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:ready|taiyar|tayyar)\\s+ho\\s+(?:raha|rha)\\s+(?:hoon|hu|hun)\\b"),
            "$1 $2ready ho rahi hoon"
        ),
        // 6. "main ... nahi kar sakta / kar sakta hoon" ➔ "nahi kar sakti / kar sakti hoon"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:nahi|nhi)\\s+(?:kar\\s+)?(?:sakta|skta)\\b"),
            "$1 $2nahi kar sakti"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:kar\\s+)?(?:sakta|skta)\\s+(?:hoon|hu|hun)\\b"),
            "$1 $2kar sakti hoon"
        ),
        // 7. "main ... gaya tha / gayi thi"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:gaya|gya)\\s+(?:tha|thaa)\\b"),
            "$1 $2gayi thi"
        ),
        // 8. "main ... raha tha" ➔ "main ... rahi thi"
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)(?:raha|rha)\\s+(?:tha|thaa)\\b"),
            "$1 $2rahi thi"
        ),
        // 9. "karta hoon / karti hoon" for self
        ReplacementRule(
            Pattern.compile("(?i)\\b(main|mai)\\s+((?:[a-zA-Z0-9_-]+\\s+){0,3}?)karta\\s+(?:hoon|hu|hun)\\b"),
            "$1 $2karti hoon"
        )
    )

    private val MASCULINE_RULES = listOf(
        // Hardcoded tool/router phrases like "kar rahi hoon", "bhej rahi hoon", "dekh rahi hoon"
        ReplacementRule(
            Pattern.compile("(?i)\\b(rahi)\\s+(hoon|hu|hun)\\b"),
            "raha hoon"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(karti)\\s+(hoon|hu|hun)\\b"),
            "karta hoon"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(sakti)\\s+(hoon|hu|hun)\\b"),
            "sakta hoon"
        ),
        ReplacementRule(
            Pattern.compile("(?i)\\b(rahungi|karungi|dekhungi|bataungi|chalaungi|bhejungi|lagungi|sunungi|jaungi|aungi|dungi|doongi|dugi)\\b"),
            // Handled individually below for exact verb preservation
            "$1"
        ),
        ReplacementRule(Pattern.compile("(?i)\\bkarungi\\b"), "karunga"),
        ReplacementRule(Pattern.compile("(?i)\\bdekhungi\\b"), "dekhunga"),
        ReplacementRule(Pattern.compile("(?i)\\bbataungi\\b"), "bataunga"),
        ReplacementRule(Pattern.compile("(?i)\\bchalaungi\\b"), "chalaunga"),
        ReplacementRule(Pattern.compile("(?i)\\bbhejungi\\b"), "bhejunga"),
        ReplacementRule(Pattern.compile("(?i)\\blagungi\\b"), "lagunga"),
        ReplacementRule(Pattern.compile("(?i)\\bsunungi\\b"), "sununga"),
        ReplacementRule(Pattern.compile("(?i)\\bjaungi\\b"), "jaunga"),
        ReplacementRule(Pattern.compile("(?i)\\bdungi\\b"), "dunga"),
        ReplacementRule(Pattern.compile("(?i)\\bdoongi\\b"), "doonga"),
        ReplacementRule(Pattern.compile("(?i)\\bdugi\\b"), "duga"),
        ReplacementRule(Pattern.compile("(?i)\\bsamajh\\s+gayi\\b"), "samajh gaya"),
        ReplacementRule(Pattern.compile("(?i)\\bbhool\\s+gayi\\b"), "bhool gaya"),
        ReplacementRule(Pattern.compile("(?i)\\bgayi\\s+thi\\b"), "gaya tha"),
        ReplacementRule(Pattern.compile("(?i)\\brahi\\s+thi\\b"), "raha tha"),
        ReplacementRule(Pattern.compile("(?i)\\bnahi\\s+kar\\s+sakti\\b"), "nahi kar sakta"),
        ReplacementRule(Pattern.compile("(?i)\\bbolti\\s+(hoon|hu|hun)\\b"), "bolta hoon"),
        ReplacementRule(Pattern.compile("(?i)\\bdeti\\s+(hoon|hu|hun)\\b"), "deta hoon"),
        ReplacementRule(Pattern.compile("(?i)\\bleti\\s+(hoon|hu|hun)\\b"), "leta hoon")
    )

    /**
     * Transforms self-references in [text] to match the active assistant persona:
     * - MAX (female) -> strictly feminine Hindi/Hinglish
     * - NOVA (male) -> strictly masculine Hindi/Hinglish
     */
    fun enforceFemininePersona(text: String): String {
        if (text.isBlank()) return text
        val isNova = runCatching {
            val svc = WakeWordService.activeInstance
            svc != null && (svc.isNovaActiveNow() || AppPreferences.getInstance(svc).isNovaActive)
        }.getOrDefault(false)

        val rules = if (isNova) MASCULINE_RULES else RULES
        var transformed = text
        for (rule in rules) {
            if (rule.replacement == "$1") continue
            val matcher = rule.pattern.matcher(transformed)
            if (matcher.find()) {
                transformed = matcher.replaceAll(rule.replacement)
            }
        }
        return transformed
    }
}
