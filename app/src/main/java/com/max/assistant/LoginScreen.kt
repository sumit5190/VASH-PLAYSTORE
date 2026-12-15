package com.max.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.AppFontFamily
import com.max.assistant.theme.GoogleGIcon
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    val bgBase = if (isDark) Color(0xFF06080D) else Color(0xFFFAF6EE)

    var isSignUpMode by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(prefs.userName) }
    var email by remember { mutableStateOf(prefs.userEmail) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    // Staggered cinematic entrance
    var showHero by remember { mutableStateOf(false) }
    var showForm by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60); showHero = true
        delay(180); showForm = true
        delay(160); showActions = true
    }

    val heroAlpha by animateFloatAsState(if (showHero) 1f else 0f, tween(700, easing = EaseOutCubic), label = "ha")
    val heroY by animateFloatAsState(if (showHero) 0f else 28f, tween(700, easing = EaseOutCubic), label = "hy")
    val formAlpha by animateFloatAsState(if (showForm) 1f else 0f, tween(650, easing = EaseOutCubic), label = "fa")
    val formY by animateFloatAsState(if (showForm) 0f else 22f, tween(650, easing = EaseOutCubic), label = "fy")
    val actAlpha by animateFloatAsState(if (showActions) 1f else 0f, tween(650, easing = EaseOutCubic), label = "aa")
    val actY by animateFloatAsState(if (showActions) 0f else 20f, tween(650, easing = EaseOutCubic), label = "ay")

    // Continuous living atmosphere animations
    val inf = rememberInfiniteTransition(label = "login_env")
    val orbRotA by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(11000, easing = LinearEasing)), label = "ra")
    val orbRotB by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "rb")
    val nebulaPhase by inf.animateFloat(0f, (2f * Math.PI).toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "np")
    val shimmer by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4400, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sh"
    )
    val dustDrift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "dd")

    // Temporary backend-free login handler -> saves fields locally & opens Onboarding
    fun proceedToOnboarding() {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        if (cleanName.isNotBlank()) prefs.userName = cleanName
        if (cleanEmail.isNotBlank()) prefs.userEmail = cleanEmail
        prefs.isLoggedIn = true
        onLoginSuccess()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBase)
    ) {
        // ── FULL-BLEED AMBIENT NEBULA & DRIFTING STARLIGHT ──────
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top golden drifting aura
            val topCenter = Offset(
                x = w * (0.5f + 0.12f * sin(nebulaPhase)),
                y = h * (0.16f + 0.03f * cos(nebulaPhase))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to goldAccent.copy(alpha = if (isDark) 0.24f else 0.20f),
                    0.5f to goldAccent.copy(alpha = if (isDark) 0.07f else 0.06f),
                    1f to Color.Transparent,
                    center = topCenter,
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = topCenter
            )

            // Secondary subtle cool indigo-blue depth aura (top-right / mid-left)
            val sideCenter = Offset(
                x = w * (0.85f - 0.15f * cos(nebulaPhase)),
                y = h * (0.42f + 0.04f * sin(nebulaPhase))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF4F46E5).copy(alpha = if (isDark) 0.14f else 0.07f),
                    1f to Color.Transparent,
                    center = sideCenter,
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = sideCenter
            )

            // Subtle floating golden dust particles
            for (i in 0 until 16) {
                val seed = (i * 73 % 100) / 100f
                val px = ((seed * 1.13f + i * 0.17f) % 1f) * w
                val py = ((1f - ((dustDrift + i * 0.09f) % 1f))) * h
                val twinkle = (0.25f + 0.75f * kotlin.math.abs(sin(nebulaPhase + i * 1.3f)))
                drawCircle(
                    color = goldAccent.copy(alpha = (if (isDark) 0.34f else 0.22f) * twinkle),
                    radius = (1.1f + (i % 3) * 0.65f).dp.toPx(),
                    center = Offset(px, py)
                )
            }
        }

        // ── OPEN-CANVAS CONTENT (NO BOXED CARD!) ────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── TOP: EDITORIAL HERO ─────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .alpha(heroAlpha)
                    .offset(y = heroY.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Dual counter-rotating orbital logo
                Box(
                    modifier = Modifier.size(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        rotate(orbRotA) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        goldAccent.copy(alpha = 0.92f),
                                        Color.White.copy(alpha = 0.45f),
                                        Color.Transparent,
                                        goldAccent.copy(alpha = 0.15f),
                                        goldAccent.copy(alpha = 0.92f)
                                    )
                                ),
                                radius = size.minDimension * 0.47f,
                                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        rotate(orbRotB) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        Color.Transparent,
                                        goldAccent.copy(alpha = 0.38f),
                                        Color.Transparent
                                    )
                                ),
                                radius = size.minDimension * 0.39f,
                                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A0B10), CircleShape)
                            .border(1.dp, goldAccent.copy(alpha = 0.72f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_logo),
                            contentDescription = "Vash",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    }
                }

                // Editorial headline
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnimatedContent(
                        targetState = isSignUpMode,
                        transitionSpec = {
                            (fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 4 }) togetherWith
                                (fadeOut(tween(260)) + slideOutVertically(tween(260)) { -it / 4 })
                        },
                        label = "hero_title"
                    ) { signUp ->
                        Text(
                            text = if (signUp) "Create\nyour Vash." else "Meet\nVash.",
                            fontSize = 42.sp,
                            lineHeight = 46.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.textDark,
                            letterSpacing = (-1.4).sp
                        )
                    }

                    val sloganBrush = Brush.linearGradient(
                        colors = listOf(
                            goldAccent.copy(alpha = 0.78f),
                            Color(0xFFFFF8DC),
                            Color.White,
                            Color(0xFFFDE68A),
                            goldAccent.copy(alpha = 0.85f)
                        ),
                        start = Offset(shimmer * 360f - 120f, 0f),
                        end = Offset(shimmer * 360f + 160f, 36f)
                    )
                    Text(
                        text = "Your AI friendly assistant",
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            letterSpacing = 1.1.sp,
                            brush = sloganBrush,
                            shadow = Shadow(
                                color = goldAccent.copy(alpha = 0.52f),
                                offset = Offset.Zero,
                                blurRadius = 14f
                            )
                        )
                    )
                }

                // Minimal floating underline tabs: Sign In | Sign Up
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorialAuthTab(
                        label = "Sign In",
                        selected = !isSignUpMode,
                        goldAccent = goldAccent,
                        onClick = { isSignUpMode = false }
                    )
                    EditorialAuthTab(
                        label = "Sign Up",
                        selected = isSignUpMode,
                        goldAccent = goldAccent,
                        onClick = { isSignUpMode = true }
                    )
                }
            }

            // ── MIDDLE: FRAMELESS FLOATING UNDERLINE INPUTS ─────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 26.dp)
                    .alpha(formAlpha)
                    .offset(y = formY.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                AnimatedVisibility(
                    visible = isSignUpMode,
                    enter = expandVertically(tween(420, easing = EaseOutCubic)) + fadeIn(tween(380)),
                    exit = shrinkVertically(tween(260)) + fadeOut(tween(200))
                ) {
                    FramelessGoldField(
                        value = name,
                        onValueChange = { name = it },
                        label = "FULL NAME",
                        placeholder = "What should we call you?",
                        icon = Icons.Outlined.PersonOutline,
                        goldAccent = goldAccent,
                        keyboardType = KeyboardType.Text
                    )
                }

                FramelessGoldField(
                    value = email,
                    onValueChange = { email = it },
                    label = "EMAIL",
                    placeholder = "you@example.com",
                    icon = Icons.Outlined.Email,
                    goldAccent = goldAccent,
                    keyboardType = KeyboardType.Email
                )

                FramelessGoldField(
                    value = password,
                    onValueChange = { password = it },
                    label = "PASSWORD",
                    placeholder = "••••••••",
                    icon = Icons.Outlined.Lock,
                    goldAccent = goldAccent,
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                    passwordVisible = passwordVisible,
                    onTogglePassword = { passwordVisible = !passwordVisible }
                )
            }

            // ── BOTTOM: CAPSULE LIQUID ACTIONS & TRUST ──────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(actAlpha)
                    .offset(y = actY.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Primary Molten Gold Liquid Capsule
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .novaInteractiveTouch { proceedToOnboarding() }
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFF3C64F), Color(0xFFFDE68A), Color(0xFFE5A93C))
                            ),
                            RoundedCornerShape(100.dp)
                        )
                        .border(
                            1.dp,
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.85f), goldAccent, Color.White.copy(alpha = 0.45f))
                            ),
                            RoundedCornerShape(100.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val sx = size.width * shimmer
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.42f), Color.Transparent),
                                start = Offset(sx - 72f, 0f),
                                end = Offset(sx + 72f, size.height)
                            )
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            text = if (isSignUpMode) "Continue to Setup" else "Continue",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF14110A),
                            letterSpacing = 0.2.sp
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = Color(0xFF14110A),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Minimal Liquid Glass Google Capsule
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .novaInteractiveTouch { proceedToOnboarding() }
                        .background(
                            if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
                            RoundedCornerShape(100.dp)
                        )
                        .border(
                            0.85.dp,
                            colors.lineCol.copy(alpha = if (isDark) 0.8f else 0.9f),
                            RoundedCornerShape(100.dp)
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    GoogleGIcon(modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Continue with Google",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textDark
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Subtle Powered by Google Gemini trust line
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.alpha(0.82f)
                ) {
                    GeminiSparkleLogo(modifier = Modifier.size(13.dp))
                    Text(
                        text = "Powered by Google Gemini",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textMuted,
                        letterSpacing = 0.4.sp
                    )
                }

                Text(
                    text = "Preview mode • continues directly to setup",
                    fontSize = 9.5.sp,
                    color = colors.textMuted.copy(alpha = 0.52f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun EditorialAuthTab(
    label: String,
    selected: Boolean,
    goldAccent: Color,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.textDark else colors.textMuted.copy(alpha = 0.65f),
        animationSpec = tween(260),
        label = "ed_tab_color"
    )
    val barWidth by animateDpAsState(
        targetValue = if (selected) 26.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f),
        label = "ed_tab_bar"
    )
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .novaInteractiveTouch { onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            fontSize = 14.5.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = textColor,
            letterSpacing = 0.2.sp
        )
        Box(
            modifier = Modifier
                .width(barWidth)
                .height(2.5.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(goldAccent)
        )
    }
}

@Composable
private fun FramelessGoldField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    goldAccent: Color,
    keyboardType: KeyboardType,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    var focused by remember { mutableStateOf(false) }

    val lineFraction by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(380, easing = EaseOutCubic),
        label = "field_line"
    )
    val labelColor by animateColorAsState(
        targetValue = if (focused) goldAccent else colors.textMuted.copy(alpha = 0.8f),
        animationSpec = tween(240),
        label = "field_label"
    )

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            letterSpacing = 1.6.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (focused) goldAccent else colors.textMuted,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 15.5.sp,
                        color = colors.textMuted.copy(alpha = 0.45f)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = AppFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textDark
                    ),
                    cursorBrush = SolidColor(goldAccent),
                    visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                )
            }
            if (isPassword && onTogglePassword != null) {
                IconButton(onClick = onTogglePassword, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = "Toggle password",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        // Hairline base + animated expanding champagne-gold focus line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.4.dp)
                .background(colors.lineCol.copy(alpha = 0.7f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(lineFraction)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(goldAccent, Color(0xFFFDE68A))))
            )
        }
    }
}
