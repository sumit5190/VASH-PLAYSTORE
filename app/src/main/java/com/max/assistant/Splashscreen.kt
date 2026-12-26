package com.max.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.max.assistant.theme.AppFontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.delay

// ─────────────────────────────────────────────────────────────
//  COLORS (Theme-aware Neon Glass: Gold/White in Light, Silver/Black in Dark)
// ─────────────────────────────────────────────────────────────

private val SBg: Color @Composable get() = LocalAppColors.current.bgDeep
private val SGlowPurple: Color @Composable get() = LocalAppColors.current.glowColor
private val SGlowBlue: Color @Composable get() = LocalAppColors.current.accentSecondary
private val SGlowMag: Color @Composable get() = LocalAppColors.current.glowColor
private val SHeroPurple: Color @Composable get() = LocalAppColors.current.glowColor
private val SHeroIndigo: Color @Composable get() = LocalAppColors.current.accentSecondary
private val SHeroBlue: Color @Composable get() = LocalAppColors.current.glowColor
private val SHeroFuchsia: Color @Composable get() = LocalAppColors.current.accentSecondary
private val SHeroPink: Color @Composable get() = LocalAppColors.current.glowColor
private val SW100: Color @Composable get() = LocalAppColors.current.textDark
private val SW22: Color @Composable get() = LocalAppColors.current.textMuted
private val SW12: Color @Composable get() = LocalAppColors.current.textMuted.copy(alpha = 0.55f)
private val SW08: Color @Composable get() = LocalAppColors.current.lineCol
private val SW04: Color @Composable get() = LocalAppColors.current.cardBg

// ─────────────────────────────────────────────────────────────
//  CORNER BRACKETS
// ─────────────────────────────────────────────────────────────

