package com.max.assistant

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.ContactsContract
import android.provider.MediaStore
import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.LocationServices
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.cos
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────
//  DATA HELPERS
// ─────────────────────────────────────────────────────────────

private suspend fun fetchBattery(ctx: Context): Int = withContext(Dispatchers.IO) {
    runCatching {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: return@runCatching 0
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (l >= 0 && s > 0) l * 100 / s else 0
    }.getOrDefault(0)
}

private suspend fun isCharging(ctx: Context): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val s = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: return@runCatching false
        s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL
    }.getOrDefault(false)
}

private suspend fun fetchRam(ctx: Context): Pair<Long, Long> = withContext(Dispatchers.IO) {
    runCatching {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val tot = info.totalMem / (1024L * 1024 * 1024)
        val used = (info.totalMem - info.availMem) / (1024L * 1024 * 1024)
        Pair(used, if (tot == 0L) 1L else tot)
    }.getOrDefault(Pair(0L, 1L))
}

private suspend fun fetchStorage(): Pair<Long, Long> = withContext(Dispatchers.IO) {
    runCatching {
        val st = StatFs(Environment.getDataDirectory().path)
        val tot = st.blockCountLong * st.blockSizeLong / (1024L * 1024 * 1024)
        val fr = st.availableBlocksLong * st.blockSizeLong / (1024L * 1024 * 1024)
        Pair(tot - fr, if (tot == 0L) 1L else tot)
    }.getOrDefault(Pair(0L, 1L))
}

