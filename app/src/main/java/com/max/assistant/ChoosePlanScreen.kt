package com.max.assistant

import android.app.Activity
import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.max.assistant.auth.VashAuthColors
import com.max.assistant.auth.VashCanvasWaves
import com.max.assistant.auth.VashSheetGlowBackdrop
import com.max.assistant.auth.VashStatusMessage
import com.max.assistant.auth.VashTopBrandRow
import com.max.assistant.theme.AppFontFamily
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun ChoosePlanScreen(
    onBackClick: (() -> Unit)? = null,
    onPlanSelectedAndReady: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val isLoading by SubscriptionManager.isLoading.collectAsState()
    val loadingPlanId by SubscriptionManager.loadingPlanId.collectAsState()
    val statusMsg by SubscriptionManager.statusMessage.collectAsState()
    val remotePlanPrices by SubscriptionManager.remotePlanPrices.collectAsState()
    val unlockedCelebration by SubscriptionManager.unlockedCelebration.collectAsState()
    val popupAlert by SubscriptionManager.popupAlert.collectAsState()
    val browserCheckoutState by SubscriptionManager.browserCheckoutState.collectAsState()
    var activatingFree by remember { mutableStateOf(false) }
    var pendingAddonPlan by remember { mutableStateOf<PlanTier?>(null) }

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entered = true
        OnboardingSyncManager.fetchLiveAppConfig(context)
    }
    val heroAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(550, easing = EaseOutCubic),
        label = "plan_hero_alpha"
    )
    val sheetOffsetY by animateFloatAsState(
        targetValue = if (entered) 0f else 70f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 230f),
        label = "plan_sheet_in"
    )

    val inf = rememberInfiniteTransition(label = "vash_plan_canvas")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "plan_wp"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VashAuthColors.PureBlack)
            .touchGoldenGlow(glowColor = VashAuthColors.Champagne)
    ) {
        // Same GPU AGSL liquid gold aurora canvas as LoginScreen
        VashCanvasWaves(wavePhase = wavePhase)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // ── TOP OPEN EDITORIAL HERO ──────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = heroAlpha }
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (onBackClick != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .liquidGlassElastic(
                                    shape = CircleShape,
                                    intensity = LiquidGlassElasticIntensity.SMALL,
                                    glowColor = VashAuthColors.Champagne
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x16141926))),
                                    CircleShape
                                )
                                .border(
                                    1.dp,
                                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.48f), VashAuthColors.Champagne.copy(alpha = 0.28f), Color.White.copy(alpha = 0.10f))),
                                    CircleShape
                                )
                                .clickable {
                                    SoftSwitchSound.playTap(context)
                                    onBackClick()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back to Sign In",
                                tint = VashAuthColors.Ivory,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        VashTopBrandRow(wavePhase = wavePhase)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = VashAuthColors.Ivory, fontWeight = FontWeight.Light)) {
                                append("Choose your\n")
                            }
                            withStyle(SpanStyle(color = VashAuthColors.Champagne, fontWeight = FontWeight.Bold)) {
                                append("Vash plan.")
                            }
                        },
                        fontFamily = AppFontFamily,
                        fontSize = 34.sp,
                        lineHeight = 39.sp,
                        letterSpacing = (-1.0).sp
                    )

                    Text(
                        text = "Start free or unlock deeper intelligence anytime.",
                        fontFamily = AppFontFamily,
                        fontSize = 13.sp,
                        color = VashAuthColors.SoftGrey
                    )
                }
            }

            // ── FROSTED GLOWING OBSIDIAN SHEET ───────────────────────
            val sheetShape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer { translationY = sheetOffsetY }
            ) {
                VashSheetGlowBackdrop(
                    breathGlow = (0.65f + 0.35f * abs(sin(wavePhase))).toFloat(),
                    modifier = Modifier.matchParentSize()
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(sheetShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xF2121620), Color(0xFA090C12))
                            )
                        )
                        .border(
                            1.1.dp,
                            Brush.verticalGradient(
                                listOf(
                                    VashAuthColors.Champagne.copy(alpha = 0.70f),
                                    VashAuthColors.Hairline,
                                    Color.Transparent
                                )
                            ),
                            sheetShape
                        )
                        .rubberStretchScrollFeedback()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Sheet grabber handle
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(VashAuthColors.Hairline)
                    )

                    VashStatusMessage(errorMsg = null, infoMsg = statusMsg)

                    // 4 Plan Cards in cohesive Obsidian + Champagne Gold palette
                    PlanTier.entries.forEach { plan ->
                        val buttonBusy = (plan == PlanTier.FREE && activatingFree) ||
                            (isLoading && loadingPlanId == plan.id)
                        val icon = when (plan) {
                            PlanTier.FREE -> Icons.Outlined.AutoAwesome
                            PlanTier.BASIC -> Icons.Outlined.Bolt
                            PlanTier.STANDARD -> Icons.Outlined.WorkspacePremium
                            PlanTier.MAX -> Icons.Outlined.Stars
                        }
                        val effectiveAmount = (remotePlanPrices[plan.id] ?: remotePlanPrices[plan.name.lowercase()])
                            ?.takeIf { it > 0 } ?: plan.amountInr
                        val ctaLabel = if (plan == PlanTier.FREE) {
                            "Continue with Free Plan (₹0)"
                        } else {
                            "Subscribe • ₹${effectiveAmount}${plan.period}"
                        }

                        VashPlanCard(
                            plan = plan,
                            effectiveAmount = effectiveAmount,
                            icon = icon,
                            ctaLabel = ctaLabel,
                            isBusy = buttonBusy,
                            onContinueClick = {
                                if (activatingFree || isLoading) return@VashPlanCard
                                if (plan == PlanTier.FREE) {
                                    activatingFree = true
                                    scope.launch {
                                        SubscriptionManager.activateFreePlan(context)
                                        activatingFree = false
                                        onPlanSelectedAndReady()
                                    }
                                } else {
                                    // AI Call Screening add-on paused for Play Store release; proceed straight to checkout
                                    if (CallScreeningManager.FEATURE_ENABLED_FOR_RELEASE) {
                                        pendingAddonPlan = plan
                                    } else {
                                        activity?.let { SubscriptionManager.startPaidPlanPurchase(it, plan) }
                                    }
                                }
                            }
                        )
                    }

                    // ── Clear Subscription Terms & Disclosure (Google Play Subscriptions Policy) ──
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 8.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF121722))
                            .border(0.8.dp, VashAuthColors.Hairline, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = VashAuthColors.Champagne,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Subscription Terms & Billing Information",
                                fontFamily = AppFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = VashAuthColors.Ivory
                            )
                        }
                        Text(
                            text = "• No subscription required: You can use Vash AI forever on the Free Plan (₹0) with 100 daily voice credits.\n" +
                                "• Pricing & billing cycle: Basic (₹59/month), Standard (₹149/month), and Max (₹239/month) are billed monthly in INR (₹).\n" +
                                "• Renewal & cancellation: Paid plans renew automatically each month unless cancelled before the next billing date. You can manage or cancel your subscription anytime before renewal — you will keep access until the end of your current billing period.\n" +
                                "• Payments are processed securely via Razorpay. No hidden fees.",
                            fontFamily = AppFontFamily,
                            fontSize = 10.5.sp,
                            lineHeight = 15.5.sp,
                            color = VashAuthColors.SoftGrey
                        )
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Terms of Service",
                                fontFamily = AppFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VashAuthColors.Champagne,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(AppConfig.TERMS_OF_SERVICE_URL) }
                                }
                            )
                            Text(
                                text = "Privacy Policy",
                                fontFamily = AppFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VashAuthColors.Champagne,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (CallScreeningManager.FEATURE_ENABLED_FOR_RELEASE) {
        pendingAddonPlan?.let { selectedPlan ->
            CallScreeningAddonDialog(
                plan = selectedPlan,
                onAddAndContinue = {
                    val prefs = AppPreferences(context)
                    prefs.isCallScreeningAddonActive = true
                    prefs.isCallScreeningEnabled = true
                    prefs.callScreeningCallsLimit = CallScreeningManager.ADDON_MONTHLY_CALLS
                    pendingAddonPlan = null
                    activity?.let { SubscriptionManager.startPaidPlanPurchase(it, selectedPlan) }
                },
                onContinueWithout = {
                    val prefs = AppPreferences(context)
                    prefs.isCallScreeningAddonActive = false
                    pendingAddonPlan = null
                    activity?.let { SubscriptionManager.startPaidPlanPurchase(it, selectedPlan) }
                },
                onDismiss = { pendingAddonPlan = null }
            )
        }
    }

    unlockedCelebration?.let { celebration ->
        PlanUnlockedCelebrationDialog(
            celebration = celebration,
            ctaLabel = "Enter Home & Start Using Max",
            onContinue = {
                SubscriptionManager.clearCelebration()
                onPlanSelectedAndReady()
            }
        )
    }

    popupAlert?.let { (title, message) ->
        PlanPopupAlertDialog(
            title = title,
            message = message,
            onDismiss = { SubscriptionManager.clearPopupAlert() }
        )
    }

    if (browserCheckoutState.phase != BrowserCheckoutPhase.IDLE) {
        BrowserCheckoutOverlayDialog(
            state = browserCheckoutState,
            onOpenBrowser = { activity?.let { SubscriptionManager.reopenBrowserCheckout(it) } },
            onRetry = { activity?.let { SubscriptionManager.retryBrowserCheckout(it) } },
            onCancel = { SubscriptionManager.cancelBrowserCheckout() }
        )
    }
}

