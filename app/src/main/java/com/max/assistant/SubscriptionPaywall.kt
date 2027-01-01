package com.max.assistant

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.launch

@Composable
fun SubscriptionPaywallDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val scope = rememberCoroutineScope()

    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val statusMsg by SubscriptionManager.statusMessage.collectAsState()
    val isLoading by SubscriptionManager.isLoading.collectAsState()
    val loadingPlanId by SubscriptionManager.loadingPlanId.collectAsState()
    val remotePlanPrices by SubscriptionManager.remotePlanPrices.collectAsState()
    val unlockedCelebration by SubscriptionManager.unlockedCelebration.collectAsState()
    val popupAlert by SubscriptionManager.popupAlert.collectAsState()
    val browserCheckoutState by SubscriptionManager.browserCheckoutState.collectAsState()

    LaunchedEffect(Unit) {
        OnboardingSyncManager.fetchLiveAppConfig(context)
    }

    val goldAccent = if (isDark) Color(0xFFF3C64F) else Color(0xFFC88A16)
    val champagneAccent = if (isDark) Color(0xFFE9C46A) else Color(0xFFB57C18)
    val pearlAccent = if (isDark) Color(0xFFFFF1C9) else Color(0xFF8C6214)
    val silverAccent = if (isDark) Color(0xFF8E96A4) else Color(0xFF64748B)
    val proGreen = Color(0xFFE9C46A)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val isBlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        DisposableEffect(dialogWindow) {
            dialogWindow?.let { win ->
                if (isBlurSupported) {
                    win.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    win.attributes = win.attributes.apply {
                        blurBehindRadius = 44
                    }
                    win.setDimAmount(0.45f)
                } else {
                    win.setDimAmount(0.74f)
                }
            }
            onDispose {}
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isBlurSupported) Color.Black.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.30f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val dialogShape = RoundedCornerShape(28.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(dialogShape)
                    .background(
                        Brush.verticalGradient(
                            if (isDark) listOf(Color(0xDC1B202C), Color(0xD40F131B), Color(0xDC0A0D14))
                            else listOf(Color(0xEEFFFFFF), Color(0xE8FFF8EA))
                        ),
                        dialogShape
                    )
                    .border(
                        1.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (isDark) 0.45f else 0.90f),
                                goldAccent.copy(alpha = 0.48f),
                                Color.White.copy(alpha = if (isDark) 0.10f else 0.55f)
                            )
                        ),
                        dialogShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                // Soft top glass highlight sheen
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(32.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = if (isDark) 0.14f else 0.40f), Color.Transparent)
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .rubberStretchScrollFeedback()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                // ── Header ──────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = goldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "CURRENT: ${activePlan.title.uppercase()}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.3.sp,
                                color = if (isSubscribed) proGreen else goldAccent
                            )
                        }
                        Text(
                            text = "Choose Your Plan",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.textDark
                        )
                        Text(
                            text = "Subscription is optional. Manage or cancel anytime in Google Play.",
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = colors.textDark.copy(alpha = 0.90f)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .liquidGlassElastic(
                                shape = CircleShape,
                                intensity = LiquidGlassElasticIntensity.SMALL,
                                glowColor = goldAccent
                            )
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x14141926))),
                                CircleShape
                            )
                            .border(
                                0.9.dp,
                                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.10f))),
                                CircleShape
                            )
                            .clickable {
                                SoftSwitchSound.playTap(context)
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = colors.textMuted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                if (!statusMsg.isNullOrBlank()) {
                    Text(
                        text = statusMsg.orEmpty(),
                        fontSize = 11.5.sp,
                        color = if (isSubscribed) proGreen else goldAccent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── All 4 Plan Cards with per-card Continue ─────
                PlanTier.entries.forEach { plan ->
                    val accent = when (plan) {
                        PlanTier.FREE -> silverAccent
                        PlanTier.BASIC -> champagneAccent
                        PlanTier.STANDARD -> goldAccent
                        PlanTier.MAX -> pearlAccent
                    }
                    val icon = when (plan) {
                        PlanTier.FREE -> Icons.Outlined.AutoAwesome
                        PlanTier.BASIC -> Icons.Outlined.Bolt
                        PlanTier.STANDARD -> Icons.Outlined.WorkspacePremium
                        PlanTier.MAX -> Icons.Outlined.Stars
                    }
                    val isCurrent = activePlan == plan
                    val playPricesMap by SubscriptionManager.playFormattedPrices.collectAsState()
                    val formattedPlayPrice = playPricesMap[plan.id]
                    val effectiveAmount = (remotePlanPrices[plan.id] ?: remotePlanPrices[plan.name.lowercase()])
                        ?.takeIf { it > 0 } ?: plan.amountInr

                    PaywallPlanCard(
                        plan = plan,
                        effectiveAmount = effectiveAmount,
                        formattedPlayPrice = formattedPlayPrice,
                        accent = accent,
                        proGreen = proGreen,
                        icon = icon,
                        isCurrent = isCurrent,
                        isDark = isDark,
                        isLoading = isLoading && loadingPlanId == plan.id,
                        onContinueClick = {
                            if (isCurrent || isLoading) return@PaywallPlanCard
                            if (plan == PlanTier.FREE) {
                                scope.launch {
                                    SubscriptionManager.activateFreePlan(context)
                                    onDismiss()
                                }
                            } else {
                                activity?.let { SubscriptionManager.startPaidPlanPurchase(it, plan) }
                            }
                        }
                    )
                }

                // ── Clear Subscription Terms & Disclosure (Google Play Policy) ──
                val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.inputBg)
                        .border(0.7.dp, colors.lineCol, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Subscription is optional — Free Plan (₹0) stays free forever with 100 daily Vash credits (Calls, Torch, Screenshot & Web Search). All plans require your own Google Gemini API key from Google AI Studio (Google quotas/billing apply). Paid plan prices come from Google Play Billing and renew automatically each month until cancelled. Cancel anytime in Google Play → Subscriptions.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.textDark.copy(alpha = 0.92f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "Terms",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = goldAccent,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(AppConfig.TERMS_OF_SERVICE_URL) }
                                }
                            )
                            Text(
                                text = "Privacy Policy",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = goldAccent,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
                                }
                            )
                        }
                        Text(
                            text = "Restore Purchase",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = goldAccent,
                            modifier = Modifier.clickable {
                                SubscriptionManager.queryActiveSubscriptions()
                            }
                        )
                    }
                    Text(
                        text = "Manage subscription in Google Play",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = goldAccent,
                        modifier = Modifier.clickable {
                            runCatching { uriHandler.openUri(AppConfig.MANAGE_SUBSCRIPTIONS_URL) }
                        }
                    )
                }
                }
            }
        }
    }

    unlockedCelebration?.let { celebration ->
        PlanUnlockedCelebrationDialog(
            celebration = celebration,
            ctaLabel = "Awesome, Start Using Max!",
            onContinue = {
                SubscriptionManager.clearCelebration()
                onDismiss()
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
private fun PaywallPlanCard(
    plan: PlanTier,
    effectiveAmount: Int,
    formattedPlayPrice: String? = null,
    accent: Color,
    proGreen: Color,
    icon: ImageVector,
    isCurrent: Boolean,
    isDark: Boolean,
    isLoading: Boolean,
    onContinueClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(22.dp)
    val cardBorder = when {
        isCurrent -> Brush.verticalGradient(
            listOf(Color(0xFFFFF5C8).copy(alpha = 0.85f), proGreen.copy(alpha = 0.70f), proGreen.copy(alpha = 0.25f))
        )
        plan == PlanTier.STANDARD -> Brush.verticalGradient(
            listOf(Color(0xFFFFF5C8).copy(alpha = 0.75f), accent.copy(alpha = 0.60f), accent.copy(alpha = 0.20f))
        )
        else -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (isDark) 0.38f else 0.90f), accent.copy(alpha = 0.24f), Color.White.copy(alpha = if (isDark) 0.08f else 0.45f))
        )
    }
    val cardBg = when {
        isCurrent && isDark -> Brush.verticalGradient(listOf(Color(0x2EF3C64F), Color(0x1A261E0A), Color(0x220E1118)))
        plan == PlanTier.STANDARD && isDark -> Brush.verticalGradient(listOf(Color(0x2CF3C64F), Color(0x18251E0A), Color(0x200E1118)))
        isDark -> Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x14171D29), Color(0x200C1018)))
        else -> Brush.verticalGradient(listOf(Color(0xD8FFFFFF), Color(0xC8F7F4EE)))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = shape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = accent
            )
            .clip(shape)
            .background(cardBg, shape)
            .border(if (isCurrent || plan == PlanTier.STANDARD) 1.2.dp else 1.dp, cardBorder, shape)
    ) {
        // Soft top glass sheen highlight
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(22.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = if (isDark) 0.14f else 0.45f), Color.Transparent)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (plan.badge != null || isCurrent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (plan.badge != null) {
                        Box(
                            modifier = Modifier
                                .background(accent.copy(alpha = 0.18f), RoundedCornerShape(100.dp))
                                .border(0.7.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(100.dp))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = plan.badge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accent,
                                letterSpacing = 0.8.sp,
                                maxLines = 1
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .background(proGreen.copy(alpha = 0.18f), RoundedCornerShape(100.dp))
                                .border(0.7.dp, proGreen.copy(alpha = 0.65f), RoundedCornerShape(100.dp))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "ACTIVE PLAN",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = proGreen,
                                letterSpacing = 0.8.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(accent.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = plan.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark
                    )
                    Text(
                        text = plan.tagline,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textMuted
                    )
                }
            }

            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = when {
                        plan == PlanTier.FREE -> "₹0"
                        !formattedPlayPrice.isNullOrBlank() -> formattedPlayPrice
                        else -> "Play price"
                    },
                    fontSize = if (plan == PlanTier.FREE || !formattedPlayPrice.isNullOrBlank()) 18.sp else 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
                Text(
                    text = if (plan == PlanTier.FREE) plan.period else if (!formattedPlayPrice.isNullOrBlank()) plan.period else "loading…",
                    fontSize = 10.sp,
                    color = colors.textMuted
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(colors.lineCol.copy(alpha = 0.75f))
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            plan.perks.forEach { perk ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = perk,
                        fontSize = 11.5.sp,
                        color = colors.textDark.copy(alpha = 0.90f)
                    )
                }
            }
        }

        // Clear per-card billing & auto-renewal schedule (Google Play Subscriptions Policy)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDark) Color(0xFF0E131D) else Color(0xFFF6F2E8))
                .border(0.7.dp, colors.lineCol, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (plan == PlanTier.FREE) {
                Text(
                    text = "₹0 • Forever Free • No Card Required",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "Subscription is optional. Includes 100 daily Vash credits (resets 12:00 AM IST), Calls, Torch, Screenshot & Web Search. Requires your own Google Gemini API key.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.textDark.copy(alpha = 0.90f)
                )
            } else {
                val priceLabel = if (!formattedPlayPrice.isNullOrBlank()) "$formattedPlayPrice per month" else "Monthly price from Google Play"
                Text(
                    text = "Google Play Billing • $priceLabel",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "Auto-renews monthly until cancelled. Cancel anytime in Google Play → Subscriptions.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.textDark.copy(alpha = 0.90f)
                )
            }
        }

        if (isCurrent) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .liquidGlassElastic(
                        shape = RoundedCornerShape(100.dp),
                        intensity = LiquidGlassElasticIntensity.MEDIUM,
                        glowColor = proGreen
                    )
                    .clip(RoundedCornerShape(100.dp))
                    .background(
                        Brush.verticalGradient(listOf(proGreen.copy(alpha = 0.24f), proGreen.copy(alpha = 0.12f))),
                        RoundedCornerShape(100.dp)
                    )
                    .border(
                        1.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), proGreen.copy(alpha = 0.65f))),
                        RoundedCornerShape(100.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "✓ Current Active Plan",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = proGreen
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .liquidGlassElastic(
                        shape = RoundedCornerShape(100.dp),
                        intensity = LiquidGlassElasticIntensity.MEDIUM,
                        glowColor = accent
                    )
                    .clip(RoundedCornerShape(100.dp))
                    .background(
                        if (plan == PlanTier.FREE) Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x16171D29)))
                        else Brush.horizontalGradient(listOf(Color(0xFFC4921D), accent, Color(0xFFFFEBA8), accent)),
                        RoundedCornerShape(100.dp)
                    )
                    .border(
                        1.dp,
                        if (plan == PlanTier.FREE) {
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.12f)))
                        } else {
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.78f), accent))
                        },
                        RoundedCornerShape(100.dp)
                    )
                    .clickable(enabled = !isLoading) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        SoftSwitchSound.playTap(context, withHaptic = false)
                        onContinueClick()
                    },
                contentAlignment = Alignment.Center
            ) {
                // Soft glossy top reflection
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = if (plan == PlanTier.FREE) 0.16f else 0.34f), Color.Transparent)
                            )
                        )
                )
                if (isLoading && plan.isPaid) {
                    CircularProgressIndicator(
                        color = Color(0xFF0A0B10),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = when {
                                plan == PlanTier.FREE -> "Continue with Free Plan (₹0)"
                                !formattedPlayPrice.isNullOrBlank() -> "Subscribe • $formattedPlayPrice/month"
                                else -> "Load Price from Google Play"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (plan == PlanTier.FREE) Color.White else Color(0xFF0A0B10)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = if (plan == PlanTier.FREE) Color.White else Color(0xFF0A0B10),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        }
    }
}