private suspend fun fetchLocation(ctx: Context): String = withContext(Dispatchers.IO) {
    try {
        if (ActivityCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext "Location off"
        }
        val loc = LocationServices.getFusedLocationProviderClient(ctx).lastLocation.await()
            ?: return@withContext "Unavailable"
        @Suppress("DEPRECATION")
        val list = Geocoder(ctx, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
        val a = list?.firstOrNull()
        listOfNotNull(a?.locality ?: a?.subAdminArea, a?.adminArea)
            .joinToString(", ").ifBlank { "Location Found" }
    } catch (_: Exception) {
        "Unavailable"
    }
}

// ─────────────────────────────────────────────────────────────
//  HOME SCREEN ENTRYPOINT
// ─────────────────────────────────────────────────────────────

@Composable
fun HomeScreen(
    isRunning: Boolean,
    onStartStop: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onNavigateTab: (Int) -> Unit = {},
    onRequireApiKey: () -> Unit = {},
    onOpenSubscription: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val freeCreditsUsed by SubscriptionManager.freeCreditsUsed.collectAsState()
    val freeCreditsLimit by SubscriptionManager.freeCreditsLimit.collectAsState()
    val userDataVersion by OnboardingSyncManager.userDataVersion.collectAsState()

    var battery by remember { mutableStateOf(0) }
    var charging by remember { mutableStateOf(false) }
    var ram by remember { mutableStateOf(Pair(0L, 1L)) }
    var storage by remember { mutableStateOf(Pair(0L, 1L)) }
    var location by remember { mutableStateOf("Locating...") }
    var isDrivingModeActive by remember { mutableStateOf(prefs.isDrivingModeActive) }

    LaunchedEffect(Unit) {
        battery = fetchBattery(context)
        charging = isCharging(context)
        ram = fetchRam(context)
        storage = fetchStorage()
        location = fetchLocation(context)
        isDrivingModeActive = prefs.isDrivingModeActive
    }

    HomeContent(
        callName = remember(userDataVersion) { prefs.callName },
        isSubscribed = isSubscribed,
        activePlan = activePlan,
        freeCreditsUsed = freeCreditsUsed,
        freeCreditsLimit = freeCreditsLimit,
        isRunning = isRunning,
        isDrivingModeActive = isDrivingModeActive,
        hasApiKey = remember(userDataVersion) { prefs.googleApiKey.isNotBlank() },
        battery = battery,
        charging = charging,
        ram = ram,
        storage = storage,
        location = location,
        onStartStop = onStartStop,
        onToggleDarkMode = onToggleDarkMode,
        onNavigateTab = onNavigateTab,
        onRequireApiKey = onRequireApiKey,
        onOpenSubscription = onOpenSubscription
    )
}

// ─────────────────────────────────────────────────────────────
//  REUSABLE HOME CONTENT
// ─────────────────────────────────────────────────────────────

@Composable
fun HomeContent(
    callName: String,
    isSubscribed: Boolean,
    activePlan: PlanTier = PlanTier.FREE,
    freeCreditsUsed: Int = 0,
    freeCreditsLimit: Int = SubscriptionManager.FREE_DAILY_CREDITS_LIMIT,
    isRunning: Boolean,
    isDrivingModeActive: Boolean,
    hasApiKey: Boolean,
    battery: Int,
    charging: Boolean,
    ram: Pair<Long, Long>,
    storage: Pair<Long, Long>,
    location: String,
    onStartStop: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onNavigateTab: (Int) -> Unit,
    onRequireApiKey: () -> Unit = {},
    onOpenSubscription: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    val silverAccent = if (isDark) Color(0xFFE2E8F0) else Color(0xFF8B7355)
    val liveGreen = goldAccent // Pure Gold/Silver luxury palette — zero green
    val convState by ConversationalStateManager.state.collectAsState()
    val orbState = when {
        convState == ConversationalState.SPEAKING -> NovaOrbState.SPEAKING
        convState == ConversationalState.THINKING -> NovaOrbState.THINKING
        convState == ConversationalState.EXECUTING || convState == ConversationalState.WAITING_FOR_TOOL -> NovaOrbState.PROCESSING
        isRunning -> NovaOrbState.LISTENING
        else -> NovaOrbState.IDLE
    }

    val animatedBatteryPct by animateFloatAsState(
        targetValue = (battery / 100f).coerceIn(0.05f, 1f),
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "batt_anim"
    )
    var showWeatherModal by remember { mutableStateOf(false) }
    var showCalendarModal by remember { mutableStateOf(false) }
    var showTelemetryModal by remember { mutableStateOf(false) }
    var showFreeUpgradePopup by remember { mutableStateOf(false) }

    val handleOrbOrTalkTap: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!isRunning && !isSubscribed) {
            showFreeUpgradePopup = true
        } else {
            onStartStop()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── 1. TOP HEADER & PROFILE SECTION ─────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .novaInteractiveTouch { onNavigateTab(3) }
                        .clip(CircleShape)
                        .background(Color(0xFF0A0B10), CircleShape)
                        .border(1.2.dp, goldAccent.copy(alpha = 0.7f), CircleShape)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Profile",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Hi $callName 👋",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textDark
                        )
                        Box(
                            modifier = Modifier
                                .novaInteractiveTouch { onOpenSubscription() }
                                .background(
                                    Brush.horizontalGradient(
                                        if (isSubscribed) listOf(Color(0x5210B981), Color(0x5234D399))
                                        else listOf(Color(0x523D2E10), Color(0x52594216))
                                    ),
                                    RoundedCornerShape(12.dp)
                                )
                                .border(
                                    0.8.dp,
                                    if (isSubscribed) goldAccent.copy(alpha = 0.85f)
                                    else goldAccent.copy(alpha = 0.85f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            val freeCreditsRemaining = (freeCreditsLimit - freeCreditsUsed).coerceAtLeast(0)
                            Text(
                                text = if (isSubscribed) activePlan.shortBadge
                                else "Free • ${freeCreditsRemaining}/${freeCreditsLimit}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSubscribed) goldAccent
                                else if (isDark) Color(0xFFFDE68A) else Color(0xFF6B4E00)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.5.dp)
                                .background(liveGreen, CircleShape)
                        )
                        Text(
                            text = if (isRunning) "Vash is Listening" else "Vash is Online",
                            fontSize = 11.sp,
                            color = colors.textMuted,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeaderGlassCircleButton(
                    icon = Icons.Outlined.Notifications,
                    tint = colors.textDark,
                    dotColor = goldAccent,
                    onClick = { onNavigateTab(1) }
                )
                HeaderGlassCircleButton(
                    icon = Icons.Outlined.Settings,
                    tint = colors.textDark,
                    onClick = { onNavigateTab(2) }
                )
            }
        }

        // ── 2. UPPER-MIDDLE V LOGO + ORGANIC AUDIO AURA ─────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NovaCentralOrb(
                orbState = orbState,
                goldColor = goldAccent,
                silverColor = silverAccent,
                onClick = handleOrbOrTalkTap
            )

            // Minimal subtle assistant identity text
            Text(
                text = if (isRunning) "LISTENING" else "V A S H",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 4.sp,
                color = if (isRunning) goldAccent else colors.textMuted
            )
        }

        // ── 3. VOICE INTERACTION BUTTON ("Tap to Talk" — Lowered) ─
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            VoiceInteractionButton(
                isListening = isRunning,
                goldAccent = goldAccent,
                onClick = handleOrbOrTalkTap
            )
        }

        AnimatedVisibility(visible = isDrivingModeActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .novaSmokedGlass(radius = 16.dp, accent = Color(0xFFFB923C))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.DirectionsCar, null, tint = Color(0xFFFB923C), modifier = Modifier.size(18.dp))
                Text("Driving Mode Active • Calls announced", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textDark)
            }
        }

        // ── 4. QUICK ACTION BAR (3 LINES × 5 WORKING BUTTONS) ───
        val flashlightMgr = remember { FlashlightManager(context) }
        var torchOn by remember { mutableStateOf(false) }
        QuickActionBar(
            goldAccent = goldAccent,
            silverAccent = silverAccent,
            torchOn = torchOn,
            onCall = { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL)) } },
            onWhatsApp = {
                runCatching {
                    val i = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/"))
                    context.startActivity(i)
                }
            },
            onMessage = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("sms:"))) } },
            onCamera = { runCatching { context.startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE)) } },
            onGallery = {
                runCatching {
                    val i = Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
                    context.startActivity(i)
                }
            },
            onYouTube = {
                runCatching {
                    val i = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/"))
                    context.startActivity(i)
                }
            },
            onMaps = {
                runCatching {
                    val i = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
                    context.startActivity(i)
                }
            },
            onSpotify = {
                runCatching {
                    val i = context.packageManager.getLaunchIntentForPackage("com.spotify.music")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/"))
                    context.startActivity(i)
                }
            },
            onBrowser = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/")))
                }
            },
            onAlarm = {
                runCatching {
                    context.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))
                }
            },
            onCalculator = {
                runCatching {
                    val i = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_CALCULATOR) }
                    context.startActivity(i)
                }
            },
            onCalendar = {
                runCatching {
                    val i = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_CALENDAR) }
                    context.startActivity(i)
                }
            },
            onContacts = {
                val contactsIntent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val fallbackIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_CONTACTS)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(contactsIntent) }
                    .onFailure {
                        runCatching { context.startActivity(fallbackIntent) }
                    }
            },
            onSettings = { onNavigateTab(2) },
            onTorch = {
                runCatching {
                    flashlightMgr.toggle()
                    torchOn = flashlightMgr.isFlashlightOn()
                }
            },
            onSearch = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_WEB_SEARCH))
                }
            }
        )

        // ── 5. ASYMMETRIC SPLIT: WEATHER TOTEM + DIAGONAL PLAN ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NovaTokens.Spacing.GridGap)
        ) {
            // Left: Vertical Capsule Weather Totem
            Box(
                modifier = Modifier
                    .weight(0.39f)
                    .height(172.dp)
                    .novaInteractiveTouch { showWeatherModal = true }
                    .novaAtmosphericGlass(radius = 28.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x2860A5FA))))
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    WeatherSunCloudIcon(goldAccent = goldAccent)
                    Text(
                        text = "24°",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark,
                        letterSpacing = (-1).sp
                    )
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(1.dp)
                            .background(goldAccent.copy(alpha = 0.45f))
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = location,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Partly Cloudy",
                            fontSize = 9.5.sp,
                            color = colors.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            // Right: Monthly Calendar Card
            val planShape = RoundedCornerShape(topStart = 28.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 28.dp)
            MonthlyCalendarCard(
                modifier = Modifier
                    .weight(0.61f)
                    .height(172.dp)
                    .novaInteractiveTouch { showCalendarModal = true }
                    .clip(planShape)
                    .background(
                        Brush.verticalGradient(
                            if (isDark) listOf(Color(0xBF161A24), Color(0x9E0E1118), Color(0xA8080A0E))
                            else listOf(Color(0xD9FFFFFF), Color(0xB8FFFDF8), Color(0xA6FFF8E8))
                        ),
                        planShape
                    )
                    .border(
                        0.9.dp,
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = if (isDark) 0.28f else 0.9f),
                                goldAccent.copy(alpha = 0.45f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        ),
                        planShape
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                goldAccent = goldAccent
            )
        }

        // ── 6. 3-TILE VERTICAL GLASS DEVICE STATS (NO GREEN!) ──
        val stPct = (storage.first.toFloat() / storage.second.coerceAtLeast(1L)).coerceIn(0.06f, 1f)
        val ramPct = (ram.first.toFloat() / ram.second.coerceAtLeast(1L)).coerceIn(0.06f, 1f)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            VerticalGlassStatCard(
                modifier = Modifier.weight(1f),
                icon = if (charging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd,
                title = "Battery",
                value = "$battery%",
                subtext = if (charging) "Charging" else "Optimal",
                progress = animatedBatteryPct,
                accent = goldAccent,
                onClick = { showTelemetryModal = true }
            )
            VerticalGlassStatCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Outlined.Storage,
                title = "Storage",
                value = "${storage.first}G",
                subtext = "of ${storage.second}G",
                progress = stPct,
                accent = Color(0xFFF5D07A),
                onClick = { showTelemetryModal = true }
            )
            VerticalGlassStatCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Outlined.Memory,
                title = "RAM",
                value = "${ram.first}G",
                subtext = "of ${ram.second}G",
                progress = ramPct,
                accent = silverAccent,
                onClick = { showTelemetryModal = true }
            )
        }
    }

    if (showWeatherModal) {
        WeatherDetailModal(
            location = location,
            goldAccent = goldAccent,
            onAskWeather = {
                showWeatherModal = false
                onNavigateTab(1)
            },
            onDismiss = { showWeatherModal = false }
        )
    }

    if (showCalendarModal) {
        InteractiveCalendarModal(
            goldAccent = goldAccent,
            onDismiss = { showCalendarModal = false }
        )
    }

    if (showTelemetryModal) {
        TelemetryDetailModal(
            battery = battery,
            charging = charging,
            storage = storage,
            ram = ram,
            goldAccent = goldAccent,
            silverAccent = silverAccent,
            liveGreen = liveGreen,
            onDismiss = { showTelemetryModal = false }
        )
    }

    if (showFreeUpgradePopup) {
        val freeRemaining = (freeCreditsLimit - freeCreditsUsed).coerceAtLeast(0)
        FreePlanUpgradePromptModal(
            freeRemaining = freeRemaining,
            freeLimit = freeCreditsLimit,
            goldAccent = goldAccent,
            onUpgradeClick = {
                showFreeUpgradePopup = false
                onOpenSubscription()
            },
            onContinueFree = {
                showFreeUpgradePopup = false
                onStartStop()
            },
            onDismiss = { showFreeUpgradePopup = false }
        )
    }
}