@Composable
fun BrowserCheckoutOverlayDialog(
    state: BrowserCheckoutState,
    onOpenBrowser: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit
) {
    val isWaiting = state.phase == BrowserCheckoutPhase.WAITING
    val titleText = when (state.phase) {
        BrowserCheckoutPhase.WAITING -> "Waiting for Payment..."
        BrowserCheckoutPhase.CANCELLED -> "Payment Cancelled"
        BrowserCheckoutPhase.FAILED -> "Payment Failed"
        BrowserCheckoutPhase.TIMEOUT -> "Payment Timed Out"
        BrowserCheckoutPhase.IDLE -> ""
    }
    Dialog(
        onDismissRequest = { /* Keep modal explicit via Cancel/Retry */ },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        val cardShape = RoundedCornerShape(26.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Brush.verticalGradient(listOf(Color(0xFF141824), Color(0xFF0A0D14))))
                .border(1.2.dp, VashAuthColors.Champagne.copy(alpha = if (isWaiting) 0.65f else 0.45f), cardShape)
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isWaiting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(54.dp),
                    color = VashAuthColors.Champagne,
                    trackColor = Color(0x33D4AF37),
                    strokeWidth = 4.dp
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0x28F59E0B))
                        .border(1.2.dp, Color(0x88FCD34D), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = Color(0xFFFCD34D),
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Text(
                text = titleText,
                fontFamily = AppFontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = VashAuthColors.Ivory,
                textAlign = TextAlign.Center
            )

            Text(
                text = state.message.ifBlank {
                    if (isWaiting) "Complete payment in Chrome. Your plan will unlock automatically."
                    else "Payment was not completed. Please retry or cancel."
                },
                fontFamily = AppFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = VashAuthColors.SoftGrey,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            if (isWaiting) {
                if (state.checkoutUrl.isNotBlank()) {
                    Button(
                        onClick = onOpenBrowser,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VashAuthColors.Champagne,
                            contentColor = Color(0xFF0F172A)
                        )
                    ) {
                        Text("Open Chrome Again", fontFamily = AppFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel", fontFamily = AppFontFamily, color = VashAuthColors.Ivory)
                }
            } else {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VashAuthColors.Champagne,
                        contentColor = Color(0xFF0F172A)
                    )
                ) {
                    Text("Retry Payment", fontFamily = AppFontFamily, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel", fontFamily = AppFontFamily, color = VashAuthColors.Ivory)
                }
            }
        }
    }
}

