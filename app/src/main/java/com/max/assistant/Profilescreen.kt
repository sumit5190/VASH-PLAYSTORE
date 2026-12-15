package com.max.assistant

import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.LocalAppColors
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ProfileScreen(
    prefs: AppPreferences,
    highlightGeminiSetup: Boolean = false,
    onOpenSubscription: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    onGeminiKeySaved: () -> Unit = {}
) {
    var showFeatures by remember { mutableStateOf(false) }

    BackHandler(enabled = showFeatures) {
        showFeatures = false
    }

    AnimatedContent(
        targetState = showFeatures,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(240))) togetherWith
                    (slideOutHorizontally(tween(240)) { -it / 6 } + fadeOut(tween(180)))
            } else {
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 4 } + fadeIn(tween(240))) togetherWith
                    (slideOutHorizontally(tween(240)) { it / 6 } + fadeOut(tween(180)))
            }
        },
        label = "profile_features_switch"
    ) { showingFeatures ->
        if (showingFeatures) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .novaInteractiveTouch { showFeatures = false }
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
                Box(modifier = Modifier.weight(1f)) {
                    FeaturesScreen(
                        highlightGeminiSetup = highlightGeminiSetup,
                        onOpenSubscription = onOpenSubscription,
                        onGeminiKeySaved = onGeminiKeySaved
                    )
                }
            }
        } else {
            ProfileMainContent(
                prefs = prefs,
                onOpenFeatures = { showFeatures = true },
                onOpenSubscription = onOpenSubscription,
                onLoggedOut = onLoggedOut
            )
        }
    }
}