@Composable
fun FreePlanUpgradePromptModal(
    freeRemaining: Int,
    freeLimit: Int,
    goldAccent: Color,
    onUpgradeClick: () -> Unit,
    onContinueFree: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    DynamicGlassModal(accent = goldAccent, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(goldAccent.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                        .border(0.8.dp, goldAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.WorkspacePremium, null, tint = goldAccent, modifier = Modifier.size(22.dp))
                }
                Column {
                    Text(
                        text = "Currently Using Free Plan",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = goldAccent,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "Unlock Max's Full Power",
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark
                    )
                }
            }

            Text(
                text = "Aap abhi Free Plan par ho ($freeRemaining/$freeLimit credits left, Calls + Torch + Search). Paid plan par upgrade karke Max ke saare super-features unlock karein:",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = colors.textMuted
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(goldAccent.copy(alpha = 0.08f))
                    .border(0.7.dp, goldAccent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("⚡ Unlimited Voice & Text Talk (No Daily Cap)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textDark)
                Text("📱 WhatsApp, Phone Calls, Apps, Spotify & Controls", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textDark)
                Text("👁️ Live Camera Vision, 2-Way Translate & Shopping", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textDark)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .novaInteractiveTouch { onUpgradeClick() }
                    .background(
                        Brush.horizontalGradient(listOf(goldAccent, Color(0xFFFDE68A), Color(0xFFE5A93C))),
                        RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Unlock Power of Max (From 59/mo)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF0A0B10)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .novaInteractiveTouch { onContinueFree() }
                    .background(colors.inputBg, RoundedCornerShape(14.dp))
                    .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Continue with Free Plan",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textMuted
                )
            }
        }
    }
}

