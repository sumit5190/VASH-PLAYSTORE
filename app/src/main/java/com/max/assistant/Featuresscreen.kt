package com.max.assistant

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.LocalAppColors
import com.max.assistant.theme.iosBubblePress
import com.max.assistant.theme.neonGlassCard
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas

// ─────────────────────────────────────────────────────────────
//  FEATURE DATA MODEL
// ─────────────────────────────────────────────────────────────

data class FeatureItem(
    val icon: ImageVector,
    val titleEn: String,
    val titleHi: String,
    val titleHinglish: String,
    val badge: String,
    val descEn: String,
    val descHi: String,
    val descHinglish: String,
    val examples: List<String>,
    val accentColor: Color
) {
    val isPremium: Boolean
        get() = badge in setOf("Vision", "Security", "Navigation", "Social", "Shopping") ||
            titleEn in setOf(
                "Smart Driving Mode",
                "Incoming Call Control",
                "Camera & Selfie",
                "Reminders & Alarms",
                "Personal Memory",
                "Spotify Music Engine",
                "UPI QR Pay Assistant",
                "WhatsApp Business Messaging",
                "Max + Nova Duo Mode",
                "YouTube Video Player",
                "Rapido Ride Booking",
                "2-Way Live Interpreter",
                "Live Real-Time Search"
            )
}

// ─────────────────────────────────────────────────────────────
//  COLOR TOKENS
// ─────────────────────────────────────────────────────────────

private val BgDeep: Color @Composable get() = LocalAppColors.current.bgDeep
private val GlowPurple  = Color(0xFFD4AF37)
private val GlowMagenta = Color(0xFFF3C64F)
private val HeroPurple  = Color(0xFFD4AF37)
private val HeroBlue    = Color(0xFFE2E8F0)
private val HeroGreen   = Color(0xFF34D399)
private val HeroOrange  = Color(0xFFF59E0B)
private val HeroPink    = Color(0xFFF472B6)
private val HeroYellow  = Color(0xFFFBBF24)
private val HeroCyan    = Color(0xFF94A3B8)
private val W100: Color @Composable get() = LocalAppColors.current.textDark
private val W35: Color @Composable get() = LocalAppColors.current.textMuted
private val W25: Color @Composable get() = LocalAppColors.current.textMuted
private val W12: Color @Composable get() = LocalAppColors.current.lineCol
private val W04: Color @Composable get() = LocalAppColors.current.inputBg
private val W03: Color @Composable get() = LocalAppColors.current.cardBg

@Composable
private fun Modifier.compactCard(r: Int = 16): Modifier {
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
    return this.novaSmokedGlass(radius = r.dp, accent = goldAccent)
}

// ─────────────────────────────────────────────────────────────
//  FEATURES LIST SCREEN
// ─────────────────────────────────────────────────────────────

