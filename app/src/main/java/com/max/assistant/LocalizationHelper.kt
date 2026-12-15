package com.max.assistant

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// CompositionLocal to distribute selected language down the Composable tree
val LocalAppLanguage = staticCompositionLocalOf { "English" }

/**
 * Dynamic Composable String translation.
 * Translates English/Hinglish labels to target language using a local cache (SharedPreferences)
 * and Google Translate fallback in the background.
 */
@Composable
fun String.localize(): String {
    val language = LocalAppLanguage.current
    if (language.equals("english", ignoreCase = true) || language.isBlank()) return this
    if (this.isBlank()) return this

    val context = LocalContext.current
    // Create unique cache key (v3) to invalidate previous garbled phonetic cache on device
    val cacheKey = "tr_v3_${language.lowercase().trim()}_${this.hashCode()}"
    val sharedPrefs = remember(context) { context.getSharedPreferences("localization_cache", Context.MODE_PRIVATE) }

    var translatedText by remember(this, language) {
        mutableStateOf(sharedPrefs.getString(cacheKey, "") ?: "")
    }

    if (translatedText.isBlank()) {
        LaunchedEffect(this, language) {
            val isHinglish = language.equals("hinglish", ignoreCase = true)
            
            if (isHinglish) {
                val localTr = getLocalHinglishTranslation(this@localize)
                if (localTr != null) {
                    sharedPrefs.edit().putString(cacheKey, localTr).apply()
                    translatedText = localTr
                    return@LaunchedEffect
                }

                // If already in English/Latin letters (e.g., standard UI labels & feature names),
                // keep it in clean English. Do NOT translate to Hindi and phonetically mangle it.
                val hasDevanagari = this@localize.any { it in '\u0900'..'\u097F' }
                if (!hasDevanagari) {
                    sharedPrefs.edit().putString(cacheKey, this@localize).apply()
                    translatedText = this@localize
                    return@LaunchedEffect
                }
            }

            val targetCode = if (isHinglish) "hi" else TranslationManager.getLanguageCode(language)
            if (targetCode == "en") {
                translatedText = this@localize
                return@LaunchedEffect
            }

            // Check if there is an instant local pre-translation
            if (!isHinglish) {
                val localTr = getLocalTranslation(this@localize, targetCode)
                if (localTr != null) {
                    sharedPrefs.edit().putString(cacheKey, localTr).apply()
                    translatedText = localTr
                    return@LaunchedEffect
                }
            }

            // Fallback to Google Translate dynamic translation
            val result = try {
                withContext(Dispatchers.IO) {
                    TranslationManager.translate(text = this@localize, sourceLang = "auto", targetLang = targetCode)
                }
            } catch (e: Exception) {
                ""
            }
            
            if (result.isNotBlank() && result != this@localize) {
                val finalResult = if (isHinglish) {
                    HindiTransliterator.transliterate(result)
                } else {
                    result
                }
                sharedPrefs.edit().putString(cacheKey, finalResult).apply()
                translatedText = finalResult
            } else {
                translatedText = this@localize
            }
        }
        return this // Show original text while translating in background
    }

    return translatedText
}

/**
 * A fast, offline dictionary of common static UI phrases to ensure zero network requests
 * for the most common labels, especially in Hindi.
 */
private fun getLocalTranslation(text: String, targetLangCode: String): String? {
    if (targetLangCode == "hi") {
        return when (text.trim().lowercase()) {
            "settings" -> "सेटिंग्स"
            "profile" -> "प्रोफ़ाइल"
            "language" -> "भाषा"
            "your nickname" -> "आपका उपनाम (निकनेम)"
            "your name" -> "आपका नाम"
            "save nickname" -> "उपनाम सहेजें"
            "save name" -> "नाम सहेजें"
            "save language" -> "भाषा सहेजें"
            "priority contacts" -> "पसंदीदा संपर्क"
            "emergency contacts" -> "आपातकालीन संपर्क"
            "incoming call control" -> "इनकमिंग कॉल नियंत्रण"
            "active timeout" -> "सक्रिय समय-सीमा"
            "active duration" -> "सक्रिय अवधि"
            "save timeout" -> "समय-सीमा सहेजें"
            "about" -> "के बारे में"
            "system status" -> "सिस्टम स्थिति"
            "recent activity" -> "हाल की गतिविधि"
            "features" -> "विशेषताएं"
            "quick controls" -> "त्वरित नियंत्रण"
            "power off" -> "बंद करें"
            "light mode" -> "लाइट मोड"
            "dark mode" -> "डार्क मोड"
            "flashlight" -> "टॉर्च"
            "whatsapp" -> "व्हाट्सएप"
            "view history" -> "इतिहास देखें"
            "history" -> "इतिहास"
            "clear history" -> "इतिहास मिटाएं"
            "customize max" -> "मैक्स को कस्टमाइज़ करें"
            "voice control" -> "आवाज नियंत्रण"
            "emergency sos contacts" -> "आपातकालीन एसओएस संपर्क"
            "call settings" -> "कॉल सेटिंग्स"
            "behavior" -> "व्यवहार"
            "tool permissions" -> "टूल अनुमतियां"
            "api configuration" -> "एपीआई कॉन्फ़िगरेशन"
            "personalize your ai assistant experience" -> "अपने एआई सहायक अनुभव को वैयक्तिकृत करें"
            "max voice assistant" -> "मैक्स वॉयस असिस्टेंट"
            "powered by gemini" -> "जेमिनी द्वारा संचालित"
            "version" -> "संस्करण"
            "say \"hello max\" to activate" -> "सक्रिय करने के लिए \"हैलो मैक्स\" कहें"
            "active & listening" -> "सक्रिय और सुन रहा है"
            "service paused" -> "सेवा रुकी हुई है"
            "battery" -> "बैटरी"
            "ram" -> "रैम"
            "storage" -> "स्टोरेज"
            "location" -> "स्थान"
            "max status" -> "मैक्स स्थिति"
            "no recent activity" -> "कोई हाल की गतिविधि नहीं"
            "announce only" -> "केवल घोषणा करें"
            "receive / reject mode" -> "स्वीकार / अस्वीकार मोड"
            "emergency" -> "आपातकाल"
            "add favorite contact" -> "पसंदीदा संपर्क जोड़ें"
            "add emergency contact" -> "आपातकालीन संपर्क जोड़ें"
            "save api key" -> "एपीआई की सहेजें"
            "gemini api key" -> "जेमिनी एपीआई की"
            "openrouter api key" -> "ओपनराउटर एपीआई की"
            "save openrouter key" -> "ओपनराउटर की सहेजें"
            "waiting for voice input" -> "आवाज़ इनपुट की प्रतीक्षा है"
            "dnd permission needed" -> "डीएनडी अनुमति आवश्यक"
            "dnd mode off" -> "डीएनडी मोड बंद"
            "dnd mode on" -> "डीएनडी मोड चालू"
            "sms" -> "एसएमएस"
            "maps" -> "मैप्स"
            "youtube" -> "यूट्यूब"
            "volume control" -> "आवाज़ नियंत्रण"
            "brightness" -> "चमक"
            "network toggles" -> "नेटवर्क टॉगल"
            "reminders" -> "अनुस्मारक"
            "spotify" -> "स्पॉटिफ़ाई"
            "phone calls" -> "फ़ोन कॉल"
            "system info" -> "सिस्टम जानकारी"
            "weather" -> "मौसम"
            "app launcher" -> "ऐप लॉन्चर"
            "news" -> "समाचार"
            "search" -> "खोज"
            else -> null
        }
    }
    return null
}

