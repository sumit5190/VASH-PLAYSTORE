package com.max.assistant

import androidx.compose.ui.draw.shadow

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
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
private fun ChatGlassBubble(msg: Message, goldAccent: Color) {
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

                Text(
                    text = msg.content,
                    fontSize = 13.5.sp,
                    lineHeight = 19.5.sp,
                    fontWeight = FontWeight.Normal,
                    color = bodyTextColor
                )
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
//  HISTORY / CHAT SCREEN
// ─────────────────────────────────────────────────────────────

@Composable
fun HistoryScreen(
    messages: List<Message>,
    onClearHistory: () -> Unit,
    onSendMessage: (String) -> Unit = {},
    isProcessing: Boolean = false
) {
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFD4AF37) else colors.glowColor
    val reduceMotion = Motion.isReduceMotion()
    val listState = rememberLazyListState()
    var hasInitialScrolled by remember { mutableStateOf(false) }
    val initialMessageCount = remember { messages.size }

    // Only auto-scroll smoothly when the user is already near the bottom
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 3
        }
    }

    LaunchedEffect(messages.size, isProcessing) {
        if (messages.isNotEmpty()) {
            // +1 for header item, +1 for DateDivider
            val targetIdx = (messages.size + 1 + (if (isProcessing) 1 else 0)).coerceAtLeast(0)
            if (!hasInitialScrolled) {
                listState.scrollToItem(targetIdx)
                hasInitialScrolled = true
            } else if (isNearBottom) {
                if (reduceMotion) listState.scrollToItem(targetIdx)
                else listState.animateScrollToItem(targetIdx)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // ── ALL CONTENT (HEADER + DIVIDER + MESSAGES) SCROLLS ──
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .rubberStretchScrollFeedback(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 18.dp)
        ) {
            item(key = "chat_header") {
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
                                    text = if (messages.isEmpty()) "Ready to assist" else "${messages.size} messages",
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
                                    .novaInteractiveTouch { onClearHistory() }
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

                    // Hairline gold divider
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
                    Spacer(Modifier.height(6.dp))
                }
            }

            if (messages.isEmpty() && !isProcessing) {
                item(key = "chat_empty", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 420.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ChatEmptyState(
                            goldAccent = goldAccent,
                            onQuickPrompt = onSendMessage
                        )
                    }
                }
            } else {
                item(key = "chat_date_divider", contentType = "divider") {
                    DateDivider("TODAY".localize(), goldAccent = goldAccent)
                }

                items(
                    count = messages.size,
                    key = { idx ->
                        val msg = messages[idx]
                        if (msg.id > 0L) "msg_${msg.id}" else "live_${msg.role}_${idx}_${msg.content.hashCode()}"
                    },
                    contentType = { idx -> messages[idx].role }
                ) { idx ->
                    val msg = messages[idx]
                    val isNewMessage = idx >= initialMessageCount && !reduceMotion
                    if (isNewMessage) {
                        var shown by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { shown = true }
                        AnimatedVisibility(
                            visible = shown,
                            enter = fadeIn(Motion.FadeSpec) + slideInVertically(Motion.MoveOffsetSpring) { it / 3 }
                        ) {
                            ChatGlassBubble(msg = msg, goldAccent = goldAccent)
                        }
                    } else {
                        ChatGlassBubble(msg = msg, goldAccent = goldAccent)
                    }
                }

                if (isProcessing) {
                    item(key = "chat_thinking", contentType = "thinking") {
                        ThinkingIndicatorBubble(goldAccent = goldAccent)
                    }
                }
            }
        }

        // ── FIXED CHAT INPUT BAR ──────────────────────────────
        HistoryChatInputBar(
            onSendMessage = onSendMessage,
            isProcessing = isProcessing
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isKeyboardOpen) {
                    Modifier.imePadding().padding(horizontal = 14.dp, vertical = 8.dp)
                } else {
                    Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 118.dp)
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Smoked Glass Input Capsule
        Box(
            modifier = Modifier
                .weight(1f)
                .novaSmokedGlass(radius = 26.dp, accent = goldAccent)
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
