package com.max.assistant

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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

private data class PaywallPlan(
    val id: String,
    val title: String,
    val price: String,
    val period: String,
    val tagline: String,
    val badge: String?,
    val badgeColor: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val icon: ImageVector,
    val perks: List<String>
)

@Composable
fun SubscriptionPaywallDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val statusMsg by SubscriptionManager.statusMessage.collectAsState()
    val isLoading by SubscriptionManager.isLoading.collectAsState()

    val goldAccent = if (isDark) Color(0xFFF3C64F) else Color(0xFFC88A16)
    val silverAccent = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val duoPurple = Color(0xFFA855F7)
    val proGreen = Color(0xFF4ADE80)

    val plans = remember(isDark) {
        listOf(
            PaywallPlan(
                id = "basic_89",
                title = "Basic Plan",
                price = "₹89",
                period = "/month",
                tagline = "40% Max Features • Friendly Boost",
                badge = null,
                badgeColor = silverAccent,
                accent = silverAccent,
                secondaryAccent = Color(0xFFCBD5E1),
                icon = Icons.Outlined.Bolt,
                perks = listOf(
                    "40% Max smart features unlocked",
                    "More friendly & natural Max replies",
                    "Everyday voice & chat productivity"
                )
            ),
            PaywallPlan(
                id = "pro_129",
                title = "Max Pro Plan",
                price = "₹129",
                period = "/month",
                tagline = "100% Max Features • Most Friendly AI",
                badge = "MOST POPULAR",
                badgeColor = goldAccent,
                accent = goldAccent,
                secondaryAccent = Color(0xFFFFE082),
                icon = Icons.Outlined.WorkspacePremium,
                perks = listOf(
                    "100% full Max features unlocked",
                    "Most friendly, smart & caring companion",
                    "Vision AI, Translator, Safety & Automation"
                )
            ),
            PaywallPlan(
                id = "duo_219",
                title = "Max + Nova Duo",
                price = "₹219",
                period = "/month",
                tagline = "Male & Female Both Assistants Unlocked",
                badge = "BEST VALUE",
                badgeColor = duoPurple,
                accent = duoPurple,
                secondaryAccent = goldAccent,
                icon = Icons.Outlined.AutoAwesome,
                perks = listOf(
                    "Unlock BOTH Max (Female) & Nova (Male)",
                    "100% full power features on both assistants",
                    "Switch personalities & voices anytime"
                )
            )
        )
    }

    var selectedPlanId by remember { mutableStateOf("pro_129") }
    val selectedPlan = plans.firstOrNull { it.id == selectedPlanId } ?: plans[1]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable { onDismiss() }
                .padding(horizontal = 18.dp, vertical = 28.dp),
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
                                duoPurple.copy(alpha = 0.35f),
                                Color.White.copy(alpha = if (isDark) 0.14f else 0.7f)
                            )
                        ),
                        dialogShape
                    )
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // ── Header ──────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                                text = "UNLOCK MAX FULL POWER",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.4.sp,
                                color = goldAccent
                            )
                        }
                        Text(
                            text = "Choose Your Upgrade",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.textDark
                        )
                        Text(
                            text = "Start smarter. Pick the plan that fits your vibe.",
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

                // ── 3 Interactive Plan Cards ────────────────────
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    plans.forEach { plan ->
                        PlanTierCard(
                            plan = plan,
                            selected = plan.id == selectedPlanId,
                            isDark = isDark,
                            onClick = { selectedPlanId = plan.id }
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

                // ── Action Button ───────────────────────────────
                if (isSubscribed) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(proGreen.copy(alpha = 0.18f))
                            .border(1.dp, proGreen.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✓ Your Plan is Active",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = proGreen
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .novaInteractiveTouch {
                                if (!isLoading) {
                                    activity?.let { SubscriptionManager.launchYearlySubscription(it) }
                                }
                            }
                            .background(
                                Brush.horizontalGradient(
                                    listOf(selectedPlan.accent, selectedPlan.secondaryAccent)
                                ),
                                RoundedCornerShape(18.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = Color(0xFF0A0B10),
                                strokeWidth = 2.2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = selectedPlan.icon,
                                    contentDescription = null,
                                    tint = Color(0xFF0A0B10),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Unlock ${selectedPlan.title} • ${selectedPlan.price}${selectedPlan.period}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF0A0B10)
                                )
                            }
                        }
                    }
                }

                // ── Trust Footer ────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Cancel anytime • Google Play",
                        fontSize = 10.sp,
                        color = colors.textMuted
                    )
                    Text(
                        text = "Restore Purchase",
                        fontSize = 10.5.sp,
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

@Composable
private fun PlanTierCard(
    plan: PaywallPlan,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.015f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 360f),
        label = "plan_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) plan.accent else colors.lineCol,
        animationSpec = tween(220),
        label = "plan_border"
    )
    val bgColor = when {
        selected && isDark -> plan.accent.copy(alpha = 0.14f)
        selected && !isDark -> plan.accent.copy(alpha = 0.12f)
        isDark -> Color(0xFF1A1F2B).copy(alpha = 0.65f)
        else -> Color.White.copy(alpha = 0.8f)
    }

    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .novaInteractiveTouch { onClick() }
            .background(bgColor, shape)
            .border(if (selected) 1.5.dp else 0.9.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (plan.badge != null) {
            Box(
                modifier = Modifier
                    .background(plan.badgeColor.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                    .border(0.6.dp, plan.badgeColor.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = plan.badge,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = plan.badgeColor,
                    letterSpacing = 0.7.sp
                )
            }
        }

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
                        .size(38.dp)
                        .background(plan.accent.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = plan.icon,
                        contentDescription = null,
                        tint = plan.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                    text = plan.price,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (selected) plan.accent else colors.textDark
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

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            plan.perks.forEach { perk ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (selected) plan.accent else colors.textMuted,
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
    }
}
