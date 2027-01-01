package com.max.assistant

import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.launch

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.delay

// ─────────────────────────────────────────────────────────────
//  AVATAR BADGE
// ─────────────────────────────────────────────────────────────

@Composable
private fun ChatAvatar(isUser: Boolean, goldAccent: Color) {
    val colors = LocalAppColors.current
    if (!isUser) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A0B10), CircleShape)
                .border(1.dp, goldAccent.copy(alpha = 0.72f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.app_logo),
                contentDescription = "Vash AI",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(
                    Brush.linearGradient(listOf(goldAccent.copy(alpha = 0.28f), colors.inputBg)),
                    CircleShape
                )
                .border(0.8.dp, goldAccent.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Y",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textDark
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  DATE DIVIDER
// ─────────────────────────────────────────────────────────────

@Composable
private fun DateDivider(label: String, goldAccent: Color) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(0.6.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, colors.lineCol)))
        )
        Text(
            text = label,
            fontSize = 9.5.sp,
            color = goldAccent.copy(alpha = 0.85f),
            letterSpacing = 1.6.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            Modifier
                .weight(1f)
                .height(0.6.dp)
                .background(Brush.horizontalGradient(listOf(colors.lineCol, Color.Transparent)))
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  MESSAGE CARD HELPERS (155° Gradient)
// ─────────────────────────────────────────────────────────────

private fun gradientEndpoints155(size: Size): Pair<Offset, Offset> {
    // CSS 155deg: 0deg points up, clockwise. Vector dx = sin(155°), dy = -cos(155°).
    val rad = Math.toRadians(155.0)
    val dx = sin(rad).toFloat()
    val dy = (-cos(rad)).toFloat()
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val halfLen = (abs(size.width * dx) + abs(size.height * dy)) * 0.5f
    return Offset(cx - dx * halfLen, cy - dy * halfLen) to
        Offset(cx + dx * halfLen, cy + dy * halfLen)
}

// ─────────────────────────────────────────────────────────────
//  REDESIGNED CHAT MESSAGE CARD (API 26+ Friendly)
// ─────────────────────────────────────────────────────────────

@Composable
private fun ChatGlassBubble(
    msg: Message,
    goldAccent: Color,
    animateTypewriter: Boolean = false
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val isUser = msg.role == "user"
    val topStartDp = 22.dp
    val topEndDp = 22.dp
    val bottomStartDp = if (isUser) 22.dp else 7.dp
    val bottomEndDp = if (isUser) 7.dp else 22.dp
    val bubbleShape = RoundedCornerShape(
        topStart = topStartDp,
        topEnd = topEndDp,
        bottomEnd = bottomEndDp,
        bottomStart = bottomStartDp
    )

    // Light, airy real-glass look:
    // User -> champagne-gold clear frosted glass | Vash AI -> crystal pearl-white clear glass
    val accentColor = if (isUser) Color(0xFFD4AF37) else if (isDark) Color(0xFFE2E8F0) else Color(0xFF475569)
    val senderLabel = if (isUser) "You".localize() else "Vash AI".localize()
    val bodyTextColor = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0F172A)

    val shadowPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 278.dp)
                .liquidGlassElastic(
                    shape = bubbleShape,
                    intensity = LiquidGlassElasticIntensity.MEDIUM,
                    glowColor = if (isUser) Color(0xFFF3D98B) else Color.White
                )
                .shadow(
                    elevation = if (isDark) 6.dp else 3.dp,
                    shape = bubbleShape,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.28f else 0.10f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.28f else 0.10f)
                )
                .drawBehind {
                    // Crystal-clear low-opacity glass fill so background visibly shines through
                    val (start, end) = gradientEndpoints155(size)
                    val cardBrush = if (isUser) {
                        if (isDark) {
                            Brush.linearGradient(
                                0.0f to Color(0x4DF7E3A8),   // airy champagne highlight
                                0.45f to Color(0x2CD4AF37),  // sheer metallic gold tint
                                1.0f to Color(0x1EFFFFFF),   // clear glass tail
                                start = start,
                                end = end
                            )
                        } else {
                            Brush.linearGradient(
                                0.0f to Color(0x78FFFDF4),
                                0.50f to Color(0x52F6E4B0),
                                1.0f to Color(0x44FFF8E6),
                                start = start,
                                end = end
                            )
                        }
                    } else {
                        if (isDark) {
                            Brush.linearGradient(
                                0.0f to Color(0x38FFFFFF),   // pure frosted white top
                                0.50f to Color(0x1EFFFFFF),  // ultra-clear glass middle
                                1.0f to Color(0x14E2E8F0),   // faint crystal base
                                start = start,
                                end = end
                            )
                        } else {
                            Brush.linearGradient(
                                0.0f to Color(0x88FFFFFF),
                                0.50f to Color(0x58F8FAFC),
                                1.0f to Color(0x48EEF2F6),
                                start = start,
                                end = end
                            )
                        }
                    }

                    val shapePath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = 0f,
                                right = size.width,
                                bottom = size.height,
                                topLeftCornerRadius = CornerRadius(topStartDp.toPx()),
                                topRightCornerRadius = CornerRadius(topEndDp.toPx()),
                                bottomRightCornerRadius = CornerRadius(bottomEndDp.toPx()),
                                bottomLeftCornerRadius = CornerRadius(bottomStartDp.toPx())
                            )
                        )
                    }
                    drawPath(path = shapePath, brush = cardBrush)
                }
                .drawWithContent {
                    val shapePath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = 0f,
                                right = size.width,
                                bottom = size.height,
                                topLeftCornerRadius = CornerRadius(topStartDp.toPx()),
                                topRightCornerRadius = CornerRadius(topEndDp.toPx()),
                                bottomRightCornerRadius = CornerRadius(bottomEndDp.toPx()),
                                bottomLeftCornerRadius = CornerRadius(bottomStartDp.toPx())
                            )
                        )
                    }

                    clipPath(shapePath) {
                        // Curved top glass sheen / glare — key cue for real Liquid Glass
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.White.copy(alpha = if (isDark) 0.30f else 0.65f),
                                0.38f to Color.White.copy(alpha = if (isDark) 0.08f else 0.18f),
                                0.48f to Color.Transparent,
                                1.0f to Color.Transparent
                            )
                        )
                        // Diagonal refractive light streak across the glass pane
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = if (isDark) 0.12f else 0.32f),
                                    Color.Transparent
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width * 0.75f, size.height)
                            )
                        )
                        // Crisp bottom inner rim reflection
                        drawRect(
                            brush = Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    (if (isUser) Color(0xFFF3D98B) else Color.White).copy(alpha = if (isDark) 0.24f else 0.45f),
                                    Color.Transparent
                                )
                            ),
                            topLeft = Offset(0f, size.height - 1.2.dp.toPx()),
                            size = Size(size.width, 1.2.dp.toPx())
                        )
                    }

                    this@drawWithContent.drawContent()
                }
                // Crisp luminous glass edge border (bright top-left, delicate tinted sides)
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        0.0f to Color.White.copy(alpha = if (isDark) 0.72f else 0.96f),
                        0.38f to (if (isUser) Color(0xFFF0D483) else Color.White).copy(alpha = if (isDark) 0.42f else 0.70f),
                        0.72f to accentColor.copy(alpha = if (isDark) 0.18f else 0.26f),
                        1.0f to Color.White.copy(alpha = if (isDark) 0.48f else 0.80f)
                    ),
                    shape = bubbleShape
                )
                .padding(start = 15.dp, end = 15.dp, top = 10.dp, bottom = 11.dp)
        ) {
            Column {
                Text(
                    text = senderLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isUser) {
                        if (isDark) Color(0xFFF5DF9A) else Color(0xFF9A7200)
                    } else {
                        if (isDark) Color.White.copy(alpha = 0.78f) else Color(0xFF475569)
                    },
                    letterSpacing = 0.5.sp,
                    maxLines = 1
                )

                Spacer(Modifier.height(3.dp))

                val displayedText = if (animateTypewriter && !isUser && msg.content.length > 1) {
                    var visibleChars by remember(msg.id, msg.content) { mutableIntStateOf(0) }
                    LaunchedEffect(msg.id, msg.content) {
                        val total = msg.content.length
                        // Smooth reveal capped so even long replies finish crisply (~0.35s - 0.85s)
                        val step = (total / 26).coerceIn(2, 16)
                        while (visibleChars < total) {
                            visibleChars = (visibleChars + step).coerceAtMost(total)
                            kotlinx.coroutines.delay(18L)
                        }
                    }
                    msg.content.substring(0, visibleChars.coerceIn(0, msg.content.length))
                } else {
                    msg.content
                }

                Text(
                    text = displayedText,
                    fontSize = 13.5.sp,
                    lineHeight = 19.5.sp,
                    fontWeight = FontWeight.Normal,
                    color = bodyTextColor
                )

                if (!isUser && msg.content.isNotBlank()) {
                    var showReportDialog by remember(msg.id) { mutableStateOf(false) }
                    var selectedReason by remember(msg.id) { mutableStateOf("Inappropriate or offensive") }
                    var reportSubmitting by remember(msg.id) { mutableStateOf(false) }
                    val reportScope = rememberCoroutineScope()
                    val reportContext = androidx.compose.ui.platform.LocalContext.current

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Report response",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFFF3C64F) else Color(0xFF9A7200),
                        modifier = Modifier
                            .clickable { showReportDialog = true }
                            .padding(vertical = 2.dp)
                    )

                    if (showReportDialog) {
                        val reasons = listOf(
                            "Inappropriate or offensive",
                            "Harmful or unsafe advice",
                            "Incorrect or misleading",
                            "Privacy concern"
                        )
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { if (!reportSubmitting) showReportDialog = false },
                            containerColor = Color(0xFF121826),
                            title = {
                                Text(
                                    text = "Report AI Response",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF8FAFC)
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Help us keep Vash AI safe. Choose a reason:",
                                        fontSize = 13.sp,
                                        color = Color(0xFFCBD5E1)
                                    )
                                    reasons.forEach { reason ->
                                        val isSelected = selectedReason == reason
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isSelected) Color(0x33F3C64F) else Color(0x14FFFFFF)
                                                )
                                                .clickable { selectedReason = reason }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = reason,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = Color(0xFFF8FAFC)
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(
                                    enabled = !reportSubmitting,
                                    onClick = {
                                        reportSubmitting = true
                                        reportScope.launch {
                                            val (ok, resultMsg) = AuthManager.reportAiResponse(
                                                context = reportContext,
                                                aiMessage = msg.content,
                                                reason = selectedReason
                                            )
                                            reportSubmitting = false
                                            showReportDialog = false
                                            android.widget.Toast.makeText(
                                                reportContext,
                                                resultMsg.ifBlank { if (ok) "Report submitted." else "Could not submit report." },
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                ) {
                                    Text(
                                        text = if (reportSubmitting) "Submitting..." else "Submit Report",
                                        color = Color(0xFFF3C64F),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { if (!reportSubmitting) showReportDialog = false }) {
                                    Text("Cancel", color = Color(0xFFCBD5E1))
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  THINKING INDICATOR BUBBLE
// ─────────────────────────────────────────────────────────────

@Composable
private fun ThinkingIndicatorBubble(goldAccent: Color) {
    val colors = LocalAppColors.current
    val inf = rememberInfiniteTransition(label = "chat_typing")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "tp"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        ChatAvatar(isUser = false, goldAccent = goldAccent)
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .liquidGlassElastic(
                    shape = RoundedCornerShape(18.dp),
                    intensity = LiquidGlassElasticIntensity.MEDIUM,
                    glowColor = goldAccent
                )
                .novaSmokedGlass(radius = 18.dp, accent = goldAccent)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            for (i in 0 until 3) {
                val a = (0.35f + 0.65f * ((kotlin.math.sin(phase + i * 1.1f) + 1f) * 0.5f))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(goldAccent.copy(alpha = a), CircleShape)
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Thinking...",
                fontSize = 11.5.sp,
                color = colors.textMuted,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  EMPTY STATE (Luxury Vash Orb + Quick Prompt Pills)
// ─────────────────────────────────────────────────────────────

@Composable
private fun ChatEmptyState(
    goldAccent: Color,
    onQuickPrompt: (String) -> Unit
) {
    val colors = LocalAppColors.current
    val inf = rememberInfiniteTransition(label = "empty_pulse")
    val pulse by inf.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(2400, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "ep"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size((116 * pulse).dp)
                        .background(
                            Brush.radialGradient(
                                0f to goldAccent.copy(alpha = 0.24f),
                                0.65f to goldAccent.copy(alpha = 0.06f),
                                1f to Color.Transparent
                            ),
                            CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0B10), CircleShape)
                        .border(1.3.dp, goldAccent.copy(alpha = 0.72f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Vash AI",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            Text(
                text = "Vash AI Chat".localize(),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textDark,
                letterSpacing = (-0.4).sp
            )
            Text(
                text = "Ask anything, run device commands, or pick a quick prompt below.".localize(),
                fontSize = 12.5.sp,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            Spacer(Modifier.height(8.dp))

            val quickPrompts = listOf(
                "Turn on the flashlight",
                "What's my battery status?",
                "Summarize today's highlights"
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                quickPrompts.forEach { prompt ->
                    Row(
                        modifier = Modifier
                            .novaInteractiveTouch { onQuickPrompt(prompt) }
                            .novaSmokedGlass(radius = 20.dp, accent = goldAccent)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = goldAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = prompt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textDark
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  DATE-WISE GROUPING HELPERS & LIQUID GLASS DATE CARD
// ─────────────────────────────────────────────────────────────

private data class ChatDayGroup(
    val dateKey: String,
    val dayNumber: String,
    val monthShort: String,
    val title: String,
    val lastTimeLabel: String,
    val lastPreview: String,
    val lastRole: String,
    val messages: List<Message>
)

private fun formatDateKey(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestamp))

private fun groupMessagesByDate(messages: List<Message>): List<ChatDayGroup> {
    if (messages.isEmpty()) return emptyList()
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val dayFmt = SimpleDateFormat("dd", Locale.US)
    val monthFmt = SimpleDateFormat("MMM", Locale.US)
    val fullFmt = SimpleDateFormat("d MMM yyyy", Locale.US)
    val timeFmt = SimpleDateFormat("hh:mm a", Locale.US)

    val cal = Calendar.getInstance()
    val todayKey = keyFmt.format(cal.time)
    cal.add(Calendar.DAY_OF_YEAR, -1)
    val yesterdayKey = keyFmt.format(cal.time)

    return messages
        .groupBy { keyFmt.format(Date(if (it.timestamp > 0L) it.timestamp else System.currentTimeMillis())) }
        .entries
        .sortedByDescending { it.key }
        .map { (dateKey, dayMsgs) ->
            val sortedMsgs = dayMsgs.sortedBy { it.timestamp }
            val refTs = sortedMsgs.last().timestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
            val refDate = Date(refTs)
            val title = when (dateKey) {
                todayKey -> "Today"
                yesterdayKey -> "Yesterday"
                else -> fullFmt.format(refDate)
            }
            val last = sortedMsgs.last()
            val previewText = last.content.replace("\n", " ").trim().ifBlank { "Conversation" }
            ChatDayGroup(
                dateKey = dateKey,
                dayNumber = dayFmt.format(refDate),
                monthShort = monthFmt.format(refDate).uppercase(Locale.US),
                title = title,
                lastTimeLabel = timeFmt.format(refDate),
                lastPreview = previewText,
                lastRole = last.role,
                messages = sortedMsgs
            )
        }
}

@Composable
private fun DateGroupGlassCard(
    group: ChatDayGroup,
    goldAccent: Color,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val cardShape = RoundedCornerShape(20.dp)
    val titleColor = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0F172A)
    val prefix = if (group.lastRole == "user") "You: " else "Vash: "

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = cardShape,
                intensity = LiquidGlassElasticIntensity.MEDIUM,
                glowColor = goldAccent
            )
            .shadow(
                elevation = if (isDark) 5.dp else 2.dp,
                shape = cardShape,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.24f else 0.08f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.24f else 0.08f)
            )
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    if (isDark) {
                        listOf(Color(0x30FFFFFF), Color(0x18FFFFFF), Color(0x14D4AF37))
                    } else {
                        listOf(Color(0x88FFFFFF), Color(0x55F8FAFC), Color(0x38F6E4B0))
                    }
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.65f else 0.95f),
                        goldAccent.copy(alpha = if (isDark) 0.36f else 0.45f),
                        Color.White.copy(alpha = if (isDark) 0.30f else 0.70f)
                    )
                ),
                shape = cardShape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Date pill badge
        Column(
            modifier = Modifier
                .size(width = 48.dp, height = 50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            goldAccent.copy(alpha = if (isDark) 0.28f else 0.22f),
                            goldAccent.copy(alpha = if (isDark) 0.08f else 0.08f)
                        )
                    )
                )
                .border(
                    width = 0.8.dp,
                    color = goldAccent.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp)
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = group.dayNumber,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isDark) Color(0xFFF7E3A8) else Color(0xFF8A6500),
                lineHeight = 18.sp
            )
            Text(
                text = group.monthShort,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White.copy(alpha = 0.78f) else Color(0xFF64748B),
                letterSpacing = 0.9.sp
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = group.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(goldAccent.copy(alpha = 0.16f))
                        .border(0.6.dp, goldAccent.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${group.messages.size} msgs",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFFF5DF9A) else Color(0xFF8A6500)
                    )
                }
            }
            Text(
                text = "$prefix${group.lastPreview}",
                fontSize = 12.sp,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = group.lastTimeLabel,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textMuted
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open day chat",
                tint = goldAccent.copy(alpha = 0.9f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  HISTORY / CHAT SCREEN
// ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    messages: List<Message>,
    onClearHistory: () -> Unit,
    onDeleteMessages: (List<Message>) -> Unit = {},
    onSendMessage: (String) -> Unit = {},
    isProcessing: Boolean = false
) {
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFD4AF37) else colors.glowColor
    val reduceMotion = Motion.isReduceMotion()
    val haptic = LocalHapticFeedback.current
    val todayKey = remember { formatDateKey(System.currentTimeMillis()) }
    val deleteScope = rememberCoroutineScope()

    val dayGroups by remember(messages) {
        derivedStateOf { groupMessagesByDate(messages.toList()) }
    }
    var selectedDateKey by remember { mutableStateOf<String?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedMsgKeys by remember { mutableStateOf(setOf<String>()) }
    // Running liquid-drop delete, row positions and bin position (root coordinates)
    var deleteRun by remember { mutableStateOf<DeleteRun?>(null) }
    val rowBounds = remember { mutableMapOf<String, Rect>() }
    var screenOrigin by remember { mutableStateOf(Offset.Zero) }
    var binCenter by remember { mutableStateOf(Offset.Zero) }
    // Tracks pending DB commit so leaving the screen mid-animation still completes deletion
    val pendingDeleteBatch = remember { mutableStateListOf<Message>() }
    val latestOnDelete by rememberUpdatedState(onDeleteMessages)
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (pendingDeleteBatch.isNotEmpty()) {
                val batch = pendingDeleteBatch.toList()
                pendingDeleteBatch.clear()
                latestOnDelete(batch)
            }
        }
    }

    fun messageStableKey(msg: Message, idx: Int): String =
        if (msg.id > 0L) "msg_${msg.id}" else "live_${msg.role}_${idx}_${msg.content.hashCode()}"

    // Exit selection mode when switching dates
    LaunchedEffect(selectedDateKey) {
        isSelectionMode = false
        selectedMsgKeys = emptySet()
    }

    // If selected date disappears (e.g., after Clear), go back to date list
    LaunchedEffect(dayGroups) {
        if (selectedDateKey != null && dayGroups.none { it.dateKey == selectedDateKey } && !(selectedDateKey == todayKey && isProcessing)) {
            selectedDateKey = null
        }
    }

    // Back button exits selection mode first, then returns from day chat to date list
    BackHandler(enabled = selectedDateKey != null || isSelectionMode) {
        if (isSelectionMode) {
            isSelectionMode = false
            selectedMsgKeys = emptySet()
        } else {
            selectedDateKey = null
        }
    }

    val handleSend: (String) -> Unit = { text ->
        isSelectionMode = false
        selectedMsgKeys = emptySet()
        selectedDateKey = todayKey
        onSendMessage(text)
    }

    val crimson = Color(0xFFEF4444)

    if (showClearAllConfirm) {
        LiquidGlassDialog(
            title = "Clear All Chats?",
            icon = Icons.Outlined.DeleteOutline,
            accentColor = crimson,
            message = "Kya aap saari dates ki chat history permanently delete karna chahte ho?",
            confirmText = "Delete All",
            cancelText = "Cancel",
            confirmGradient = listOf(Color(0xFFF87171), Color(0xFFDC2626), Color(0xFF991B1B)),
            confirmTextColor = Color.White,
            onConfirm = {
                showClearAllConfirm = false
                onClearHistory()
            },
            onDismiss = { showClearAllConfirm = false }
        )
    }

    if (showDeleteSelectedConfirm) {
        val activeGroup = dayGroups.find { it.dateKey == selectedDateKey }
        val activeMsgs = activeGroup?.messages ?: emptyList()
        val toDelete = activeMsgs.filterIndexed { idx, msg -> messageStableKey(msg, idx) in selectedMsgKeys }
        val count = toDelete.size
        LiquidGlassDialog(
            title = if (count == 1) "Delete Message?" else "Delete $count Messages?",
            icon = Icons.Outlined.DeleteOutline,
            accentColor = goldAccent,
            message = "Selected chat messages permanently delete ho jayenge.",
            confirmText = "Delete",
            cancelText = "Cancel",
            confirmGradient = listOf(Color(0xFFFFE9A6), Color(0xFFF3C64F), Color(0xFFDCA830)),
            confirmTextColor = Color(0xFF1A1303),
            onConfirm = {
                showDeleteSelectedConfirm = false
                // One light haptic on delete confirmation
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val activeGroupLocal = dayGroups.find { it.dateKey == selectedDateKey }
                val activeMsgsLocal = activeGroupLocal?.messages ?: emptyList()
                val orderedKeysToDelete = activeMsgsLocal.mapIndexedNotNull { idx, msg ->
                    val k = messageStableKey(msg, idx)
                    if (k in selectedMsgKeys) k else null
                }
                isSelectionMode = false
                selectedMsgKeys = emptySet()
                if (toDelete.isNotEmpty()) {
                    if (reduceMotion) {
                        onDeleteMessages(toDelete)
                    } else {
                        val run = DeleteRun.create(orderedKeysToDelete, rowBounds)
                        deleteRun = run
                        pendingDeleteBatch.addAll(toDelete)
                        deleteScope.launch {
                            val start = withFrameNanos { it }
                            var landed = 0
                            while (run.clock < run.total) {
                                withFrameNanos { run.clock = (it - start) / 1_000_000f }
                                val now = run.flights.values.count {
                                    it.from != null && run.clock - it.delay >= IMPACT
                                }
                                if (now > landed) {
                                    landed = now
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            val committed = toDelete.filter { it in pendingDeleteBatch }
                            pendingDeleteBatch.removeAll(toDelete.toSet())
                            if (committed.isNotEmpty()) {
                                latestOnDelete(committed)
                            }
                            // Keep rows hidden until the new list arrives
                            delay(350)
                            deleteRun = null
                        }
                    }
                }
            },
            onDismiss = { showDeleteSelectedConfirm = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { screenOrigin = it.positionInRoot() }
    ) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        AnimatedContent(
            targetState = selectedDateKey,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (targetState != null) {
                    // Forward: entering day detail from right
                    (slideInHorizontally(Motion.MoveOffsetSpring) { it / 3 } + fadeIn(Motion.FadeSpec)) togetherWith
                        (slideOutHorizontally(Motion.MoveOffsetSpring) { -it / 5 } + fadeOut(Motion.FadeSpec))
                } else {
                    // Back: returning to date list from left
                    (slideInHorizontally(Motion.MoveOffsetSpring) { -it / 5 } + fadeIn(Motion.FadeSpec)) togetherWith
                        (slideOutHorizontally(Motion.MoveOffsetSpring) { it / 3 } + fadeOut(Motion.FadeSpec))
                }
            },
            label = "chat_date_nav"
        ) { activeDateKey ->
            if (activeDateKey == null) {
                // ── DATE LIST VIEW ────────────────────────────────────
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .rubberStretchScrollFeedback(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 18.dp)
                ) {
                    item(key = "chat_dates_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0A0B10), CircleShape)
                                            .border(1.1.dp, goldAccent.copy(alpha = 0.7f), CircleShape)
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.app_logo),
                                            contentDescription = "Vash AI",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "Vash Chat".localize(),
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textDark,
                                            letterSpacing = (-0.3).sp
                                        )
                                        Text(
                                            text = if (messages.isEmpty()) "Ready to assist"
                                            else "${dayGroups.size} ${if (dayGroups.size == 1) "day" else "days"} • ${messages.size} messages",
                                            fontSize = 11.sp,
                                            color = colors.textMuted,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = messages.isNotEmpty(),
                                    enter = fadeIn(tween(260)) + scaleIn(tween(260)),
                                    exit = fadeOut(tween(180)) + scaleOut(tween(180))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .novaInteractiveTouch { showClearAllConfirm = true }
                                            .novaSmokedGlass(radius = 14.dp, accent = goldAccent)
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Clear",
                                            tint = Color(0xFFF87171),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Clear".localize(),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textDark
                                        )
                                    }
                                }
                            }

                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(0.6.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color.Transparent, goldAccent.copy(alpha = 0.35f), Color.Transparent)
                                        )
                                    )
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                    }

                    if (dayGroups.isEmpty() && !isProcessing) {
                        item(key = "chat_empty", contentType = "empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 420.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ChatEmptyState(
                                    goldAccent = goldAccent,
                                    onQuickPrompt = handleSend
                                )
                            }
                        }
                    } else {
                        item(key = "chat_dates_label", contentType = "label") {
                            Text(
                                text = "CHAT HISTORY BY DATE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = goldAccent.copy(alpha = 0.85f),
                                letterSpacing = 1.4.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                        }

                        items(
                            items = dayGroups,
                            key = { "day_${it.dateKey}" },
                            contentType = { "day_card" }
                        ) { group ->
                            Box(modifier = Modifier.animateItem()) {
                                DateGroupGlassCard(
                                    group = group,
                                    goldAccent = goldAccent,
                                    onClick = { selectedDateKey = group.dateKey }
                                )
                            }
                        }
                    }
                }
            } else {
                // ── SELECTED DAY CHAT DETAIL VIEW ─────────────────────
                val group = dayGroups.find { it.dateKey == activeDateKey }
                val dayMessages = group?.messages ?: emptyList()
                val dayTitle = group?.title ?: if (activeDateKey == todayKey) "Today" else activeDateKey
                val showThinkingHere = isProcessing && activeDateKey == todayKey

                val listState = rememberLazyListState()
                var hasInitialScrolled by remember(activeDateKey) { mutableStateOf(false) }
                val initialCount = remember(activeDateKey) { dayMessages.size }

                val isNearBottom by remember {
                    derivedStateOf {
                        val info = listState.layoutInfo
                        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                        info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 3
                    }
                }

                LaunchedEffect(activeDateKey, dayMessages.size, showThinkingHere) {
                    if (dayMessages.isNotEmpty()) {
                        val targetIdx = (dayMessages.size + 1 + (if (showThinkingHere) 1 else 0)).coerceAtLeast(0)
                        if (!hasInitialScrolled) {
                            listState.scrollToItem(targetIdx)
                            hasInitialScrolled = true
                        } else if (isNearBottom) {
                            if (reduceMotion) listState.scrollToItem(targetIdx)
                            else listState.animateScrollToItem(targetIdx)
                        }
                    }
                }

                // ── FIXED TOP BAR (stays pinned while scrolling!) ──────
                Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp)
                    ) {
                        if (isSelectionMode) {
                            val allKeys = dayMessages.mapIndexed { idx, msg -> messageStableKey(msg, idx) }.toSet()
                            val allSelected = allKeys.isNotEmpty() && selectedMsgKeys.size >= allKeys.size
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .novaInteractiveTouch {
                                            isSelectionMode = false
                                            selectedMsgKeys = emptySet()
                                        }
                                        .novaSmokedGlass(radius = 19.dp, accent = goldAccent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Cancel selection",
                                        tint = colors.textDark,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = "${selectedMsgKeys.size} selected",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textDark,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .novaInteractiveTouch {
                                            selectedMsgKeys = if (allSelected) emptySet() else allKeys
                                        }
                                        .novaSmokedGlass(radius = 14.dp, accent = goldAccent)
                                        .padding(horizontal = 11.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = if (allSelected) "None" else "All",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = goldAccent
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .novaInteractiveTouch { selectedDateKey = null }
                                        .novaSmokedGlass(radius = 19.dp, accent = goldAccent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to dates",
                                        tint = colors.textDark,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dayTitle,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textDark,
                                        letterSpacing = (-0.3).sp
                                    )
                                    Text(
                                        text = "${dayMessages.size} ${if (dayMessages.size == 1) "message" else "messages"} • Hold to select",
                                        fontSize = 11.sp,
                                        color = colors.textMuted,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(0.6.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, goldAccent.copy(alpha = 0.35f), Color.Transparent)
                                    )
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .rubberStretchScrollFeedback(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(
                            start = 14.dp, end = 14.dp, top = 6.dp,
                            bottom = if (isSelectionMode) 118.dp else 18.dp
                        )
                    ) {
                        item(key = "day_divider_${activeDateKey}", contentType = "divider") {
                            DateDivider(dayTitle.uppercase(Locale.US), goldAccent = goldAccent)
                        }

                    items(
                        count = dayMessages.size,
                        key = { idx -> messageStableKey(dayMessages[idx], idx) },
                        contentType = { idx -> dayMessages[idx].role }
                    ) { idx ->
                        val msg = dayMessages[idx]
                        val msgKey = messageStableKey(msg, idx)
                        val isSelected = msgKey in selectedMsgKeys
                        val isNewMessage = idx >= initialCount && !reduceMotion

                        val rowContent: @Composable () -> Unit = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        val s = if (isSelectionMode && isSelected) 0.985f else 1f
                                        scaleX = s
                                        scaleY = s
                                    }
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            if (isSelectionMode) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                selectedMsgKeys = if (isSelected) {
                                                    selectedMsgKeys - msgKey
                                                } else {
                                                    selectedMsgKeys + msgKey
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (!isSelectionMode) {
                                                isSelectionMode = true
                                                selectedMsgKeys = setOf(msgKey)
                                            } else {
                                                selectedMsgKeys = if (isSelected) {
                                                    selectedMsgKeys - msgKey
                                                } else {
                                                    selectedMsgKeys + msgKey
                                                }
                                            }
                                        }
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AnimatedVisibility(
                                    visible = isSelectionMode,
                                    enter = fadeIn(tween(180)) + expandHorizontally(),
                                    exit = fadeOut(tween(140)) + shrinkHorizontally()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 8.dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) goldAccent else Color.White.copy(alpha = 0.14f),
                                                CircleShape
                                            )
                                            .border(
                                                width = 1.2.dp,
                                                color = if (isSelected) goldAccent else Color.White.copy(alpha = 0.55f),
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Selected",
                                                tint = Color(0xFF0A0B10),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    ChatGlassBubble(
                                        msg = msg,
                                        goldAccent = goldAccent,
                                        animateTypewriter = isNewMessage && msg.role != "user"
                                    )
                                }
                            }
                        }

                        val run = deleteRun
                        val flight = run?.flights?.get(msgKey)
                        val isUserMsg = msg.role == "user"
                        var shown by remember { mutableStateOf(!isNewMessage) }

                        LaunchedEffect(isNewMessage) {
                            if (isNewMessage) shown = true
                        }
                        DisposableEffect(msgKey) {
                            onDispose { rowBounds.remove(msgKey) }
                        }

                        Box(
                            modifier = Modifier
                                .animateItem(
                                    placementSpec = if (run != null) null else spring<IntOffset>(stiffness = 400f)
                                )
                                .onGloballyPositioned {
                                    if (flight == null) {
                                        rowBounds[msgKey] = Rect(it.positionInRoot(), it.size.toSize())
                                    }
                                }
                                // Collapse the row's space after its drop has left
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    val collapse = if (run != null && flight != null) {
                                        dropEase((run.clock - flight.delay - 420f) / 320f)
                                    } else 0f
                                    layout(placeable.width, (placeable.height * (1f - collapse)).roundToInt()) {
                                        placeable.place(0, 0)
                                    }
                                }
                        ) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = shown,
                                enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInVertically(Motion.MoveOffsetSpring) { it / 2 } +
                                    slideInHorizontally(Motion.MoveOffsetSpring) {
                                        if (isUserMsg) it / 5 else -it / 5
                                    } +
                                    scaleIn(
                                        initialScale = 0.92f,
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)
                                    )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            if (run != null && flight != null) {
                                                val t = dropEase((run.clock - flight.delay) / MORPH_END)
                                                if (flight.from != null) {
                                                    val drop = 46.dp.toPx()
                                                    scaleX = 1f + (drop / size.width.coerceAtLeast(1f) - 1f) * t
                                                    scaleY = 1f + (drop / size.height.coerceAtLeast(1f) - 1f) * t
                                                }
                                                alpha = (1f - t / 0.6f).coerceIn(0f, 1f)
                                            }
                                        }
                                ) {
                                    rowContent()
                                }
                            }
                        }
                    }

                    item(key = "chat_thinking_slot", contentType = "thinking") {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showThinkingHere,
                            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                                slideInVertically(Motion.MoveOffsetSpring) { it / 2 } +
                                scaleIn(
                                    initialScale = 0.90f,
                                    animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f)
                                ),
                            exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                        ) {
                            ThinkingIndicatorBubble(goldAccent = goldAccent)
                        }
                    }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSelectionMode || deleteRun != null,
                        enter = slideInVertically(spring(dampingRatio = 0.65f, stiffness = 380f)) { it * 2 } + fadeIn(),
                        exit = slideOutVertically(tween(280)) { it * 2 } + fadeOut(tween(280)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    ) {
                        LiquidTrashButton(
                            run = deleteRun,
                            selectedCount = selectedMsgKeys.size,
                            onClick = { showDeleteSelectedConfirm = true },
                            modifier = Modifier.onGloballyPositioned {
                                if (deleteRun == null) {
                                    binCenter = it.positionInRoot() +
                                        Offset(it.size.width / 2f, it.size.height / 2f)
                                }
                            }
                        )
                    }
                    }
                }
            }
        }

        // ── FIXED CHAT INPUT BAR ──────────────────────────────
        HistoryChatInputBar(
            onSendMessage = handleSend,
            isProcessing = isProcessing
        )
    }
    LiquidDeleteOverlay(
        run = deleteRun,
        origin = { screenOrigin },
        bin = { binCenter },
        modifier = Modifier.matchParentSize()
    )
    }
}

