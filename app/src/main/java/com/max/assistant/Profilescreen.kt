package com.max.assistant

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private enum class ProfileSubPage {
    MAIN,
    FEATURES,
    EDIT_PROFILE,
    LOGOUT,
    HELP,
    ABOUT,
    FAQ,
    SECURITY
}

@Composable
fun ProfileScreen(
    prefs: AppPreferences,
    highlightGeminiSetup: Boolean = false,
    onOpenSubscription: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    onGeminiKeySaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val colors = LocalAppColors.current
    val deleteScope = rememberCoroutineScope()
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    val isDark = colors.isDark
    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    val proGreen = goldAccent

    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val userDataVersion by OnboardingSyncManager.userDataVersion.collectAsState()

    var currentPage by remember { mutableStateOf(ProfileSubPage.MAIN) }
    var helpInitialCategory by remember { mutableStateOf("Account & Login") }

    var displayName by remember { mutableStateOf(prefs.fullName.ifBlank { prefs.userName.ifBlank { "Vash User" } }) }
    var userEmail by remember { mutableStateOf(prefs.userEmail.trim()) }
    var userPhone by remember { mutableStateOf(prefs.userPhone.trim()) }
    var userPhotoPath by remember { mutableStateOf(prefs.userPhotoPath.trim()) }
    var userPhotoUrl by remember { mutableStateOf(prefs.userPhotoUrl.trim()) }

    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        }.getOrDefault("1.0")
    }

    LaunchedEffect(Unit) {
        AuthManager.refreshSessionIfLoggedIn(context)
    }

    LaunchedEffect(userDataVersion) {
        if (userDataVersion > 0L) {
            displayName = prefs.fullName.ifBlank { prefs.userName.ifBlank { "Vash User" } }
            userEmail = prefs.userEmail.trim()
            userPhone = prefs.userPhone.trim()
            userPhotoUrl = prefs.userPhotoUrl.trim()
        }
    }

    val pendingProfileNav by InAppNavigator.pendingProfileCommand.collectAsState()
    LaunchedEffect(pendingProfileNav?.id) {
        val cmd = pendingProfileNav ?: return@LaunchedEffect
        when (cmd.profileAction) {
            "HELP" -> {
                helpInitialCategory = "Account & Login"
                currentPage = ProfileSubPage.HELP
            }
            "FAQ" -> currentPage = ProfileSubPage.FAQ
            "ABOUT" -> currentPage = ProfileSubPage.ABOUT
            "SECURITY" -> currentPage = ProfileSubPage.SECURITY
            "EDIT_NAME" -> currentPage = ProfileSubPage.EDIT_PROFILE
            "LOGOUT" -> currentPage = ProfileSubPage.LOGOUT
            "RESTORE" -> SubscriptionManager.queryActiveSubscriptions()
            "PRIVACY_POLICY" -> runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
            "TERMS" -> runCatching { uriHandler.openUri(AppConfig.TERMS_OF_SERVICE_URL) }
        }
        InAppNavigator.consumeProfileCommand(cmd.id)
    }

    BackHandler(enabled = currentPage != ProfileSubPage.MAIN) {
        currentPage = ProfileSubPage.MAIN
    }

    AnimatedContent(
        targetState = currentPage,
        transitionSpec = {
            if (targetState != ProfileSubPage.MAIN) {
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(240))) togetherWith
                    (slideOutHorizontally(tween(240)) { -it / 6 } + fadeOut(tween(180)))
            } else {
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 4 } + fadeIn(tween(240))) togetherWith
                    (slideOutHorizontally(tween(240)) { it / 6 } + fadeOut(tween(180)))
            }
        },
        label = "profile_subpage_switch"
    ) { page ->
        when (page) {
            ProfileSubPage.MAIN -> {
                ProfileMainContent(
                    prefs = prefs,
                    displayName = displayName,
                    userEmail = userEmail,
                    userPhone = userPhone,
                    userPhotoPath = userPhotoPath,
                    userPhotoUrl = userPhotoUrl,
                    appVersion = appVersion,
                    onOpenFeatures = { currentPage = ProfileSubPage.FEATURES },
                    onOpenEditProfile = { currentPage = ProfileSubPage.EDIT_PROFILE },
                    onOpenHelp = { cat ->
                        helpInitialCategory = cat
                        currentPage = ProfileSubPage.HELP
                    },
                    onOpenFaq = { currentPage = ProfileSubPage.FAQ },
                    onOpenAboutUs = { currentPage = ProfileSubPage.ABOUT },
                    onOpenSecurity = { currentPage = ProfileSubPage.SECURITY },
                    onOpenLogout = { currentPage = ProfileSubPage.LOGOUT },
                    onOpenSubscription = onOpenSubscription
                )
            }
            ProfileSubPage.FEATURES -> {
                FeaturesScreen(
                    highlightGeminiSetup = highlightGeminiSetup,
                    onOpenSubscription = onOpenSubscription,
                    onGeminiKeySaved = onGeminiKeySaved,
                    onBack = { currentPage = ProfileSubPage.MAIN }
                )
            }
            ProfileSubPage.EDIT_PROFILE -> {
                ProfileEditPage(
                    prefs = prefs,
                    isSubscribed = isSubscribed,
                    initialDisplayName = displayName,
                    initialEmail = userEmail,
                    initialPhone = userPhone,
                    initialPhotoPath = userPhotoPath,
                    initialPhotoUrl = userPhotoUrl,
                    goldAccent = goldAccent,
                    onBack = { currentPage = ProfileSubPage.MAIN },
                    onSaved = { newName, newEmail, newPhone, newPhoto ->
                        displayName = newName
                        userEmail = newEmail
                        userPhone = newPhone
                        userPhotoPath = newPhoto
                        currentPage = ProfileSubPage.MAIN
                    }
                )
            }
            ProfileSubPage.LOGOUT -> {
                ProfileLogoutPage(
                    isDark = isDark,
                    goldAccent = goldAccent,
                    onBack = { currentPage = ProfileSubPage.MAIN },
                    onLoggedOut = {
                        currentPage = ProfileSubPage.MAIN
                        onLoggedOut()
                    }
                )
            }
            ProfileSubPage.HELP -> {
                ProfileHelpPage(
                    helpInitialCategory = helpInitialCategory,
                    userEmail = userEmail,
                    goldAccent = goldAccent,
                    proGreen = proGreen,
                    onBack = { currentPage = ProfileSubPage.MAIN }
                )
            }
            ProfileSubPage.ABOUT -> {
                ProfileAboutPage(
                    appVersion = appVersion,
                    goldAccent = goldAccent,
                    onBack = { currentPage = ProfileSubPage.MAIN }
                )
            }
            ProfileSubPage.FAQ -> {
                ProfileFaqPage(
                    goldAccent = goldAccent,
                    onBack = { currentPage = ProfileSubPage.MAIN }
                )
            }
            ProfileSubPage.SECURITY -> {
                ProfileSecurityPage(
                    userEmail = userEmail,
                    proGreen = proGreen,
                    onBack = { currentPage = ProfileSubPage.MAIN }
                )
            }
        }
    }
}

