package com.max.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

private val CsBg = Color(0xFF0A0E17)
private val CsCard = Color(0xFF121826)
private val CsGold = Color(0xFFF3C64F)
private val CsGreen = Color(0xFF34D399)
private val CsRed = Color(0xFFF87171)
private val CsCyan = Color(0xFF60A5FA)
private val CsText = Color(0xFFF8FAFC)
private val CsMuted = Color(0xFF94A3B8)

/**
 * Optional upsell popup shown when a user clicks Continue on any paid plan.
 * Lets them opt into the ₹199/mo AI Call Screening Add-on (30 unknown calls, 45s cap).
 */
@Composable
fun CallScreeningAddonDialog(
    plan: PlanTier,
    onAddAndContinue: () -> Unit,
    onContinueWithout: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .background(CsBg, RoundedCornerShape(24.dp))
                .border(1.dp, CsGold.copy(alpha = 0.40f), RoundedCornerShape(24.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(CsGold.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                        .border(0.7.dp, CsGold.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "OPTIONAL ADD-ON",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = CsGold
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = CsMuted)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .background(CsGold.copy(alpha = 0.14f), CircleShape)
                        .border(1.dp, CsGold.copy(alpha = 0.38f), CircleShape)
                ) {
                    Icon(Icons.Outlined.PhoneInTalk, contentDescription = null, tint = CsGold, modifier = Modifier.size(22.dp))
                }
                Column {
                    Text(
                        text = "Add AI Call Screening?",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = CsText
                    )
                    Text(
                        text = "+₹${CallScreeningManager.ADDON_PRICE_INR}/month • ${CallScreeningManager.ADDON_MONTHLY_CALLS} Unknown Calls",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CsGold
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CsCard, RoundedCornerShape(16.dp))
                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AddonPoint("Max unknown callers se baat karke naam aur kaam poochegi (max 45s).")
                AddonPoint("Spam / Loan / Robocall ko silently reject kar degi — aapko ring bhi nahi bajegi.")
                AddonPoint("Real caller hua to turant aapke phone par ring bajegi + summary save hogi.")
                AddonPoint("Chat History me har screened call ki short summary milegi.")
            }

            val totalWithAddon = plan.amountInr + CallScreeningManager.ADDON_PRICE_INR
            Text(
                text = "Optional Add-on • ${plan.title} (₹${plan.amountInr}/mo) + AI Call Screening (₹${CallScreeningManager.ADDON_PRICE_INR}/mo) = ₹$totalWithAddon/month.\nBilled monthly, renews automatically until cancelled. You can continue without this add-on anytime.",
                fontSize = 11.sp,
                lineHeight = 15.5.sp,
                color = CsMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = onAddAndContinue,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CsGold, contentColor = CsBg)
            ) {
                Text(
                    text = "Add AI Calling & Continue (+₹${CallScreeningManager.ADDON_PRICE_INR})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                )
            }

            OutlinedButton(
                onClick = onContinueWithout,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Text(
                    text = "Continue without add-on",
                    color = CsText.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun AddonPoint(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = CsGreen,
            modifier = Modifier.size(16.dp).padding(top = 1.dp)
        )
        Text(
            text = text,
            fontSize = 12.5.sp,
            color = CsText.copy(alpha = 0.90f),
            lineHeight = 17.sp
        )
    }
}

/**
 * Interactive simulator to test Max's real 45s AI Call Screening decision engine
 * (RING vs REJECT + caller reply + history summary) without needing a virtual number yet.
 */
@Composable
fun CallScreeningTestDialog(
    onDismiss: () -> Unit,
    onResultSaved: (ScreenedCallSummary) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val scope = rememberCoroutineScope()

    var callerNumber by remember { mutableStateOf("+91 98765 43210") }
    var callerMessage by remember { mutableStateOf("") }
    var isScreening by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ScreenedCallSummary?>(null) }

    val samples = listOf(
        "HDFC Loan Spam" to "Hello sir, main HDFC bank se bol raha hoon, aapko 5 lakh ka pre-approved personal loan mil raha hai.",
        "Friend Rahul" to "Bhai Rahul bol raha hoon, tere ghar ke gate pe khada hoon, phone utha.",
        "Delivery" to "Sir Swiggy delivery boy bol raha hoon, main building ke neeche aa gaya hoon.",
        "Robocall" to "Press 1 to renew your insurance policy immediately."
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .background(CsBg, RoundedCornerShape(24.dp))
                .border(1.dp, CsCyan.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Test AI Call Screening",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CsText
                    )
                    Text(
                        text = "Live Simulation • Max 45s decision rule",
                        fontSize = 11.5.sp,
                        color = CsCyan
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = CsMuted)
                }
            }

            // Max greeting preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CsCard, RoundedCornerShape(12.dp))
                    .border(0.7.dp, CsGold.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("MAX GREETING", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = CsGold, letterSpacing = 1.sp)
                    Text(
                        text = "\"${CallScreeningManager.buildGreeting(prefs.fullName.ifBlank { prefs.userName })}\"",
                        fontSize = 12.sp,
                        color = CsText.copy(alpha = 0.9f),
                        lineHeight = 16.sp
                    )
                }
            }

            // Quick test chips
            Text("QUICK TEST CALLERS", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = CsMuted, letterSpacing = 1.sp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                samples.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (label, msg) ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(CsCard)
                                    .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        callerMessage = msg
                                        result = null
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp)
                            ) {
                                Text(label, fontSize = 11.5.sp, color = CsText, fontWeight = FontWeight.Medium, maxLines = 1)
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = callerMessage,
                onValueChange = {
                    callerMessage = it
                    result = null
                },
                label = { Text("Caller kya bola? (type karein)", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CsGold,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                    focusedTextColor = CsText,
                    unfocusedTextColor = CsText,
                    focusedLabelColor = CsGold,
                    unfocusedLabelColor = CsMuted
                )
            )

            result?.let { res ->
                val accent = if (res.isRing) CsGreen else CsRed
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accent.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = if (res.isRing) "DECISION: RING YOUR PHONE 🟢" else "DECISION: SILENTLY REJECT 🔴",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent
                    )
                    Text("Caller: ${res.callerName} • Reason: ${res.reason}", fontSize = 12.sp, color = CsText)
                    Text("Max replied: \"${res.replyToCaller}\"", fontSize = 11.5.sp, color = CsGold)
                    Text("Summary saved: ${res.summary}", fontSize = 11.sp, color = CsMuted)
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { CallScreeningManager.playSavedAnnouncement(context, res) },
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(0.8.dp, accent.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play Saved Announcement (Offline Ready)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent)
                    }
                }
            }

            Button(
                onClick = {
                    if (isScreening || callerMessage.isBlank()) return@Button
                    isScreening = true
                    scope.launch {
                        val res = CallScreeningManager.evaluateCaller(
                            context = context,
                            callerNumber = callerNumber,
                            callerUtterance = callerMessage.trim(),
                            durationSec = 26,
                            isSimulated = true
                        )
                        result = res
                        isScreening = false
                        onResultSaved(res)
                    }
                },
                enabled = !isScreening && callerMessage.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CsGold, contentColor = CsBg)
            ) {
                if (isScreening) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = CsBg, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Screening Caller…", fontWeight = FontWeight.Bold)
                } else {
                    Text("Simulate Unknown Call", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}