@Composable
fun DynamicGlassModal(
    accent: Color,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (dialogWindow != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    dialogWindow.attributes = dialogWindow.attributes.apply {
                        blurBehindRadius = 42
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.46f))
                .clickable { onDismiss() }
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = scaleIn(
                    initialScale = 0.88f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                ) + fadeIn(tween(220)),
                exit = scaleOut(targetScale = 0.92f) + fadeOut(tween(160))
            ) {
                val shape = RoundedCornerShape(28.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            Brush.verticalGradient(
                                if (isDark) listOf(Color(0xE8161B28), Color(0xEB0B0E17))
                                else listOf(Color(0xF5FFFFFF), Color(0xF5FFF8EA))
                            ),
                            shape
                        )
                        .border(
                            1.1.dp,
                            Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = if (isDark) 0.28f else 0.95f),
                                    accent.copy(alpha = 0.85f),
                                    Color(0xFFFDE68A).copy(alpha = 0.45f),
                                    Color.White.copy(alpha = 0.14f)
                                )
                            ),
                            shape
                        )
                        .clickable(enabled = false) {}
                ) {
                    // Subtle upper frosted-glass specular highlight
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        accent.copy(alpha = if (isDark) 0.10f else 0.12f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        content = content
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherDetailModal(
    location: String,
    goldAccent: Color,
    onAskWeather: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    DynamicGlassModal(accent = goldAccent, onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.LocationOn, null, tint = goldAccent, modifier = Modifier.size(18.dp))
                Text(
                    text = location,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .novaInteractiveTouch { onDismiss() }
                    .background(colors.inputBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Close, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WeatherSunCloudIcon(goldAccent = goldAccent)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "24°C",
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.textDark,
                    letterSpacing = (-1).sp
                )
                Text(
                    text = "Partly Cloudy",
                    fontSize = 12.sp,
                    color = colors.textMuted,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WeatherInfoPill(Modifier.weight(1f), Icons.Outlined.WaterDrop, "Humidity", "58%", Color(0xFF60A5FA))
            WeatherInfoPill(Modifier.weight(1f), Icons.Outlined.Air, "Wind", "12 km/h", goldAccent)
            WeatherInfoPill(Modifier.weight(1f), Icons.Outlined.Thermostat, "Feels", "25°C", Color(0xFFF5D07A))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .novaInteractiveTouch { onAskWeather() }
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.horizontalGradient(listOf(goldAccent, Color(0xFFE5A93C)))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Ask Vash for Live Forecast",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0A0B10)
            )
        }
    }
}

@Composable
private fun WeatherInfoPill(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .novaBrushedTile(radius = 14.dp, identityTint = tint)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.textDark)
        Text(label, fontSize = 9.5.sp, color = colors.textMuted)
    }
}