@Composable
private fun ProfileMainContent(
    prefs: AppPreferences,
    displayName: String,
    userEmail: String,
    userPhone: String,
    userPhotoPath: String,
    userPhotoUrl: String,
    appVersion: String,
    onOpenFeatures: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onOpenHelp: (String) -> Unit,
    onOpenFaq: () -> Unit,
    onOpenAboutUs: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenLogout: () -> Unit,
    onOpenSubscription: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    val silverAccent = if (isDark) Color(0xFFE2E8F0) else Color(0xFF8B7355)
    val proGreen = goldAccent
    val warnAmber = Color(0xFFFBBF24)

    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val freeCreditsUsed by SubscriptionManager.freeCreditsUsed.collectAsState()
    val freeCreditsLimit by SubscriptionManager.freeCreditsLimit.collectAsState()
    val freeTalkSecondsUsed by SubscriptionManager.freeTalkSecondsUsed.collectAsState()
    val freeCreditsRemaining = (freeCreditsLimit - freeCreditsUsed).coerceAtLeast(0)

    val avatarBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        userPhotoPath,
        userPhotoUrl
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            decodeSampledAvatarBitmap(userPhotoPath, 256)
                ?: loadRemoteAvatarBitmap(context, userPhotoUrl)
        }
    }
    val hasApiKey = prefs.googleApiKey.isNotBlank()
    val expiryLabel = remember(prefs.subscriptionExpiryMs, isSubscribed) {
        if (isSubscribed && prefs.subscriptionExpiryMs > 0L) {
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(prefs.subscriptionExpiryMs))
        } else {
            ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 136.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── 1. HEADER TITLE ─────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Profile",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.textDark,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = if (isSubscribed) {
                        if (activePlan == PlanTier.MAX) "VIP Member • Nova × Max Unlocked"
                        else "${activePlan.title} • Active"
                    } else "Free Plan • Upgrade to unlock Pro",
                    fontSize = 11.5.sp,
                    color = if (isSubscribed) goldAccent else colors.textMuted,
                    fontWeight = FontWeight.Medium
                )
            }
            Box(
                modifier = Modifier
                    .novaInteractiveTouch { onOpenSubscription() }
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0x453D2E10), Color(0x45785312))
                        ),
                        RoundedCornerShape(20.dp)
                    )
                    .border(
                        0.9.dp,
                        goldAccent.copy(alpha = 0.85f),
                        RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isSubscribed) Icons.Outlined.WorkspacePremium else Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = goldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isSubscribed) (if (activePlan == PlanTier.MAX) "VIP MAX" else activePlan.title.uppercase()) else "UPGRADE",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = goldAccent,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }

        // ── 2. DYNAMIC PROFILE HERO CARD ────────────────────────
        ProfileHeroCard(
            displayName = displayName,
            userEmail = userEmail,
            userPhone = userPhone,
            avatarBitmap = avatarBitmap,
            language = prefs.language,
            isSubscribed = isSubscribed,
            activePlan = activePlan,
            isDark = isDark,
            goldAccent = goldAccent,
            silverAccent = silverAccent,
            proGreen = proGreen,
            warnAmber = warnAmber,
            onEditNameClick = onOpenEditProfile
        )

        if (!isSubscribed) {
            ProfileFreeCreditsCard(
                freeCreditsUsed = freeCreditsUsed,
                freeCreditsRemaining = freeCreditsRemaining,
                freeCreditsLimit = freeCreditsLimit,
                freeTalkSecondsUsed = freeTalkSecondsUsed,
                goldAccent = goldAccent,
                proGreen = proGreen,
                warnAmber = warnAmber
            )
        }

        // ── 3. ANIMATED UPGRADE TO PRO HERO CARD ────────────────
        ProfileUpgradeHeroCard(
            isSubscribed = isSubscribed,
            activePlan = activePlan,
            expiryLabel = expiryLabel,
            freeCreditsRemaining = freeCreditsRemaining,
            freeCreditsLimit = freeCreditsLimit,
            isDark = isDark,
            goldAccent = goldAccent,
            proGreen = proGreen,
            onOpenSubscription = onOpenSubscription
        )

        // ── 4. FEATURES SECTION (MOVED INSIDE PROFILE) ──────────
        SectionLabel(text = "EXPLORE", color = colors.textMuted)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .novaInteractiveTouch { onOpenFeatures() }
                .novaSmokedGlass(radius = 22.dp, accent = goldAccent)
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                .size(40.dp)
                                .background(goldAccent.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                                .border(0.8.dp, goldAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Widgets,
                                contentDescription = null,
                                tint = goldAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    text = "Features Hub",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textDark
                                )
                                Box(
                                    modifier = Modifier
                                        .background(goldAccent.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                        .border(0.6.dp, goldAccent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "55+ TOOLS",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = goldAccent,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                            Text(
                                text = if (isSubscribed) "All voice, vision, shopping & smart tools ready"
                                else "Voice, Vision, Maps, Shopping, UPI & more",
                                fontSize = 11.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = goldAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.Mic, "Voice", goldAccent)
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.Visibility, "Vision", silverAccent)
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.Translate, "Translate", goldAccent)
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.Shield, "Safety", silverAccent)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.Navigation, "Maps", silverAccent)
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.ShoppingCart, "Shopping", goldAccent)
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.QrCodeScanner, "QR Pay", silverAccent)
                    MiniFeatureChip(Modifier.weight(1f), Icons.Outlined.Newspaper, "News", goldAccent)
                }
            }
        }

        ProfileBottomSections(
            hasApiKey = hasApiKey,
            appVersion = appVersion,
            goldAccent = goldAccent,
            silverAccent = silverAccent,
            proGreen = proGreen,
            warnAmber = warnAmber,
            onOpenFeatures = onOpenFeatures,
            onOpenHelp = onOpenHelp,
            onOpenFaq = onOpenFaq,
            onOpenAboutUs = onOpenAboutUs,
            onOpenSecurity = onOpenSecurity,
            onLogoutClick = onOpenLogout
        )
    }
}

