package com.max.assistant

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.max.assistant.auth.*
import com.max.assistant.theme.AppFontFamily
import kotlinx.coroutines.launch

/**
 * Original 2026 Flagship Editorial Auth Screen —
 * Open atmospheric hero above a sleek docked bottom sheet.
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val scope = rememberCoroutineScope()

    var isSignUpMode by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(prefs.userEmail) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val sheetOffsetY by animateFloatAsState(
        targetValue = if (entered) 0f else 80f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 220f),
        label = "sheet_in"
    )
    val heroAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(620, easing = EaseOutCubic),
        label = "hero_alpha"
    )

    val inf = rememberInfiniteTransition(label = "vash_canvas_loop")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "wp"
    )

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val idToken = task.getResult(ApiException::class.java)?.idToken
                if (idToken != null) {
                    isLoading = true
                    errorMsg = null
                    infoMsg = null
                    scope.launch {
                        val res = AuthManager.signInWithGoogleIdToken(context, idToken)
                        isLoading = false
                        if (res.success) onLoginSuccess()
                        else errorMsg = res.errorMessage ?: "Google Sign-In failed."
                    }
                } else {
                    isLoading = false
                    errorMsg = "Google Sign-In failed: missing ID token."
                }
            } catch (e: ApiException) {
                isLoading = false
                errorMsg = "Google Sign-In error (${e.statusCode}): ${e.localizedMessage ?: "Cancelled"}"
            }
        } else {
            isLoading = false
        }
    }

    fun launchGoogleSignIn() {
        // Temporary testing mode: bypass validation/backend and proceed immediately
        errorMsg = null
        infoMsg = null
        prefs.isLoggedIn = true
        onLoginSuccess()
    }

    fun submitEmailAuth() {
        // Temporary testing mode: bypass validation/backend and proceed immediately
        errorMsg = null
        infoMsg = null
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        if (cleanName.isNotBlank()) prefs.userName = cleanName
        if (cleanEmail.isNotBlank()) prefs.userEmail = cleanEmail
        prefs.isLoggedIn = true
        onLoginSuccess()
    }

    fun forgotPassword() {
        if (isLoading) return
        errorMsg = null
        infoMsg = null
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            errorMsg = "Enter your email address first to reset password."
            return
        }
        isLoading = true
        scope.launch {
            val (ok, msg) = AuthManager.sendPasswordReset(context, cleanEmail)
            isLoading = false
            if (ok) infoMsg = msg else errorMsg = msg
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VashAuthColors.PureBlack)
    ) {
        VashCanvasWaves(wavePhase = wavePhase)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── TOP OPEN EDITORIAL HERO ──────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer { alpha = heroAlpha }
                    .padding(horizontal = 26.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                VashTopBrandRow(wavePhase = wavePhase)

                Column(
                    modifier = Modifier.padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedContent(
                        targetState = isSignUpMode,
                        transitionSpec = {
                            (fadeIn(tween(340)) + slideInVertically(tween(340)) { it / 4 }) togetherWith
                                (fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it / 4 })
                        },
                        label = "auth_hero_copy"
                    ) { signUp ->
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = VashAuthColors.Ivory, fontWeight = FontWeight.Light)) {
                                    append(if (signUp) "Begin your\n" else "Good to\n")
                                }
                                withStyle(SpanStyle(color = VashAuthColors.Champagne, fontWeight = FontWeight.Bold)) {
                                    append(if (signUp) "journey." else "see you.")
                                }
                            },
                            fontFamily = AppFontFamily,
                            fontSize = 40.sp,
                            lineHeight = 45.sp,
                            letterSpacing = (-1.1).sp
                        )
                    }

                    Text(
                        text = "Your calm, voice-first AI companion.",
                        fontFamily = AppFontFamily,
                        fontSize = 13.5.sp,
                        color = VashAuthColors.SoftGrey
                    )
                }
            }

            // ── DOCKED GLOWING FROSTED BOTTOM SHEET ──────────────────
            val sheetShape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = sheetOffsetY }
            ) {
                VashSheetGlowBackdrop(
                    breathGlow = (0.65f + 0.35f * kotlin.math.abs(kotlin.math.sin(wavePhase))).toFloat(),
                    modifier = Modifier.matchParentSize()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(sheetShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(0xF0121620), Color(0xF80A0D13))
                            )
                        )
                        .border(
                            1.1.dp,
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(VashAuthColors.Champagne.copy(alpha = 0.72f), VashAuthColors.Hairline, Color.Transparent)
                            ),
                            sheetShape
                        )
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                // Minimal sheet grabber handle
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(VashAuthColors.Hairline)
                )

                VashMinimalModeTabs(
                    isSignUpMode = isSignUpMode,
                    onSelect = { signUp ->
                        isSignUpMode = signUp
                        errorMsg = null
                        infoMsg = null
                    }
                )

                // Instant zero-lag switch between Sign In and Create Account (no double BlurMaskFilter compositing)
                if (isSignUpMode) {
                    VashSignUpContent(
                        name = name,
                        email = email,
                        password = password,
                        passwordVisible = passwordVisible,
                        isLoading = isLoading,
                        errorMsg = errorMsg,
                        infoMsg = infoMsg,
                        onNameChange = { name = it; errorMsg = null },
                        onEmailChange = { email = it; errorMsg = null },
                        onPasswordChange = { password = it; errorMsg = null },
                        onTogglePassword = { passwordVisible = !passwordVisible },
                        onSignUpClick = { submitEmailAuth() },
                        onGoogleClick = { launchGoogleSignIn() }
                    )
                } else {
                    VashLoginContent(
                        email = email,
                        password = password,
                        passwordVisible = passwordVisible,
                        rememberMe = rememberMe,
                        isLoading = isLoading,
                        errorMsg = errorMsg,
                        infoMsg = infoMsg,
                        onEmailChange = { email = it; errorMsg = null },
                        onPasswordChange = { password = it; errorMsg = null },
                        onTogglePassword = { passwordVisible = !passwordVisible },
                        onToggleRememberMe = { rememberMe = !rememberMe },
                        onForgotPassword = { forgotPassword() },
                        onLoginClick = { submitEmailAuth() },
                        onGoogleClick = { launchGoogleSignIn() }
                    )
                }

                // Subtle Google Gemini trust line
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    GeminiSparkleLogo(modifier = Modifier.size(12.dp))
                    Text(
                        text = "Powered by Google Gemini",
                        fontFamily = AppFontFamily,
                        fontSize = 10.5.sp,
                        color = VashAuthColors.DimGrey
                    )
                }
            }
            }
        }
    }
}