@Composable
private fun InteractiveCalendarModal(
    goldAccent: Color,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    var monthOffset by remember { mutableIntStateOf(0) }
    val todayCal = remember { Calendar.getInstance() }
    val todayY = todayCal.get(Calendar.YEAR)
    val todayM = todayCal.get(Calendar.MONTH)
    val todayD = todayCal.get(Calendar.DAY_OF_MONTH)

    var selectedDay by remember { mutableIntStateOf(todayD) }
    val displayCal = remember(monthOffset) {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
    }
    val curYear = displayCal.get(Calendar.YEAR)
    val curMonth = displayCal.get(Calendar.MONTH)
    val monthTitle = remember(monthOffset) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(displayCal.time)
    }
    val daysInMonth = remember(monthOffset) { displayCal.getActualMaximum(Calendar.DAY_OF_MONTH) }
    val firstDayOffset = remember(monthOffset) { displayCal.get(Calendar.DAY_OF_WEEK) - 1 }
    val weeks = (firstDayOffset + daysInMonth + 6) / 7
    val dayHeaders = remember { listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat") }

    val selectedLabel = remember(selectedDay, monthOffset) {
        val c = Calendar.getInstance().apply {
            set(Calendar.YEAR, curYear)
            set(Calendar.MONTH, curMonth)
            set(Calendar.DAY_OF_MONTH, selectedDay.coerceIn(1, daysInMonth))
        }
        SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(c.time)
    }

    DynamicGlassModal(accent = goldAccent, onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .novaInteractiveTouch {
                        monthOffset -= 1
                        selectedDay = 1
                    }
                    .background(colors.inputBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.ChevronLeft, null, tint = colors.textDark, modifier = Modifier.size(20.dp))
            }
            Text(
                text = monthTitle,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .novaInteractiveTouch {
                        monthOffset += 1
                        selectedDay = 1
                    }
                    .background(colors.inputBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.ChevronRight, null, tint = colors.textDark, modifier = Modifier.size(20.dp))
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            dayHeaders.forEach { d ->
                Text(
                    text = d,
                    modifier = Modifier.weight(1f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (week in 0 until weeks) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (dow in 0 until 7) {
                        val dayNum = week * 7 + dow - firstDayOffset + 1
                        val inMonth = dayNum in 1..daysInMonth
                        val isToday = inMonth && curYear == todayY && curMonth == todayM && dayNum == todayD
                        val isSelected = inMonth && dayNum == selectedDay

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .then(
                                    if (inMonth) Modifier.clickable { selectedDay = dayNum }
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (inMonth) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isToday -> goldAccent
                                                isSelected -> goldAccent.copy(alpha = 0.24f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .border(
                                            width = if (isSelected && !isToday) 1.dp else 0.dp,
                                            color = if (isSelected && !isToday) goldAccent else Color.Transparent,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dayNum.toString(),
                                        fontSize = 12.sp,
                                        fontWeight = if (isToday || isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (isToday) Color(0xFF0A0B10) else colors.textDark,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.inputBg.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textDark
            )
            Text(
                text = "Today",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = goldAccent,
                modifier = Modifier.clickable {
                    monthOffset = 0
                    selectedDay = todayD
                }
            )
        }
    }
}

@Composable
private fun TelemetryDetailModal(
    battery: Int,
    charging: Boolean,
    storage: Pair<Long, Long>,
    ram: Pair<Long, Long>,
    goldAccent: Color,
    silverAccent: Color,
    liveGreen: Color,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    val animBatt by animateFloatAsState(
        targetValue = (battery / 100f).coerceIn(0.05f, 1f),
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "modal_batt"
    )
    val stPct = (storage.first.toFloat() / storage.second.coerceAtLeast(1L)).coerceIn(0.05f, 1f)
    val ramPct = (ram.first.toFloat() / ram.second.coerceAtLeast(1L)).coerceIn(0.05f, 1f)
    val stFree = (storage.second - storage.first).coerceAtLeast(0L)
    val ramFree = (ram.second - ram.first).coerceAtLeast(0L)

    DynamicGlassModal(accent = liveGreen, onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Device Status",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark
            )
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .novaInteractiveTouch { onDismiss() }
                    .background(colors.inputBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Close, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
            }
        }

        Box(
            modifier = Modifier
                .size(88.dp)
                .align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawArc(
                    color = colors.lineCol,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(goldAccent, Color(0xFFFDE68A), goldAccent)),
                    startAngle = -90f,
                    sweepAngle = 360f * animBatt,
                    useCenter = false,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$battery%", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = colors.textDark)
                Text(if (charging) "Charging" else "Optimal", fontSize = 9.sp, color = liveGreen, fontWeight = FontWeight.SemiBold)
            }
        }

        MiniStatBar("Storage • $stFree GB Free", "${storage.first} / ${storage.second} GB", stPct, goldAccent)
        MiniStatBar("RAM • $ramFree GB Free", "${ram.first} / ${ram.second} GB", ramPct, silverAccent)
    }
}

// ─────────────────────────────────────────────────────────────
//  REUSABLE COMPONENTS
// ─────────────────────────────────────────────────────────────

@Composable
fun VoiceInteractionButton(
    isListening: Boolean,
    goldAccent: Color,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val silverIdle = if (colors.isDark) Color(0xFFE2E8F0) else Color(0xFF64748B)
    val accent = if (isListening) goldAccent else silverIdle

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressOffsetY by animateDpAsState(
        targetValue = if (pressed) 4.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 550f),
        label = "depth_press_y"
    )
    val depthThickness by animateDpAsState(
        targetValue = if (pressed) 1.5.dp else 5.5.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 550f),
        label = "depth_thickness"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "voice_btn_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 2100 else 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val pulseA by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 1600 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_a"
    )
    val pulseB by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 1600 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_b"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val pillShape = RoundedCornerShape(NovaTokens.Radius.Pill)
    // 3D top face gradient (gives physical convex depth)
    val topFaceBrush = if (colors.isDark) {
        if (isListening) {
            Brush.verticalGradient(listOf(Color(0xFF2D230E), Color(0xFF1A150B), Color(0xFF0F0C06)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFF232A3A), Color(0xFF151924), Color(0xFF0D1018)))
        }
    } else {
        if (isListening) {
            Brush.verticalGradient(listOf(Color(0xFFFFF8E1), Color(0xFFF6E7BD)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE7ECF3)))
        }
    }
    // 3D bottom extruded lip (physical depth base)
    val depthLipBrush = if (isListening) {
        Brush.horizontalGradient(listOf(Color(0xFF7D5810), Color(0xFFC89426), Color(0xFF7D5810)))
    } else if (colors.isDark) {
        Brush.horizontalGradient(listOf(Color(0xFF07090E), Color(0xFF2D3648), Color(0xFF07090E)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF94A3B8), Color(0xFFCBD5E1), Color(0xFF94A3B8)))
    }

    Box(
        modifier = Modifier
            .wrapContentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Animated expanding boundary wave rings + soft floor shadow
        Canvas(modifier = Modifier.matchParentSize()) {
            val radius = size.height / 2f

            // Grounded soft ambient drop shadow underneath the 3D depth lip
            drawRoundRect(
                color = (if (isListening) goldAccent else Color.Black).copy(
                    alpha = if (pressed) 0.14f else if (isListening) 0.24f else 0.42f
                ),
                topLeft = Offset(4.dp.toPx(), (if (pressed) 4.dp else 10.dp).toPx()),
                size = Size(size.width - 8.dp.toPx(), size.height),
                cornerRadius = CornerRadius(radius, radius)
            )

            // Outer ripple wave A
            val expandA = pulseA * (if (isListening) 16.dp.toPx() else 10.dp.toPx())
            val alphaA = ((1f - pulseA) * if (isListening) 0.52f else 0.28f).coerceIn(0f, 1f)
            drawRoundRect(
                color = accent.copy(alpha = alphaA),
                topLeft = Offset(-expandA, -expandA * 0.55f),
                size = Size(size.width + expandA * 2f, size.height + expandA * 1.1f),
                cornerRadius = CornerRadius(radius + expandA * 0.55f, radius + expandA * 0.55f),
                style = Stroke(width = if (isListening) 1.6.dp.toPx() else 1.1.dp.toPx())
            )

            // Outer ripple wave B
            val pb = pulseB % 1f
            val expandB = pb * (if (isListening) 16.dp.toPx() else 10.dp.toPx())
            val alphaB = ((1f - pb) * if (isListening) 0.45f else 0.22f).coerceIn(0f, 1f)
            drawRoundRect(
                color = (if (isListening) Color(0xFFFFF3B8) else goldAccent).copy(alpha = alphaB),
                topLeft = Offset(-expandB, -expandB * 0.55f),
                size = Size(size.width + expandB * 2f, size.height + expandB * 1.1f),
                cornerRadius = CornerRadius(radius + expandB * 0.55f, radius + expandB * 0.55f),
                style = Stroke(width = if (isListening) 1.3.dp.toPx() else 0.9.dp.toPx())
            )

            // Breathing boundary glow
            drawRoundRect(
                color = accent.copy(alpha = (if (isListening) 0.24f else 0.12f) * breath),
                topLeft = Offset(-3.dp.toPx(), -2.dp.toPx()),
                size = Size(size.width + 6.dp.toPx(), size.height + 4.dp.toPx()),
                cornerRadius = CornerRadius(radius + 3.dp.toPx(), radius + 3.dp.toPx()),
                style = Stroke(width = 4.dp.toPx())
            )
        }

        // 3D Depth Stack: Extruded bottom base + animated pressable top face
        Box(modifier = Modifier.padding(bottom = 5.5.dp)) {
            // Physical bottom lip (depth wall)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(y = depthThickness + pressOffsetY)
                    .clip(pillShape)
                    .background(depthLipBrush, pillShape)
            )

            // Top pressable raised face with flowing boundary wave border
            Box(
                modifier = Modifier
                    .offset(y = pressOffsetY)
                    .clip(pillShape)
                    .background(topFaceBrush, pillShape)
                    .drawBehind {
                        val radius = size.height / 2f
                        val corner = CornerRadius(radius, radius)

                        // Top inner glossy specular sheen for realistic 3D bevel
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (isListening) 0.26f else 0.20f),
                                0.45f to Color.White.copy(alpha = 0.03f),
                                1f to Color.Transparent
                            ),
                            topLeft = Offset(2.dp.toPx(), 1.dp.toPx()),
                            size = Size(size.width - 4.dp.toPx(), size.height * 0.55f),
                            cornerRadius = CornerRadius(radius, radius)
                        )

                        // Flowing sweep-wave gradient rim
                        val sweepColors = if (isListening) {
                            listOf(
                                goldAccent.copy(alpha = 0.25f),
                                goldAccent,
                                Color(0xFFFFF6C7),
                                goldAccent,
                                Color(0xFFE5A93C).copy(alpha = 0.35f),
                                goldAccent.copy(alpha = 0.25f)
                            )
                        } else {
                            listOf(
                                silverIdle.copy(alpha = 0.22f),
                                goldAccent.copy(alpha = 0.78f),
                                Color.White.copy(alpha = 0.95f),
                                silverIdle.copy(alpha = 0.70f),
                                silverIdle.copy(alpha = 0.22f)
                            )
                        }
                        val shiftX = size.width * (wavePhase * 2f - 0.5f)
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = sweepColors,
                                start = Offset(shiftX - size.width * 0.6f, 0f),
                                end = Offset(shiftX + size.width * 0.6f, size.height)
                            ),
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = corner,
                            style = Stroke(width = if (isListening) 2.0.dp.toPx() else 1.5.dp.toPx())
                        )
                    }
                    .padding(horizontal = 30.dp, vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isListening) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.height(16.dp)
                        ) {
                            val phases = listOf(0.0, 0.35, 0.7, 0.25)
                            phases.forEach { offset ->
                                val hFraction = (0.35f + 0.65f * kotlin.math.abs(
                                    kotlin.math.sin((wavePhase + offset) * Math.PI * 2.0)
                                ).toFloat())
                                Box(
                                    modifier = Modifier
                                        .width(2.8.dp)
                                        .fillMaxHeight(hFraction)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(goldAccent)
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(goldAccent.copy(alpha = 0.28f), goldAccent.copy(alpha = 0.10f))
                                    ),
                                    CircleShape
                                )
                                .border(0.9.dp, goldAccent.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Mic,
                                contentDescription = "Tap to Talk",
                                tint = goldAccent,
                                modifier = Modifier.size(13.5.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isListening) "Listening..." else "Tap to Talk",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isListening) goldAccent else colors.textDark,
                        letterSpacing = 0.4.sp
                    )
                }
            }
        }
    }
}

