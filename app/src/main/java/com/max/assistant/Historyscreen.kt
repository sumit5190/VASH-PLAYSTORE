package com.max.assistant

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
    val isUser = msg.role == "user"
    val topStartDp = 18.dp
    val topEndDp = 18.dp
    val bottomStartDp = if (isUser) 18.dp else 5.dp
    val bottomEndDp = if (isUser) 5.dp else 18.dp

    val accentColor = if (isUser) Color(0xFFFFD873) else Color(0xFFE6BD5C)
    val senderLabel = if (isUser) "You".localize() else "Vash AI".localize()

    val shadowPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    }
    val glowPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 268.dp)
                .drawBehind {
                    val radii = floatArrayOf(
                        topStartDp.toPx(), topStartDp.toPx(),
                        topEndDp.toPx(), topEndDp.toPx(),
                        bottomEndDp.toPx(), bottomEndDp.toPx(),
                        bottomStartDp.toPx(), bottomStartDp.toPx()
                    )

                    // Subtle depth shadow (API 26+)
                    drawIntoCanvas { canvas ->
                        val nativeCanvas = canvas.nativeCanvas
                        val dropPath = android.graphics.Path().apply {
                            addRoundRect(
                                android.graphics.RectF(
                                    0f,
                                    6.dp.toPx(),
                                    size.width,
                                    size.height + 6.dp.toPx()
                                ),
                                radii,
                                android.graphics.Path.Direction.CW
                            )
                        }
                        shadowPaint.color = Color.Black.copy(alpha = 0.45f).toArgb()
                        shadowPaint.maskFilter = android.graphics.BlurMaskFilter(
                            14.dp.toPx(),
                            android.graphics.BlurMaskFilter.Blur.NORMAL
                        )
                        nativeCanvas.drawPath(dropPath, shadowPaint)
                        shadowPaint.maskFilter = null

                        // Soft outer gold glow for user card
                        if (isUser) {
                            val glowPath = android.graphics.Path().apply {
                                addRoundRect(
                                    android.graphics.RectF(0f, 0f, size.width, size.height),
                                    radii,
                                    android.graphics.Path.Direction.CW
                                )
                            }
                            glowPaint.color = Color(0xFFE6B43C).copy(alpha = 0.14f).toArgb()
                            glowPaint.maskFilter = android.graphics.BlurMaskFilter(
                                12.dp.toPx(),
                                android.graphics.BlurMaskFilter.Blur.NORMAL
                            )
                            nativeCanvas.drawPath(glowPath, glowPaint)
                            glowPaint.maskFilter = null
                        }
                    }

                    // 155-degree card fill gradient (borderless premium surface)
                    val (start, end) = gradientEndpoints155(size)
                    val cardBrush = if (isUser) {
                        Brush.linearGradient(
                            0.0f to Color(0xFF4A3A10),
                            0.55f to Color(0xFF2A2108),
                            1.0f to Color(0xFF1D1706),
                            start = start,
                            end = end
                        )
                    } else {
                        Brush.linearGradient(
                            0.0f to Color(0xFF1D1D24),
                            0.60f to Color(0xFF101015),
                            1.0f to Color(0xFF0B0B0F),
                            start = start,
                            end = end
                        )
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
                        // Soft inner shade at the bottom: black 26%
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.65f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.26f)
                            )
                        )
                    }

                    this@drawWithContent.drawContent()
                }
                .padding(start = 13.dp, end = 13.dp, top = 8.dp, bottom = 9.dp)
        ) {
            Column {
                Text(
                    text = senderLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor.copy(alpha = 0.85f),
                    maxLines = 1
                )

                Spacer(Modifier.height(2.dp))

                Text(
                    text = msg.content,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = Color(0xFFF7F3EA)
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
    val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
    val listState = rememberLazyListState()
    var hasInitialScrolled by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size, isProcessing) {
        if (messages.isNotEmpty()) {
            // +1 for header item, +1 for DateDivider
            val targetIdx = (messages.size + 1 + (if (isProcessing) 1 else 0)).coerceAtLeast(0)
            if (!hasInitialScrolled) {
                listState.scrollToItem(targetIdx)
                hasInitialScrolled = true
            } else {
                listState.animateScrollToItem(targetIdx)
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
                .fillMaxWidth(),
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
                item(key = "chat_empty") {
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
                item(key = "chat_date_divider") {
                    DateDivider("TODAY".localize(), goldAccent = goldAccent)
                }

                items(
                    items = messages,
                    key = { msg -> if (msg.id > 0L) "msg_${msg.id}" else "live_${msg.role}_${msg.id}_${msg.content.hashCode()}" }
                ) { msg ->
                    ChatGlassBubble(msg = msg, goldAccent = goldAccent)
                }

                if (isProcessing) {
                    item(key = "chat_thinking") {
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
    val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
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