@Composable
private fun ProfileHeroCard(
    displayName: String,
    userEmail: String,
    userPhone: String,
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    language: String,
    isSubscribed: Boolean,
    activePlan: PlanTier,
    isDark: Boolean,
    goldAccent: Color,
    silverAccent: Color,
    proGreen: Color,
    warnAmber: Color,
    onEditNameClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val inf = rememberInfiniteTransition(label = "profile_hero_ambient")
    val ringRotation by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "ring_rot"
    )
    val pulseScale by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(1600, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "pulse"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .novaAtmosphericGlass(radius = 26.dp)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(72.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    rotate(ringRotation) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                if (isSubscribed) listOf(proGreen, goldAccent, Color.Transparent, proGreen)
                                else listOf(goldAccent, silverAccent, Color.Transparent, goldAccent)
                            ),
                            radius = size.minDimension / 2f - 2.dp.toPx(),
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                if (isDark) listOf(Color(0xFF1F2430), Color(0xFF0E1117))
                                else listOf(Color(0xFFFFF8E8), Color(0xFFF3E4C0))
                            ),
                            CircleShape
                        )
                        .border(0.8.dp, colors.lineCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap,
                            contentDescription = "Profile Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = displayName.trim().take(1).uppercase().ifBlank { "V" },
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = goldAccent
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size((11 * pulseScale).coerceIn(9f, 13f).dp)
                        .background(if (isSubscribed) proGreen else goldAccent, CircleShape)
                        .border(2.dp, if (isDark) Color(0xFF0A0B10) else Color.White, CircleShape)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = displayName,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (userEmail.isNotBlank()) {
                    Text(
                        text = userEmail,
                        fontSize = 11.5.sp,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (userPhone.isNotBlank()) {
                    Text(
                        text = userPhone,
                        fontSize = 11.sp,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                (if (isSubscribed) proGreen else warnAmber).copy(alpha = 0.16f),
                                RoundedCornerShape(8.dp)
                            )
                            .border(
                                0.7.dp,
                                (if (isSubscribed) proGreen else warnAmber).copy(alpha = 0.55f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (isSubscribed) "${activePlan.title.uppercase()} ACTIVE" else "FREE PLAN",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isSubscribed) proGreen else warnAmber,
                            letterSpacing = 0.6.sp
                        )
                    }
                    if (language.isNotBlank()) {
                        Text(
                            text = "• $language",
                            fontSize = 10.5.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .novaInteractiveTouch { onEditNameClick() }
                    .novaSmokedGlass(radius = 17.dp, accent = goldAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit Name",
                    tint = goldAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ProfileUpgradeHeroCard(
    isSubscribed: Boolean,
    activePlan: PlanTier,
    expiryLabel: String,
    freeCreditsRemaining: Int,
    freeCreditsLimit: Int,
    isDark: Boolean,
    goldAccent: Color,
    proGreen: Color,
    onOpenSubscription: () -> Unit
) {
    val colors = LocalAppColors.current
    val inf = rememberInfiniteTransition(label = "profile_upgrade_shimmer")
    val shimmerOffset by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(3800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer"
    )
    val cardShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (activePlan == PlanTier.MAX && isSubscribed) Modifier
                else Modifier.novaInteractiveTouch { onOpenSubscription() }
            )
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    if (isDark) listOf(Color(0xFF2B200B), Color(0xFF14110A), Color(0xFF281C08))
                    else listOf(Color(0xFFFFF8E1), Color(0xFFFFEFC2), Color(0xFFFFF3CC))
                ),
                cardShape
            )
            .border(
                1.2.dp,
                Brush.linearGradient(
                    listOf(goldAccent.copy(alpha = 0.95f), Color(0xFFFDE68A), goldAccent.copy(alpha = 0.95f))
                ),
                cardShape
            )
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val x = size.width * shimmerOffset
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        (if (isSubscribed) proGreen else goldAccent).copy(alpha = if (isDark) 0.14f else 0.22f),
                        Color.Transparent
                    ),
                    start = Offset(x - 100f, 0f),
                    end = Offset(x + 100f, size.height)
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                            .size(40.dp)
                            .background(
                                (if (isSubscribed) proGreen else goldAccent).copy(alpha = 0.18f),
                                CircleShape
                            )
                            .border(
                                1.dp,
                                (if (isSubscribed) proGreen else goldAccent).copy(alpha = 0.65f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WorkspacePremium,
                            contentDescription = null,
                            tint = if (isSubscribed) proGreen else goldAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isSubscribed) "${activePlan.title} Active" else "Unlock Max Full Power",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.textDark
                        )
                        Text(
                            text = if (isSubscribed) {
                                if (expiryLabel.isNotBlank()) "${activePlan.tagline} • Valid till $expiryLabel"
                                else activePlan.tagline
                            } else {
                                "Credits: $freeCreditsRemaining / $freeCreditsLimit remaining • Calls, Torch & Search"
                            },
                            fontSize = 11.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            if (!isSubscribed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProPerkPill(Modifier.weight(1f), Icons.Outlined.Bolt, "Smart AI", goldAccent)
                    ProPerkPill(Modifier.weight(1f), Icons.Outlined.Visibility, "Vision Tools", goldAccent)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProPerkPill(Modifier.weight(1f), Icons.Outlined.RecordVoiceOver, "Live Voice", goldAccent)
                    ProPerkPill(Modifier.weight(1f), Icons.Outlined.Verified, "Priority Pro", goldAccent)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .novaInteractiveTouch { onOpenSubscription() }
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFF3C64F), Color(0xFFFDE68A), Color(0xFFE5A93C))
                            ),
                            RoundedCornerShape(16.dp)
                        )
                        .border(
                            1.1.dp,
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.85f), goldAccent, Color.White.copy(alpha = 0.55f))
                            ),
                            RoundedCornerShape(16.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val sx = size.width * shimmerOffset
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent),
                                start = Offset(sx - 64f, 0f),
                                end = Offset(sx + 64f, size.height)
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(22.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.35f), Color.Transparent)
                                )
                            )
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFF14110A),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Unlock Max Full Power",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF14110A),
                            letterSpacing = 0.3.sp
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activePlan == PlanTier.MAX) {
                        ProPerkPill(Modifier.weight(1f), Icons.Outlined.AutoAwesome, "Nova × Max Live", goldAccent)
                        ProPerkPill(Modifier.weight(1f), Icons.Outlined.Bolt, "No Vash Credit Cap", goldAccent)
                    } else {
                        ProPerkPill(Modifier.weight(1f), Icons.Outlined.Bolt, "No Vash Credit Cap", goldAccent)
                        ProPerkPill(Modifier.weight(1f), Icons.Outlined.Verified, "${activePlan.title} Active", goldAccent)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activePlan == PlanTier.MAX) "★ Max & Nova 100% Power Unlocked" else "★ ${activePlan.title} Features Unlocked",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = goldAccent
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(goldAccent.copy(alpha = 0.16f))
                            .border(0.8.dp, goldAccent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (activePlan == PlanTier.MAX) "✓ Active" else "Manage Plan →",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = goldAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileBottomSections(
    hasApiKey: Boolean,
    appVersion: String,
    goldAccent: Color,
    silverAccent: Color,
    proGreen: Color,
    warnAmber: Color,
    onOpenFeatures: () -> Unit,
    onOpenHelp: (String) -> Unit,
    onOpenFaq: () -> Unit,
    onOpenAboutUs: () -> Unit,
    onOpenSecurity: () -> Unit,
    onLogoutClick: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val colors = LocalAppColors.current
    val deleteScope = rememberCoroutineScope()
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }

    SectionLabel(text = "ACCOUNT", color = colors.textMuted)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .novaSmokedGlass(radius = 22.dp, accent = silverAccent)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        ProfileRowItem(
            icon = Icons.Outlined.Restore,
            title = "Restore Purchase",
            subtitle = "Sync your Google Play subscription",
            iconTint = goldAccent,
            onClick = { SubscriptionManager.queryActiveSubscriptions() }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.OpenInNew,
            title = "Manage subscription",
            subtitle = "Cancel or update in Google Play → Subscriptions",
            iconTint = goldAccent,
            onClick = {
                runCatching { uriHandler.openUri(AppConfig.MANAGE_SUBSCRIPTIONS_URL) }
                    .onFailure { Toast.makeText(context, "Unable to open Google Play.", Toast.LENGTH_SHORT).show() }
            }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.Delete,
            title = "Delete Account",
            subtitle = "Permanently delete your account & server data",
            iconTint = Color(0xFFEF4444),
            onClick = { showDeleteAccountDialog = true }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.OpenInNew,
            title = "Web Account Deletion",
            subtitle = "Request deletion online anytime",
            iconTint = silverAccent,
            onClick = {
                runCatching { uriHandler.openUri(AppConfig.DELETE_ACCOUNT_URL) }
                    .onFailure { Toast.makeText(context, "Unable to open browser.", Toast.LENGTH_SHORT).show() }
            }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.Info,
            title = "App Version",
            subtitle = "Vash AI v$appVersion",
            iconTint = silverAccent,
            showArrow = false,
            onClick = {
                android.widget.Toast.makeText(
                    context,
                    "Vash AI v$appVersion is up to date",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.AutoMirrored.Outlined.Logout,
            title = "Sign Out",
            subtitle = "Logout from this device",
            iconTint = Color(0xFFF87171),
            titleColor = Color(0xFFF87171),
            onClick = onLogoutClick
        )
    }

    SectionLabel(text = "HELP & SUPPORT", color = colors.textMuted)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .novaSmokedGlass(radius = 22.dp, accent = goldAccent)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        ProfileRowItem(
            icon = Icons.Outlined.Chat,
            title = "Send a Help Request",
            subtitle = "Write your issue • Team contacts within 24 hrs",
            iconTint = goldAccent,
            onClick = { onOpenHelp("Account & Login") }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.Lightbulb,
            title = "FAQs & Quick Guide",
            subtitle = "Voice talk, Gemini key, credits & plan help",
            iconTint = proGreen,
            onClick = onOpenFaq
        )
    }

    SectionLabel(text = "ABOUT US", color = colors.textMuted)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .novaSmokedGlass(radius = 22.dp, accent = silverAccent)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        ProfileRowItem(
            icon = Icons.Outlined.Group,
            title = "About Vash AI & Max",
            subtitle = "Our vision, Max & Nova voice companion",
            iconTint = goldAccent,
            onClick = onOpenAboutUs
        )
    }

    SectionLabel(text = "PRIVACY & POLICIES", color = colors.textMuted)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .novaSmokedGlass(radius = 22.dp, accent = silverAccent)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        ProfileRowItem(
            icon = Icons.Outlined.Shield,
            title = "Privacy Policy",
            subtitle = "How your voice, profile & data stay safe",
            iconTint = proGreen,
            onClick = {
                runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
                    .onFailure { Toast.makeText(context, "Unable to open browser.", Toast.LENGTH_SHORT).show() }
            }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.OpenInNew,
            title = "Terms of Service",
            subtitle = "Plans, subscriptions & usage guidelines",
            iconTint = silverAccent,
            onClick = {
                runCatching { uriHandler.openUri(AppConfig.TERMS_OF_SERVICE_URL) }
                    .onFailure { Toast.makeText(context, "Unable to open browser.", Toast.LENGTH_SHORT).show() }
            }
        )
    }

    SectionLabel(text = "FEEDBACK & SECURITY", color = colors.textMuted)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .novaSmokedGlass(radius = 22.dp, accent = goldAccent)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        ProfileRowItem(
            icon = Icons.Outlined.Star,
            title = "Send App Feedback",
            subtitle = "Suggest new features or share suggestions",
            iconTint = goldAccent,
            onClick = { onOpenHelp("Feature Feedback") }
        )
        ProfileDivider()
        ProfileRowItem(
            icon = Icons.Outlined.Security,
            title = "Account & Device Protection",
            subtitle = "Single-device lock & remote logout enabled",
            iconTint = proGreen,
            onClick = onOpenSecurity
        )

    if (showDeleteAccountDialog) {
        val profilePrefs = remember { AppPreferences(context) }
        val isReviewer = profilePrefs.isReviewerAccount
        val isPaidUser by SubscriptionManager.isSubscribed.collectAsState()
        AlertDialog(
            onDismissRequest = { if (!isDeletingAccount) showDeleteAccountDialog = false },
            containerColor = Color(0xFF121826),
            title = {
                Text(
                    text = if (isReviewer) "Protected Reviewer Account" else "Delete Account?",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF8FAFC)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isReviewer) {
                        Text(
                            text = "The shared Google Play reviewer account cannot be deleted. Please use a disposable Google account to test account deletion.",
                            fontSize = 13.5.sp,
                            color = Color(0xFFCBD5E1),
                            lineHeight = 19.sp
                        )
                    } else {
                        if (isPaidUser) {
                            Text(
                                text = "WARNING: Deleting your Vash AI account does NOT cancel your Google Play subscription. Cancel it first in Google Play → Subscriptions to avoid future charges.",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFBBF24),
                                lineHeight = 18.5.sp
                            )
                            TextButton(
                                onClick = {
                                    runCatching { uriHandler.openUri(AppConfig.MANAGE_SUBSCRIPTIONS_URL) }
                                }
                            ) {
                                Text("Open Google Play Subscriptions →", color = Color(0xFFF3C64F), fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(
                            text = "This permanently deletes your Vash AI account, Firebase Auth profile, saved preferences, credit counters, linked reports, and local session data.",
                            fontSize = 13.sp,
                            color = Color(0xFFCBD5E1),
                            lineHeight = 18.5.sp
                        )
                    }
                }
            },
            confirmButton = {
                if (isReviewer) {
                    TextButton(onClick = { showDeleteAccountDialog = false }) {
                        Text("OK", color = Color(0xFFF3C64F), fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(
                        enabled = !isDeletingAccount,
                        onClick = {
                            isDeletingAccount = true
                            deleteScope.launch {
                                val (ok, msg) = AuthManager.deleteAccount(context)
                                isDeletingAccount = false
                                showDeleteAccountDialog = false
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                if (ok) {
                                    onLogoutClick()
                                }
                            }
                        }
                    ) {
                        Text(
                            if (isDeletingAccount) "Deleting..." else "Delete Permanently",
                            color = Color(0xFFF87171),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            dismissButton = {
                if (!isReviewer) {
                    TextButton(onClick = { if (!isDeletingAccount) showDeleteAccountDialog = false }) {
                        Text("Cancel", color = Color(0xFFCBD5E1))
                    }
                }
            }
        )
    }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier
                .background(colors.inputBg.copy(alpha = 0.55f), RoundedCornerShape(100.dp))
                .border(0.6.dp, colors.lineCol, RoundedCornerShape(100.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GeminiSparkleLogo(modifier = Modifier.size(13.dp))
            Text(
                text = "Powered by Google Gemini",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textMuted
            )
        }
    }
}

@Composable
private fun ProfileSubPageHeader(
    title: String,
    subtitle: String? = null,
    accent: Color,
    onBack: () -> Unit
) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .novaInteractiveTouch { onBack() }
                .novaSmokedGlass(radius = 19.dp, accent = accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back to Profile",
                tint = colors.textDark,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark,
                letterSpacing = (-0.3).sp
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = accent,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun ProfileEditPage(
    prefs: AppPreferences,
    isSubscribed: Boolean,
    initialDisplayName: String,
    initialEmail: String,
    initialPhone: String,
    initialPhotoPath: String,
    initialPhotoUrl: String = "",
    goldAccent: Color,
    onBack: () -> Unit,
    onSaved: (String, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    var nameInput by remember { mutableStateOf(initialDisplayName) }
    var nicknameInput by remember {
        mutableStateOf(
            prefs.userName.trim().ifBlank { prefs.onboardingCallName.trim() }
        )
    }
    var emailInput by remember { mutableStateOf(initialEmail) }
    var phoneInput by remember { mutableStateOf(initialPhone) }
    var photoPathInput by remember { mutableStateOf(initialPhotoPath) }

    val previewBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        photoPathInput,
        initialPhotoUrl
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            decodeSampledAvatarBitmap(photoPathInput, 256)
                ?: loadRemoteAvatarBitmap(context, initialPhotoUrl)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val dest = File(context.filesDir, "profile_avatar_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                if (dest.exists() && dest.length() > 0L) {
                    photoPathInput = dest.absolutePath
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ProfileSubPageHeader(
            title = "Edit Profile",
            subtitle = "Update your photo & personal details",
            accent = goldAccent,
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .novaSmokedGlass(radius = 24.dp, accent = goldAccent)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .novaInteractiveTouch { photoPicker.launch("image/*") }
                        .clip(CircleShape)
                        .background(colors.inputBg, CircleShape)
                        .border(2.dp, goldAccent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Selected Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Icon(Icons.Outlined.AddAPhoto, "Pick Photo", tint = goldAccent, modifier = Modifier.size(30.dp))
                    }
                }
                Text("Tap to change photo", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = goldAccent)
            }

            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                label = { Text("Full Name") },
                leadingIcon = { Icon(Icons.Outlined.PersonOutline, null, tint = goldAccent) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textDark,
                    unfocusedTextColor = colors.textDark,
                    focusedBorderColor = goldAccent,
                    unfocusedBorderColor = colors.lineCol,
                    focusedLabelColor = goldAccent
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = nicknameInput,
                onValueChange = { nicknameInput = it },
                singleLine = true,
                enabled = isSubscribed,
                label = {
                    Text(
                        if (isSubscribed) "Nickname (Max calls you)"
                        else "Nickname (Premium only)"
                    )
                },
                placeholder = { Text("e.g. Boss, Bhai, Jaan...") },
                leadingIcon = { Icon(Icons.Outlined.Badge, null, tint = goldAccent) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textDark,
                    unfocusedTextColor = colors.textDark,
                    focusedBorderColor = goldAccent,
                    unfocusedBorderColor = colors.lineCol,
                    focusedLabelColor = goldAccent
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = emailInput,
                onValueChange = { emailInput = it },
                singleLine = true,
                label = { Text("Email Address") },
                leadingIcon = { Icon(Icons.Outlined.Email, null, tint = goldAccent) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textDark,
                    unfocusedTextColor = colors.textDark,
                    focusedBorderColor = goldAccent,
                    unfocusedBorderColor = colors.lineCol,
                    focusedLabelColor = goldAccent
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = phoneInput,
                onValueChange = { phoneInput = it },
                singleLine = true,
                label = { Text("Mobile Number") },
                leadingIcon = { Icon(Icons.Outlined.Phone, null, tint = goldAccent) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textDark,
                    unfocusedTextColor = colors.textDark,
                    focusedBorderColor = goldAccent,
                    unfocusedBorderColor = colors.lineCol,
                    focusedLabelColor = goldAccent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .novaInteractiveTouch { onBack() }
                    .background(colors.inputBg, RoundedCornerShape(14.dp))
                    .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("Cancel", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textMuted)
            }
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .novaInteractiveTouch {
                        val cleanName = nameInput.trim()
                        val finalName = if (cleanName.length >= 2) {
                            prefs.fullName = cleanName
                            cleanName
                        } else initialDisplayName
                        if (isSubscribed) {
                            val cleanNickname = nicknameInput.trim().ifBlank { "Boss" }
                            prefs.userName = cleanNickname
                            prefs.onboardingCallName = cleanNickname
                        }
                        val cleanEmail = emailInput.trim()
                        prefs.userEmail = cleanEmail
                        val cleanPhone = phoneInput.trim()
                        prefs.userPhone = cleanPhone
                        prefs.userPhotoPath = photoPathInput
                        OnboardingSyncManager.saveFullUserDetailsBackground(context)
                        onSaved(finalName, cleanEmail, cleanPhone, photoPathInput)
                    }
                    .background(Brush.horizontalGradient(listOf(goldAccent, Color(0xFFE5A93C))), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("Save Profile", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A0B10))
            }
        }
    }
}

@Composable
private fun ProfileLogoutPage(
    isDark: Boolean,
    goldAccent: Color,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val haptic = LocalHapticFeedback.current
    val logoutScope = rememberCoroutineScope()
    var isLoggingOut by remember { mutableStateOf(false) }
    val crimson = Color(0xFFEF4444)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ProfileSubPageHeader(
            title = "Sign Out",
            subtitle = "Manage your session on this device",
            accent = crimson,
            onBack = { if (!isLoggingOut) onBack() }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .novaSmokedGlass(radius = 26.dp, accent = crimson)
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(crimson.copy(alpha = 0.24f), crimson.copy(alpha = 0.10f))
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .border(
                        1.dp,
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.36f), crimson.copy(alpha = 0.55f))
                        ),
                        RoundedCornerShape(18.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = null,
                    tint = crimson,
                    modifier = Modifier.size(28.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Sign Out?",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.textDark
                )
                Text(
                    text = "Are you sure you want to log out of your Vash AI account on this device?",
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    color = colors.textMuted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .liquidGlassElastic(
                            shape = RoundedCornerShape(100.dp),
                            intensity = LiquidGlassElasticIntensity.MEDIUM,
                            glowColor = Color.White
                        )
                        .clip(RoundedCornerShape(100.dp))
                        .background(
                            Brush.verticalGradient(
                                if (isDark) listOf(Color(0x24FFFFFF), Color(0x10FFFFFF))
                                else listOf(Color(0xCCFFFFFF), Color(0x99ECEFF4))
                            ),
                            RoundedCornerShape(100.dp)
                        )
                        .border(
                            1.dp,
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (isDark) 0.36f else 0.90f),
                                    Color.White.copy(alpha = if (isDark) 0.12f else 0.45f)
                                )
                            ),
                            RoundedCornerShape(100.dp)
                        )
                        .clickable(enabled = !isLoggingOut) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            SoftSwitchSound.playTap(context, withHaptic = false)
                            onBack()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFFE5E7EB) else Color(0xFF334155)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .liquidGlassElastic(
                            shape = RoundedCornerShape(100.dp),
                            intensity = LiquidGlassElasticIntensity.MEDIUM,
                            glowColor = crimson
                        )
                        .clip(RoundedCornerShape(100.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFFF87171), Color(0xFFDC2626), Color(0xFF991B1B))
                            ),
                            RoundedCornerShape(100.dp)
                        )
                        .border(
                            1.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.55f), crimson.copy(alpha = 0.65f))
                            ),
                            RoundedCornerShape(100.dp)
                        )
                        .clickable(enabled = !isLoggingOut) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            SoftSwitchSound.playTap(context, withHaptic = false)
                            isLoggingOut = true
                            logoutScope.launch {
                                AuthManager.signOutAndAwait(context)
                                isLoggingOut = false
                                onLoggedOut()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoggingOut) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text(
                            text = "Sign Out",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileFreeCreditsCard(
    freeCreditsUsed: Int,
    freeCreditsRemaining: Int,
    freeCreditsLimit: Int,
    freeTalkSecondsUsed: Int,
    goldAccent: Color,
    proGreen: Color,
    warnAmber: Color
) {
    val colors = LocalAppColors.current
    val remainingRatio = (freeCreditsRemaining.toFloat() / freeCreditsLimit.toFloat()).coerceIn(0f, 1f)
    val isExhausted = freeCreditsRemaining <= 0
    val creditAccent = if (isExhausted) Color(0xFFF87171) else if (remainingRatio <= 0.25f) warnAmber else proGreen

    SectionLabel(text = "DAILY VOICE CREDITS", color = colors.textMuted)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .novaSmokedGlass(radius = 22.dp, accent = if (isExhausted) Color(0xFFF87171) else goldAccent)
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(goldAccent.copy(alpha = 0.14f))
                            .border(0.8.dp, goldAccent.copy(alpha = 0.35f), RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = goldAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Free Plan Usage",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textDark
                        )
                        Text(
                            text = "Resets daily • $freeCreditsLimit credits/day",
                            fontSize = 11.sp,
                            color = colors.textMuted
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .background(creditAccent.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                        .border(0.8.dp, creditAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isExhausted) "Limit Reached" else "$freeCreditsRemaining Left",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = creditAccent
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(colors.textMuted.copy(alpha = 0.16f))
            ) {
                if (remainingRatio > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(remainingRatio)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(100.dp))
                            .background(Brush.horizontalGradient(listOf(goldAccent, creditAccent)))
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.textMuted.copy(alpha = 0.08f))
                        .border(0.7.dp, colors.textMuted.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "AAJ BAAT KIYA",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textMuted,
                        letterSpacing = 0.7.sp
                    )
                    Text(
                        text = SubscriptionManager.formatTalkDuration(freeTalkSecondsUsed),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark
                    )
                    Text(
                        text = "$freeCreditsUsed / $freeCreditsLimit credits used",
                        fontSize = 10.5.sp,
                        color = colors.textMuted
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(creditAccent.copy(alpha = 0.08f))
                        .border(0.7.dp, creditAccent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "CREDIT REMAINING",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = creditAccent,
                        letterSpacing = 0.7.sp
                    )
                    Text(
                        text = "$freeCreditsRemaining Credits",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark
                    )
                    Text(
                        text = if (isExhausted) "Upgrade (No Credit Cap)" else "Out of $freeCreditsLimit daily",
                        fontSize = 10.5.sp,
                        color = if (isExhausted) Color(0xFFF87171) else colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileHelpPage(
    helpInitialCategory: String,
    userEmail: String,
    goldAccent: Color,
    proGreen: Color,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val helpScope = rememberCoroutineScope()
    val categories = remember {
        listOf("Account & Login", "Plan & Payment", "Voice / API Key", "Feature Feedback", "Bug Report", "Other")
    }
    var selectedCategory by remember(helpInitialCategory) { mutableStateOf(helpInitialCategory) }
    var helpMessage by remember { mutableStateOf("") }
    var isSendingHelp by remember { mutableStateOf(false) }
    var helpError by remember { mutableStateOf<String?>(null) }
    var submittedTicketId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ProfileSubPageHeader(
            title = if (selectedCategory == "Feature Feedback") "Send App Feedback" else "Help & Support",
            subtitle = "Team replies within 24 hours",
            accent = goldAccent,
            onBack = { if (!isSendingHelp) onBack() }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .novaSmokedGlass(radius = 24.dp, accent = goldAccent)
                .padding(20.dp)
        ) {
            if (submittedTicketId != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .background(proGreen.copy(alpha = 0.16f), CircleShape)
                            .border(1.dp, proGreen.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Sent",
                            tint = proGreen,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = "Help Request Sent!",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textDark
                    )
                    Text(
                        text = "Ticket #$submittedTicketId aapki email ID (${userEmail.ifBlank { "account" }}) ke saath save ho gaya hai.\n\nHamari team 24 hours ke andar aapse contact karegi aur aapki help karegi.",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                        color = colors.textMuted
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .novaInteractiveTouch { onBack() }
                            .background(
                                Brush.horizontalGradient(listOf(goldAccent, Color(0xFFE5A93C))),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Done", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A0B10))
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(goldAccent.copy(alpha = 0.08f))
                            .border(0.7.dp, goldAccent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Email ID: ${userEmail.ifBlank { "Google Account" }}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textDark
                        )
                        Text(
                            text = "Aapka message is ID ke saath store hoga. Team 24 hrs mein contact karegi.",
                            fontSize = 11.sp,
                            color = colors.textMuted
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { cat ->
                            val isSel = selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .clickable(enabled = !isSendingHelp) { selectedCategory = cat }
                                    .background(
                                        if (isSel) goldAccent.copy(alpha = 0.22f)
                                        else colors.inputBg.copy(alpha = 0.7f)
                                    )
                                    .border(
                                        0.8.dp,
                                        if (isSel) goldAccent else colors.lineCol,
                                        RoundedCornerShape(100.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = cat,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) goldAccent else colors.textMuted
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = helpMessage,
                        onValueChange = {
                            helpMessage = it
                            if (helpError != null) helpError = null
                        },
                        enabled = !isSendingHelp,
                        minLines = 5,
                        maxLines = 8,
                        label = { Text("Aapko kya help chahiye?") },
                        placeholder = { Text("Apna issue ya message detail mein likhein...") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.textDark,
                            unfocusedTextColor = colors.textDark,
                            focusedBorderColor = goldAccent,
                            unfocusedBorderColor = colors.lineCol,
                            focusedLabelColor = goldAccent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!helpError.isNullOrBlank()) {
                        Text(
                            text = helpError ?: "",
                            fontSize = 11.5.sp,
                            color = Color(0xFFF87171)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isSendingHelp) { onBack() }
                                .background(colors.inputBg, RoundedCornerShape(14.dp))
                                .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textMuted)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1.3f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isSendingHelp) {
                                    if (helpMessage.trim().length < 5) {
                                        helpError = "Kripya kam se kam thoda detail mein message likhein."
                                        return@clickable
                                    }
                                    isSendingHelp = true
                                    helpError = null
                                    helpScope.launch {
                                        val result = OnboardingSyncManager.submitHelpRequest(
                                            context = context,
                                            category = selectedCategory,
                                            message = helpMessage
                                        )
                                        isSendingHelp = false
                                        if (result.success) {
                                            submittedTicketId = result.ticketId
                                        } else {
                                            helpError = result.errorMessage ?: "Send failed. Dobara try karein."
                                        }
                                    }
                                }
                                .background(
                                    Brush.horizontalGradient(listOf(goldAccent, Color(0xFFE5A93C))),
                                    RoundedCornerShape(14.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isSendingHelp) "Sending..." else "Send Request",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF0A0B10)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileAboutPage(
    appVersion: String,
    goldAccent: Color,
    onBack: () -> Unit
) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ProfileSubPageHeader(
            title = "About Vash AI & Max",
            subtitle = "Version v$appVersion",
            accent = goldAccent,
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .novaSmokedGlass(radius = 24.dp, accent = goldAccent)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(goldAccent.copy(alpha = 0.16f), CircleShape)
                    .border(1.2.dp, goldAccent.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = goldAccent,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = "Vash AI",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark
            )
            Text(
                text = "Vash AI aapka voice-first personal AI companion hai — jisme Max aur Nova milkar aapke roz ke kaam, calls, navigation, shopping, reminders aur smart automation ko aasaan banate hain.\n\nPowered by Google Gemini • 34+ Smart Tools\nApp Version: v$appVersion\nBuilt with care for fast, reliable voice assistance.",
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = colors.textMuted
            )
        }
    }
}

@Composable
private fun ProfileFaqPage(
    goldAccent: Color,
    onBack: () -> Unit
) {
    val colors = LocalAppColors.current
    val faqs = remember {
        listOf(
            "1. Free Plan Credits" to "Roz 100 Vash voice credits milte hain jo midnight IST par automatic reset hote hain. Paid plans par Vash ka daily credit cap hat jata hai (aapki apni Gemini API key ki Google limits apply hoti hain).",
            "2. Gemini API Key" to "Saare plans (Free aur Paid) ke liye apni Google Gemini API key (Google AI Studio se) Settings mein add karni hoti hai. Voice, chat, screen AI aur camera direct Google Gemini se connect hote hain.",
            "3. Single-Device Login" to "Ek Google email ek time par 1 phone mein active rehta hai. Naye phone mein login karne par purana phone auto-logout ho jata hai.",
            "4. Need More Help?" to "Profile > Send a Help Request use karein, hamari team 24 hrs mein contact karegi."
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ProfileSubPageHeader(
            title = "FAQs & Quick Guide",
            subtitle = "Common questions answered",
            accent = goldAccent,
            onBack = onBack
        )

        faqs.forEach { (question, answer) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .novaSmokedGlass(radius = 20.dp, accent = goldAccent)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = question,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = goldAccent
                )
                Text(
                    text = answer,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun ProfileSecurityPage(
    userEmail: String,
    proGreen: Color,
    onBack: () -> Unit
) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .rubberStretchScrollFeedback()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ProfileSubPageHeader(
            title = "Account & Device Protection",
            subtitle = "Single-device login security",
            accent = proGreen,
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .novaSmokedGlass(radius = 24.dp, accent = proGreen)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(proGreen.copy(alpha = 0.16f), CircleShape)
                    .border(1.2.dp, proGreen.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = null,
                    tint = proGreen,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = "Protected Account",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark
            )
            Text(
                text = "Aapka Vash AI account (${userEmail.ifBlank { "Google Account" }}) single-device protection ke saath secure hai.\n\nAgar aap kisi naye phone mein same email se login karte hain, toh aapko warning milegi aur confirm karne par purane phone se session automatically logout ho jayega.",
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = colors.textMuted
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        letterSpacing = 1.4.sp,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
    )
}

@Composable
private fun ProPerkPill(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    accent: Color
) {
    val colors = LocalAppColors.current
    Row(
        modifier = modifier
            .background(colors.inputBg.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .border(0.6.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textDark,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiniFeatureChip(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    tint: Color
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .novaBrushedTile(radius = 12.dp, identityTint = tint)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun ProfileRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color,
    titleColor: Color? = null,
    showArrow: Boolean = true,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (showArrow) Modifier.novaInteractiveTouch { onClick() }
                else Modifier
            )
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(iconTint.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(17.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor ?: colors.textDark
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showArrow) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ProfileDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 46.dp)
            .height(0.6.dp)
            .background(LocalAppColors.current.lineCol)
    )
}

private fun decodeSampledAvatarBitmap(
    path: String,
    maxSizePx: Int
): androidx.compose.ui.graphics.ImageBitmap? {
    if (path.isBlank()) return null
    return runCatching {
        val f = File(path)
        if (!f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxSizePx * 2 || bounds.outHeight / sample > maxSizePx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()
}

private fun loadRemoteAvatarBitmap(
    context: android.content.Context,
    url: String
): androidx.compose.ui.graphics.ImageBitmap? {
    val cleanUrl = url.trim()
    if (cleanUrl.isBlank() || (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://"))) {
        return null
    }
    return runCatching {
        val cacheFile = File(context.cacheDir, "gmail_avatar_${cleanUrl.hashCode()}.img")
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            decodeSampledAvatarBitmap(cacheFile.absolutePath, 256)?.let { return@runCatching it }
        }
        val conn = (java.net.URL(cleanUrl).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            instanceFollowRedirects = true
        }
        conn.inputStream.use { input ->
            cacheFile.outputStream().use { output -> input.copyTo(output) }
        }
        decodeSampledAvatarBitmap(cacheFile.absolutePath, 256)
    }.getOrNull()
}