@Composable
fun QuickActionBar(
    goldAccent: Color,
    silverAccent: Color,
    torchOn: Boolean = false,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onMessage: () -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onYouTube: () -> Unit = {},
    onMaps: () -> Unit = {},
    onSpotify: () -> Unit = {},
    onBrowser: () -> Unit = {},
    onAlarm: () -> Unit = {},
    onCalculator: () -> Unit = {},
    onCalendar: () -> Unit = {},
    onContacts: () -> Unit = {},
    onSettings: () -> Unit = {},
    onTorch: () -> Unit = {},
    onSearch: () -> Unit = {}
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1 (4)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Call, "Call", goldAccent, onCall)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Chat, "WhatsApp", silverAccent, onWhatsApp)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Sms, "Message", goldAccent, onMessage)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.PhotoCamera, "Camera", silverAccent, onCamera)
        }
        // Row 2 (4)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.PhotoLibrary, "Gallery", silverAccent, onGallery)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.PlayCircle, "YouTube", goldAccent, onYouTube)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Map, "Maps", silverAccent, onMaps)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.MusicNote, "Spotify", goldAccent, onSpotify)
        }
        // Row 3 (4)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Language, "Chrome", goldAccent, onBrowser)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Alarm, "Alarm", silverAccent, onAlarm)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Calculate, "Calc", goldAccent, onCalculator)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.CalendarMonth, "Calendar", silverAccent, onCalendar)
        }
        // Row 4 (4)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Contacts, "Contacts", silverAccent, onContacts)
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Settings, "Settings", goldAccent, onSettings)
            QuickActionGlassTile(
                Modifier.weight(1f),
                if (torchOn) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                if (torchOn) "Torch On" else "Torch",
                if (torchOn) goldAccent else silverAccent,
                onTorch
            )
            QuickActionGlassTile(Modifier.weight(1f), Icons.Outlined.Search, "Search", goldAccent, onSearch)
        }
    }
}