private fun getLocalHinglishTranslation(text: String): String? {
    return when (text.trim().lowercase()) {
        "settings" -> "Settings"
        "profile" -> "Profile"
        "language" -> "Language"
        "your nickname" -> "Aapka Nickname"
        "your name" -> "Aapka Naam"
        "save nickname" -> "Nickname Save Karein"
        "save name" -> "Naam Save Karein"
        "save language" -> "Language Save Karein"
        "priority contacts" -> "Priority Contacts"
        "emergency contacts" -> "Emergency Contacts"
        "incoming call control" -> "Incoming Call Control"
        "active timeout" -> "Active Timeout"
        "active duration" -> "Active Duration"
        "save timeout" -> "Timeout Save Karein"
        "about" -> "About"
        "system status" -> "System Status"
        "recent activity" -> "Recent Activity"
        "features" -> "Features"
        "quick controls" -> "Quick Controls"
        "power off" -> "Power Off"
        "light mode" -> "Light Mode"
        "dark mode" -> "Dark Mode"
        "flashlight" -> "Torch"
        "whatsapp" -> "WhatsApp"
        "view history" -> "History Dekhein"
        "history" -> "History"
        "clear history" -> "History Clear Karein"
        "customize max" -> "MAX Customize Karein"
        "voice control" -> "Voice Control"
        "emergency sos contacts" -> "Emergency SOS Contacts"
        "call settings" -> "Call Settings"
        "behavior" -> "Behavior"
        "tool permissions" -> "Tool Permissions"
        "api configuration" -> "API Configuration"
        "personalize your ai assistant experience" -> "AI Assistant experience personalize karein"
        "max voice assistant" -> "MAX Voice Assistant"
        "powered by gemini" -> "Powered by Gemini"
        "version" -> "Version"
        "say \"hello max\" to activate" -> "Activate karne ke liye \"Hello MAX\" bolein"
        "active & listening" -> "Active aur sun raha hai"
        "service paused" -> "Service paused hai"
        "battery" -> "Battery"
        "ram" -> "RAM"
        "storage" -> "Storage"
        "location" -> "Location"
        "max status" -> "MAX Status"
        "no recent activity" -> "Koi recent activity nahi"
        "announce only" -> "Sirf Announce Karein"
        "receive / reject mode" -> "Receive / Reject Mode"
        "emergency" -> "Emergency"
        "add favorite contact" -> "Favorite Contact Add Karein"
        "add emergency contact" -> "Emergency Contact Add Karein"
        "save api key" -> "API Key Save Karein"
        "gemini api key" -> "Gemini API Key"
        "openrouter api key" -> "OpenRouter API Key"
        "save openrouter key" -> "OpenRouter Key Save Karein"
        "waiting for voice input" -> "Voice input ka wait hai"
        "dnd permission needed" -> "DND Permission Chahiye"
        "dnd mode off" -> "DND Mode Off"
        "dnd mode on" -> "DND Mode On"
        "sms" -> "SMS"
        "maps" -> "Maps"
        "youtube" -> "YouTube"
        "volume control" -> "Volume Control"
        "brightness" -> "Brightness"
        "network toggles" -> "Network Toggles"
        "reminders" -> "Reminders"
        "spotify" -> "Spotify"
        "phone calls" -> "Phone Calls"
        "system info" -> "System Info"
        "weather" -> "Weather"
        "app launcher" -> "App Launcher"
        "news" -> "News"
        "search" -> "Search"
        else -> null
    }
}