@Composable
fun PlanPopupAlertDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    DynamicGlassModal(accent = VashAuthColors.Gold, onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(VashAuthColors.Gold.copy(alpha = 0.16f), RoundedCornerShape(13.dp))
                    .border(0.9.dp, VashAuthColors.Gold.copy(alpha = 0.5f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = VashAuthColors.Gold,
                    modifier = Modifier.size(21.dp)
                )
            }
            Text(
                text = title,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = VashAuthColors.Ivory
            )
        }
        Text(
            text = message,
            fontFamily = AppFontFamily,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = VashAuthColors.SoftGrey
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onDismiss() }
                .background(
                    Brush.horizontalGradient(listOf(VashAuthColors.Gold, Color(0xFFFDE68A), Color(0xFFE5A93C))),
                    RoundedCornerShape(14.dp)
                )
                .border(0.9.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Got It",
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.5.sp,
                color = Color(0xFF0A0B10)
            )
        }
    }
}

@Composable
private fun VashPlanCard(
    plan: PlanTier,
    effectiveAmount: Int,
    icon: ImageVector,
    ctaLabel: String,
    isBusy: Boolean,
    onContinueClick: () -> Unit
) {
    val isStandard = plan == PlanTier.STANDARD
    val isMax = plan == PlanTier.MAX
    val isBasic = plan == PlanTier.BASIC

    val shape = RoundedCornerShape(24.dp)
    val cardBg = when {
        isStandard -> Brush.verticalGradient(listOf(Color(0x38F3C64F), Color(0x1C3A2C0A), Color(0x280E1118)))
        isMax -> Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x1A2A2416), Color(0x240D1119)))
        isBasic -> Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x16171E2B), Color(0x200C1018)))
        else -> Brush.verticalGradient(listOf(Color(0x20FFFFFF), Color(0x12141A26), Color(0x1C0B0F17)))
    }
    val cardBorder = when {
        isStandard -> Brush.verticalGradient(
            listOf(Color(0xFFFFF5C8).copy(alpha = 0.85f), VashAuthColors.Gold.copy(alpha = 0.65f), VashAuthColors.Champagne.copy(alpha = 0.25f))
        )
        isMax -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.56f), VashAuthColors.Champagne.copy(alpha = 0.38f), Color.White.copy(alpha = 0.10f))
        )
        isBasic -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.42f), VashAuthColors.Champagne.copy(alpha = 0.24f), Color.White.copy(alpha = 0.08f))
        )
        else -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.06f))
        )
    }
    val accentTint = when {
        isStandard -> VashAuthColors.Gold
        isMax -> Color(0xFFFFF1C9)
        isBasic -> VashAuthColors.Champagne
        else -> VashAuthColors.SoftGrey
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = shape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = accentTint
            )
            .clip(shape)
            .background(cardBg, shape)
            .border(if (isStandard) 1.25.dp else 1.dp, cardBorder, shape)
    ) {
        // Soft top liquid glass sheen highlight
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = if (isStandard) 0.20f else 0.13f), Color.Transparent)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 17.dp, vertical = 17.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        if (plan.badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(
                        if (isStandard) VashAuthColors.Gold.copy(alpha = 0.16f)
                        else VashAuthColors.Champagne.copy(alpha = 0.10f)
                    )
                    .border(
                        0.7.dp,
                        if (isStandard) VashAuthColors.Gold.copy(alpha = 0.60f)
                        else VashAuthColors.Champagne.copy(alpha = 0.35f),
                        RoundedCornerShape(100.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 3.5.dp)
            ) {
                Text(
                    text = plan.badge,
                    fontFamily = AppFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accentTint,
                    letterSpacing = 1.1.sp
                )
            }
        }

        // Plan Header + Price
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(accentTint.copy(alpha = 0.12f))
                        .border(0.8.dp, accentTint.copy(alpha = 0.40f), RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentTint,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = plan.title,
                        fontFamily = AppFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = VashAuthColors.Ivory,
                        letterSpacing = (-0.2).sp
                    )
                    Text(
                        text = plan.tagline,
                        fontFamily = AppFontFamily,
                        fontSize = 11.5.sp,
                        color = VashAuthColors.SoftGrey
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (plan == PlanTier.FREE) "₹0" else "₹$effectiveAmount",
                    fontFamily = AppFontFamily,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (plan == PlanTier.FREE) VashAuthColors.Ivory else accentTint
                )
                Text(
                    text = plan.period,
                    fontFamily = AppFontFamily,
                    fontSize = 10.sp,
                    color = VashAuthColors.SoftGrey
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.65.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            VashAuthColors.Champagne.copy(alpha = if (isStandard) 0.42f else 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Features
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            plan.perks.forEach { perk ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (plan == PlanTier.FREE) VashAuthColors.Champagne.copy(alpha = 0.72f) else accentTint,
                        modifier = Modifier
                            .padding(top = 1.5.dp)
                            .size(14.5.dp)
                    )
                    Text(
                        text = perk,
                        fontFamily = AppFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 17.5.sp,
                        color = VashAuthColors.Ivory.copy(alpha = 0.90f)
                    )
                }
            }
        }

        // Clear per-card billing & auto-renewal schedule (Google Play Subscriptions Policy)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0x18FFFFFF), Color(0x280D111A)))
                )
                .border(
                    0.8.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), VashAuthColors.Hairline.copy(alpha = 0.45f))),
                    RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (plan == PlanTier.FREE) {
                Text(
                    text = "₹0 • Forever Free • No Card Required",
                    fontFamily = AppFontFamily,
                    fontSize = 10.8.sp,
                    fontWeight = FontWeight.Bold,
                    color = VashAuthColors.Champagne
                )
                Text(
                    text = "No subscription required to use Vash AI. Credits reset daily at 12:00 AM IST. Upgrade only if you want more tools.",
                    fontFamily = AppFontFamily,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = VashAuthColors.SoftGrey
                )
            } else {
                Text(
                    text = "Auto-Billing Schedule • Monthly in INR (₹)",
                    fontFamily = AppFontFamily,
                    fontSize = 10.8.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentTint
                )
                Text(
                    text = "• Charged today: ₹$effectiveAmount, then ₹$effectiveAmount every month on the same date.\n" +
                        "• Duration: Ongoing monthly subscription until you cancel (no lock-in, no fixed years).\n" +
                        "• Cancel anytime before the next billing date — access stays active until period ends.",
                    fontFamily = AppFontFamily,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = VashAuthColors.SoftGrey
                )
            }
        }

        // Dedicated Flagship Button below each plan
        if (isStandard || isMax) {
            VashMetallicGoldPlanButton(
                label = ctaLabel,
                isLoading = isBusy,
                onClick = onContinueClick
            )
        } else {
            VashGlassObsidianPlanButton(
                label = ctaLabel,
                highlightRim = isBasic,
                isLoading = isBusy,
                onClick = onContinueClick
            )
        }
        }
    }
}