@Composable
private fun VerticalGlassStatCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    value: String,
    subtext: String,
    progress: Float,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(20.dp))
            .novaInteractiveTouch { onClick() }
            .novaBrushedTile(radius = 20.dp, identityTint = accent)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                text = title,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textMuted,
                maxLines = 1
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = subtext,
                fontSize = 9.5.sp,
                color = colors.textMuted,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(colors.lineCol)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0.06f, 1f))
                    .fillMaxHeight()
                    .background(accent, RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun WeatherSunCloudIcon(goldAccent: Color) {
    val inf = rememberInfiniteTransition(label = "sun_glow")
    val sunPulse by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(2600, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "sp"
    )
    Canvas(modifier = Modifier.size(30.dp)) {
        val sunCenter = Offset(size.width * 0.62f, size.height * 0.36f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to goldAccent.copy(alpha = 0.50f),
                1f to Color.Transparent,
                center = sunCenter,
                radius = 13.dp.toPx() * sunPulse
            ),
            radius = 13.dp.toPx() * sunPulse,
            center = sunCenter
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFFFFF8DC), goldAccent)),
            radius = 6.5.dp.toPx(),
            center = sunCenter
        )
        drawOval(
            brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFDDE5F0))),
            topLeft = Offset(2.dp.toPx(), size.height * 0.46f),
            size = Size(19.dp.toPx(), 10.5.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = 6.dp.toPx(),
            center = Offset(9.5.dp.toPx(), size.height * 0.48f)
        )
    }
}

