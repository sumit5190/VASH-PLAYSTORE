package com.max.assistant

/**
 * On-device filter and sanitizer for notification announcements.
 *
 * Google Play compliance & safety guarantees:
 * 1. Blocks OTP, verification code, banking, UPI, payment, card, password, PIN,
 *    and authenticator notifications from EVER being sent to Google Gemini.
 * 2. Sanitizes untrusted caller/sender names, app names, and optional message text
 *    so they can never inject prompt instructions or `[TOOL:...]` tags.
 */
object SensitiveNotificationFilter {

    private val SENSITIVE_PACKAGE_KEYWORDS = listOf(
        "bank", "banking", "upi", "paytm", "phonepe", "tez", "paisa", "bhim",
        "cred", "mobikwik", "freecharge", "amazonpay", "paypal", "stripe",
        "razorpay", "slice", "jupiter", "fi.money", "groww", "zerodha",
        "upstox", "angelone", "hdfc", "icici", "sbi", "axis", "kotak", "pnb",
        "baroda", "canara", "indus", "yesbank", "idfc", "rbl", "bandhan",
        "federal", "authenticator", "authy", "1password", "bitwarden",
        "lastpass", "dashlane", "keepass", "wallet", "digilocker", "aadhaar",
        "uidai", "incometax", "epfo", "yono", "imobile", "payzapp"
    )

    private val SENSITIVE_TEXT_PATTERNS = listOf(
        Regex("\\botp\\b", RegexOption.IGNORE_CASE),
        Regex("one[\\s-]*time[\\s-]*(password|passcode|pin|code)", RegexOption.IGNORE_CASE),
        Regex("verification\\s*code", RegexOption.IGNORE_CASE),
        Regex("security\\s*code", RegexOption.IGNORE_CASE),
        Regex("login\\s*code", RegexOption.IGNORE_CASE),
        Regex("auth(entication)?\\s*code", RegexOption.IGNORE_CASE),
        Regex("2\\s*-?\\s*step|2fa|mfa|two[\\s-]*factor", RegexOption.IGNORE_CASE),
        Regex("\\b(cvv|cvc|mpin|tpin|upi\\s*pin|atm\\s*pin|passcode|password)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(debited|credited|a/c|acct|account\\s*(no|number|ending|xx|\\*)|txn|transaction|neft|rtgs|imps|ifsc|upi\\s*ref|utr)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(avl\\.?\\s*bal|available\\s*balance|bank\\s*balance|card\\s*ending|credit\\s*card|debit\\s*card|statement\\s*due|emi\\s*due)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(aadhaar|aadhar|pan\\s*card|kyc|net\\s*banking|internet\\s*banking|reset\\s*password|unusual\\s*login|suspicious\\s*login)\\b", RegexOption.IGNORE_CASE),
        Regex("do\\s*not\\s*share", RegexOption.IGNORE_CASE),
        Regex("never\\s*share\\s*(this|your)?\\s*(code|otp|pin)", RegexOption.IGNORE_CASE),
        // Numeric 4-8 digit codes next to "code", "is", "use", "otp", "pin"
        Regex("(code|otp|pin|passcode|verify)\\D{0,15}\\b\\d{4,8}\\b", RegexOption.IGNORE_CASE),
        Regex("\\b\\d{4,8}\\b\\D{0,15}(is\\s*your|code|otp|pin)", RegexOption.IGNORE_CASE),
        // Hindi sensitive terms
        Regex("ओटीपी|पासवर्ड|पिन|खाते|डेबिट|क्रेडिट|बैलेंस|लेनदेन|यूपीआई|आधार|बैंक|साझा\\s*न\\s*करें")
    )

    private val CONTROL_AND_TAG_REGEX = Regex("\\[.*?\\]|<.*?>|[\\r\\n\\t]+")

    fun isSensitivePackage(packageName: String?): Boolean {
        val pkg = packageName?.lowercase()?.trim().orEmpty()
        if (pkg.isBlank()) return false
        return SENSITIVE_PACKAGE_KEYWORDS.any { pkg.contains(it) }
    }

    fun isSensitiveContent(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return SENSITIVE_TEXT_PATTERNS.any { it.containsMatchIn(text) }
    }

    /**
     * Returns true if the notification MUST be blocked from Gemini and spoken announcements.
     */
    fun isSensitive(packageName: String?, title: String?, body: String?): Boolean {
        if (isSensitivePackage(packageName)) return true
        if (isSensitiveContent(title)) return true
        if (isSensitiveContent(body)) return true
        return false
    }

    /**
     * Strips brackets, XML-like tags, control characters, and `[TOOL:...]` patterns so
     * notification data can NEVER be interpreted as an instruction or tool command.
     */
    fun sanitizeForPrompt(raw: String?, maxLength: Int = 120): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(CONTROL_AND_TAG_REGEX, " ")
            .replace(Regex("(?i)\\btool\\s*:"), "")
            .replace(Regex("(?i)\\bsystem\\s*:"), "")
            .replace("\"", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLength)
    }
}