/**
 * Showstopper Illuminated Metallic Gold Pill Button (matches LoginScreen's primary button).
 */
@Composable
private fun VashMetallicGoldPlanButton(
    label: String,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val flashAnim = remember { Animatable(0f) }

    val inf = rememberInfiniteTransition(label = "vash_gold_plan_btn")
    val sheen by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(3400, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "gold_sheen"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2200, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "gold_pulse"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f),
        label = "gold_scale"
    )
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.FILL }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .liquidGlassElastic(
                shape = RoundedCornerShape(100.dp),
                intensity = LiquidGlassElasticIntensity.MEDIUM,
                glowColor = VashAuthColors.Champagne
            )
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .pointerInput(isLoading, onClick) {
                if (isLoading) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            flashAnim.snapTo(1f)
                            flashAnim.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
                        }
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        SoftSwitchSound.playTap(context, withHaptic = false)
                        onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val hInset = 3.dp.toPx()
            val vInset = 5.dp.toPx()
            val r = (size.height - vInset * 2) / 2f
            val eff = (pulse * if (pressed) 1.4f else 1f).coerceIn(0.5f, 1.55f)
            drawIntoCanvas { canvas ->
                glowPaint.color = android.graphics.Color.argb((90 * eff).toInt().coerceIn(0, 175), 255, 205, 65)
                glowPaint.maskFilter = BlurMaskFilter(16.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(hInset, vInset, size.width - hInset, size.height - vInset, r, r, glowPaint)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp)
                .height(50.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(
                    Brush.horizontalGradient(
                        0.00f to Color(0xFFB87F12),
                        0.22f to Color(0xFFF3C64F),
                        0.50f to Color(0xFFFFF3B8),
                        0.78f to Color(0xFFF3C64F),
                        1.00f to Color(0xFFB87F12)
                    )
                )
                .border(
                    1.1.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color(0xFFF3C64F), Color(0xFF9C6908))),
                    RoundedCornerShape(100.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(21.dp)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.Transparent)))
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                val sx = size.width * sheen
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.52f), Color.Transparent),
                        start = Offset(sx - 54f, 0f),
                        end = Offset(sx + 54f, size.height)
                    )
                )
                val f = flashAnim.value
                if (f > 0.01f) drawRect(color = Color.White.copy(alpha = f * 0.40f))
            }

            if (isLoading) {
                CircularProgressIndicator(
                    color = Color(0xFF0A0803),
                    strokeWidth = 2.2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = label,
                        fontFamily = AppFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0A0803),
                        letterSpacing = 0.15.sp
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = Color(0xFF0A0803),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Obsidian Glass Pill Button with subtle Champagne Gold rim (matches LoginScreen's glass button).
 */
@Composable
private fun VashGlassObsidianPlanButton(
    label: String,
    highlightRim: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f),
        label = "glass_plan_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .liquidGlassElastic(
                shape = RoundedCornerShape(100.dp),
                intensity = LiquidGlassElasticIntensity.MEDIUM,
                glowColor = VashAuthColors.Champagne
            )
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(100.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x18171D2A), Color(0x240E121B))),
                RoundedCornerShape(100.dp)
            )
            .border(
                width = if (highlightRim) 1.05.dp else 0.9.dp,
                brush = if (highlightRim) {
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFFF5C8).copy(alpha = 0.72f),
                            VashAuthColors.Champagne.copy(alpha = 0.48f),
                            Color.White.copy(alpha = 0.14f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.38f), VashAuthColors.Champagne.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f))
                    )
                },
                shape = RoundedCornerShape(100.dp)
            )
            .pointerInput(isLoading, onClick) {
                if (isLoading) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        SoftSwitchSound.playTap(context, withHaptic = false)
                        onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Soft top glass sheen reflection
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(18.dp)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)))
        )
        if (isLoading) {
            CircularProgressIndicator(
                color = VashAuthColors.Champagne,
                strokeWidth = 2.1.dp,
                modifier = Modifier.size(19.dp)
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = label,
                    fontFamily = AppFontFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = VashAuthColors.Ivory
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = if (highlightRim) VashAuthColors.Champagne else VashAuthColors.SoftGrey,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

/**
 * Interactive Razorpay Test Checkout Dialog styled in cohesive Obsidian & Champagne Gold.
 */
@Composable
fun RazorpayTestCheckoutDialog(
    request: RazorpayTestCheckoutRequest,
    onPaySuccess: (String) -> Unit,
    onCancel: () -> Unit
) {
    var selectedMethod by remember { mutableStateOf("UPI") }
    val methods = listOf("UPI", "Card", "Netbanking")

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.80f))
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(28.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF141822), Color(0xFF0A0D14))),
                        shape
                    )
                    .border(
                        1.1.dp,
                        Brush.verticalGradient(listOf(VashAuthColors.Champagne.copy(alpha = 0.78f), VashAuthColors.Hairline)),
                        shape
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Razorpay Checkout",
                            fontFamily = AppFontFamily,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = VashAuthColors.Ivory
                        )
                        Text(
                            text = AppConfig.RAZORPAY_MERCHANT_NAME,
                            fontFamily = AppFontFamily,
                            fontSize = 11.5.sp,
                            color = VashAuthColors.SoftGrey
                        )
                    }
                    Box(
                        modifier = Modifier
                            .background(VashAuthColors.Champagne.copy(alpha = 0.14f), RoundedCornerShape(100.dp))
                            .border(0.7.dp, VashAuthColors.Champagne.copy(alpha = 0.55f), RoundedCornerShape(100.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "TEST MODE",
                            fontFamily = AppFontFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = VashAuthColors.Champagne,
                            letterSpacing = 0.8.sp
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(VashAuthColors.GlassField)
                        .border(0.8.dp, VashAuthColors.Hairline, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Selected Plan", fontSize = 12.sp, color = VashAuthColors.SoftGrey, fontFamily = AppFontFamily)
                        Text(request.plan.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = VashAuthColors.Ivory, fontFamily = AppFontFamily)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Account Email", fontSize = 12.sp, color = VashAuthColors.SoftGrey, fontFamily = AppFontFamily)
                        Text(request.email, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = VashAuthColors.Champagne, fontFamily = AppFontFamily)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Order Ref", fontSize = 12.sp, color = VashAuthColors.SoftGrey, fontFamily = AppFontFamily)
                        Text(request.orderId, fontSize = 11.sp, color = VashAuthColors.SoftGrey, fontFamily = AppFontFamily)
                    }
                    Box(Modifier.fillMaxWidth().height(0.6.dp).background(VashAuthColors.Hairline))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Payable Amount", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = VashAuthColors.Ivory, fontFamily = AppFontFamily)
                        Text("${request.amountInr}.00", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = VashAuthColors.Gold, fontFamily = AppFontFamily)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Test Payment Method",
                        fontFamily = AppFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VashAuthColors.SoftGrey
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        methods.forEach { method ->
                            val selected = selectedMethod == method
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) VashAuthColors.Champagne.copy(alpha = 0.16f) else VashAuthColors.GlassField)
                                    .border(
                                        0.9.dp,
                                        if (selected) VashAuthColors.Champagne else VashAuthColors.Hairline,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { selectedMethod = method }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = method,
                                    fontFamily = AppFontFamily,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) VashAuthColors.Champagne else VashAuthColors.Ivory
                                )
                            }
                        }
                    }
                }

                VashMetallicGoldPlanButton(
                    label = "Pay ${request.amountInr} Now (Test)",
                    isLoading = false,
                    onClick = { onPaySuccess(selectedMethod) }
                )

                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "Cancel Payment",
                        fontFamily = AppFontFamily,
                        fontSize = 12.5.sp,
                        color = VashAuthColors.SoftGrey
                    )
                }
            }
        }
    }
}