// ─────────────────────────────────────────────────────────────
//  CHAT INPUT BAR (Smoked Glass Pill + Gold Send Core)
// ─────────────────────────────────────────────────────────────

@Composable
fun HistoryChatInputBar(
    onSendMessage: (String) -> Unit,
    isProcessing: Boolean
) {
    var inputText by remember { mutableStateOf("") }
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFD4AF37) else colors.glowColor
    val canSend = inputText.isNotBlank() && !isProcessing

    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val isDark = colors.isDark
    val capsuleShape = RoundedCornerShape(28.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isKeyboardOpen) {
                    Modifier.imePadding().padding(horizontal = 14.dp, vertical = 10.dp)
                } else {
                    Modifier
                        .navigationBarsPadding()
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 102.dp)
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Real Liquid Glass Input Capsule
        Box(
            modifier = Modifier
                .weight(1f)
                .liquidGlassElastic(
                    shape = capsuleShape,
                    intensity = LiquidGlassElasticIntensity.SMALL,
                    glowColor = goldAccent
                )
                .shadow(
                    elevation = if (isDark) 8.dp else 4.dp,
                    shape = capsuleShape,
                    ambientColor = goldAccent.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f)
                )
                .clip(capsuleShape)
                .background(
                    Brush.linearGradient(
                        if (isDark) {
                            listOf(
                                Color(0x3DFFFFFF),  // crisp frosted top glass
                                Color(0x1EFFFFFF),  // clear translucent mid
                                Color(0x28D4AF37)   // soft warm champagne tint
                            )
                        } else {
                            listOf(
                                Color(0xC8FFFFFF),
                                Color(0x88F8FAFC),
                                Color(0x66F6E4B0)
                            )
                        }
                    ),
                    capsuleShape
                )
                .drawWithContent {
                    // Top curved glass sheen reflection
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = if (isDark) 0.34f else 0.70f),
                            0.42f to Color.White.copy(alpha = if (isDark) 0.08f else 0.18f),
                            0.50f to Color.Transparent,
                            1.0f to Color.Transparent
                        )
                    )
                    // Bottom subtle gold inner rim
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                goldAccent.copy(alpha = if (isDark) 0.30f else 0.40f),
                                Color.Transparent
                            )
                        ),
                        topLeft = Offset(0f, size.height - 1.2.dp.toPx()),
                        size = Size(size.width, 1.2.dp.toPx())
                    )
                    this@drawWithContent.drawContent()
                }
                .border(
                    width = 1.1.dp,
                    brush = Brush.linearGradient(
                        0.0f to Color.White.copy(alpha = if (isDark) 0.78f else 0.96f),
                        0.45f to Color(0xFFF3D98B).copy(alpha = if (isDark) 0.52f else 0.65f),
                        1.0f to Color.White.copy(alpha = if (isDark) 0.32f else 0.75f)
                    ),
                    shape = capsuleShape
                )
                .padding(horizontal = 12.dp, vertical = 11.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(goldAccent.copy(alpha = 0.16f), CircleShape)
                        .border(0.6.dp, goldAccent.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = goldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }

                BasicTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    textStyle = TextStyle(
                        color = colors.textDark,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(goldAccent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Send,
                        capitalization = KeyboardCapitalization.Sentences
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend) {
                                val msg = inputText
                                inputText = ""
                                onSendMessage(msg)
                            }
                        }
                    ),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = "Ask Vash anything...",
                                    color = colors.textMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }
        }

        // Send Button
        Box(
            modifier = Modifier
                .size(46.dp)
                .liquidGlassElastic(
                    shape = CircleShape,
                    intensity = LiquidGlassElasticIntensity.SMALL,
                    glowColor = goldAccent
                )
                .clip(CircleShape)
                .background(
                    if (canSend) {
                        Brush.linearGradient(listOf(goldAccent, Color(0xFFD4AF37)))
                    } else {
                        Brush.linearGradient(listOf(colors.inputBg, colors.cardBg))
                    },
                    CircleShape
                )
                .border(
                    0.9.dp,
                    if (canSend) Color.White.copy(alpha = 0.7f) else colors.lineCol,
                    CircleShape
                )
                .clickable(
                    enabled = canSend,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (canSend) {
                        val msg = inputText
                        inputText = ""
                        onSendMessage(msg)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (isProcessing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = goldAccent,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (canSend) colors.onAccent else colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}