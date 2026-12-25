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
import androidx.compose.ui.layout.ContentScale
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
//  LUXURY GLASS CHAT BUBBLE
// ─────────────────────────────────────────────────────────────

@Composable
private fun ChatGlassBubble(msg: Message, goldAccent: Color) {
    val isUser = msg.role == "user"
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isUser) 20.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 20.dp
    )

    val bubbleBrush = if (isDark) {
        if (isUser) {
            Brush.linearGradient(listOf(Color(0x4DF3C64F), Color(0x2ED4AF37)))
        } else {
            Brush.verticalGradient(listOf(Color(0xCC161A24), Color(0xBF0B0D14)))
        }
    } else {
        if (isUser) {
            Brush.linearGradient(listOf(Color(0x52F3C64F), Color(0x33D4AF37)))
        } else {
            Brush.verticalGradient(listOf(Color(0xEBFFFFFF), Color(0xD4FFF9EC)))
        }
    }

    val bubbleBorder = if (isUser) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f), goldAccent.copy(alpha = 0.72f)))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = if (isDark) 0.25f else 0.88f), goldAccent.copy(alpha = 0.36f)))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isUser) {
            ChatAvatar(isUser = false, goldAccent = goldAccent)
            Spacer(Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier.widthIn(max = 286.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            Text(
                text = if (isUser) "You".localize() else "Vash AI".localize(),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isUser) goldAccent else colors.textMuted,
                letterSpacing = 0.6.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )

            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(bubbleBrush, bubbleShape)
                    .border(0.9.dp, bubbleBorder, bubbleShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = msg.content,
                    fontSize = 13.5.sp,
                    color = colors.textDark,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Normal
                )
            }
        }

        if (isUser) {
            Spacer(Modifier.width(8.dp))
            ChatAvatar(isUser = true, goldAccent = goldAccent)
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
            val targetIdx = (messages.size + (if (isProcessing) 1 else 0)).coerceAtLeast(0)
            if (!hasInitialScrolled) {
                listState.scrollToItem(targetIdx)
                hasInitialScrolled = true
            } else {
                listState.animateScrollToItem(targetIdx)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // ── HEADER ────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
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
                .background(Brush.horizontalGradient(listOf(Color.Transparent, goldAccent.copy(alpha = 0.35f), Color.Transparent)))
        )

        // ── MESSAGE LIST / EMPTY STATE ────────────────────────
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (messages.isEmpty() && !isProcessing) {
                ChatEmptyState(
                    goldAccent = goldAccent,
                    onQuickPrompt = onSendMessage
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp)
                ) {
                    item {
                        DateDivider("TODAY".localize(), goldAccent = goldAccent)
                    }

                    items(
                        items = messages,
                        key = { msg -> if (msg.id > 0L) "msg_${msg.id}" else "live_${msg.role}_${msg.id}_${msg.content.hashCode()}" }
                    ) { msg ->
                        ChatGlassBubble(msg = msg, goldAccent = goldAccent)
                    }

                    if (isProcessing) {
                        item {
                            ThinkingIndicatorBubble(goldAccent = goldAccent)
                        }
                    }
                }
            }
        }

        // ── CHAT INPUT BAR ────────────────────────────────────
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .imePadding(),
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