/**
 * Celebration modal displayed right after unlocking a paid plan (Obsidian & Champagne Gold).
 */
@Composable
fun PlanUnlockedCelebrationDialog(
    celebration: PlanUnlockCelebration,
    ctaLabel: String = "Continue to Home",
    onContinue: () -> Unit
) {
    val inf = rememberInfiniteTransition(label = "unlock_pulse")
    val pulse by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1300, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "trophy_pulse"
    )

    Dialog(
        onDismissRequest = onContinue,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.86f))
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(30.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF191815), Color(0xFF0A0D14))),
                        shape
                    )
                    .border(
                        1.3.dp,
                        Brush.verticalGradient(listOf(Color(0xFFFFF3B8), VashAuthColors.Gold, VashAuthColors.Hairline)),
                        shape
                    )
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .scale(pulse)
                        .clip(CircleShape)
                        .background(VashAuthColors.Gold.copy(alpha = 0.16f))
                        .border(1.4.dp, VashAuthColors.Gold, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WorkspacePremium,
                        contentDescription = null,
                        tint = VashAuthColors.Gold,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Text(
                    text = "CONGRATULATIONS",
                    fontFamily = AppFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = VashAuthColors.Champagne,
                    letterSpacing = 2.0.sp
                )

                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = VashAuthColors.Ivory, fontWeight = FontWeight.Light)) {
                            append("You've unlocked\n")
                        }
                        withStyle(SpanStyle(color = VashAuthColors.Champagne, fontWeight = FontWeight.Bold)) {
                            append("${celebration.plan.title}.")
                        }
                    },
                    fontFamily = AppFontFamily,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = celebration.plan.unlockedSummary,
                    fontFamily = AppFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = VashAuthColors.SoftGrey,
                    textAlign = TextAlign.Center
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(VashAuthColors.GlassField)
                        .border(0.8.dp, VashAuthColors.Hairline, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    celebration.plan.perks.forEach { perk ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = VashAuthColors.Gold,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = perk,
                                fontFamily = AppFontFamily,
                                fontSize = 12.sp,
                                color = VashAuthColors.Ivory
                            )
                        }
                    }
                    if (celebration.email.isNotBlank()) {
                        Box(Modifier.fillMaxWidth().height(0.6.dp).background(VashAuthColors.Hairline))
                        Text(
                            text = "Activated for ${celebration.email} • ID: ${celebration.paymentId}",
                            fontFamily = AppFontFamily,
                            fontSize = 10.5.sp,
                            color = VashAuthColors.Champagne.copy(alpha = 0.85f)
                        )
                    }
                }

                VashMetallicGoldPlanButton(
                    label = ctaLabel,
                    isLoading = false,
                    onClick = onContinue
                )
            }
        }
    }
}
