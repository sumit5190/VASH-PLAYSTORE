package com.max.assistant

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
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
 * Open atmospheric hero above a sleek docked bottom sheet (Google Sign-In only).
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val prefs = remember { AppPreferences(context) }
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var pendingConflictIdToken by remember { mutableStateOf<String?>(null) }
    var pendingConflictPhotoUrl by remember { mutableStateOf("") }
    var conflictEmail by remember { mutableStateOf("") }
    var conflictDeviceModel by remember { mutableStateOf("") }

    val forcedLogoutReason by AuthManager.forcedLogoutReason.collectAsState()
    LaunchedEffect(forcedLogoutReason) {
        if (!forcedLogoutReason.isNullOrBlank()) {
            errorMsg = forcedLogoutReason
            AuthManager.consumeForcedLogoutReason()
        }
    }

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
        val dataIntent = result.data
        if (result.resultCode == Activity.RESULT_OK || dataIntent != null) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(dataIntent)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account?.idToken
                val googlePhotoUrl = account?.photoUrl?.toString().orEmpty()
                if (!idToken.isNullOrBlank()) {
                    isLoading = true
                    errorMsg = null
                    infoMsg = null
                    scope.launch {
                        val res = AuthManager.signInWithGoogleIdToken(context, idToken)
                        isLoading = false
                        if (res.success) {
                            if (googlePhotoUrl.isNotBlank()) {
                                prefs.userPhotoUrl = googlePhotoUrl
                            }
                            onLoginSuccess()
                        } else if (res.activeOnOtherDevice) {
                            pendingConflictIdToken = idToken
                            pendingConflictPhotoUrl = googlePhotoUrl
                            conflictEmail = res.email
                            conflictDeviceModel = res.activeDeviceModel
                        } else {
                            errorMsg = res.errorMessage ?: "Google Sign-In failed."
                        }
                    }
                } else {
                    isLoading = false
                    if (result.resultCode == Activity.RESULT_OK) {
                        errorMsg = "Google Sign-In failed: missing ID token."
                    }
                }
            } catch (e: ApiException) {
                isLoading = false
                errorMsg = when (e.statusCode) {
                    12501 -> null // User cancelled account picker
                    10 -> "Google Sign-In config error (10): Add this build's SHA-1 fingerprint to Google Cloud Console."
                    7 -> "Network error during Google Sign-In. Please check your internet connection."
                    else -> "Google Sign-In error (${e.statusCode}): ${e.localizedMessage ?: "Failed"}"
                }
            }
        } else {
            isLoading = false
        }
    }

    fun launchGoogleSignIn() {
        if (isLoading) return
        val webClientId = AppConfig.getWebClientId(context)
        if (webClientId.isBlank()) {
            errorMsg = "Google Sign-In configuration missing in AppConfig."
            return
        }

        isLoading = true
        errorMsg = null
        infoMsg = null

        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .requestProfile()
            .build()

        val client = GoogleSignIn.getClient(context, gso)
        // Launch Sign-In intent immediately (blocking on signOut() can hang and leave the button stuck loading)
        runCatching {
            googleSignInLauncher.launch(client.signInIntent)
        }.onFailure { err ->
            isLoading = false
            errorMsg = err.localizedMessage ?: "Unable to open Google Sign-In."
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
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = VashAuthColors.Ivory, fontWeight = FontWeight.Light)) {
                                append("Good to\n")
                            }
                            withStyle(SpanStyle(color = VashAuthColors.Champagne, fontWeight = FontWeight.Bold)) {
                                append("see you.")
                            }
                        },
                        fontFamily = AppFontFamily,
                        fontSize = 40.sp,
                        lineHeight = 45.sp,
                        letterSpacing = (-1.1).sp
                    )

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

                    VashLoginContent(
                        isLoading = isLoading,
                        errorMsg = errorMsg,
                        infoMsg = infoMsg,
                        onGoogleClick = { launchGoogleSignIn() },
                        onTermsClick = { runCatching { uriHandler.openUri(AppConfig.TERMS_OF_SERVICE_URL) } },
                        onPrivacyClick = { runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) } }
                    )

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

        if (!pendingConflictIdToken.isNullOrBlank()) {
            val deviceLabel = conflictDeviceModel.ifBlank { "other phone" }
            val emailLabel = conflictEmail.ifBlank { "this account" }
            AlertDialog(
                onDismissRequest = {
                    if (!isLoading) {
                        pendingConflictIdToken = null
                        errorMsg = "Is email ($emailLabel) se already ek phone ($deviceLabel) mein login hai. Pehle wahan logout karo, phir yahan login kar sakte ho."
                    }
                },
                containerColor = VashAuthColors.SheetSurface,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Already Logged In",
                        tint = VashAuthColors.Gold,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Already Logged In",
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = VashAuthColors.Ivory
                    )
                },
                text = {
                    Text(
                        text = "Is email ($emailLabel) se already ek phone ($deviceLabel) mein Max active hai.\n\nAgar aap yahan login karoge toh pichhle phone se logout ho jayega — aur jaise hi us phone mein Max open hoga, wo automatic logout ho jayega.",
                        fontFamily = AppFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = VashAuthColors.SoftGrey
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !isLoading,
                        onClick = {
                            val token = pendingConflictIdToken ?: return@Button
                            isLoading = true
                            errorMsg = null
                            infoMsg = null
                            scope.launch {
                                val res = AuthManager.signInWithGoogleIdToken(
                                    context = context,
                                    idToken = token,
                                    forceSwitchDevice = true
                                )
                                isLoading = false
                                pendingConflictIdToken = null
                                if (res.success) {
                                    if (pendingConflictPhotoUrl.isNotBlank()) {
                                        prefs.userPhotoUrl = pendingConflictPhotoUrl
                                    }
                                    pendingConflictPhotoUrl = ""
                                    onLoginSuccess()
                                } else {
                                    errorMsg = res.errorMessage ?: "Unable to switch device. Please tap Continue with Google again."
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VashAuthColors.Champagne,
                            contentColor = VashAuthColors.PureBlack
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isLoading) "Switching..." else "Last Phone Se Logout & Login",
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isLoading,
                        onClick = {
                            pendingConflictIdToken = null
                            errorMsg = "Is email ($emailLabel) se already ek phone ($deviceLabel) mein login hai. Pehle wahan logout karo, phir yahan login kar sakte ho."
                        }
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = AppFontFamily,
                            color = VashAuthColors.SoftGrey
                        )
                    }
                }
            )
        }
    }
}