@Composable
private fun HeaderGlassCircleButton(
    icon: ImageVector,
    tint: Color,
    dotColor: Color? = null,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .novaInteractiveTouch { onClick() }
            .novaSmokedGlass(radius = 19.dp, accent = colors.glowColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
        if (dotColor != null) {
            val inf = rememberInfiniteTransition(label = "dot_pulse")
            val dotAlpha by inf.animateFloat(
                initialValue = 0.45f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(tween(1300, easing = EaseInOutSine), RepeatMode.Reverse),
                label = "da"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(6.5.dp)
                    .background(dotColor.copy(alpha = dotAlpha), CircleShape)
            )
        }
    }
}

@Composable
private fun QuickActionGlassTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    identityTint: Color,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .height(60.dp)
            .novaInteractiveTouch { onClick() }
            .novaBrushedTile(identityTint = identityTint)
            .padding(vertical = 9.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = identityTint,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textMuted,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MonthlyCalendarCard(
    modifier: Modifier = Modifier,
    goldAccent: Color
) {
    val colors = LocalAppColors.current
    val calendarData = remember {
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val monthYear = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val firstDayOffset = cal.get(Calendar.DAY_OF_WEEK) - 1 // Sunday = 0
        val totalCells = firstDayOffset + daysInMonth
        val weeks = (totalCells + 6) / 7
        Triple(monthYear, today, Triple(firstDayOffset, daysInMonth, weeks))
    }
    val monthYear = calendarData.first
    val today = calendarData.second
    val (firstDayOffset, daysInMonth, weeks) = calendarData.third
    val dayHeaders = remember { listOf("S", "M", "T", "W", "T", "F", "S") }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Month header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarMonth,
                contentDescription = null,
                tint = goldAccent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = monthYear,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Weekday labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            dayHeaders.forEach { day ->
                Text(
                    text = day,
                    modifier = Modifier.weight(1f),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Calendar grid
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (week in 0 until weeks) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (dow in 0 until 7) {
                        val dayNum = week * 7 + dow - firstDayOffset + 1
                        val inMonth = dayNum in 1..daysInMonth
                        val isToday = inMonth && dayNum == today
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(if (weeks >= 6) 17.dp else 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (inMonth) {
                                if (isToday) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (weeks >= 6) 17.dp else 20.dp)
                                            .background(goldAccent, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF0A0B10),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                } else {
                                    Text(
                                        text = dayNum.toString(),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textDark.copy(alpha = 0.85f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStatBar(label: String, value: String, progress: Float, barColor: Color) {
    val colors = LocalAppColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = colors.textMuted)
            Text(value, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = colors.textDark)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.5.dp)
                .background(colors.lineCol, RoundedCornerShape(4.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0.06f, 1f))
                    .fillMaxHeight()
                    .background(barColor, RoundedCornerShape(4.dp))
            )
        }
    }
}