@Composable
private fun ProfileMainContent(
    prefs: AppPreferences,
    onOpenFeatures: () -> Unit,
    onOpenSubscription: () -> Unit,
    onLoggedOut: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    val silverAccent = if (isDark) Color(0xFFE2E8F0) else Color(0xFF8B7355)
    val proGreen = Color(0xFF4ADE80)
    val warnAmber = Color(0xFFFBBF24)

    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()

    var displayName by remember { mutableStateOf(prefs.userName.ifBlank { "Vash User" }) }
    var userEmail by remember { mutableStateOf(prefs.userEmail.trim()) }
    var userPhone by remember { mutableStateOf(prefs.userPhone.trim()) }
    var userPhotoPath by remember { mutableStateOf(prefs.userPhotoPath.trim()) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    val avatarBitmap = remember(userPhotoPath) {
        if (userPhotoPath.isNotBlank()) {
            runCatching {
                val f = File(userPhotoPath)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
            }.getOrNull()
        } else null
    }
    val hasApiKey = prefs.googleApiKey.isNotBlank()
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        }.getOrDefault("1.0")
    }
    val expiryLabel = remember(prefs.subscriptionExpiryMs, isSubscribed) {
        if (isSubscribed && prefs.subscriptionExpiryMs > 0L) {
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(prefs.subscriptionExpiryMs))
        } else {
            ""
        }
    }

    // Coordinated 60 FPS ambient animations
    val inf = rememberInfiniteTransition(label = "profile_ambient")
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
    val shimmerOffset by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(3800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = NovaTokens.Spacing.ScreenHorizontal)
            .padding(top = 12.dp, bottom = 20.dp),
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
                    text = if (isSubscribed) "Pro Member • All Access" else "Free Plan • Upgrade to unlock Pro",
                    fontSize = 11.5.sp,
                    color = if (isSubscribed) proGreen else colors.textMuted,
                    fontWeight = FontWeight.Medium
                )
            }
            Box(
                modifier = Modifier
                    .novaInteractiveTouch { onOpenSubscription() }
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (isSubscribed) listOf(Color(0x3310B981), Color(0x334ADE80))
                            else listOf(Color(0x453D2E10), Color(0x45785312))
                        ),
                        RoundedCornerShape(20.dp)
                    )
                    .border(
                        0.9.dp,
                        if (isSubscribed) proGreen.copy(alpha = 0.7f) else goldAccent.copy(alpha = 0.8f),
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
                        tint = if (isSubscribed) proGreen else goldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isSubscribed) "PRO" else "UPGRADE",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isSubscribed) proGreen else goldAccent,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }

        // ── 2. DYNAMIC PROFILE HERO CARD ────────────────────────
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
                // Rotating glowing gradient ring avatar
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
                    // Pulsing active dot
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
                                text = if (isSubscribed) "PRO ACTIVE" else "FREE PLAN",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSubscribed) proGreen else warnAmber,
                                letterSpacing = 0.6.sp
                            )
                        }
                        if (prefs.language.isNotBlank()) {
                            Text(
                                text = "• ${prefs.language}",
                                fontSize = 10.5.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .novaInteractiveTouch { showEditNameDialog = true }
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

        // ── 3. ANIMATED UPGRADE TO PRO HERO CARD ────────────────
        val cardShape = RoundedCornerShape(24.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .novaInteractiveTouch { onOpenSubscription() }
                .clip(cardShape)
                .background(
                    Brush.linearGradient(
                        if (isSubscribed) {
                            if (isDark) listOf(Color(0xFF0E2920), Color(0xFF0B1914), Color(0xFF10221C))
                            else listOf(Color(0xFFE8FBF3), Color(0xFFD6F5E8), Color(0xFFECFDF5))
                        } else {
                            if (isDark) listOf(Color(0xFF2B200B), Color(0xFF17130A), Color(0xFF281C08))
                            else listOf(Color(0xFFFFF8E1), Color(0xFFFFEFC2), Color(0xFFFFF3CC))
                        }
                    ),
                    cardShape
                )
                .border(
                    1.2.dp,
                    Brush.linearGradient(
                        if (isSubscribed) listOf(proGreen.copy(alpha = 0.8f), goldAccent.copy(alpha = 0.4f), proGreen.copy(alpha = 0.8f))
                        else listOf(goldAccent.copy(alpha = 0.9f), Color.White.copy(alpha = 0.7f), goldAccent.copy(alpha = 0.9f))
                    ),
                    cardShape
                )
        ) {
            // Subtle animated shimmer sweep across upgrade card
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
                                text = if (isSubscribed) "Max Pro Active" else "Unlock Max Full Power",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.textDark
                            )
                            Text(
                                text = if (isSubscribed) {
                                    if (expiryLabel.isNotBlank()) "Valid till $expiryLabel" else "All premium tools unlocked"
                                } else {
                                    "Choose your plan • Basic, Pro & Max + Nova Duo"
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
                        // Living liquid shimmer wave inside Unlock Max Full Power button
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
                        // Upper glossy meniscus highlight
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "✓ All Pro features unlocked",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = proGreen
                        )
                        Text(
                            text = "Manage Plan →",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textDark
                        )
                    }
                }
            }
        }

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
                                        text = "34+ TOOLS",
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

        // ── 5. ACCOUNT & APP DETAILS ────────────────────────────
        SectionLabel(text = "ACCOUNT", color = colors.textMuted)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .novaSmokedGlass(radius = 22.dp, accent = silverAccent)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            ProfileRowItem(
                icon = Icons.Outlined.Key,
                title = "Gemini API Key",
                subtitle = if (hasApiKey) "Connected • Google Gemini" else "Not configured",
                iconTint = if (hasApiKey) proGreen else warnAmber,
                onClick = onOpenFeatures
            )
            ProfileDivider()
            ProfileRowItem(
                icon = Icons.Outlined.Restore,
                title = "Restore Purchase",
                subtitle = "Sync your Google Play Pro plan",
                iconTint = goldAccent,
                onClick = { SubscriptionManager.queryActiveSubscriptions() }
            )
            ProfileDivider()
            ProfileRowItem(
                icon = Icons.Outlined.Info,
                title = "App Version",
                subtitle = "Vash AI v$appVersion",
                iconTint = silverAccent,
                showArrow = false,
                onClick = {}
            )
            ProfileDivider()
            ProfileRowItem(
                icon = Icons.AutoMirrored.Outlined.Logout,
                title = "Sign Out",
                subtitle = "Logout from this device",
                iconTint = Color(0xFFF87171),
                titleColor = Color(0xFFF87171),
                onClick = { showLogoutDialog = true }
            )
        }

        // Subtle trust badge matching Splash screen
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 6.dp)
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

    if (showEditNameDialog) {
        var nameInput by remember { mutableStateOf(displayName) }
        var emailInput by remember { mutableStateOf(userEmail) }
        var phoneInput by remember { mutableStateOf(userPhone) }
        var photoPathInput by remember { mutableStateOf(userPhotoPath) }

        val previewBitmap = remember(photoPathInput) {
            if (photoPathInput.isNotBlank()) {
                runCatching {
                    val f = File(photoPathInput)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
                }.getOrNull()
            } else null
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

        Dialog(
            onDismissRequest = { showEditNameDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable { showEditNameDialog = false }
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                val shape = RoundedCornerShape(26.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            Brush.verticalGradient(
                                if (isDark) listOf(Color(0xFF161A25), Color(0xFF0C0F16))
                                else listOf(Color.White, Color(0xFFFFF8EA))
                            ),
                            shape
                        )
                        .border(1.dp, goldAccent.copy(alpha = 0.55f), shape)
                        .clickable(enabled = false) {}
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Edit Profile",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.textDark
                        )
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .novaInteractiveTouch { showEditNameDialog = false }
                                .background(colors.inputBg, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Close, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }

                    // Profile Photo Picker
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .novaInteractiveTouch { photoPicker.launch("image/*") }
                                .clip(CircleShape)
                                .background(colors.inputBg, CircleShape)
                                .border(1.5.dp, goldAccent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = previewBitmap,
                                    contentDescription = "Selected Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.AddAPhoto,
                                    contentDescription = "Pick Photo",
                                    tint = goldAccent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Text(
                            text = "Tap to change photo",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = goldAccent
                        )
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .novaInteractiveTouch { showEditNameDialog = false }
                                .background(colors.inputBg, RoundedCornerShape(14.dp))
                                .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textMuted)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .novaInteractiveTouch {
                                    val cleanName = nameInput.trim()
                                    if (cleanName.length >= 2) {
                                        prefs.userName = cleanName
                                        displayName = cleanName
                                    }
                                    val cleanEmail = emailInput.trim()
                                    prefs.userEmail = cleanEmail
                                    userEmail = cleanEmail

                                    val cleanPhone = phoneInput.trim()
                                    prefs.userPhone = cleanPhone
                                    userPhone = cleanPhone

                                    prefs.userPhotoPath = photoPathInput
                                    userPhotoPath = photoPathInput

                                    showEditNameDialog = false
                                }
                                .background(
                                    Brush.horizontalGradient(listOf(goldAccent, Color(0xFFE5A93C))),
                                    RoundedCornerShape(14.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Save Profile", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A0B10))
                        }
                    }
                }
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            containerColor = if (isDark) Color(0xFF12141C) else Color.White,
            title = {
                Text(
                    "Sign Out?",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textDark
                )
            },
            text = {
                Text(
                    "Are you sure you want to log out of your Vash AI account?",
                    fontSize = 13.sp,
                    color = colors.textMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        AuthManager.signOut(context)
                        onLoggedOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Sign Out", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text("Cancel", color = colors.textMuted)
                }
            }
        )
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
