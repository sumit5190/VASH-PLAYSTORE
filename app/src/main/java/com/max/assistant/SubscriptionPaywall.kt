package com.max.assistant

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.74f))
                .clickable { onDismiss() }
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val dialogShape = RoundedCornerShape(30.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(dialogShape)
                    .background(
                        Brush.verticalGradient(
                            if (isDark) listOf(Color(0xFF141822), Color(0xFF0B0E14))
                            else listOf(Color(0xFFFFFFFF), Color(0xFFFFF8EA))
                        ),
                        dialogShape
                    )
                    .border(
                        1.dp,
                        Brush.linearGradient(
                            listOf(
                                goldAccent.copy(alpha = 0.65f),
                                champagneAccent.copy(alpha = 0.35f),
                                Color.White.copy(alpha = if (isDark) 0.14f else 0.7f)
                            )
                        ),
                        dialogShape
                    )
                    .clickable(enabled = false) {}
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
                            text = "Switch or upgrade anytime via Razorpay.",
                            fontSize = 11.5.sp,
                            color = colors.textMuted
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.inputBg)
                            .clickable { onDismiss() },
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
                    val effectiveAmount = (remotePlanPrices[plan.id] ?: remotePlanPrices[plan.name.lowercase()])
                        ?.takeIf { it > 0 } ?: plan.amountInr

                    PaywallPlanCard(
                        plan = plan,
                        effectiveAmount = effectiveAmount,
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
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Subscription Terms: No subscription is required — Free Plan (₹0) stays free forever. Paid plans (Basic ₹59/mo, Standard ₹149/mo, Max ₹239/mo) are billed monthly in INR and renew automatically each month unless cancelled before the renewal date. Cancel or switch anytime. Secured by Razorpay.",
                        fontSize = 9.8.sp,
                        lineHeight = 14.sp,
                        color = colors.textMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Terms",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = goldAccent,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(AppConfig.TERMS_OF_SERVICE_URL) }
                                }
                            )
                            Text(
                                text = "Privacy Policy",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = goldAccent,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
                                }
                            )
                        }
                        Text(
                            text = "Restore Purchase",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = goldAccent,
                            modifier = Modifier.clickable {
                                SubscriptionManager.queryActiveSubscriptions()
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
    accent: Color,
    proGreen: Color,
    icon: ImageVector,
    isCurrent: Boolean,
    isDark: Boolean,
    isLoading: Boolean,
    onContinueClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(22.dp)
    val borderColor = when {
        isCurrent -> proGreen
        plan == PlanTier.STANDARD -> accent
        else -> colors.lineCol
    }
    val bgColor = when {
        isCurrent && isDark -> proGreen.copy(alpha = 0.10f)
        plan == PlanTier.STANDARD && isDark -> accent.copy(alpha = 0.12f)
        isDark -> Color(0xFF1A1F2B).copy(alpha = 0.65f)
        else -> Color.White.copy(alpha = 0.85f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor, shape)
            .border(if (isCurrent || plan == PlanTier.STANDARD) 1.4.dp else 0.9.dp, borderColor, shape)
            .padding(horizontal = 15.dp, vertical = 15.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        if (plan.badge != null || isCurrent) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plan.badge != null) {
                    Box(
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.20f), RoundedCornerShape(8.dp))
                            .border(0.6.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = plan.badge,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent,
                            letterSpacing = 0.7.sp
                        )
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
                    fontSize = 10.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "No subscription required to use Vash AI. Credits reset daily at 12:00 AM IST.",
                    fontSize = 9.5.sp,
                    lineHeight = 13.5.sp,
                    color = colors.textMuted
                )
            } else {
                Text(
                    text = "Auto-Billing Schedule • Monthly in INR (₹)",
                    fontSize = 10.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "• Charged today: ₹$effectiveAmount, then ₹$effectiveAmount every month on the same date.\n" +
                        "• Ongoing monthly plan until you cancel (no lock-in, no fixed years).\n" +
                        "• Cancel anytime before renewal date — keep access until period ends.",
                    fontSize = 9.5.sp,
                    lineHeight = 13.5.sp,
                    color = colors.textMuted
                )
            }
        }

        if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .background(proGreen.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                            .border(0.6.dp, proGreen.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "ACTIVE PLAN",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = proGreen,
                            letterSpacing = 0.7.sp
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
                    text = if (plan == PlanTier.FREE) "₹0" else "₹$effectiveAmount",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
                Text(
                    text = plan.period,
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
                    fontSize = 10.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "No subscription required to use Vash AI. Credits reset daily at 12:00 AM IST.",
                    fontSize = 9.5.sp,
                    lineHeight = 13.5.sp,
                    color = colors.textMuted
                )
            } else {
                Text(
                    text = "Auto-Billing Schedule • Monthly in INR (₹)",
                    fontSize = 10.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "• Charged today: ₹$effectiveAmount, then ₹$effectiveAmount every month on the same date.\n" +
                        "• Ongoing monthly plan until you cancel (no lock-in, no fixed years).\n" +
                        "• Cancel anytime before renewal date — keep access until period ends.",
                    fontSize = 9.5.sp,
                    lineHeight = 13.5.sp,
                    color = colors.textMuted
                )
            }
        }

        if (isCurrent) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(proGreen.copy(alpha = 0.16f))
                    .border(0.9.dp, proGreen.copy(alpha = 0.65f), RoundedCornerShape(13.dp)),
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
                    .height(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        if (plan == PlanTier.FREE) Brush.horizontalGradient(listOf(Color(0xFF222938), Color(0xFF1A202D)))
                        else Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.85f))),
                        RoundedCornerShape(13.dp)
                    )
                    .clickable(enabled = !isLoading) { onContinueClick() },
                contentAlignment = Alignment.Center
            ) {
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
                            text = if (plan == PlanTier.FREE) "Continue with Free Plan (₹0)"
                            else "Subscribe • ₹$effectiveAmount${plan.period}",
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