@Composable
fun FeaturesScreen(
    highlightGeminiSetup: Boolean = false,
    onOpenSubscription: () -> Unit = {},
    onGeminiKeySaved: () -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    var geminiKeyInput by remember { mutableStateOf(prefs.googleApiKey) }
    var geminiKeySavedBanner by remember { mutableStateOf(false) }
    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val yearlyPrice by SubscriptionManager.yearlyPrice.collectAsState()
    val features = remember {
        listOf(
            FeatureItem(
                icon = Icons.Outlined.Mic,
                titleEn = "Voice Assistant",
                titleHi = "वॉयस असिस्टेंट",
                titleHinglish = "Voice Assistant",
                badge = "Core",
                descEn = "Speak naturally with instant low-latency conversational AI and barge-in audio.",
                descHi = "Vash AI से बिना रुके बातचीत करें। वह तुरंत समझकर नेचुरल आवाज़ में उत्तर देगी।",
                descHinglish = "Vash AI se bina ruke natural voice me baat karein. Wo turant samajhkar quick response degi.",
                examples = listOf("\"Bolo Max\"", "\"Hello Max\"", "\"Max suno\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Lightbulb,
                titleEn = "Flashlight Control",
                titleHi = "फ़्लैशलाइट कंट्रोल",
                titleHinglish = "Flashlight Control",
                badge = "Utility",
                descEn = "Turn torch on, off, or toggle instantly with fast verbal confirmation.",
                descHi = "फ़ोन की फ़्लैशलाइट तुरंत चालू या बंद करने का वॉयस निर्देश दें।",
                descHinglish = "Phone ki flashlight turant on ya off karne ke liye voice command dein.",
                examples = listOf("\"torch jala do\"", "\"torch band karo\"", "\"flashlight toggle\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.CameraAlt,
                titleEn = "Camera & Selfie",
                titleHi = "कैमरा और सेल्फ़ी",
                titleHinglish = "Camera & Selfie",
                badge = "Media",
                descEn = "Capture photos, front selfies, or start video recordings with timer countdowns.",
                descHi = "तुरंत फ़ोटो लें, सेल्फ़ी खींचें या टाइमर के साथ वीडियो रिकॉर्ड करें।",
                descHinglish = "Turant photo khinchein, front selfie lein ya timer ke sath video record karein.",
                examples = listOf("\"selfie khicho\"", "\"photo lo\"", "\"5 second ka video banao\""),
                accentColor = HeroPink
            ),
            FeatureItem(
                icon = Icons.Outlined.Visibility,
                titleEn = "Scene Analysis",
                titleHi = "रियल-टाइम दृश्य विश्लेषण",
                titleHinglish = "Scene Vision Analysis",
                badge = "Vision",
                descEn = "Use camera vision to describe surroundings, identify objects, and answer live queries.",
                descHi = "कैमरे के ज़रिए अपने सामने रखी चीज़ों और टेक्स्ट को समझें।",
                descHinglish = "Camera vision se aas-paas ki cheezein pehchanein aur visual sawal poochein.",
                examples = listOf("\"mere samne kya hai dekh kar batao\"", "\"cup pe kya likha hai\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.PhoneAndroid,
                titleEn = "Screen Analysis",
                titleHi = "स्क्रीन विज़न विश्लेषण",
                titleHinglish = "Screen Vision Analysis",
                badge = "Vision",
                descEn = "Analyze visible app screens, gallery photos, and prices with multimodal intelligence.",
                descHi = "स्क्रीन पर खुली किसी भी चीज़ या फ़ोटो का विश्लेषण कराएं।",
                descHinglish = "Screen par open kisi bhi app, image ya details ko multimodal AI se analyze karein.",
                examples = listOf("\"screen analyze karo\"", "\"gallery wali photo check karo\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.TouchApp,
                titleEn = "Smart Screen Clicks",
                titleHi = "स्मार्ट स्क्रीन क्लिक",
                titleHinglish = "Smart Screen Clicks",
                badge = "Navigation",
                descEn = "Instruct MAX to tap buttons, open apps, and navigate on-screen items hands-free.",
                descHi = "स्क्रीन पर दिखने वाले किसी भी बटन, ऐप या टेक्स्ट पर क्लिक करने को कहें।",
                descHinglish = "Screen par dikhne wale kisi bhi button, app ya text par hands-free tap karwayein.",
                examples = listOf("\"Settings click karo\"", "\"YouTube tap karo\"", "\"Ankit click karo\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.DirectionsCar,
                titleEn = "Smart Driving Mode",
                titleHi = "स्मार्ट ड्राइविंग मोड",
                titleHinglish = "Smart Driving Mode",
                badge = "Calls",
                descEn = "Hands-free driving safety. Automatically rejects incoming cellular & WhatsApp calls, sends smart auto-reply SMS, and delivers a missed-calls summary when you arrive.",
                descHi = "गाड़ी चलाते समय सुरक्षा। इनकमिंग कॉल और व्हाट्सएप कॉल अपने आप कट होंगे, कॉलर को ऑटो-एसएमएस जाएगा और ड्राइविंग खत्म होने पर छूटी हुई कॉल्स की समरी मिलेगी।",
                descHinglish = "Safe driving mode. Incoming calls auto-reject hongi, caller ko auto-SMS jayega aur drive ke baad summary milegi.",
                examples = listOf("\"driving mode on karo\"", "\"driving mode band karo\"", "\"turn on driving mode\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.Phone,
                titleEn = "Incoming Call Control",
                titleHi = "इनकमिंग कॉल कंट्रोल",
                titleHinglish = "Incoming Call Control",
                badge = "Calls",
                descEn = "Announces regular and WhatsApp callers. Answer or decline hands-free via voice.",
                descHi = "कॉल आने पर कॉलर का नाम बोलकर बताएगी और वॉयस से कॉल रिसीव/कट करेगी।",
                descHinglish = "Call aane par caller ka naam bolegi aur voice command se call receive ya cut karegi.",
                examples = listOf("\"call uthao\"", "\"pickup\"", "\"call cut kar do\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.Chat,
                titleEn = "WhatsApp Voice & Calls",
                titleHi = "व्हाट्सएप चैट व कॉल",
                titleHinglish = "WhatsApp Voice & Calls",
                badge = "Social",
                descEn = "Send WhatsApp messages, start voice/video calls, and auto-manage conversations.",
                descHi = "व्हाट्सएप मैसेज भेजें या कॉन्टैक्ट्स को डायरेक्ट वॉयस/वीडियो कॉल लगाएं।",
                descHinglish = "Voice command se WhatsApp message bhejein ya kisi ko voice aur video call lagayein.",
                examples = listOf("\"Ankit ko WhatsApp message bhejo\"", "\"Ankit ko WhatsApp call lagao\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.Sms,
                titleEn = "Phone Calls & SMS",
                titleHi = "फ़ोन कॉल व एसएमएस",
                titleHinglish = "Phone Calls & SMS",
                badge = "Calls",
                descEn = "Make direct carrier calls and send SMS to contacts with relationship search.",
                descHi = "अपने संपर्कों को सीधे फ़ोन कॉल लगाएं या मैसेज भेजें।",
                descHinglish = "Contacts ko direct normal phone call lagayein ya SMS message send karein.",
                examples = listOf("\"Ankit ko call karo\"", "\"Mummy ko SMS bhejo\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.Settings,
                titleEn = "System Controls",
                titleHi = "सिस्टम सेटिंग्स",
                titleHinglish = "System Controls & Settings",
                badge = "Utility",
                descEn = "Adjust volume, brightness, Wi-Fi, Bluetooth, Mobile Data, and Hotspot instantly.",
                descHi = "वॉल्यूम, ब्राइटनेस, वाई-फ़ाई, ब्लूटूथ और हॉटस्पॉट आसानी से नियंत्रित करें।",
                descHinglish = "Volume, brightness, Wi-Fi, Bluetooth, mobile data aur hotspot voice se control karein.",
                examples = listOf("\"volume full karo\"", "\"brightness badhao\"", "\"WiFi chalu karo\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Security,
                titleEn = "Anti-Theft Guard",
                titleHi = "एंटी-थेफ्ट सुरक्षा",
                titleHinglish = "Anti-Theft Touch Guard",
                badge = "Security",
                descEn = "Armed Touch Guard plays an alarm and secretly captures intruder photos if moved.",
                descHi = "टच गार्ड सक्रिय होने पर फ़ोन छूते ही अलार्म बजेगा और फ़ोटो कैप्चर होगी।",
                descHinglish = "Touch Guard on hone par phone hilte hi loud alarm bajega aur intruder photo capture hogi.",
                examples = listOf("\"touch guard active karo\"", "\"alarm band karo\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.Storage,
                titleEn = "Personal Memory",
                titleHi = "पर्सनल मेमोरी ब्रेन",
                titleHinglish = "Personal Memory Brain",
                badge = "Core",
                descEn = "Vash AI remembers your preferences, names, and key facts across live sessions.",
                descHi = "Vash AI को अपने बारे में बातें याद रखने को कहें ताकि वह व्यक्तिगत अनुभव दे।",
                descHinglish = "Vash AI aapki pasand aur zaroori baatein yaad rakhti hai taaki personalized experience de sake.",
                examples = listOf("\"yaad rakhna ki mera favorite color blue hai\"", "\"meri memory clear karo\""),
                accentColor = HeroYellow
            ),
            FeatureItem(
                icon = Icons.Outlined.Info,
                titleEn = "Live Device Status",
                titleHi = "डिवाइस स्टेटस व मौसम",
                titleHinglish = "Live Device Status",
                badge = "Utility",
                descEn = "Instant 0ms responses for time, date, battery level, charging status, and weather.",
                descHi = "समय, तारीख, बैटरी प्रतिशत और मौसम की जानकारी तुरंत प्राप्त करें।",
                descHinglish = "Time, date, battery percentage, charging status aur mausam ki instant update paayein.",
                examples = listOf("\"time kya hua\"", "\"battery kitni hai\"", "\"mausam kaisa hai\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.MusicNote,
                titleEn = "Spotify Music Engine",
                titleHi = "स्पॉटिफ़ाई म्यूजिक",
                titleHinglish = "Spotify Music Engine",
                badge = "Media",
                descEn = "Play songs, artists, and playlists on Spotify. Full playback, pause, and next track controls.",
                descHi = "स्पॉटिफ़ाई पर कोई भी गाना, प्लेलिस्ट या आर्टिस्ट चलाएं और नियंत्रित करें।",
                descHinglish = "Spotify par koi bhi song, artist ya playlist voice se play, pause aur change karein.",
                examples = listOf("\"Spotify pe challeya play karo\"", "\"liked songs chalao\"", "\"gaana roko\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.PlayCircle,
                titleEn = "YouTube Video Player",
                titleHi = "यूट्यूब वीडियो प्लेयर",
                titleHinglish = "YouTube Video Player",
                badge = "Media",
                descEn = "Search and stream any video or music on YouTube hands-free.",
                descHi = "यूट्यूब पर कोई भी वीडियो सर्च करें और डायरेक्ट प्ले करें।",
                descHinglish = "YouTube par koi bhi video ya music search karein aur hands-free stream karein.",
                examples = listOf("\"YouTube par tech news search karo\"", "\"video play karo\""),
                accentColor = HeroPink
            ),
            FeatureItem(
                icon = Icons.Outlined.Translate,
                titleEn = "Polyglot Multilingual",
                titleHi = "बहुभाषी अनुवाद",
                titleHinglish = "Multilingual Support",
                badge = "Core",
                descEn = "Speaks and understands Indian & international languages with real-time translation.",
                descHi = "हिंदी, हिंग्लिश, इंग्लिश व अन्य क्षेत्रीय भाषाओं में बातचीत करें।",
                descHinglish = "Hindi, Hinglish, English aur kai Indian regional languages me fluently baat karein.",
                examples = listOf("\"English mein baat karo\"", "\"Translate to Hindi\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Search,
                titleEn = "Google Web Search",
                titleHi = "गूगल वेब सर्च",
                titleHinglish = "Google Web Search",
                badge = "Utility",
                descEn = "Live web search for factual queries, news, cricket scores, and instant answers.",
                descHi = "गूगल से लाइव खबरें, स्कोर और किसी भी प्रश्न का त्वरित उत्तर पाएं।",
                descHinglish = "Google se live news, cricket scores aur factual sawalon ke quick answers paayein.",
                examples = listOf("\"Google par search karo aaj ka match\"", "\"news sunao\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.AccessTime,
                titleEn = "Reminders & Alarms",
                titleHi = "रिमाइंडर और टाइमर",
                titleHinglish = "Reminders & Alarms",
                badge = "Utility",
                descEn = "Schedule time-based voice reminders and alerts for important daily tasks.",
                descHi = "ज़रूरी कामों के लिए सटीक समय पर वॉयस रिमाइंडर सेट करें।",
                descHinglish = "Daily tasks aur important kaam ke liye specific time par voice reminder set karein.",
                examples = listOf("\"reminder lagao 5 baje chai peena hai\"", "\"meeting reminder\""),
                accentColor = HeroYellow
            ),
            FeatureItem(
                icon = Icons.Outlined.TwoWheeler,
                titleEn = "Rapido Ride Booking",
                titleHi = "रेपिडो राइड बुकिंग",
                titleHinglish = "Rapido Ride Booking",
                badge = "Utility",
                descEn = "Book Bike, Auto, or Cab on Rapido hands-free with smart destination search and vehicle selection.",
                descHi = "रेपिडो पर वॉयस से बाइक, ऑटो या कैब राइड तुरंत सर्च और बुक करें।",
                descHinglish = "Rapido par voice se Bike, Auto ya Cab ride book karein. Destination aur vehicle auto-select ho jayega.",
                examples = listOf("\"Rapido pe auto book karo Rajiv Chowk\"", "\"Rapido se bike book kar do\"", "\"Rapido cab book karo\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.Translate,
                titleEn = "2-Way Live Interpreter",
                titleHi = "2-वे लाइव दुभाषिया मोड",
                titleHinglish = "2-Way Live Interpreter",
                badge = "Core",
                descEn = "Real-time bidirectional voice translation between two languages (e.g. Hindi ↔ English or Spanish) right inside your live conversation.",
                descHi = "दो भाषाओं के बीच रियल-टाइम लाइव वॉयस ट्रांसलेशन। आप हिंदी बोलें और MAX दूसरी भाषा में तुरंत अनुवाद करके सुनाएगी।",
                descHinglish = "Do bhashaon ke beech real-time 2-way voice translation. Aap Hindi bolein aur Max turant English ya Spanish mein translate karegi.",
                examples = listOf("\"Interpreter mode on karo\"", "\"Hindi aur Spanish interpreter chalu karo\"", "\"Interpreter mode band karo\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.TravelExplore,
                titleEn = "Live Real-Time Search",
                titleHi = "लाइव रियल-टाइम जानकारी",
                titleHinglish = "Live Real-Time Search",
                badge = "Core",
                descEn = "Powered by Gemini Google Search Grounding for instant live cricket scores, stock & gold prices, train/flight status, and current events.",
                descHi = "जेमिनी गूगल सर्च ग्राउंडिंग की मदद से लाइव क्रिकेट स्कोर, सोने/शेयर के भाव, ट्रेन स्टेटस और ताज़ा खबरें सीधे आवाज़ में सुनें।",
                descHinglish = "Gemini Google Search Grounding se live cricket score, gold/stock rates, train status aur current news seedhe voice mein jaanein.",
                examples = listOf("\"Aaj gold ka rate kya hai\"", "\"India match ka live score batao\"", "\"Sensex abhi kitne par hai\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.ShoppingCart,
                titleEn = "Amazon Voice Shopping",
                titleHi = "अमेज़न वॉइस शॉपिंग",
                titleHinglish = "Amazon Voice Shopping",
                badge = "Shopping",
                descEn = "Search products, browse results, check reviews, pick size or color, add to cart, and manage orders hands-free on Amazon.",
                descHi = "आवाज़ से अमेज़न पर प्रोडक्ट खोजें, रिव्यू पढ़ें, साइज़/कलर चुनें, कार्ट में डालें और ऑर्डर देखें।",
                descHinglish = "Amazon pe voice se product search karo, reviews dekho, size/color select karo, cart mein add karo aur orders check karo.",
                examples = listOf("\"Amazon pe wireless earbuds search karo\"", "\"size large select karo\"", "\"add to cart\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.QrCodeScanner,
                titleEn = "UPI QR Pay Assistant",
                titleHi = "यूपीआई क्यूआर पेमेंट",
                titleHinglish = "UPI QR Pay Assistant",
                badge = "Utility",
                descEn = "Launch instant UPI QR payments with exact amounts across Google Pay, PhonePe, or Paytm by simply speaking.",
                descHi = "सिर्फ बोलकर Google Pay, PhonePe या Paytm से तुरंत QR पेमेंट शुरू करें।",
                descHinglish = "Bas bolkar Google Pay, PhonePe ya Paytm se exact amount ka QR payment open karo.",
                examples = listOf("\"500 rupaye QR pay karo\"", "\"PhonePe se 200 pay karo\"", "\"scan QR\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.Navigation,
                titleEn = "Google Maps Navigation",
                titleHi = "गूगल मैप्स नेविगेशन",
                titleHinglish = "Google Maps Navigation",
                badge = "Navigation",
                descEn = "Start turn-by-turn navigation, inspect routes, or jump straight to any destination on Google Maps with your voice.",
                descHi = "आवाज़ से किसी भी जगह का रास्ता, दूरी और टर्न-बाय-टर्न नेविगेशन तुरंत शुरू करें।",
                descHinglish = "Voice se kisi bhi destination ka turn-by-turn Google Maps navigation turant start karo.",
                examples = listOf("\"Connaught Place ka rasta dikhao\"", "\"Airport navigate karo\"", "\"Map pe Jaipur dikhao\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.NearMe,
                titleEn = "Nearby Places Finder",
                titleHi = "आसपास की जगहें खोजें",
                titleHinglish = "Nearby Places Finder",
                badge = "Navigation",
                descEn = "Find nearby ATMs, petrol pumps, hospitals, cafes, restaurants, and pharmacies around your live GPS location.",
                descHi = "अपनी लोकेशन के पास ATM, पेट्रोल पंप, अस्पताल, कैफे और रेस्टोरेंट तुरंत खोजें।",
                descHinglish = "Apni live location ke paas ATM, petrol pump, hospital, cafe ya restaurant turant dhoondo.",
                examples = listOf("\"Mere paas petrol pump dikhao\"", "\"Nearby hospital\"", "\"Closest cafe\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.BusinessCenter,
                titleEn = "WhatsApp Business Messaging",
                titleHi = "व्हाट्सएप बिज़नेस मैसेज",
                titleHinglish = "WhatsApp Business",
                badge = "Calls",
                descEn = "Send quick customer or work messages directly through WhatsApp Business without lifting a finger.",
                descHi = "बिना टाइप किए व्हाट्सएप बिज़नेस से सीधे काम या ग्राहक के मैसेज भेजें।",
                descHinglish = "Hands-free WhatsApp Business se client ya work messages turant bhejo.",
                examples = listOf("\"WhatsApp Business pe Rahul ko hi bhejo\"", "\"Business WhatsApp message bhejo\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.Sos,
                titleEn = "Emergency SOS Alert",
                titleHi = "इमरजेंसी SOS अलर्ट",
                titleHinglish = "Emergency SOS",
                badge = "Security",
                descEn = "Trigger rapid emergency SOS actions and instant alerts when you need help the fastest.",
                descHi = "जरूरत के समय तुरंत इमरजेंसी SOS अलर्ट और कॉल सक्रिय करें।",
                descHinglish = "Emergency mein ek command se turant SOS alert activate karo.",
                examples = listOf("\"Emergency SOS\"", "\"Help mode on karo\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.PhoneAndroid,
                titleEn = "Find My Device Mode",
                titleHi = "फाइंड माय डिवाइस",
                titleHinglish = "Find My Device",
                badge = "Security",
                descEn = "Activate anti-loss Find My Device ring and alert protection to locate your phone quickly.",
                descHi = "फोन खोने पर तेज़ अलर्ट और फाइंड माय डिवाइस सुरक्षा सक्रिय करें।",
                descHinglish = "Phone dhoondhne ke liye Find My Device alert mode on/off karo.",
                examples = listOf("\"Find my device on karo\"", "\"Find my device band karo\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.Keyboard,
                titleEn = "Voice Typing & Paste",
                titleHi = "वॉइस टाइपिंग और पेस्ट",
                titleHinglish = "Voice Typing & Paste",
                badge = "Utility",
                descEn = "Dictate messages, paste text into any active app field, or clear text boxes effortlessly using voice.",
                descHi = "किसी भी ऐप में आवाज़ से टेक्स्ट टाइप, पेस्ट या क्लियर करें।",
                descHinglish = "Kisi bhi app mein bolkar type karo, paste karo ya text box clear karo.",
                examples = listOf("\"Type karo hello sir\"", "\"Paste karo\"", "\"Text clear karo\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Newspaper,
                titleEn = "Daily News Briefings",
                titleHi = "डेली न्यूज़ ब्रीफिंग",
                titleHinglish = "Daily News Briefing",
                badge = "Media",
                descEn = "Listen to crisp top headlines across India, tech, sports, business, and world news on demand.",
                descHi = "भारत, टेक, स्पोर्ट्स, बिज़नेस और दुनिया की ताज़ा सुर्खियाँ आवाज़ में सुनें।",
                descHinglish = "Tech, sports, business ya top headlines seedhe voice mein suno.",
                examples = listOf("\"Aaj ki news sunao\"", "\"Tech news batao\"", "\"Sports headlines\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.FaceRetouchingNatural,
                titleEn = "Selfie Look & Style AI",
                titleHi = "सेल्फी लुक और स्टाइल AI",
                titleHinglish = "Selfie Look AI",
                badge = "Vision",
                descEn = "Snap a selfie and get friendly feedback on outfit, grooming, lighting, and overall vibe.",
                descHi = "सेल्फी लेकर अपने लुक, आउटफिट और लाइटिंग पर तुरंत फीडबैक पाएं।",
                descHinglish = "Selfie lekar outfit, grooming aur look pe instant friendly feedback paao.",
                examples = listOf("\"Mera look kaisa lag raha hai\"", "\"Selfie analyze karo\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.Group,
                titleEn = "Max + Nova Duo Mode",
                titleHi = "मैक्स + नोवा डुओ मोड",
                titleHinglish = "Max + Nova Duo",
                badge = "Core",
                descEn = "Unlock both Max (Female) and Nova (Male) AI assistants with 100% power and switch anytime.",
                descHi = "मैक्स (फीमेल) और नोवा (मेल) दोनों AI असिस्टेंट को अनलॉक करें और कभी भी स्विच करें।",
                descHinglish = "Max (Female) aur Nova (Male) dono AI assistants full power ke saath unlock karo.",
                examples = listOf("\"Switch to Nova\"", "\"Switch to Max\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Alarm,
                titleEn = "Smart Alarms & Power Controls",
                titleHi = "स्मार्ट अलार्म और पावर कंट्रोल",
                titleHinglish = "Alarms & Power Controls",
                badge = "Utility",
                descEn = "Set quick alarms, toggle airplane mode, hotspot, mobile data, or open the power menu with zero taps.",
                descHi = "बिना टच किए अलार्म सेट करें, एयरप्लेन मोड, हॉटस्पॉट, डेटा या पावर मेन्यू खोलें।",
                descHinglish = "Bina touch kiye alarm lagao, hotspot/data/airplane mode toggle karo ya power menu kholo.",
                examples = listOf("\"Subah 6 baje ka alarm lagao\"", "\"Hotspot on karo\"", "\"Airplane mode toggle\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.Screenshot,
                titleEn = "Screenshot Capture",
                titleHi = "स्क्रीनशॉट कैप्चर",
                titleHinglish = "Screenshot Capture",
                badge = "Utility",
                descEn = "Take instant full-screen screenshots hands-free by voice command — included in the Free plan.",
                descHi = "वॉयस कमांड से तुरंत स्क्रीनशॉट लें — फ्री प्लान में शामिल।",
                descHinglish = "Voice command se turant screenshot lo — yeh Free plan me bhi available hai.",
                examples = listOf("\"Screenshot le lo\"", "\"Take a screenshot\"", "\"SS lo\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.Reply,
                titleEn = "WhatsApp Lock Auto-Reply",
                titleHi = "व्हाट्सऐप लॉक ऑटो-रिप्लाई",
                titleHinglish = "WhatsApp Lock Auto-Reply",
                badge = "Calls",
                descEn = "Automatically replies to WhatsApp messages only when your phone is locked, and notifies you who messaged when you unlock.",
                descHi = "फ़ोन लॉक होने पर ही व्हाट्सऐप मैसेज का ऑटो-रिप्लाई देता है और अनलॉक करने पर बताता है किसका मैसेज आया था।",
                descHinglish = "Phone lock hone par hi auto-reply bhejta hai aur unlock karne par batata hai kisne message kiya tha.",
                examples = listOf("\"WhatsApp auto reply on karo\"", "\"Auto reply message set karo\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.NotificationsActive,
                titleEn = "Voice Notification Reader",
                titleHi = "वॉयस नोटिफिकेशन रीडर",
                titleHinglish = "Voice Notification Reader",
                badge = "Core",
                descEn = "Reads every incoming app notification aloud in your chosen language without touching the phone.",
                descHi = "हर आने वाले ऐप नोटिफिकेशन को आपकी भाषा में बोलकर सुनाता है।",
                descHinglish = "Har app ke incoming notification ko bina phone uthaye bolkar sunata hai.",
                examples = listOf("\"Notifications read karo\"", "\"Alerts sunao\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Apps,
                titleEn = "App Launcher",
                titleHi = "ऐप लॉन्चर",
                titleHinglish = "Open Any App",
                badge = "Utility",
                descEn = "Open any installed app on your phone instantly with a simple voice command.",
                descHi = "सिर्फ़ बोलकर अपने फ़ोन का कोई भी ऐप तुरंत खोलें।",
                descHinglish = "Sirf bolkar phone ka koi bhi app turant kholo.",
                examples = listOf("\"Instagram kholo\"", "\"Open WhatsApp\"", "\"YouTube chalao\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.SwipeVertical,
                titleEn = "Home, Back & Scroll Gestures",
                titleHi = "होम, बैक और स्क्रॉल जेस्चर",
                titleHinglish = "Home, Back & Scroll",
                badge = "Utility",
                descEn = "Go home, go back, scroll up/down, or jump straight to the top or bottom of any page hands-free.",
                descHi = "बिना छुए होम जाएं, बैक करें, ऊपर/नीचे स्क्रॉल करें या सीधे पेज के टॉप/बॉटम पर जाएं।",
                descHinglish = "Bina touch kiye home, back, scroll up/down ya bilkul upar/neeche jao.",
                examples = listOf("\"Home jao\"", "\"Back karo\"", "\"Scroll down\"", "\"Bilkul neeche jao\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.PlayArrow,
                titleEn = "Reels & Shorts Control",
                titleHi = "रील्स और शॉर्ट्स कंट्रोल",
                titleHinglish = "Next & Previous Reel",
                badge = "Media",
                descEn = "Swipe to the next or previous Instagram Reel or YouTube Short completely hands-free.",
                descHi = "बिना टच किए अगली या पिछली रील या शॉर्ट वीडियो चलाएं।",
                descHinglish = "Bina phone touch kiye next ya previous Reel/Short dekho.",
                examples = listOf("\"Next reel\"", "\"Previous reel\"", "\"Agli video\""),
                accentColor = HeroPink
            ),
            FeatureItem(
                icon = Icons.Outlined.Videocam,
                titleEn = "Video Recording & Countdown",
                titleHi = "वीडियो रिकॉर्डिंग और काउंटडाउन",
                titleHinglish = "Video & Timer Shots",
                badge = "Vision",
                descEn = "Start rear or selfie video recording and take timed countdown photos or videos by voice.",
                descHi = "आवाज़ से फ्रंट या बैक वीडियो रिकॉर्ड करें और काउंटडाउन के साथ फ़ोटो/वीडियो लें।",
                descHinglish = "Voice se video record karo aur 3/5 second timer ke saath photo ya selfie lo.",
                examples = listOf("\"Video record karo\"", "\"5 second baad selfie lo\"", "\"Selfie video banao\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.FlipCameraAndroid,
                titleEn = "Camera Flip & Shutter",
                titleHi = "कैमरा फ्लिप और शटर",
                titleHinglish = "Flip Camera & Shutter",
                badge = "Vision",
                descEn = "Switch between front and rear cameras, tap the shutter, or analyze your last captured photo.",
                descHi = "फ्रंट और बैक कैमरा स्विच करें, फोटो क्लिक करें या आखिरी फोटो का विश्लेषण करें।",
                descHinglish = "Camera flip karo, shutter click karo ya last photo ko AI se analyze karwao.",
                examples = listOf("\"Camera flip karo\"", "\"Photo click karo\"", "\"Last photo dekho\""),
                accentColor = HeroYellow
            ),
            FeatureItem(
                icon = Icons.Outlined.VolumeUp,
                titleEn = "Volume & Sound Modes",
                titleHi = "वॉल्यूम और साउंड मोड",
                titleHinglish = "Volume & Ringer Modes",
                badge = "Utility",
                descEn = "Raise, lower, set exact volume percentage, check volume level, or switch Silent, Vibrate, and Normal modes.",
                descHi = "वॉल्यूम बढ़ाएं/घटाएं, साइलेंट, वाइब्रेट या नॉर्मल मोड बदलें और वॉल्यूम स्तर पूछें।",
                descHinglish = "Volume up/down/set karo, volume kitna hai pucho ya silent/vibrate/normal mode lagao.",
                examples = listOf("\"Volume 70 karo\"", "\"Silent mode on karo\"", "\"Vibrate mode lagao\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.Brightness6,
                titleEn = "Screen Brightness Control",
                titleHi = "स्क्रीन ब्राइटनेस कंट्रोल",
                titleHinglish = "Brightness Control",
                badge = "Utility",
                descEn = "Adjust brightness up, down, max, min, auto, or check the current screen brightness level.",
                descHi = "स्क्रीन की ब्राइटनेस बढ़ाएं, घटाएं, फुल/लो या ऑटो करें और करंट लेवल जानें।",
                descHinglish = "Brightness badhao, kam karo, full/auto lagao ya current brightness check karo.",
                examples = listOf("\"Brightness full karo\"", "\"Brightness kam karo\"", "\"Auto brightness lagao\""),
                accentColor = HeroYellow
            ),
            FeatureItem(
                icon = Icons.Outlined.Wifi,
                titleEn = "Wi-Fi, Bluetooth & Data Toggles",
                titleHi = "वाई-फाई, ब्लूटूथ और डेटा टॉगल",
                titleHinglish = "Network Toggles",
                badge = "Utility",
                descEn = "Quickly toggle Wi-Fi, Bluetooth, Hotspot, Mobile Data, and Airplane Mode directly by voice.",
                descHi = "वाई-फाई, ब्लूटूथ, हॉटस्पॉट, मोबाइल डेटा और एयरप्लेन मोड तुरंत चालू या बंद करें।",
                descHinglish = "Voice se Wi-Fi, Bluetooth, Hotspot, Mobile Data aur Airplane Mode toggle karo.",
                examples = listOf("\"Wi-Fi on karo\"", "\"Bluetooth band karo\"", "\"Mobile data on karo\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.WbSunny,
                titleEn = "Live Weather & Location",
                titleHi = "लाइव मौसम और लोकेशन",
                titleHinglish = "Weather & My Location",
                badge = "Utility",
                descEn = "Get instant live weather forecasts and find out your current GPS location aloud.",
                descHi = "मौसम का हाल और अपनी वर्तमान लोकेशन तुरंत जानें।",
                descHinglish = "Aaj ka mausam aur apni current location turant bolo kar pucho.",
                examples = listOf("\"Mausam kaisa hai\"", "\"Meri location kya hai\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.BatteryFull,
                titleEn = "Battery, Time, Date & Day",
                titleHi = "बैटरी, समय, तारीख और दिन",
                titleHinglish = "Battery, Time & Date",
                badge = "Utility",
                descEn = "Check battery percentage, current time, today's date, and day of the week instantly.",
                descHi = "बैटरी प्रतिशत, समय, आज की तारीख और दिन तुरंत पूछें।",
                descHinglish = "Kitni battery hai, time kya hua, aaj kaunsi date ya din hai — turant pucho.",
                examples = listOf("\"Battery kitni hai\"", "\"Time batao\"", "\"Aaj kaun sa din hai\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.ImageSearch,
                titleEn = "Google Image Search",
                titleHi = "गूगल इमेज सर्च",
                titleHinglish = "Google Image Search",
                badge = "Core",
                descEn = "Search images on Google directly by voice — included in the Free plan.",
                descHi = "आवाज़ से गूगल पर इमेज सर्च करें — फ्री प्लान में शामिल।",
                descHinglish = "Voice se direct Google par photos/images search karo.",
                examples = listOf("\"Google par photo search karo\"", "\"Image search\""),
                accentColor = HeroBlue
            ),
            FeatureItem(
                icon = Icons.Outlined.BatteryChargingFull,
                titleEn = "Charging Voice Alerts",
                titleHi = "चार्जिंग वॉयस अलर्ट",
                titleHinglish = "Charger Connect Alerts",
                badge = "Utility",
                descEn = "Announces aloud whenever your charger is plugged in or disconnected.",
                descHi = "चार्जर लगाने या निकालने पर तुरंत बोलकर बताता है।",
                descHinglish = "Charger connect ya disconnect hone par bolkar alert deta hai.",
                examples = listOf("\"Charger connect alert\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.VisibilityOff,
                titleEn = "Privacy Shield Overlay",
                titleHi = "प्राइवेसी शील्ड ओवरले",
                titleHinglish = "Privacy Shield",
                badge = "Security",
                descEn = "Protect your screen from shoulder-surfing with a smart privacy shield overlay when someone peeks.",
                descHi = "आस-पास कोई स्क्रीन देखे तो स्मार्ट प्राइवेसी शील्ड से अपनी स्क्रीन सुरक्षित रखें।",
                descHinglish = "Koi peeche se phone dekhe to screen ko privacy shield se protect karta hai.",
                examples = listOf("\"Privacy shield on karo\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.PhoneInTalk,
                titleEn = "Speakerphone Call Control",
                titleHi = "स्पीकरफ़ोन कॉल कंट्रोल",
                titleHinglish = "Speakerphone Calls",
                badge = "Calls",
                descEn = "Place calls directly on speakerphone or turn speaker on/off during active calls by voice.",
                descHi = "सीधे स्पीकरफ़ोन पर कॉल लगाएं या चालू कॉल में स्पीकर ऑन/ऑफ करें।",
                descHinglish = "Direct speaker par call lagao ya chalte call me speaker on/off karo.",
                examples = listOf("\"Speaker pe call lagao\"", "\"Speaker on karo\""),
                accentColor = HeroGreen
            ),
            FeatureItem(
                icon = Icons.Outlined.Backspace,
                titleEn = "Clear Text & Smart Auto-Scroll",
                titleHi = "टेक्स्ट क्लियर और स्मार्ट स्क्रॉल",
                titleHinglish = "Clear Text & Smart Scroll",
                badge = "Utility",
                descEn = "Clear typed text fields instantly and smoothly auto-scroll long pages or chats.",
                descHi = "टाइप किया हुआ टेक्स्ट तुरंत साफ करें और लंबे पेज ऑटो-स्क्रॉल करें।",
                descHinglish = "Input box clear karo ya lambi chat/page ko smart auto-scroll karo.",
                examples = listOf("\"Text clear karo\"", "\"Smart scroll start karo\""),
                accentColor = HeroCyan
            ),
            FeatureItem(
                icon = Icons.Outlined.ShoppingBag,
                titleEn = "Amazon Cart, Orders & Reviews",
                titleHi = "अमेज़न कार्ट, ऑर्डर और रिव्यू",
                titleHinglish = "Amazon Cart & Reviews",
                badge = "Shopping",
                descEn = "Add items to cart, view orders, browse next/previous products, compare best picks, and read reviews by voice.",
                descHi = "कार्ट में सामान जोड़ें, ऑर्डर देखें, प्रोडक्ट कंपेयर करें और रिव्यू सुनें।",
                descHinglish = "Amazon pe product compare karo, reviews suno, cart me add karo ya orders dekho.",
                examples = listOf("\"Add to cart\"", "\"Mera order dikhao\"", "\"Best option batao\""),
                accentColor = HeroOrange
            ),
            FeatureItem(
                icon = Icons.Outlined.Tune,
                titleEn = "In-App Voice Navigation",
                titleHi = "इन-ऐप वॉयस नेविगेशन",
                titleHinglish = "Voice App Navigation",
                badge = "Core",
                descEn = "Jump directly to Settings, History, Profile, Help, FAQ, or toggle app switches hands-free by voice.",
                descHi = "वॉयस से सीधे सेटिंग्स, हिस्ट्री, प्रोफ़ाइल या किसी भी टॉगल को खोलें और बदलें।",
                descHinglish = "Bolkar seedha Settings, History, Profile ya koi bhi app toggle on/off karo.",
                examples = listOf("\"Open settings\"", "\"Show history\"", "\"Open profile\""),
                accentColor = HeroPurple
            ),
            FeatureItem(
                icon = Icons.Outlined.Monitor,
                titleEn = "Screen Monitor Quality Control",
                titleHi = "स्क्रीन मॉनिटर क्वालिटी कंट्रोल",
                titleHinglish = "Screen Monitor Settings",
                badge = "Vision",
                descEn = "Switch monitored displays and tune live screen awareness capture quality anytime by voice.",
                descHi = "स्क्रीन अवेयरनेस की क्वालिटी और डिस्प्ले सेटिंग्स को आवाज़ से कंट्रोल करें।",
                descHinglish = "Live screen awareness ki display aur capture quality voice se adjust karo.",
                examples = listOf("\"Screen monitor quality high karo\""),
                accentColor = HeroCyan
            )
        )
    }

    var selectedFeature by remember { mutableStateOf<FeatureItem?>(null) }
    var selectedCategory by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }

    val categories = remember {
        listOf("All", "Core", "Media", "Vision", "Utility", "Calls", "Shopping", "Security", "Navigation")
    }

    val filteredFeatures = remember(selectedCategory, searchQuery) {
        features.filter { item ->
            val matchesCategory = selectedCategory == "All" || item.badge.equals(selectedCategory, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() ||
                    item.titleEn.contains(searchQuery, ignoreCase = true) ||
                    item.titleHi.contains(searchQuery, ignoreCase = true) ||
                    item.titleHinglish.contains(searchQuery, ignoreCase = true) ||
                    item.descEn.contains(searchQuery, ignoreCase = true) ||
                    item.descHinglish.contains(searchQuery, ignoreCase = true) ||
                    item.descHi.contains(searchQuery, ignoreCase = true) ||
                    item.badge.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    var showApiKeyCard by remember(highlightGeminiSetup) { mutableStateOf(highlightGeminiSetup || prefs.googleApiKey.isBlank()) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .rubberStretchScrollFeedback(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 148.dp)
        ) {
            // CLEAN EDITORIAL EXPLORE HEADER + COMPACT STATUS PILLS
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (onBack != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .novaInteractiveTouch { onBack() }
                                    .novaSmokedGlass(radius = 18.dp, accent = LocalAppColors.current.glowColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Back to Profile",
                                    tint = LocalAppColors.current.textDark,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "Features",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = LocalAppColors.current.textDark
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0A0B10), CircleShape)
                                    .border(1.2.dp, goldAccent.copy(alpha = 0.72f), CircleShape)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.app_logo),
                                    contentDescription = "Vash AI Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                )
                            }
                            Column {
                                Text(
                                    "DISCOVER CAPABILITIES".localize(),
                                    fontSize = 9.5.sp,
                                    color = goldAccent,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.6.sp
                                )
                                Text(
                                    "Vash Explore".localize(),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = W100,
                                    letterSpacing = (-0.5).sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .novaSmokedGlass(radius = 16.dp, accent = goldAccent)
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                "${features.size} Tools",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = goldAccent
                            )
                        }
                    }

                    // Smoked Glass Search Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .novaSmokedGlass(radius = 16.dp, accent = goldAccent)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = W35,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        "Search features or commands...",
                                        fontSize = 13.sp,
                                        color = W35
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = W100
                                    ),
                                    cursorBrush = SolidColor(colors.glowColor),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear",
                                    tint = W35,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { searchQuery = "" }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Category Filter Bubble Pills
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(categories) { cat ->
                            val isSelected = selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .novaInteractiveTouch { selectedCategory = cat }
                                    .clip(RoundedCornerShape(20.dp))
                                    .then(
                                        if (isSelected) {
                                            Modifier.background(goldAccent, RoundedCornerShape(20.dp))
                                        } else {
                                            Modifier.novaSmokedGlass(radius = 20.dp, accent = goldAccent)
                                        }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = cat,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.onAccent else W100
                                )
                            }
                        }
                    }
                }
            }

            val freeFeatures = filteredFeatures.filter { !it.isPremium }
            val premiumFeatures = filteredFeatures.filter { it.isPremium }
            val silverAccent = if (isDark) Color(0xFFCBD5E1) else Color(0xFF64748B)

            // FREE FEATURES SECTION
            if (freeFeatures.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "FREE FEATURES".localize(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            color = silverAccent
                        )
                        Box(
                            modifier = Modifier
                                .background(silverAccent.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .border(0.6.dp, silverAccent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${freeFeatures.size} FREE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = silverAccent
                            )
                        }
                    }
                }
                items(freeFeatures, key = { "free_${it.titleEn}" }) { feature ->
                    ExploreFeatureRow(feature = feature, isLocked = false) {
                        selectedFeature = feature
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            // PREMIUM FEATURES SECTION
            if (premiumFeatures.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (freeFeatures.isNotEmpty()) 14.dp else 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WorkspacePremium,
                                contentDescription = null,
                                tint = goldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "PREMIUM FEATURES".localize(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp,
                                color = goldAccent
                            )
                        }
                        Box(
                            modifier = Modifier
                                .background(
                                    if (isSubscribed) Color(0xFF4ADE80).copy(alpha = 0.14f) else goldAccent.copy(alpha = 0.14f),
                                    RoundedCornerShape(8.dp)
                                )
                                .border(
                                    0.6.dp,
                                    if (isSubscribed) Color(0xFF4ADE80).copy(alpha = 0.45f) else goldAccent.copy(alpha = 0.45f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (isSubscribed) "${activePlan.title.uppercase()} UNLOCKED" else "PRO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = if (isSubscribed) Color(0xFF4ADE80) else goldAccent
                            )
                        }
                    }
                }
                items(premiumFeatures, key = { "pro_${it.titleEn}" }) { feature ->
                    ExploreFeatureRow(feature = feature, isLocked = !isSubscribed) {
                        selectedFeature = feature
                    }
                    Spacer(Modifier.height(9.dp))
                }
            }
        }

        // COMPACT DETAIL MODAL
        AnimatedVisibility(
            visible = selectedFeature != null,
            enter = fadeIn(tween(240)) +
                scaleIn(spring(dampingRatio = 0.78f, stiffness = 360f), initialScale = 0.88f) +
                slideInVertically(spring(dampingRatio = 0.82f, stiffness = 360f)) { it / 14 },
            exit = fadeOut(tween(180)) +
                scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.90f) +
                slideOutVertically(tween(180)) { it / 18 }
        ) {
            selectedFeature?.let { feature ->
                CompactDetailModal(
                    feature = feature,
                    isLocked = feature.isPremium && !isSubscribed,
                    onUnlockPro = {
                        selectedFeature = null
                        onOpenSubscription()
                    },
                    onClose = { selectedFeature = null }
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  COMPACT SLEEK FEATURE CARD
// ─────────────────────────────────────────────────────────────

// ─────────────────────────────────────────────────────────────
//  BENTO LIQUID GLASS FEATURE BUBBLE CARD
// ─────────────────────────────────────────────────────────────

@Composable
fun ExploreFeatureRow(feature: FeatureItem, isLocked: Boolean = false, onClick: () -> Unit) {
    val currentLang = LocalAppLanguage.current
    val isPureHindi = currentLang.equals("hindi", ignoreCase = true)
    val isHinglish = currentLang.equals("hinglish", ignoreCase = true)
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
    val silverAccent = if (colors.isDark) Color(0xFFCBD5E1) else Color(0xFF64748B)
    val tierAccent = if (feature.isPremium) goldAccent else silverAccent
    val titleColor = if (feature.isPremium) {
        if (colors.isDark) Color(0xFFFDE68A) else Color(0xFFB45309)
    } else {
        if (colors.isDark) Color(0xFFD8E2EE) else Color(0xFF475569)
    }
    val iconColor = feature.accentColor

    val displayTitle = when {
        isPureHindi -> feature.titleHi
        isHinglish -> feature.titleHinglish
        else -> feature.titleEn
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .novaInteractiveTouch { onClick() }
            .novaSmokedGlass(radius = 16.dp, accent = tierAccent)
            .background(
                tierAccent.copy(alpha = if (feature.isPremium) 0.08f else 0.04f),
                RoundedCornerShape(16.dp)
            )
            .border(
                width = if (feature.isPremium) 0.9.dp else 0.7.dp,
                color = tierAccent.copy(alpha = if (feature.isPremium) 0.45f else 0.28f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(iconColor.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                .border(0.8.dp, iconColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
        ) {
            Icon(
                imageVector = feature.icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp)
            )
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = displayTitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Box(
                modifier = Modifier
                    .background(tierAccent.copy(alpha = 0.13f), RoundedCornerShape(6.dp))
                    .border(0.5.dp, tierAccent.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = feature.badge.uppercase(),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = tierAccent
                )
            }
        }

        if (isLocked) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .background(goldAccent.copy(alpha = 0.14f), CircleShape)
                    .border(0.7.dp, goldAccent.copy(alpha = 0.45f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Premium Locked",
                    tint = goldAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = tierAccent.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun BentoFeatureBubbleCard(feature: FeatureItem, onClick: () -> Unit) {
    val currentLang = LocalAppLanguage.current
    val isPureHindi = currentLang.equals("hindi", ignoreCase = true)
    val isHinglish = currentLang.equals("hinglish", ignoreCase = true)
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .novaInteractiveTouch { onClick() }
            .novaSmokedGlass(radius = 22.dp, accent = goldAccent)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .background(goldAccent.copy(alpha = 0.14f), CircleShape)
                    .border(0.8.dp, goldAccent.copy(alpha = 0.4f), CircleShape)
            ) {
                Icon(
                    imageVector = feature.icon,
                    contentDescription = null,
                    tint = goldAccent,
                    modifier = Modifier.size(19.dp)
                )
            }

            Box(
                modifier = Modifier
                    .background(goldAccent.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = feature.badge.uppercase(),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textMuted
                )
            }
        }

        val displayTitle = when {
            isPureHindi -> feature.titleHi
            isHinglish -> feature.titleHinglish
            else -> feature.titleEn
        }
        Text(
            text = displayTitle,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = W100,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp
        )
    }
}

@Composable
fun CompactFeatureCard(feature: FeatureItem, onClick: () -> Unit) {
    val currentLang = LocalAppLanguage.current
    val isPureHindi = currentLang.equals("hindi", ignoreCase = true)
    val isHinglish = currentLang.equals("hinglish", ignoreCase = true)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .compactCard(16)
            .clip(RoundedCornerShape(16.dp))
            .clickable(remember { MutableInteractionSource() }, null) { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Icon Tile
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .background(
                    feature.accentColor.copy(alpha = 0.12f),
                    RoundedCornerShape(10.dp)
                )
                .border(
                    0.5.dp,
                    feature.accentColor.copy(alpha = 0.25f),
                    RoundedCornerShape(10.dp)
                )
        ) {
            Icon(
                imageVector = feature.icon,
                contentDescription = null,
                tint = feature.accentColor,
                modifier = Modifier.size(19.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        // Title (Shows clean Hinglish title for Hinglish, English for English, Devanagari only for pure Hindi)
        val displayTitle = when {
            isPureHindi -> feature.titleHi
            isHinglish -> feature.titleHinglish
            else -> feature.titleEn
        }
        Text(
            text = displayTitle,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = W100,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(Modifier.width(8.dp))

        // Clean Badge
        Box(
            modifier = Modifier
                .background(
                    feature.accentColor.copy(alpha = 0.10f),
                    RoundedCornerShape(6.dp)
                )
                .border(
                    0.5.dp,
                    feature.accentColor.copy(alpha = 0.22f),
                    RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Text(
                text = feature.badge.uppercase(),
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                color = feature.accentColor
            )
        }

        Spacer(Modifier.width(6.dp))

        // Trailing Chevron
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = W25,
            modifier = Modifier.size(16.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  COMPACT PROFESSIONAL DETAIL MODAL
// ─────────────────────────────────────────────────────────────

@Composable
fun CompactDetailModal(
    feature: FeatureItem,
    isLocked: Boolean = false,
    onUnlockPro: () -> Unit = {},
    onClose: () -> Unit
) {
    val currentLang = LocalAppLanguage.current
    val isPureHindi = currentLang.equals("hindi", ignoreCase = true)
    val isHinglish = currentLang.equals("hinglish", ignoreCase = true)
    val goldAccent = Color(0xFFF3C64F)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(0.76f))
            .clickable(remember { MutableInteractionSource() }, null) { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .shadow(28.dp, RoundedCornerShape(24.dp), ambientColor = goldAccent.copy(alpha = 0.25f), spotColor = goldAccent.copy(alpha = 0.25f))
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF07080B))
                .border(1.dp, goldAccent.copy(alpha = 0.38f), RoundedCornerShape(24.dp))
                .clickable(remember { MutableInteractionSource() }, null) { /* Consume touch */ }
                .padding(20.dp)
        ) {
            // Modal Header
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .background(feature.accentColor.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                            .border(0.5.dp, feature.accentColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                    ) {
                        Icon(
                            imageVector = feature.icon,
                            contentDescription = null,
                            tint = feature.accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    Column(Modifier.weight(1f)) {
                        val modalTitle = when {
                            isPureHindi -> feature.titleHi
                            isHinglish -> feature.titleHinglish
                            else -> feature.titleEn
                        }
                        Text(
                            text = modalTitle,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (feature.isPremium) "${feature.badge.uppercase()} • PRO" else "${feature.badge.uppercase()} • FREE",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (feature.isPremium) goldAccent else Color(0xFFCBD5E1)
                        )
                    }
                }

                // Close button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF15171E))
                        .border(0.7.dp, Color(0x33FFFFFF), CircleShape)
                        .clickable { onClose() }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Dual Language Description Box (Solid Dark Surface for Crisp Readability)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF11131A))
                    .border(0.7.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                val isHinglish = currentLang.equals("hinglish", ignoreCase = true)
                val isPureHindi = currentLang.equals("hindi", ignoreCase = true)

                // Row 1: English
                Row(verticalAlignment = Alignment.Top) {
                    Text("🇬🇧", fontSize = 12.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = feature.descEn,
                        fontSize = 11.5.sp,
                        color = Color(0xFFF1F5F9),
                        lineHeight = 16.5.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Row 2: Hinglish / Hindi
                Row(verticalAlignment = Alignment.Top) {
                    Text("🇮🇳", fontSize = 12.sp)
                    Spacer(Modifier.width(6.dp))
                    val secondDesc = when {
                        isHinglish -> feature.descHinglish
                        isPureHindi -> feature.descHi
                        else -> feature.descHi.localize()
                    }
                    Text(
                        text = secondDesc,
                        fontSize = 11.5.sp,
                        color = Color(0xFFE2E8F0),
                        lineHeight = 16.5.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Try Voice Commands Chips
            Text(
                "TRY SAYING".localize(),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = goldAccent.copy(alpha = 0.85f),
                letterSpacing = 1.2.sp
            )

            Spacer(Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                feature.examples.forEach { ex ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF14161F))
                            .border(
                                0.6.dp,
                                goldAccent.copy(alpha = 0.25f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = goldAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = ex.localize(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isLocked) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(goldAccent)
                        .clickable { onUnlockPro() }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LockOpen,
                        contentDescription = null,
                        tint = Color(0xFF07080B),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Unlock with Vash Pro",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF07080B)
                    )
                }
            }
        }
    }
}

@Composable
private fun GeminiKeySetupGuideCard(
    keyInput: String,
    onKeyChange: (String) -> Unit,
    hasKey: Boolean,
    highlighted: Boolean,
    savedBanner: Boolean,
    onWatchYouTube: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onSaveKey: () -> Unit
) {
    val colors = LocalAppColors.current
    val accent = LocalAppColors.current.glowColor
    val green = Color(0xFF10B981)
    val warn = Color(0xFFF59E0B)
    val borderCol = when {
        highlighted -> warn
        hasKey -> green.copy(alpha = 0.5f)
        else -> colors.cardBorder
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .compactCard(18)
            .border(if (highlighted) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    tint = if (hasKey) green else warn,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Gemini API Key Setup",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textDark
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        (if (hasKey) green else warn).copy(alpha = 0.14f),
                        RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (hasKey) "✓ Connected" else "Required",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasKey) green else warn
                )
            }
        }

        Text(
            text = "How to get your free Gemini API key:\n" +
                "1. Tap 'Open AI Studio' below & sign in with Gmail.\n" +
                "2. Click 'Create API Key' and copy it.\n" +
                "3. Paste the key below and tap 'Save Key'.",
            fontSize = 12.sp,
            color = colors.textMuted,
            lineHeight = 17.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.OutlinedButton(
                onClick = onWatchYouTube,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayCircle,
                    contentDescription = null,
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "YouTube Video",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textDark,
                    maxLines = 1
                )
            }

            androidx.compose.material3.OutlinedButton(
                onClick = onOpenAiStudio,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Open AI Studio",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textDark,
                    maxLines = 1
                )
            }
        }

        androidx.compose.material3.OutlinedTextField(
            value = keyInput,
            onValueChange = onKeyChange,
            label = { Text("Paste Gemini API Key (AIza...)", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )

        androidx.compose.material3.Button(
            onClick = onSaveKey,
            enabled = keyInput.trim().length >= 8,
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(12.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = accent)
        ) {
            Text(
                text = if (savedBanner) "✓ Key Saved! Tap Home -> Start" else "Save Gemini API Key",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = LocalAppColors.current.onAccent
            )
        }
    }
}

@Composable
private fun SubscriptionInfoBannerCard(
    isSubscribed: Boolean,
    yearlyPrice: String,
    onUpgradeClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val accent = LocalAppColors.current.glowColor
    val green = Color(0xFF10B981)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .compactCard(18)
            .novaInteractiveTouch { onUpgradeClick() }
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        (if (isSubscribed) green else accent).copy(alpha = 0.14f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.WorkspacePremium,
                    contentDescription = null,
                    tint = if (isSubscribed) green else accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (isSubscribed) "Max Pro Active" else "Unlock Max Full Power",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textDark
                )
                Text(
                    text = if (isSubscribed)
                        "All voice, vision & automation tools unlocked"
                    else
                        "Basic • Pro • Max + Nova Duo plans",
                    fontSize = 11.sp,
                    color = colors.textMuted
                )
            }
        }

        if (!isSubscribed) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(accent, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "Upgrade",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = LocalAppColors.current.onAccent
                )
            }
        }
    }
}