@Composable
private fun CornerBrackets(
    size: Dp     = 18.dp,
    color: Color = LocalAppColors.current.glowColor.copy(0.28f),
    strokePx: Float = 0.8f
) {
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.size(size).align(Alignment.TopStart).padding(18.dp)) {
            val s = this.size
            drawLine(color, Offset(0f, s.height), Offset(0f, 0f), strokePx, StrokeCap.Square)
            drawLine(color, Offset(0f, 0f), Offset(s.width, 0f), strokePx, StrokeCap.Square)
        }
        Canvas(Modifier.size(size).align(Alignment.TopEnd).padding(18.dp)) {
            val s = this.size
            drawLine(color, Offset(s.width, s.height), Offset(s.width, 0f), strokePx, StrokeCap.Square)
            drawLine(color, Offset(0f, 0f), Offset(s.width, 0f), strokePx, StrokeCap.Square)
        }
        Canvas(Modifier.size(size).align(Alignment.BottomStart).padding(18.dp)) {
            val s = this.size
            drawLine(color, Offset(0f, 0f), Offset(0f, s.height), strokePx, StrokeCap.Square)
            drawLine(color, Offset(0f, s.height), Offset(s.width, s.height), strokePx, StrokeCap.Square)
        }
        Canvas(Modifier.size(size).align(Alignment.BottomEnd).padding(18.dp)) {
            val s = this.size
            drawLine(color, Offset(s.width, 0f), Offset(s.width, s.height), strokePx, StrokeCap.Square)
            drawLine(color, Offset(0f, s.height), Offset(s.width, s.height), strokePx, StrokeCap.Square)
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  SCANLINE OVERLAY
// ─────────────────────────────────────────────────────────────

@Composable
private fun ScanlineOverlay() {
    val lineColor = LocalAppColors.current.textDark
    Canvas(Modifier.fillMaxSize().alpha(0.018f)) {
        val lineH = 4.dp.toPx()
        var y = 0f
        while (y < size.height) {
            drawRect(lineColor, topLeft = Offset(0f, y + lineH * 0.5f), size = Size(size.width, lineH * 0.5f))
            y += lineH
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  SHINING LIGHT STREAK CANVAS
// ─────────────────────────────────────────────────────────────

@Composable
private fun LightStreakCanvas(
    streakProgress: Float, // 0→1  streak falling
    streakAlpha: Float,    // 1→0  streak fading after impact
    impactProgress: Float, // 0→1  impact burst expanding
    impactAlpha: Float,    // 1→0  impact fading
    flashAlpha: Float,     // screen flash
    modifier: Modifier = Modifier
) {
    val glowPrimary = SGlowPurple
    val heroPrimary = SHeroPurple
    val coreColor = SW100
    Canvas(modifier.fillMaxSize()) {
        val cx      = size.width / 2f
        val targetY = size.height / 2f + 20.dp.toPx()
        val tailLen = 120.dp.toPx()
        val tipY    = targetY * streakProgress.coerceAtMost(1f)

        // ── Streak ────────────────────────────────────────────
        if (streakAlpha > 0f && streakProgress > 0f) {
            val topY = (tipY - tailLen).coerceAtLeast(0f)

            // Outer wide glow (tapered shape)
            val outerPath = Path().apply {
                moveTo(cx - 18.dp.toPx(), topY)
                lineTo(cx + 18.dp.toPx(), topY)
                lineTo(cx + 4.dp.toPx(),  tipY)
                lineTo(cx - 4.dp.toPx(),  tipY)
                close()
            }
            drawPath(
                outerPath,
                brush = Brush.verticalGradient(
                    0f   to Color.Transparent,
                    0.6f to glowPrimary.copy(alpha = 0.18f * streakAlpha),
                    1f   to heroPrimary.copy(alpha = 0.35f * streakAlpha),
                    startY = topY, endY = tipY
                )
            )

            // Mid glow (narrower taper)
            val midPath = Path().apply {
                moveTo(cx - 7.dp.toPx(), topY)
                lineTo(cx + 7.dp.toPx(), topY)
                lineTo(cx + 2.dp.toPx(), tipY)
                lineTo(cx - 2.dp.toPx(), tipY)
                close()
            }
            drawPath(
                midPath,
                brush = Brush.verticalGradient(
                    0f   to Color.Transparent,
                    0.5f to heroPrimary.copy(alpha = 0.40f * streakAlpha),
                    1f   to coreColor.copy(alpha = 0.80f * streakAlpha),
                    startY = topY, endY = tipY
                )
            )

            // Core white line
            drawLine(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.4f to coreColor.copy(alpha = 0.6f * streakAlpha),
                    1f   to coreColor.copy(alpha = 1.0f * streakAlpha),
                    startY = topY, endY = tipY
                ),
                start = Offset(cx, topY),
                end   = Offset(cx, tipY),
                strokeWidth = 1.5.dp.toPx()
            )

            // Bright tip glow dot
            drawCircle(
                brush = Brush.radialGradient(
                    0f   to coreColor.copy(alpha = 0.95f * streakAlpha),
                    0.3f to heroPrimary.copy(alpha = 0.60f * streakAlpha),
                    1f   to Color.Transparent,
                    center = Offset(cx, tipY),
                    radius = 14.dp.toPx()
                ),
                center = Offset(cx, tipY),
                radius = 14.dp.toPx()
            )
        }

        // ── Impact burst ──────────────────────────────────────
        if (impactAlpha > 0f) {
            val r = (20.dp.toPx() + impactProgress * 80.dp.toPx())

            // Radial bloom
            drawCircle(
                brush = Brush.radialGradient(
                    0f   to coreColor.copy(alpha = 0.50f * impactAlpha),
                    0.4f to heroPrimary.copy(alpha = 0.35f * impactAlpha),
                    1f   to Color.Transparent,
                    center = Offset(cx, targetY),
                    radius = r
                ),
                center = Offset(cx, targetY),
                radius = r
            )

            // Horizontal light spread
            val hw = impactProgress * 180.dp.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    0f   to Color.Transparent,
                    0.5f to heroPrimary.copy(alpha = 0.22f * impactAlpha),
                    1f   to Color.Transparent,
                    startX = cx - hw, endX = cx + hw
                ),
                topLeft = Offset(cx - hw, targetY - 3.dp.toPx()),
                size    = Size(hw * 2f, 6.dp.toPx())
            )
        }

        // ── Screen flash ──────────────────────────────────────
        if (flashAlpha > 0f) {
            drawRect(heroPrimary.copy(alpha = flashAlpha * 0.14f))
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  LOADING DOTS
// ─────────────────────────────────────────────────────────────

@Composable
private fun LoadingDots(visible: Boolean) {
    val inf = rememberInfiniteTransition(label = "ld")
    val a0 by inf.animateFloat(0.2f, 1f, infiniteRepeatable(tween(900, delayMillis = 0,   easing = EaseInOutSine), RepeatMode.Reverse), label = "d0")
    val a1 by inf.animateFloat(0.2f, 1f, infiniteRepeatable(tween(900, delayMillis = 200, easing = EaseInOutSine), RepeatMode.Reverse), label = "d1")
    val a2 by inf.animateFloat(0.2f, 1f, infiniteRepeatable(tween(900, delayMillis = 400, easing = EaseInOutSine), RepeatMode.Reverse), label = "d2")

    Row(
        Modifier.alpha(if (visible) 1f else 0f),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment     = Alignment.CenterVertically
    ) {
        listOf(a0, a1, a2).forEach { a ->
            Box(Modifier.size(4.dp).alpha(a).background(SHeroIndigo.copy(0.65f), CircleShape))
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  SINGLE ANIMATED LETTER
// ─────────────────────────────────────────────────────────────

@Composable
private fun AnimLetter(char: String, delayMs: Int) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); visible = true }

    val alpha by animateFloatAsState(
        if (visible) 1f else 0f,
        tween(600, easing = FastOutSlowInEasing), label = "la_$char"
    )
    val offsetY by animateFloatAsState(
        if (visible) 0f else 38f,
        tween(700, easing = FastOutSlowInEasing), label = "lo_$char"
    )
    val scl by animateFloatAsState(
        if (visible) 1f else 0.88f,
        tween(700, easing = FastOutSlowInEasing), label = "ls_$char"
    )

    Text(
        text          = char,
        fontSize      = 118.sp,
        fontWeight    = FontWeight.ExtraBold,
        letterSpacing = (-4).sp,
        lineHeight    = 100.sp,
        modifier      = Modifier
            .alpha(alpha)
            .offset(y = offsetY.dp)
            .scale(scl),
        style = TextStyle(
            brush = Brush.linearGradient(
                0.0f  to SW100,
                0.3f  to SHeroPurple,
                0.55f to SHeroIndigo,
                0.75f to SHeroBlue,
                1.0f  to SHeroFuchsia
            )
        )
    )
}

// ─────────────────────────────────────────────────────────────
//  SPLASH SCREEN
// ─────────────────────────────────────────────────────────────

@Composable
fun SplashScreen(onFinished: () -> Unit) {

    // Phase flags
    var showGlow      by remember { mutableStateOf(false) }
    var showCorners   by remember { mutableStateOf(false) }
    var streakFalling by remember { mutableStateOf(false) }
    var streakFading  by remember { mutableStateOf(false) }
    var impactVisible by remember { mutableStateOf(false) }
    var showLetters   by remember { mutableStateOf(false) }
    var showBadge     by remember { mutableStateOf(false) }
    var showDots      by remember { mutableStateOf(false) }

    // Streak falls from top to centre
    val streakProgress by animateFloatAsState(
        if (streakFalling) 1f else 0f,
        tween(480, easing = FastOutSlowInEasing), label = "sp"
    )
    // Streak fades out after impact
    val streakAlpha by animateFloatAsState(
        if (streakFading) 0f else 1f,
        tween(220, easing = LinearEasing), label = "sa"
    )
    // Impact burst expands
    val impactProgress by animateFloatAsState(
        if (impactVisible) 1f else 0f,
        tween(380, easing = FastOutSlowInEasing), label = "ip"
    )
    // Impact fades out
    val impactAlpha by animateFloatAsState(
        if (impactVisible) 1f else 0f,
        tween(400, easing = EaseOut), label = "ia"
    )
    // Screen flash — brief white pop at impact
    val flashAlpha by animateFloatAsState(
        if (impactVisible && !showLetters) 1f else 0f,
        tween(200, easing = EaseOut), label = "fa"
    )

    // Ambient glow alpha
    val glowAlpha by animateFloatAsState(
        if (showGlow) 1f else 0f, tween(1200, easing = EaseOut), label = "ga"
    )
    val cornerAlpha by animateFloatAsState(
        if (showCorners) 1f else 0f, tween(500), label = "ca"
    )
    val badgeAlpha by animateFloatAsState(
        if (showBadge) 1f else 0f, tween(600, easing = EaseOut), label = "ba"
    )
    val badgeSlide by animateFloatAsState(
        if (showBadge) 0f else 10f, tween(600, easing = EaseOut), label = "bs"
    )

    // ── State & haptic ───────────────────────────────────────
    val haptic = LocalHapticFeedback.current
    var isExiting by remember { mutableStateOf(false) }
    var showSlogan by remember { mutableStateOf(false) }
    val sloganAlpha by animateFloatAsState(
        targetValue = if (showSlogan) 1f else 0f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "slogan_alpha"
    )
    val sloganOffset by animateFloatAsState(
        targetValue = if (showSlogan) 0f else 8f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "slogan_y"
    )

    val exitScale by animateFloatAsState(
        targetValue = if (isExiting) 1.06f else 1f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "exit_scale"
    )
    val exitAlpha by animateFloatAsState(
        targetValue = if (isExiting) 0f else 1f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "exit_alpha"
    )

    // Pulsing ambient + orbital halo ring + shimmer sweep
    val inf = rememberInfiniteTransition(label = "spl")
    val pulseS by inf.animateFloat(
        1f, 1.12f,
        infiniteRepeatable(tween(2600, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "ps"
    )
    val haloRotation by inf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(6500, easing = LinearEasing)),
        label = "halo_rot"
    )
    val logoShimmer by inf.animateFloat(
        -0.5f, 1.5f,
        infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "logo_shimmer"
    )
    val goldRingColor = if (LocalAppColors.current.isDark) Color(0xFFF3C64F) else LocalAppColors.current.glowColor

    // Underline bar width (0→1 after letters appear)
    val barScale by animateFloatAsState(
        if (showBadge) 1f else 0f,
        tween(600, easing = FastOutSlowInEasing), label = "bar"
    )

    // ── Sequence (slow, graceful luxury timing) ──────────────
    LaunchedEffect(Unit) {
        delay(80);   showGlow    = true
        delay(100);  showCorners = true
        delay(100);  streakFalling = true       // streak drops
        delay(320);  impactVisible = true       // impact burst
        streakFading  = true                    // streak fades
        delay(200);  showLetters = true         // V → A → S → H fade in one by one
        delay(980);  showBadge  = true          // wait for all 4 letters to finish gracefully
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        delay(260);  showSlogan = true          // "Your AI friendly assistant" fades in
        delay(220);  showDots   = true
        delay(1100); isExiting = true
        delay(360);  onFinished()
    }

    // ── Root ──────────────────────────────────────────────────
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = exitScale
                scaleY = exitScale
                alpha = exitAlpha
            }
            .background(SBg)
    ) {
        ScanlineOverlay()

        // Ambient purple glow – top centre
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-80).dp)
                .size(400.dp, 320.dp)
                .scale(pulseS)
                .alpha(glowAlpha * 0.9f)
                .background(
                    Brush.radialGradient(
                        0f    to SGlowPurple.copy(0.28f),
                        0.45f to SGlowBlue.copy(0.10f),
                        1f    to Color.Transparent
                    )
                )
        )

        // Magenta accent
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 40.dp, y = 160.dp)
                .size(160.dp)
                .alpha(glowAlpha * 0.55f)
                .background(
                    Brush.radialGradient(0f to SGlowMag.copy(0.09f), 1f to Color.Transparent),
                    CircleShape
                )
        )

        // Bottom-left blue accent
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-30).dp, y = (-120).dp)
                .size(140.dp)
                .alpha(glowAlpha * 0.45f)
                .background(
                    Brush.radialGradient(0f to SGlowBlue.copy(0.08f), 1f to Color.Transparent),
                    CircleShape
                )
        )

        // ── Light Streak ──────────────────────────────────────
        LightStreakCanvas(
            streakProgress = streakProgress,
            streakAlpha    = if (streakFading) streakAlpha else if (streakFalling) 1f else 0f,
            impactProgress = impactProgress,
            impactAlpha    = if (impactVisible) (1f - impactProgress * 0.85f).coerceAtLeast(0f) else 0f,
            flashAlpha     = flashAlpha
        )

        // ── Corner brackets ───────────────────────────────────
        Box(Modifier.fillMaxSize().alpha(cornerAlpha)) { CornerBrackets() }

        // ── Centre content ────────────────────────────────────
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            // Glowing App Logo Orb with Rotating Golden Orbital Halo + Shimmer
            Box(
                modifier = Modifier
                    .size(124.dp)
                    .alpha(badgeAlpha),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Subtle outer pulsing water-drop halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to goldRingColor.copy(alpha = 0.20f),
                            0.7f to goldRingColor.copy(alpha = 0.06f),
                            1f to Color.Transparent
                        ),
                        radius = size.minDimension * 0.50f * (0.94f + (pulseS - 1f) * 0.45f)
                    )
                    // Rotating champagne-gold orbital ring
                    rotate(haloRotation) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    goldRingColor.copy(alpha = 0.90f),
                                    Color.White.copy(alpha = 0.55f),
                                    Color.Transparent,
                                    goldRingColor.copy(alpha = 0.25f),
                                    goldRingColor.copy(alpha = 0.90f)
                                )
                            ),
                            radius = size.minDimension * 0.44f,
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                Box(
                    Modifier
                        .size(92.dp)
                        .scale(0.96f + (pulseS - 1f) * 0.25f)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0B10), CircleShape)
                        .border(
                            1.4.dp,
                            Brush.linearGradient(listOf(goldRingColor, Color.White.copy(alpha = 0.65f), goldRingColor.copy(0.35f))),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Vash Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                    // Diagonal glass shimmer sweep over logo
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sx = size.width * logoShimmer
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.24f), Color.Transparent),
                                start = Offset(sx - 24.dp.toPx(), 0f),
                                end = Offset(sx + 24.dp.toPx(), size.height)
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Eyebrow label
            Row(
                Modifier
                    .alpha(badgeAlpha)
                    .offset(y = badgeSlide.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.width(28.dp).height(0.5.dp).background(
                    Brush.horizontalGradient(listOf(Color.Transparent, SHeroPurple.copy(0.28f)))
                ))
                Text("A I   V O I C E".localize(), fontSize = 9.5.sp, fontWeight = FontWeight.Medium,
                    color = SW22, letterSpacing = 4.5.sp)
                Box(Modifier.width(28.dp).height(0.5.dp).background(
                    Brush.horizontalGradient(listOf(SHeroPurple.copy(0.28f), Color.Transparent))
                ))
            }

            Spacer(Modifier.height(8.dp))

            // V  A  S  H  — smooth, unhurried one-by-one fade-in
            if (showLetters) {
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    AnimLetter("V", delayMs = 0)
                    AnimLetter("A", delayMs = 220)
                    AnimLetter("S", delayMs = 440)
                    AnimLetter("H", delayMs = 660)
                }
            } else {
                // Reserve space before letters appear
                Spacer(Modifier.height(120.dp))
            }

            // Underline bar beneath wordmark
            Box(
                Modifier
                    .fillMaxWidth(0.32f * barScale)
                    .height(1.5.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, SHeroPurple.copy(0.45f),
                                SHeroBlue.copy(0.35f), Color.Transparent)
                        )
                    )
            )

            Spacer(Modifier.height(16.dp))

            // Version badge
            Row(
                Modifier
                    .alpha(badgeAlpha)
                    .offset(y = badgeSlide.dp)
                    .background(SW04, RoundedCornerShape(100.dp))
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(3.5.dp).background(SHeroPurple.copy(0.45f), CircleShape))
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val realVersion = remember(ctx) {
                    runCatching {
                        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
                    }.getOrNull().orEmpty().ifBlank { "1.10" }
                }
                Text("VERSION $realVersion".localize(), fontSize = 9.5.sp, color = SW22,
                    letterSpacing = 3.sp, fontWeight = FontWeight.Medium)
                Box(Modifier.size(3.5.dp).background(SHeroPurple.copy(0.45f), CircleShape))
            }

            Spacer(Modifier.height(36.dp))

            // Thin divider
            Box(
                Modifier.width(64.dp).height(0.5.dp)
                    .alpha(badgeAlpha * 0.5f)
                    .background(
                        Brush.horizontalGradient(listOf(Color.Transparent, SW08, Color.Transparent))
                    )
            )

            Spacer(Modifier.height(18.dp))

            LoadingDots(visible = showDots)

            Spacer(Modifier.height(12.dp))

            // Clean fading premium glowing shimmer slogan beneath V A S H
            val sloganBrush = Brush.linearGradient(
                colors = listOf(
                    goldRingColor.copy(alpha = 0.72f),
                    Color(0xFFFFF8DC),
                    Color.White,
                    Color(0xFFFDE68A),
                    goldRingColor.copy(alpha = 0.85f)
                ),
                start = Offset(logoShimmer * 360f - 140f, 0f),
                end = Offset(logoShimmer * 360f + 160f, 40f)
            )
            Text(
                text = "Your AI friendly assistant",
                style = TextStyle(
                    fontFamily = AppFontFamily,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    letterSpacing = 1.4.sp,
                    brush = sloganBrush,
                    shadow = Shadow(
                        color = goldRingColor.copy(alpha = 0.72f),
                        offset = Offset.Zero,
                        blurRadius = 18f
                    )
                ),
                modifier = Modifier
                    .alpha(sloganAlpha)
                    .offset(y = sloganOffset.dp)
            )
        }

        // ── Footer: Powered by Google Gemini ─────────────────
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
                .alpha(badgeAlpha * 0.92f)
                .background(SW04, RoundedCornerShape(100.dp))
                .border(0.6.dp, SW08, RoundedCornerShape(100.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            GeminiSparkleLogo(modifier = Modifier.size(14.dp))
            Text(
                text = "POWERED BY",
                fontSize = 8.5.sp,
                color = SW22,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Google Gemini",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.88f),
                letterSpacing = 0.3.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun GeminiSparkleLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, 0f)
            quadraticTo(cx * 1.06f, cy * 0.94f, w, cy)
            quadraticTo(cx * 1.06f, cy * 1.06f, cx, h)
            quadraticTo(cx * 0.94f, cy * 1.06f, 0f, cy)
            quadraticTo(cx * 0.94f, cy * 0.94f, cx, 0f)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF4285F4),
                    Color(0xFF7B61FF),
                    Color(0xFFD96570)
                ),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )
    }
}