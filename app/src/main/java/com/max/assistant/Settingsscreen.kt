package com.max.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.GoogleGIcon
import com.max.assistant.theme.LocalAppColors
import com.max.assistant.theme.YouTubeIcon
import com.max.assistant.theme.neonGlassCard
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.delay

// ─────────────────────────────────────────────────────────────
//  COLOR TOKENS
// ─────────────────────────────────────────────────────────────

private val BgDeep: Color @Composable get() = LocalAppColors.current.bgDeep
private val GlowPurple: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val GlowBlue: Color @Composable get() = LocalAppColors.current.accentSecondary
private val GlowPink: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val GlowGreen   = Color(0xFF34D399)
private val HeroPurple: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val HeroBlue: Color @Composable get() = LocalAppColors.current.accentSecondary
private val HeroPink: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val HeroGreen   = Color(0xFF34D399)
private val HeroOrange: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val HeroYellow: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val HeroCyan: Color @Composable get() = if (LocalAppColors.current.isDark) Color(0xFFD4AF37) else LocalAppColors.current.glowColor
private val SavedGreen  = Color(0xFF34D399)
private val W100: Color @Composable get() = LocalAppColors.current.textDark
private val W30: Color @Composable get() = LocalAppColors.current.textMuted
private val W25: Color @Composable get() = LocalAppColors.current.textMuted
private val W20: Color @Composable get() = LocalAppColors.current.textMuted
private val W12: Color @Composable get() = LocalAppColors.current.lineCol
private val W10: Color @Composable get() = LocalAppColors.current.lineCol
private val W08: Color @Composable get() = LocalAppColors.current.lineCol
private val W07: Color @Composable get() = LocalAppColors.current.lineCol
private val W06: Color @Composable get() = LocalAppColors.current.lineCol
private val W04: Color @Composable get() = LocalAppColors.current.inputBg
private val W03: Color @Composable get() = LocalAppColors.current.cardBg

// ─────────────────────────────────────────────────────────────
//  HELPERS
// ─────────────────────────────────────────────────────────────

@Composable
private fun Modifier.neumorphicCard(r: Int = 24): Modifier {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(r.dp)
    if (!colors.isDark) {
        return this
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.90f), Color(0xFFF6F7FB).copy(alpha = 0.84f))
                ),
                shape
            )
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White, colors.cardBorder.copy(alpha = 0.7f))
                ),
                shape = shape
            )
    }
    return this
        .background(
            Brush.verticalGradient(
                listOf(
                    Color(0xFF1A1E28).copy(alpha = 0.78f),
                    Color(0xFF0E1117).copy(alpha = 0.86f)
                )
            ),
            shape
        )
        .border(
            width = 0.8.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.22f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.12f)
                )
            ),
            shape = shape
        )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        color = W20,
        letterSpacing = 1.4.sp,
        modifier = Modifier.padding(start = 2.dp)
    )
}

@Composable
private fun FadeSlideIn(delayMs: Int = 0, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { (it * 0.15f).toInt() }
    ) {
        content()
    }
}

// ─────────────────────────────────────────────────────────────
//  GLASS TEXT FIELD
// ─────────────────────────────────────────────────────────────

@Composable
private fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                brush = Brush.linearGradient(
                    colors = if (isDark) {
                        listOf(Color(0xFF090D16), Color(0xFF1E293B))
                    } else {
                        listOf(Color(0xFFE2E8F0), Color(0xFFF8FAFC))
                    }
                ),
                shape = RoundedCornerShape(14.dp)
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(Color(0x3F000000), Color(0x1AFFFFFF))
                    } else {
                        listOf(Color(0x1F000000), Color(0x80FFFFFF))
                    }
                ),
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(placeholder, fontSize = 13.sp, color = W20)
            },
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            singleLine = true,
            trailingIcon = trailingIcon,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedTextColor = W100,
                unfocusedTextColor = W100.copy(.85f),
                cursorColor = HeroPurple,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedLabelColor = HeroPurple
            ),
            shape = RoundedCornerShape(14.dp),
            textStyle = TextStyle(fontSize = 14.sp, color = W100)
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  SAVE BUTTON
// ─────────────────────────────────────────────────────────────

@Composable
private fun SaveButton(
    saved: Boolean,
    label: String,
    savedLabel: String = "Saved",
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFD4AF37) else colors.glowColor
    val textColor = if (saved) SavedGreen else W100

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .novaInteractiveTouch { onClick() }
            .novaSmokedGlass(radius = 14.dp, accent = if (saved) SavedGreen else goldAccent)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = saved,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.85f))
                    .togetherWith(fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f))
            },
            label = "save_anim"
        ) { isSaved ->
            Text(
                if (isSaved) savedLabel else label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                letterSpacing = 0.5.sp
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  NEUMORPHIC SWITCH
// ─────────────────────────────────────────────────────────────

@Composable
private fun NeumorphicSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier
    )
}

// ─────────────────────────────────────────────────────────────
//  ICON BOX
// ─────────────────────────────────────────────────────────────

@Composable
private fun IconBox(icon: ImageVector, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(50.dp)
            .liquidGlassElastic(
                shape = RoundedCornerShape(14.dp),
                intensity = LiquidGlassElasticIntensity.SMALL,
                glowColor = HeroPurple
            )
            .neumorphicCard(14)
            .clip(RoundedCornerShape(14.dp))
            .clickable(remember { MutableInteractionSource() }, null) { onClick() }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = W100,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  SETTINGS CARD WRAPPER
// ─────────────────────────────────────────────────────────────

@Composable
private fun SettingsCard(
    accentColor: Color = HeroPurple,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = shape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = accentColor
            )
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    0f to accentColor.copy(alpha = if (colors.isDark) 0.12f else 0.08f),
                    0.45f to (if (colors.isDark) Color(0xFF151922).copy(alpha = 0.82f) else Color.White.copy(alpha = 0.90f)),
                    1f to (if (colors.isDark) Color(0xFF0D1016).copy(alpha = 0.88f) else Color(0xFFF7F8FC).copy(alpha = 0.86f))
                ),
                shape
            )
            .border(
                width = 0.85.dp,
                brush = Brush.horizontalGradient(
                    0f to accentColor.copy(alpha = if (colors.isDark) 0.36f else 0.28f),
                    0.5f to (if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.White),
                    1f to (if (colors.isDark) Color.White.copy(alpha = 0.09f) else colors.cardBorder)
                ),
                shape = shape
            )
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            accentColor.copy(0.32f),
                            Color.White.copy(alpha = if (colors.isDark) 0.20f else 0.6f),
                            Color.Transparent
                        )
                    )
                )
        )
        Column(
            Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  CARD HEADER
// ─────────────────────────────────────────────────────────────

@Composable
private fun CardHeader(label: String, subtitle: String, accentColor: Color = HeroPurple) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor.copy(.75f),
                letterSpacing = 1.4.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(subtitle, fontSize = 12.sp, color = W25, lineHeight = 17.sp)
        }
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(6.dp)
                .background(accentColor.copy(.4f), CircleShape)
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  LANGUAGE CHIP ROW
// ─────────────────────────────────────────────────────────────

@Composable
private fun LanguageChipRow(
    languages: List<Pair<String, String>>, // (displayName, code)
    selectedLanguage: String,
    onLanguageSelected: (String) -> Unit,
    accentColor: Color = HeroCyan
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        languages.chunked(3).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { (displayName, code) ->
                    val isSelected = selectedLanguage == code
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .liquidGlassElastic(
                                shape = RoundedCornerShape(12.dp),
                                intensity = LiquidGlassElasticIntensity.MEDIUM,
                                glowColor = accentColor
                            )
                            .shadow(
                                elevation = if (isSelected) 2.dp else 5.dp,
                                shape = RoundedCornerShape(12.dp),
                                ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.14f),
                                spotColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.14f)
                            )
                            .background(colors.cardBg, RoundedCornerShape(12.dp))
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    colors = if (isSelected) {
                                        if (isDark) listOf(Color(0xFF334155).copy(alpha = 0.15f), colors.cardBorder) else listOf(Color(0x1F000000), Color(0x80FFFFFF))
                                    } else {
                                        if (isDark) listOf(colors.cardBorder, Color(0xFF334155).copy(alpha = 0.15f)) else listOf(Color.White.copy(alpha = 0.9f), Color(0x1F000000))
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(remember { MutableInteractionSource() }, null) {
                                onLanguageSelected(code)
                            }
                            .padding(vertical = 12.dp)
                    ) {
                        Text(
                            displayName,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accentColor else W100.copy(.70f)
                        )
                    }
                }
                // Fill empty slots
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  CALL CONTROL TOGGLE ROW
// ─────────────────────────────────────────────────────────────

@Composable
private fun CallControlToggleRow(
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .neumorphicCard(12)
            ) {
                Icon(
                    imageVector = if (checked) Icons.Outlined.Phone else Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = W100,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    if (checked) "Receive / Reject Mode" else "Announce Only",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = W100
                )
            }
        }
        NeumorphicSwitch(
            checked = checked,
            onCheckedChange = onToggle
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  TOOL TOGGLE ROW
// ─────────────────────────────────────────────────────────────

@Composable
private fun PlanLockPill(
    badgeText: String = "PRO",
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .clickable { onClick() }
            .background(Color(0x26F3C64F))
            .border(0.7.dp, Color(0x88F3C64F), RoundedCornerShape(100.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = "Locked",
            tint = Color(0xFFF3C64F),
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = badgeText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFF3C64F)
        )
    }
}

@Composable
private fun ToolToggleRow(
    icon: ImageVector,
    label: String,
    description: String = "",
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    accentColor: Color = HeroPurple,
    locked: Boolean = false,
    lockBadge: String = "PRO",
    onLockedClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = RoundedCornerShape(12.dp),
                intensity = LiquidGlassElasticIntensity.MEDIUM,
                glowColor = accentColor
            )
            .then(if (locked) Modifier.clickable { onLockedClick() } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .background(W04, RoundedCornerShape(10.dp))
                    .border(0.5.dp, Color(0x33000000), RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (locked) W25 else W100,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (locked) W25 else W100
                )
                if (description.isNotBlank()) {
                    Text(
                        text = if (locked) "Locked • Upgrade to unlock" else description,
                        fontSize = 10.5.sp,
                        color = W25
                    )
                }
            }
        }
        if (locked) {
            PlanLockPill(badgeText = lockBadge, onClick = onLockedClick)
        } else {
            NeumorphicSwitch(
                checked = checked,
                onCheckedChange = onToggle
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  FAVORITE CONTACT ROW
// ─────────────────────────────────────────────────────────────

@Composable
private fun FavoriteContactRow(
    contact: AppPreferences.FavoriteContact,
    onRemove: () -> Unit
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.cardBg, RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        if (isDark) Color(0xFF334155).copy(alpha = 0.15f) else Color.White.copy(alpha = 0.9f),
                        colors.cardBorder
                    )
                ),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .background(W04, CircleShape)
                    .border(0.5.dp, Color(0x1F000000), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Star,
                    contentDescription = null,
                    tint = W100,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(contact.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = W100)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .neumorphicCard(10)
                .clip(RoundedCornerShape(10.dp))
                .clickable(remember { MutableInteractionSource() }, null) { onRemove() }
        ) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = "Remove",
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun EmergencyContactRow(
    contact: AppPreferences.FavoriteContact,
    onRemove: () -> Unit
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.cardBg, RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        if (isDark) Color(0xFF334155).copy(alpha = 0.15f) else Color.White.copy(alpha = 0.9f),
                        colors.cardBorder
                    )
                ),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .background(Color(0xFFEF4444).copy(0.12f), CircleShape)
                    .border(0.5.dp, Color(0xFFEF4444).copy(0.3f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Phone,
                    contentDescription = null,
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(contact.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = W100)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .neumorphicCard(10)
                .clip(RoundedCornerShape(10.dp))
                .clickable(remember { MutableInteractionSource() }, null) { onRemove() }
        ) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = "Remove",
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun AccordionHeader(
    title: String,
    subtitle: String = "",
    icon: ImageVector,
    accentColor: Color,
    isExpanded: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .neumorphicCard(16)
            .clip(RoundedCornerShape(16.dp))
            .clickable(remember { MutableInteractionSource() }, null) { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .background(accentColor.copy(.10f), CircleShape)
                    .border(0.5.dp, accentColor.copy(.20f), CircleShape)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = W100,
                modifier = Modifier.weight(1f)
            )
            
            val arrowRotation by animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                label = "arrow_rot"
            )
            Text(
                text = "▼",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isExpanded) accentColor else W20,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .graphicsLayer { rotationZ = arrowRotation }
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  iOS LIQUID GLASS SETTINGS NAVIGATION & COMPONENTS
// ─────────────────────────────────────────────────────────────

private enum class SettingsPage(
    val title: String,
    val badgeColor: Color,
    val auraColor: Color,
    val icon: ImageVector,
    val keywords: String
) {
    GEMINI_API(
        title = "Gemini API Key",
        badgeColor = Color(0xFF0A7CFF),
        auraColor = Color(0xFF0A7CFF),
        icon = Icons.Outlined.Key,
        keywords = "gemini api key ai studio token"
    ),
    VOICE(
        title = "Voice",
        badgeColor = Color(0xFFFF375F),
        auraColor = Color(0xFFFF375F),
        icon = Icons.Outlined.Mic,
        keywords = "voice mic wake word training proactive interaction persona"
    ),
    LANGUAGE(
        title = "Language",
        badgeColor = Color(0xFF5E5CE6),
        auraColor = Color(0xFF5E5CE6),
        icon = Icons.Outlined.Language,
        keywords = "language profile name hinglish english hindi"
    ),
    SOS_CONTACTS(
        title = "SOS & Contacts",
        badgeColor = Color(0xFFE5342B),
        auraColor = Color(0xFFE5342B),
        icon = Icons.Outlined.WarningAmber,
        keywords = "sos emergency contacts help safety priority"
    ),
    FIND_MY_DEVICE(
        title = "Find My Device",
        badgeColor = Color(0xFF1F9D48),
        auraColor = Color(0xFF1F9D48),
        icon = Icons.Outlined.LocationOn,
        keywords = "find my device gps location sms battery speaker"
    ),
    SCREEN_AWARENESS(
        title = "Screen Awareness",
        badgeColor = Color(0xFF0E8AA8),
        auraColor = Color(0xFF0E8AA8),
        icon = Icons.Outlined.Visibility,
        keywords = "screen awareness vision monitor display sampling"
    ),
    TOOLS_BEHAVIOR(
        title = "Tools & Behavior",
        badgeColor = Color(0xFF8E8E93),
        auraColor = Color(0xFF8E8E93),
        icon = Icons.Outlined.Tune,
        keywords = "tools behavior calls timeout whatsapp sms camera maps youtube"
    ),
    PHONE_CONTROL(
        title = "Phone Control",
        badgeColor = Color(0xFFD97706),
        auraColor = Color(0xFFD97706),
        icon = Icons.Outlined.Smartphone,
        keywords = "phone device control wifi bluetooth sound brightness accessibility permissions"
    ),
    API_INTELLIGENCE(
        title = "API & Intelligence",
        badgeColor = Color(0xFFAF52DE),
        auraColor = Color(0xFFAF52DE),
        icon = Icons.Outlined.AutoAwesome,
        keywords = "api intelligence about version account plan subscription upgrade logout reset clear data"
    )
}

@Composable
private fun IosGlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val pillShape = RoundedCornerShape(28.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(pillShape)
            .background(
                if (isDark) {
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF1A1B1E).copy(alpha = 0.85f),
                            Color(0xFF111216).copy(alpha = 0.90f)
                        )
                    )
                } else {
                    Brush.horizontalGradient(
                        listOf(Color.White.copy(alpha = 0.88f), Color(0xFFF2F3F8).copy(alpha = 0.92f))
                    )
                },
                pillShape
            )
            .border(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (isDark) Color.White.copy(alpha = 0.22f) else Color.White,
                        if (isDark) Color.White.copy(alpha = 0.08f) else colors.cardBorder
                    )
                ),
                shape = pillShape
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = "Search",
            tint = if (isDark) Color.White.copy(alpha = 0.50f) else colors.textMuted,
            modifier = Modifier.size(19.dp)
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search",
                    fontSize = 15.5.sp,
                    color = if (isDark) Color.White.copy(alpha = 0.44f) else colors.textMuted,
                    fontWeight = FontWeight.Normal
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 15.5.sp,
                    color = if (isDark) Color.White else colors.textDark,
                    fontWeight = FontWeight.Normal
                ),
                cursorBrush = SolidColor(Color(0xFFF3C64F)),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f))
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear",
                    tint = if (isDark) Color.White else colors.textDark,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun IosGlassSettingRow(
    page: SettingsPage,
    trailingText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val pillShape = RoundedCornerShape(34.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(pillShape)
            .background(
                if (isDark) {
                    Brush.horizontalGradient(
                        0f to page.auraColor.copy(alpha = 0.34f),
                        0.32f to page.auraColor.copy(alpha = 0.15f),
                        0.68f to Color(0xFF14161D).copy(alpha = 0.80f),
                        1f to page.auraColor.copy(alpha = 0.18f)
                    )
                } else {
                    Brush.horizontalGradient(
                        0f to page.badgeColor.copy(alpha = 0.12f),
                        0.45f to Color.White.copy(alpha = 0.90f),
                        1f to Color(0xFFF5F6FA).copy(alpha = 0.88f)
                    )
                },
                pillShape
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    0f to (if (isDark) Color.White.copy(alpha = 0.28f) else Color.White),
                    0.5f to (if (isDark) Color.White.copy(alpha = 0.10f) else colors.cardBorder.copy(alpha = 0.6f)),
                    1f to (if (isDark) Color.White.copy(alpha = 0.16f) else colors.cardBorder.copy(alpha = 0.85f))
                ),
                shape = pillShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Subtle glossy top sheen inside the glass pill
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.84f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (isDark) 0.22f else 0.7f),
                            Color.Transparent
                        )
                    )
                )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Vibrant iOS-style circular colored icon badge
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = CircleShape,
                        ambientColor = page.badgeColor.copy(alpha = 0.5f),
                        spotColor = page.badgeColor.copy(alpha = 0.55f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                page.badgeColor.copy(alpha = 1f),
                                lerp(page.badgeColor, Color.Black, 0.18f)
                            )
                        )
                    )
                    .border(0.6.dp, Color.White.copy(alpha = 0.38f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = page.icon,
                    contentDescription = page.title,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }

            Text(
                text = page.title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isDark) Color.White.copy(alpha = 0.96f) else colors.textDark,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!trailingText.isNullOrBlank()) {
                    Text(
                        text = trailingText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (isDark) Color.White.copy(alpha = 0.62f) else colors.textMuted,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = if (isDark) Color.White.copy(alpha = 0.45f) else colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun IosSubPageHeader(
    page: SettingsPage,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (isDark) Color(0xFF1A1E28).copy(alpha = 0.80f) else Color.White.copy(alpha = 0.90f),
                    CircleShape
                )
                .border(
                    width = 0.85.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            if (isDark) Color.White.copy(alpha = 0.28f) else Color.White,
                            if (isDark) Color.White.copy(alpha = 0.08f) else colors.cardBorder
                        )
                    ),
                    shape = CircleShape
                )
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronLeft,
                contentDescription = "Back",
                tint = if (isDark) Color.White else colors.textDark,
                modifier = Modifier.size(24.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(page.badgeColor, lerp(page.badgeColor, Color.Black, 0.18f))
                    )
                )
                .border(0.6.dp, Color.White.copy(alpha = 0.32f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = page.icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }

        Text(
            text = page.title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (isDark) Color.White else colors.textDark,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  SETTINGS SCREEN
// ─────────────────────────────────────────────────────────────

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    onLanguageChanged: (String) -> Unit,
    onOpenSubscription: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    onOnboardingCleared: () -> Unit = {},
    highlightGeminiSetup: Boolean = false,
    onGeminiKeySaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        OnboardingSyncManager.startAutoPrefsSync(context)
        onDispose {
            OnboardingSyncManager.saveFullUserDetailsBackground(context)
        }
    }
    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val isFreePlan = activePlan == PlanTier.FREE && !isSubscribed
    val isProOrMax = activePlan == PlanTier.STANDARD || activePlan == PlanTier.MAX
    val isMaxPlan = activePlan == PlanTier.MAX
    var selectedPersona by remember(isMaxPlan) {
        mutableStateOf(if (isMaxPlan && prefs.activeAssistantPersona.equals("nova", ignoreCase = true)) "nova" else "max")
    }
    val yearlyPrice by SubscriptionManager.yearlyPrice.collectAsState()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showClearOnboardingConfirm by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var isLoggingOutDirect by remember { mutableStateOf(false) }
    var showRemoveVoiceLockConfirm by remember { mutableStateOf(false) }
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var showNotificationDisclosure by remember { mutableStateOf(false) }
    var showCallLogDisclosure by remember { mutableStateOf(false) }
    var showGalleryDisclosure by remember { mutableStateOf(false) }
    var hasGalleryPermission by remember {
        mutableStateOf(SmartGalleryManager.hasGalleryPermission(context))
    }
    val galleryPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasGalleryPermission = granted
    }
    var pendingNotifAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var readMessageTextAloud by remember { mutableStateOf(prefs.readMessageTextAloud) }
    var hasCallLogPermission by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_CALL_LOG
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    val callLogPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCallLogPermission = granted
    }
    var isClearingOnboarding by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    var apiKey by remember { mutableStateOf(prefs.googleApiKey) }
    var userName by remember { mutableStateOf(prefs.userName) }
    var selectedLanguage by remember { mutableStateOf(prefs.language.ifBlank { "Hinglish" }) }
    var showKey by remember { mutableStateOf(false) }
    var apiSaved by remember { mutableStateOf(false) }
    var nameSaved by remember { mutableStateOf(false) }
    var languageSaved by remember { mutableStateOf(false) }
    var callControl by remember { mutableStateOf(prefs.callControlEnabled) }
    var maxActiveTimeout by remember { mutableStateOf(prefs.maxActiveTimeout) }
    var timeoutSaved by remember { mutableStateOf(false) }
    var visionApiKey by remember { mutableStateOf(prefs.llamaVisionApiKey) }
    var visionApiSaved by remember { mutableStateOf(false) }
    var showVisionKey by remember { mutableStateOf(false) }
    var expandedSection by remember(highlightGeminiSetup) {
        mutableStateOf<Int?>(if (highlightGeminiSetup) 3 else null)
    }
    var activePage by remember { mutableStateOf<SettingsPage?>(null) }
    var showGeminiKeySheet by remember(highlightGeminiSetup) { mutableStateOf(highlightGeminiSetup) }
    var showPrivacyShieldTest by remember { mutableStateOf(false) }
    var showPrivacyShieldDisclosure by remember { mutableStateOf(false) }
    var privacyShieldEnabled by remember { mutableStateOf(prefs.privacyShieldEnabled) }
    var privacyShieldSensitivity by remember {
        mutableStateOf(PrivacySensitivity.fromKey(prefs.privacyShieldSensitivity))
    }
    val privacyCameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            privacyShieldEnabled = true
            prefs.privacyShieldEnabled = true
            PrivacyShieldService.startSafely(context)
        } else {
            privacyShieldEnabled = false
            prefs.privacyShieldEnabled = false
            PrivacyShieldService.stop(context)
            Toast.makeText(context, "Camera permission is required for Privacy Shield", Toast.LENGTH_SHORT).show()
        }
    }
    val privacyShieldStatus by PrivacyShieldService.status.collectAsState()
    LaunchedEffect(privacyShieldStatus) {
        if (privacyShieldStatus == PrivacyShieldRunStatus.STOPPED && !prefs.privacyShieldEnabled) {
            privacyShieldEnabled = false
        }
    }
    var searchQuery by remember { mutableStateOf("") }
    BackHandler(enabled = activePage != null) {
        activePage = null
    }
    val listState = rememberLazyListState()
    LaunchedEffect(highlightGeminiSetup) {
        if (highlightGeminiSetup) {
            listState.animateScrollToItem(1)
        }
    }

    var screenAwarenessEnabled by remember { mutableStateOf(prefs.screenAwarenessEnabled) }
    var adaptiveSamplingEnabled by remember { mutableStateOf(prefs.adaptiveSamplingEnabled) }
    var screenMonitorQuality by remember { mutableStateOf(prefs.screenMonitorQuality) }
    var selectedDisplayId by remember { mutableStateOf(prefs.selectedDisplayId) }
    var qualitySaved by remember { mutableStateOf(true) }
    var displaySaved by remember { mutableStateOf(true) }


    // Tool toggles
    var toolCallAnnounce by remember { mutableStateOf(prefs.toolCallAnnounce) }
    var toolNotifications by remember { mutableStateOf(prefs.toolNotifications) }
    var notificationReadMode by remember { mutableStateOf(prefs.notificationReadMode) }
    var toolCamera by remember { mutableStateOf(prefs.toolCamera) }
    var toolFlashlight by remember { mutableStateOf(prefs.toolFlashlight) }
    var toolWhatsApp by remember { mutableStateOf(prefs.toolWhatsApp) }
    var toolSMS by remember { mutableStateOf(prefs.toolSMS) }
    var toolMaps by remember { mutableStateOf(prefs.toolMaps) }
    var toolYouTube by remember { mutableStateOf(prefs.toolYouTube) }
    var toolVolumeControl by remember { mutableStateOf(prefs.toolVolumeControl) }
    var toolBrightnessControl by remember { mutableStateOf(prefs.toolBrightnessControl) }
    var toolNetworkToggles by remember { mutableStateOf(prefs.toolNetworkToggles) }
    var toolReminders by remember { mutableStateOf(prefs.toolReminders) }
    var toolSpotify by remember { mutableStateOf(prefs.toolSpotify) }
    var toolPhoneCalls by remember { mutableStateOf(prefs.toolPhoneCalls) }
    var toolSystemInfo by remember { mutableStateOf(prefs.toolSystemInfo) }
    var toolWeather by remember { mutableStateOf(prefs.toolWeather) }
    var toolLocation by remember { mutableStateOf(prefs.toolLocation) }
    var toolAppLauncher by remember { mutableStateOf(prefs.toolAppLauncher) }
    var toolDrivingMode by remember { mutableStateOf(prefs.toolDrivingMode) }

    // Driving Mode states
    var isDrivingModeActive by remember { mutableStateOf(prefs.isDrivingModeActive) }
    var drivingModeAutoReply by remember { mutableStateOf(prefs.drivingModeAutoReply) }
    var drivingModeCustomMsg by remember { mutableStateOf(prefs.drivingModeCustomMessage) }
    var drivingModeMsgSaved by remember { mutableStateOf(false) }
    var drivingMissedCallsJson by remember { mutableStateOf(prefs.drivingModeMissedCalls) }

    // WhatsApp Away Auto-Reply states
    var whatsAppAwayAutoReply by remember { mutableStateOf(prefs.whatsAppAwayAutoReply) }
    var whatsAppAwayCustomMsg by remember { mutableStateOf(prefs.whatsAppAwayCustomMessage) }
    var whatsAppAwayMsgSaved by remember { mutableStateOf(false) }

    var toolsExpanded by remember { mutableStateOf(false) }

    // Favorites & Emergency state
    var favoriteContacts by remember { mutableStateOf(prefs.getFavoriteContacts()) }
    var emergencyContacts by remember { mutableStateOf(prefs.getEmergencyContacts()) }

    // Find My Device state
    var findMyDeviceEnabled by remember { mutableStateOf(prefs.findMyDeviceEnabled) }
    var findMyDeviceCustomPhrase by remember { mutableStateOf(prefs.findMyDeviceCustomPhrase) }
    var findMyDevicePhraseSaved by remember { mutableStateOf(false) }

    val pendingSettingsNav by InAppNavigator.pendingSettingsCommand.collectAsState()
    LaunchedEffect(pendingSettingsNav?.id) {
        val cmd = pendingSettingsNav ?: return@LaunchedEffect
        val alreadyOnTargetPage = cmd.settingsPageKey != null && activePage?.name == cmd.settingsPageKey
        cmd.settingsPageKey?.let { key ->
            activePage = runCatching { SettingsPage.valueOf(key) }.getOrNull()
        }
        if (cmd.openGeminiKeySheet) showGeminiKeySheet = true
        if (cmd.openPrivacyShieldTest) showPrivacyShieldTest = true
        if (cmd.openAccessibilityDisclosure) showAccessibilityDisclosure = true

        // Visible language change: switch state & notify parent immediately after navigating to Language page
        val langVal = cmd.languageValue
        if (!langVal.isNullOrBlank()) {
            if (!alreadyOnTargetPage) {
                kotlinx.coroutines.delay(180L)
            }
            selectedLanguage = langVal
            prefs.language = langVal
            languageSaved = true
            onLanguageChanged(langVal)
            OnboardingSyncManager.saveFullUserDetailsBackground(context)
        }

        // Visible toggle: flip instantly if already on page; otherwise pause briefly after navigation
        val tKey = cmd.toggleKey
        val tVal = cmd.toggleValue
        if (tKey != null && tVal != null) {
            if (!alreadyOnTargetPage) {
                kotlinx.coroutines.delay(180L)
            }
            when (tKey) {
                "privacy_shield" -> {
                    if (tVal) {
                        val hasCam = androidx.core.content.ContextCompat.checkSelfPermission(
                            context, android.Manifest.permission.CAMERA
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (hasCam) {
                            privacyShieldEnabled = true
                            prefs.privacyShieldEnabled = true
                            PrivacyShieldService.startSafely(context)
                        } else {
                            showPrivacyShieldDisclosure = true
                        }
                    } else {
                        privacyShieldEnabled = false
                        prefs.privacyShieldEnabled = false
                        PrivacyShieldService.stop(context)
                    }
                }
                "screen_awareness" -> {
                    screenAwarenessEnabled = tVal
                    prefs.screenAwarenessEnabled = tVal
                }
                "adaptive_sampling" -> {
                    adaptiveSamplingEnabled = tVal
                    prefs.adaptiveSamplingEnabled = tVal
                }
                "driving_mode" -> {
                    isDrivingModeActive = tVal
                    prefs.isDrivingModeActive = tVal
                    if (tVal) {
                        prefs.drivingModeMissedCalls = "[]"
                        drivingMissedCallsJson = "[]"
                    }
                }
                "sms_auto_reply" -> {
                    drivingModeAutoReply = tVal
                    prefs.drivingModeAutoReply = tVal
                }
                "whatsapp_auto_reply" -> {
                    whatsAppAwayAutoReply = tVal
                    prefs.whatsAppAwayAutoReply = tVal
                }
                "find_my_device" -> {
                    findMyDeviceEnabled = tVal
                    prefs.findMyDeviceEnabled = tVal
                }
                "call_control" -> {
                    callControl = tVal
                    prefs.callControlEnabled = tVal
                }
                "call_announce" -> {
                    toolCallAnnounce = tVal
                    prefs.toolCallAnnounce = tVal
                }
            }
        }
        InAppNavigator.consumeSettingsCommand(cmd.id)
    }

    // Language Dialog state
    var showLanguageDialog by remember { mutableStateOf(false) }

    // Custom Wake Words & Proactive Idle Chat states
    var isProactiveIdleChatEnabled by remember { mutableStateOf(prefs.isProactiveIdleChatEnabled) }
    var customWakeWords by remember { mutableStateOf(prefs.getCustomWakeWords()) }
    var showTrainingDialog by remember { mutableStateOf(false) }
    var newWakeWordText by remember { mutableStateOf("") }

    // Dual-Engine Voice Authentication states
    var isVoiceAuthEnabled by remember { mutableStateOf(prefs.isVoiceAuthEnabled) }
    var isVoiceAuthEnrolled by remember { mutableStateOf(VoiceAuthManager.hasEnrolledProfile(context) || prefs.isVoiceAuthEnrolled) }
    var requireHelloWakePhrase by remember { mutableStateOf(prefs.requireHelloWakePhrase) }
    var voiceAuthSensitivity by remember { mutableStateOf(prefs.voiceAuthSensitivity) }
    var voiceAuthSampleCount by remember { mutableStateOf(prefs.voiceAuthSampleCount) }
    var showVoiceAuthEnrollDialog by remember { mutableStateOf(false) }
    var showVoiceAuthTestDialog by remember { mutableStateOf(false) }

    // AI Call Screening Add-on states
    var isCallScreeningAddonActive by remember { mutableStateOf(prefs.isCallScreeningAddonActive) }
    var isCallScreeningEnabled by remember { mutableStateOf(prefs.isCallScreeningEnabled) }
    var showCallScreeningTestDialog by remember { mutableStateOf(false) }
    var showCallScreeningAddonPrompt by remember { mutableStateOf(false) }
    var screenedCalls by remember { mutableStateOf(CallScreeningManager.getHistory(context)) }
    var callScreeningOwnerPhone by remember { mutableStateOf("") }
    var callScreeningLinkStatus by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        CallScreeningManager.syncServerConfig(context)
    }

    // Emergency Contact picker launcher
    val emergencyContactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                try {
                    val cursor = context.contentResolver.query(uri, null, null, null, null)
                    cursor?.use {
                        if (it.moveToFirst()) {
                            val nameIdx = it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                            val idIdx = it.getColumnIndex(ContactsContract.Contacts._ID)
                            val name = if (nameIdx >= 0) it.getString(nameIdx) else ""
                            val contactId = if (idIdx >= 0) it.getString(idIdx) else ""

                            val phoneCursor = context.contentResolver.query(
                                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                null,
                                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                                arrayOf(contactId),
                                null
                            )

                            phoneCursor?.use { pc ->
                                if (pc.moveToFirst()) {
                                    val numberIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                    val number = if (numberIdx >= 0) pc.getString(numberIdx) else ""

                                    if (name.isNotBlank() && number.isNotBlank()) {
                                        val contact = AppPreferences.FavoriteContact(name, number, "Emergency")
                                        prefs.addEmergencyContact(contact)
                                        emergencyContacts = prefs.getEmergencyContacts()
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SettingsScreen", "Emergency Contact picker error: ${e.message}")
                }
            }
        }
    }

    // Contact picker launcher
    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                try {
                    val cursor = context.contentResolver.query(
                        uri,
                        null, null, null, null
                    )
                    cursor?.use {
                        if (it.moveToFirst()) {
                            val nameIdx = it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                            val idIdx = it.getColumnIndex(ContactsContract.Contacts._ID)
                            val name = if (nameIdx >= 0) it.getString(nameIdx) else ""
                            val contactId = if (idIdx >= 0) it.getString(idIdx) else ""

                            val phoneCursor = context.contentResolver.query(
                                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                null,
                                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                                arrayOf(contactId),
                                null
                            )

                            phoneCursor?.use { pc ->
                                if (pc.moveToFirst()) {
                                    val numberIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                    val typeIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                                    val number = if (numberIdx >= 0) pc.getString(numberIdx) else ""
                                    val type = if (typeIdx >= 0) pc.getInt(typeIdx) else 0

                                    val label = when (type) {
                                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Mobile"
                                        ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Home"
                                        ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Work"
                                        else -> ""
                                    }

                                    if (name.isNotBlank() && number.isNotBlank()) {
                                        val fav = AppPreferences.FavoriteContact(name, number, label)
                                        prefs.addFavoriteContact(fav)
                                        favoriteContacts = prefs.getFavoriteContacts()
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SettingsScreen", "Contact picker error: ${e.message}")
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().graphicsLayer { clip = true }) {
        if (showTrainingDialog) {
            WakeWordTrainingDialog(
                onDismiss = { showTrainingDialog = false },
                onCompleted = {
                    customWakeWords = prefs.getCustomWakeWords()
                    showTrainingDialog = false
                }
            )
        }

        if (showVoiceAuthEnrollDialog) {
            VoiceAuthSetupDialog(
                mode = VoiceAuthDialogMode.ENROLL,
                onDismiss = { showVoiceAuthEnrollDialog = false },
                onEnrollmentCompleted = {
                    isVoiceAuthEnrolled = true
                    isVoiceAuthEnabled = true
                    requireHelloWakePhrase = true
                    voiceAuthSampleCount = prefs.voiceAuthSampleCount
                }
            )
        }

        if (showVoiceAuthTestDialog) {
            VoiceAuthSetupDialog(
                mode = VoiceAuthDialogMode.VERIFY_TEST,
                onDismiss = { showVoiceAuthTestDialog = false }
            )
        }

        if (showCallScreeningTestDialog) {
            CallScreeningTestDialog(
                onDismiss = { showCallScreeningTestDialog = false },
                onResultSaved = {
                    screenedCalls = CallScreeningManager.getHistory(context)
                }
            )
        }

        if (showCallScreeningAddonPrompt) {
            CallScreeningAddonDialog(
                plan = activePlan,
                onAddAndContinue = {
                    prefs.isCallScreeningAddonActive = true
                    prefs.isCallScreeningEnabled = true
                    prefs.callScreeningCallsLimit = CallScreeningManager.ADDON_MONTHLY_CALLS
                    isCallScreeningAddonActive = true
                    isCallScreeningEnabled = true
                    showCallScreeningAddonPrompt = false
                },
                onContinueWithout = {
                    showCallScreeningAddonPrompt = false
                },
                onDismiss = { showCallScreeningAddonPrompt = false }
            )
        }

        LiquidGlassBackgroundGlows {
            if (showPrivacyShieldTest) {
                PrivacyShieldTestScreen(
                    prefs = prefs,
                    onBack = { showPrivacyShieldTest = false }
                )
            } else AnimatedContent(
                targetState = activePage,
                transitionSpec = {
                    if (targetState != null && initialState == null) {
                        (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(240)))
                            .togetherWith(slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 6 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it / 6 } + fadeIn(tween(220)))
                            .togetherWith(slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } + fadeOut(tween(180)))
                    }
                },
                label = "settings_page_nav"
            ) { currentPage ->
                if (currentPage == null) {
                    val q = searchQuery.trim().lowercase()
                    fun matches(page: SettingsPage): Boolean =
                        q.isEmpty() || page.title.lowercase().contains(q) || page.keywords.contains(q)

                    val group1 = listOf(
                        SettingsPage.GEMINI_API,
                        SettingsPage.VOICE,
                        SettingsPage.LANGUAGE
                    ).filter(::matches)
                    val group2 = listOf(
                        SettingsPage.SOS_CONTACTS,
                        SettingsPage.FIND_MY_DEVICE
                    ).filter(::matches)
                    val group3 = listOf(
                        SettingsPage.SCREEN_AWARENESS,
                        SettingsPage.TOOLS_BEHAVIOR,
                        SettingsPage.PHONE_CONTROL
                    ).filter(::matches)
                    val showClearDataRow = q.isEmpty() || "clear data reset onboarding settings".contains(q)
                    val showLogoutRow = q.isEmpty() || "logout sign out account".contains(q)

                    fun valueFor(page: SettingsPage): String? = when (page) {
                        SettingsPage.GEMINI_API -> if (prefs.googleApiKey.isNotBlank()) "Connected" else "Not set"
                        SettingsPage.LANGUAGE -> selectedLanguage
                        else -> null
                    }

                    fun openPage(page: SettingsPage) {
                        if (page == SettingsPage.GEMINI_API) {
                            showGeminiKeySheet = true
                        } else {
                            activePage = page
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .rubberStretchScrollFeedback(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 136.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        item {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(top = 18.dp, bottom = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    text = "Settings",
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (LocalAppColors.current.isDark) Color.White else LocalAppColors.current.textDark,
                                    letterSpacing = (-0.8).sp
                                )

                                LiquidSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it }
                                )
                            }
                        }

                        if (group1.isNotEmpty()) {
                            items(group1.size, key = { "g1_${group1[it].name}" }) { idx ->
                                val page = group1[idx]
                                LiquidRow(
                                    icon = page.icon,
                                    iconColor = page.badgeColor,
                                    title = page.title,
                                    value = valueFor(page),
                                    onClick = { openPage(page) }
                                )
                            }
                        }

                        if (group2.isNotEmpty()) {
                            item { Spacer(Modifier.height(9.dp)) }
                            items(group2.size, key = { "g2_${group2[it].name}" }) { idx ->
                                val page = group2[idx]
                                LiquidRow(
                                    icon = page.icon,
                                    iconColor = page.badgeColor,
                                    title = page.title,
                                    value = valueFor(page),
                                    onClick = { openPage(page) }
                                )
                            }
                        }

                        if (group3.isNotEmpty()) {
                            item { Spacer(Modifier.height(9.dp)) }
                            items(group3.size, key = { "g3_${group3[it].name}" }) { idx ->
                                val page = group3[idx]
                                LiquidRow(
                                    icon = page.icon,
                                    iconColor = page.badgeColor,
                                    title = page.title,
                                    value = valueFor(page),
                                    onClick = { openPage(page) }
                                )
                            }
                        }

                        if (showClearDataRow || showLogoutRow) {
                            item { Spacer(Modifier.height(9.dp)) }
                            if (showClearDataRow) {
                                item(key = "direct_clear_data") {
                                    LiquidRow(
                                        icon = Icons.Outlined.Delete,
                                        iconColor = Color(0xFFD4AF37),
                                        title = "Clear Data",
                                        value = "Reset",
                                        onClick = { showClearOnboardingConfirm = true }
                                    )
                                }
                            }
                            if (showLogoutRow) {
                                item(key = "direct_logout") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp, bottom = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .liquidGlassElastic(
                                                    shape = RoundedCornerShape(100.dp),
                                                    intensity = LiquidGlassElasticIntensity.MEDIUM,
                                                    glowColor = Color(0xFFEF4444)
                                                )
                                                .clip(RoundedCornerShape(100.dp))
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(
                                                            Color(0xFFEF4444).copy(alpha = 0.24f),
                                                            Color(0xFFDC2626).copy(alpha = 0.12f)
                                                        )
                                                    ),
                                                    RoundedCornerShape(100.dp)
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    brush = Brush.verticalGradient(
                                                        listOf(
                                                            Color.White.copy(alpha = 0.36f),
                                                            Color(0xFFEF4444).copy(alpha = 0.50f)
                                                        )
                                                    ),
                                                    shape = RoundedCornerShape(100.dp)
                                                )
                                                .clickable {
                                                    SoftSwitchSound.playTap(context)
                                                    showLogoutConfirm = true
                                                }
                                                .padding(horizontal = 28.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Lock,
                                                contentDescription = "Logout",
                                                tint = Color(0xFFF87171),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Log Out",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFF87171),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (group1.isEmpty() && group2.isEmpty() && group3.isEmpty() && !showClearDataRow && !showLogoutRow) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No settings found for \"$searchQuery\"",
                                        fontSize = 14.sp,
                                        color = W25
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = rememberLazyListState(),
                        modifier = Modifier
                            .fillMaxSize()
                            .rubberStretchScrollFeedback(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 136.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            LiquidSubPageHeader(
                                title = currentPage.title,
                                icon = currentPage.icon,
                                iconColor = currentPage.badgeColor,
                                onBack = { activePage = null },
                                horizontalPadding = 0.dp
                            )
                        }

            // API KEY SETUP CARD (inside API & Intelligence sub-page; main row opens bottom sheet)
            if (currentPage == SettingsPage.API_INTELLIGENCE) item {
                GeminiKeySetupSectionCard(
                    apiKey = apiKey,
                    onApiKeyChange = { apiKey = it; apiSaved = false },
                    showKey = showKey,
                    onToggleShowKey = { showKey = !showKey },
                    apiSaved = apiSaved,
                    hasSavedKey = prefs.googleApiKey.isNotBlank(),
                    isHighlighted = highlightGeminiSetup && prefs.googleApiKey.isBlank(),
                    onWatchYouTube = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.GEMINI_KEY_TUTORIAL_YOUTUBE_URL))
                            )
                        }
                    },
                    onOpenAiStudio = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.GOOGLE_AI_STUDIO_URL))
                            )
                        }
                    },
                    onSaveKey = {
                        if (apiKey.isNotBlank()) {
                            prefs.googleApiKey = apiKey.trim()
                            apiKey = prefs.googleApiKey
                            apiSaved = true
                            OnboardingSyncManager.saveFullUserDetailsBackground(context)
                            onGeminiKeySaved()
                        }
                    }
                )
            }

            // ACCOUNT & SUBSCRIPTION CARD (inside API & Intelligence sub-page; no profile card on Settings main)
            if (currentPage == SettingsPage.API_INTELLIGENCE) item {
                val colors = LocalAppColors.current
                val accent = colors.glowColor
                val green = accent
                SettingsCard(accentColor = SettingsPage.API_INTELLIGENCE.badgeColor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = prefs.accountName.ifBlank { prefs.userName.ifBlank { "Vash AI User" } },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textDark
                            )
                            if (prefs.userEmail.isNotBlank()) {
                                Text(
                                    text = prefs.userEmail,
                                    fontSize = 12.sp,
                                    color = colors.textMuted
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .background(
                                    (if (isSubscribed) green else accent).copy(alpha = 0.14f),
                                    RoundedCornerShape(20.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (isSubscribed) activePlan.shortBadge else "Free Plan",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSubscribed) green else accent
                            )
                        }
                    }

                    if (activePlan != PlanTier.MAX) {
                        Button(
                            onClick = onOpenSubscription,
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            Text(
                                text = if (isSubscribed) "Change / Upgrade Plan" else "Unlock Max Full Power",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onAccent
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showClearOnboardingConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Clear Data (Reset Onboarding)", fontSize = 12.sp, color = accent)
                    }

                    val activeModelLabel = (Build.MODEL ?: "").ifBlank { "this phone" }
                    Text(
                        text = "Single-Device Lock • Active on $activeModelLabel",
                        fontSize = 11.sp,
                        color = colors.textMuted
                    )

                    var isLoggingOut by remember { mutableStateOf(false) }
                    OutlinedButton(
                        enabled = !isLoggingOut,
                        onClick = {
                            isLoggingOut = true
                            scope.launch {
                                AuthManager.signOutAndAwait(context)
                                isLoggingOut = false
                                onLoggedOut()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isLoggingOut) "Logging out..." else "Logout",
                            fontSize = 12.sp,
                            color = colors.textDark
                        )
                    }
                }
            }

            // SECTION 1: Profile & Language
            if (currentPage == SettingsPage.LANGUAGE) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            // Nova X Max Persona Card
                            SettingsCard(accentColor = HeroPurple) {
                                CardHeader(
                                    label = "Nova X Max • AI Assistant",
                                    subtitle = if (isMaxPlan) {
                                        "Choose default AI — or say 'Nova/Max ko activate karo' anytime"
                                    } else {
                                        "Max Plan mein Max & Nova dono saath mein unlock hote hain"
                                    },
                                    accentColor = HeroPurple
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // MAX option
                                    val maxSelected = selectedPersona == "max"
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                selectedPersona = "max"
                                                prefs.activeAssistantPersona = "max"
                                                WakeWordService.activeInstance?.switchAssistantPersona("max", speakHandoff = true)
                                                OnboardingSyncManager.saveFullUserDetailsBackground(context)
                                            }
                                            .background(if (maxSelected) Color(0x22F3C64F) else W04)
                                            .border(
                                                if (maxSelected) 1.2.dp else 0.7.dp,
                                                if (maxSelected) Color(0xFFF3C64F) else Color(0x28FFFFFF),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 12.dp, vertical = 12.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "MAX",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (maxSelected) Color(0xFFF3C64F) else W100
                                            )
                                            Text(
                                                text = "Female • Warm & Caring",
                                                fontSize = 10.5.sp,
                                                color = W25
                                            )
                                            Text(
                                                text = if (maxSelected) "✓ Active" else "Tap to select",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (maxSelected) Color(0xFF4ADE80) else W25
                                            )
                                        }
                                    }

                                    // NOVA option
                                    val novaSelected = isMaxPlan && selectedPersona == "nova"
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (!isMaxPlan) {
                                                    onOpenSubscription()
                                                } else {
                                                    selectedPersona = "nova"
                                                    prefs.activeAssistantPersona = "nova"
                                                    WakeWordService.activeInstance?.switchAssistantPersona("nova", speakHandoff = true)
                                                    OnboardingSyncManager.saveFullUserDetailsBackground(context)
                                                }
                                            }
                                            .background(if (novaSelected) Color(0x2260A5FA) else W04)
                                            .border(
                                                if (novaSelected) 1.2.dp else 0.7.dp,
                                                if (novaSelected) Color(0xFF60A5FA) else Color(0x28FFFFFF),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 12.dp, vertical = 12.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "NOVA",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (novaSelected) Color(0xFF60A5FA) else W100
                                                )
                                                if (!isMaxPlan) {
                                                    PlanLockPill(badgeText = "MAX", onClick = onOpenSubscription)
                                                }
                                            }
                                            Text(
                                                text = "Male • Sharp & Energetic",
                                                fontSize = 10.5.sp,
                                                color = W25
                                            )
                                            Text(
                                                text = when {
                                                    !isMaxPlan -> "Locked • Max Plan"
                                                    novaSelected -> "✓ Active"
                                                    else -> "Tap to select"
                                                },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    !isMaxPlan -> Color(0xFFF3C64F)
                                                    novaSelected -> Color(0xFF4ADE80)
                                                    else -> W25
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // Nickname Card
                            SettingsCard(accentColor = HeroBlue) {
                                CardHeader(
                                    label = "Your Nickname",
                                    subtitle = "Vash will address you by this nickname instead of Boss",
                                    accentColor = HeroBlue
                                )
                                if (isFreePlan) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onOpenSubscription() }
                                            .background(W04)
                                            .border(0.7.dp, Color(0x55F3C64F), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Boss",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = W100
                                            )
                                            Text(
                                                text = "Free Plan mein call name 'Boss' fixed rehta hai",
                                                fontSize = 11.sp,
                                                color = W25
                                            )
                                        }
                                        PlanLockPill(badgeText = "UPGRADE", onClick = onOpenSubscription)
                                    }
                                } else {
                                    GlassTextField(
                                        value = userName,
                                        onValueChange = { userName = it; nameSaved = false },
                                        placeholder = "e.g. Ankit, Boss, Bhai, Sir"
                                    )
                                    SaveButton(
                                        saved = nameSaved,
                                        label = "Save Nickname",
                                        savedLabel = "✓  Nickname Saved",
                                        onClick = {
                                            prefs.userName = userName.trim()
                                            nameSaved = true
                                            OnboardingSyncManager.saveFullUserDetailsBackground(context)
                                        }
                                    )
                                }
                            }
                            
                            // Language Card
                            SettingsCard(accentColor = HeroCyan) {
                                CardHeader(
                                    label = "Assistant Language",
                                    subtitle = "Vash will respond in this language for prompts, tools, and notifications",
                                    accentColor = HeroCyan
                                )
                                val currentLangObj = INDIAN_LANGUAGES.find { it.name.equals(selectedLanguage, ignoreCase = true) }
                                    ?: LanguageInfo(selectedLanguage, selectedLanguage, "Custom Language")
                                
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(W04, RoundedCornerShape(14.dp))
                                        .border(0.5.dp, W08, RoundedCornerShape(14.dp))
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(remember { MutableInteractionSource() }, null) {
                                            showLanguageDialog = true
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .background(HeroCyan.copy(.10f), CircleShape)
                                                    .border(0.5.dp, HeroCyan.copy(.20f), CircleShape)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Language,
                                                    contentDescription = null,
                                                    tint = HeroCyan,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = "${currentLangObj.name} (${currentLangObj.nativeName})",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = W100
                                                )
                                                Text(
                                                    text = currentLangObj.region,
                                                    fontSize = 10.sp,
                                                    color = W25
                                                )
                                            }
                                        }
                                        Text("Change ❯", fontSize = 11.sp, color = HeroCyan.copy(.85f), fontWeight = FontWeight.Medium)
                                    }
                                }
                            }

                            SaveButton(
                                saved = languageSaved,
                                label = "Save Language",
                                savedLabel = "✓  Language Saved",
                                onClick = {
                                    prefs.language = selectedLanguage
                                    languageSaved = true
                                    onLanguageChanged(selectedLanguage)
                                    OnboardingSyncManager.saveFullUserDetailsBackground(context)
                                }
                            )

                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(HeroCyan.copy(.05f), RoundedCornerShape(12.dp))
                                    .border(0.5.dp, HeroCyan.copy(.12f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    "🌐 Vash ki saari responses is language mein hongi — system prompts, tool messages, notifications, call announcements, sab kuch!",
                                    fontSize = 11.sp,
                                    color = HeroCyan.copy(.65f),
                                    lineHeight = 18.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            // SECTION: Voice & Wake Word (Wake Word Training & Proactive Interaction)
            if (currentPage == SettingsPage.VOICE) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            // Dual-Engine Voice Authentication Card (MAX PLAN EXCLUSIVE)
                            SettingsCard(accentColor = HeroYellow) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = "Voice Authentication (Voice Lock)",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = W100
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = if (isMaxPlan) {
                                                "Sirf aapki aawaaz match hone par hi Hello Max / Nova active hoga. Saara processing phone par private rehta hai."
                                            } else {
                                                "Voice Lock sirf Max Plan mein unlock hota hai — aapki aawaaz ke bina koi aur Max/Nova activate nahi kar sakta."
                                            },
                                            fontSize = 12.sp,
                                            color = W25,
                                            lineHeight = 16.sp
                                        )
                                    }
                                    if (!isMaxPlan) {
                                        PlanLockPill(badgeText = "MAX ONLY", onClick = onOpenSubscription)
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    if (isVoiceAuthEnrolled) SavedGreen.copy(alpha = 0.14f) else HeroYellow.copy(alpha = 0.12f),
                                                    RoundedCornerShape(99.dp)
                                                )
                                                .border(
                                                    0.7.dp,
                                                    if (isVoiceAuthEnrolled) SavedGreen.copy(alpha = 0.45f) else HeroYellow.copy(alpha = 0.35f),
                                                    RoundedCornerShape(99.dp)
                                                )
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = if (isVoiceAuthEnrolled) "ENROLLED ($voiceAuthSampleCount)" else "NOT SET",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isVoiceAuthEnrolled) SavedGreen else HeroYellow
                                            )
                                        }
                                    }
                                }

                                if (isMaxPlan && isVoiceAuthEnrolled) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Enable Voice Lock",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = W100
                                        )
                                        NeumorphicSwitch(
                                            checked = isVoiceAuthEnabled,
                                            onCheckedChange = { checked ->
                                                isVoiceAuthEnabled = checked
                                                prefs.isVoiceAuthEnabled = checked
                                            }
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                            Text(
                                                text = "Require \"Hello Max\" / \"Hello Nova\"",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = W100
                                            )
                                            Text(
                                                text = "Blocks single-word false wakes & improves accuracy",
                                                fontSize = 11.sp,
                                                color = W25
                                            )
                                        }
                                        NeumorphicSwitch(
                                            checked = requireHelloWakePhrase,
                                            onCheckedChange = { checked ->
                                                requireHelloWakePhrase = checked
                                                prefs.requireHelloWakePhrase = checked
                                            }
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "MATCH STRICTNESS",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                        color = W25
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        VoiceAuthSensitivity.entries.forEach { level ->
                                            val selected = voiceAuthSensitivity.equals(level.id, ignoreCase = true)
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (selected) HeroYellow.copy(alpha = 0.20f) else W04)
                                                    .border(
                                                        1.dp,
                                                        if (selected) HeroYellow else Color(0x28FFFFFF),
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable {
                                                        voiceAuthSensitivity = level.id
                                                        prefs.voiceAuthSensitivity = level.id
                                                    }
                                                    .padding(vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = level.label,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (selected) HeroYellow else W100
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                if (!isMaxPlan) {
                                    Button(
                                        onClick = onOpenSubscription,
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = HeroYellow.copy(alpha = 0.16f),
                                            contentColor = HeroYellow
                                        ),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, HeroYellow.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "🔒 Unlock Voice Lock with Max Plan",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { showVoiceAuthEnrollDialog = true },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = HeroYellow, contentColor = Color(0xFF0A0E17))
                                        ) {
                                            Text(
                                                text = if (isVoiceAuthEnrolled) "Re-record" else "Set Up Voice Lock",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        if (isVoiceAuthEnrolled) {
                                            OutlinedButton(
                                                onClick = { showVoiceAuthTestDialog = true },
                                                modifier = Modifier.weight(1f).height(42.dp),
                                                shape = RoundedCornerShape(12.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, HeroCyan.copy(alpha = 0.5f))
                                            ) {
                                                Text(
                                                    text = "Test Voice",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = HeroCyan
                                                )
                                            }
                                        }
                                    }
                                    if (isVoiceAuthEnrolled) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Remove Voice Profile",
                                            fontSize = 11.5.sp,
                                            color = Color(0xFFF87171),
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .align(Alignment.CenterHorizontally)
                                                .clickable {
                                                    showRemoveVoiceLockConfirm = true
                                                }
                                                .padding(vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            // AI Call Screening Add-on Card (30 Unknown Calls/mo • 45s cap)
                            SettingsCard(accentColor = HeroCyan) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = "AI Call Screening (Add-on)",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = W100
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "Unknown callers se Max naam & kaam poochegi (max 45s). Spam silently reject, real caller ring!",
                                            fontSize = 12.sp,
                                            color = W25,
                                            lineHeight = 16.sp
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                if (isCallScreeningAddonActive) SavedGreen.copy(alpha = 0.14f) else HeroYellow.copy(alpha = 0.12f),
                                                RoundedCornerShape(99.dp)
                                            )
                                            .border(
                                                0.7.dp,
                                                if (isCallScreeningAddonActive) SavedGreen.copy(alpha = 0.45f) else HeroYellow.copy(alpha = 0.35f),
                                                RoundedCornerShape(99.dp)
                                            )
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (isCallScreeningAddonActive) {
                                                "${CallScreeningManager.remainingCalls(context)}/${prefs.callScreeningCallsLimit} LEFT"
                                            } else {
                                                "+₹${CallScreeningManager.ADDON_PRICE_INR}/MO"
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCallScreeningAddonActive) SavedGreen else HeroYellow
                                        )
                                    }
                                }

                                if (isCallScreeningAddonActive) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Screen Unknown Calls",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = W100
                                        )
                                        NeumorphicSwitch(
                                            checked = isCallScreeningEnabled,
                                            onCheckedChange = { checked ->
                                                isCallScreeningEnabled = checked
                                                prefs.isCallScreeningEnabled = checked
                                            }
                                        )
                                    }
                                    val usedCalls = prefs.callScreeningCallsUsed
                                    val limitCalls = prefs.callScreeningCallsLimit.coerceAtLeast(1)
                                    Spacer(Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { (usedCalls.toFloat() / limitCalls.toFloat()).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)),
                                        color = HeroCyan,
                                        trackColor = Color.White.copy(alpha = 0.1f)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = if (prefs.callScreeningVirtualNumber.isNotBlank()) {
                                            "Dial once to enable auto-screening: *67*${prefs.callScreeningVirtualNumber}#  (Off: ##67#)"
                                        } else {
                                            "Dial once to enable auto-screening: *67*07948502669#  (Off: ##67#)"
                                        },
                                        fontSize = 11.sp,
                                        color = W25
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = callScreeningOwnerPhone,
                                            onValueChange = { callScreeningOwnerPhone = it.filter { ch -> ch.isDigit() || ch == '+' }.take(13) },
                                            placeholder = { Text("Your 10-digit mobile no.", fontSize = 11.5.sp, color = W25) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = HeroCyan,
                                                unfocusedBorderColor = Color(0x33FFFFFF),
                                                focusedTextColor = W100,
                                                unfocusedTextColor = W100
                                            )
                                        )
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    callScreeningLinkStatus = "Linking…"
                                                    val ok = CallScreeningManager.registerOwnerPhone(
                                                        context = context,
                                                        phone = callScreeningOwnerPhone,
                                                        enabled = isCallScreeningEnabled
                                                    )
                                                    callScreeningLinkStatus = if (ok) "Linked ✓" else "Failed — check number"
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = SavedGreen, contentColor = Color(0xFF0A0E17))
                                        ) {
                                            Text("Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    if (callScreeningLinkStatus.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = callScreeningLinkStatus,
                                            fontSize = 11.sp,
                                            color = if (callScreeningLinkStatus.contains("✓")) SavedGreen else HeroYellow
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { showCallScreeningTestDialog = true },
                                        modifier = Modifier.weight(1f).height(42.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = HeroCyan, contentColor = Color(0xFF0A0E17))
                                    ) {
                                        Text("Test Simulator", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    if (!isCallScreeningAddonActive) {
                                        OutlinedButton(
                                            onClick = { showCallScreeningAddonPrompt = true },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, HeroYellow.copy(alpha = 0.5f))
                                        ) {
                                            Text("Enable Add-on", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = HeroYellow)
                                        }
                                    }
                                }

                                if (screenedCalls.isNotEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "RECENT SCREENED CALLS (${screenedCalls.size})",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                            color = W25
                                        )
                                        Text(
                                            text = "Clear",
                                            fontSize = 11.sp,
                                            color = Color(0xFFF87171),
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable {
                                                CallScreeningManager.clearHistory(context)
                                                screenedCalls = emptyList()
                                            }
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        screenedCalls.take(5).forEach { call ->
                                            val badgeColor = if (call.isRing) SavedGreen else Color(0xFFF87171)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(W04, RoundedCornerShape(10.dp))
                                                    .border(0.6.dp, badgeColor.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${call.callerName} • ${call.callerNumber}",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = W100,
                                                        maxLines = 1
                                                    )
                                                    Text(
                                                        text = if (call.isRing) "RING" else "REJECT",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = badgeColor
                                                    )
                                                }
                                                Text(
                                                    text = call.summary,
                                                    fontSize = 11.sp,
                                                    color = W25,
                                                    lineHeight = 15.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Proactive Idle Check-in Card (Swiggy-style)
                            SettingsCard(accentColor = HeroCyan) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(
                                            text = "Proactive Idle Check-in",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = W100
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Agar Vash on hai aur 5 min tak koi baat nahi hui, toh Vash sirf ek catchy notification bhejkar aapko yaad dilayega (kuch bolega nahi).",
                                            fontSize = 12.sp,
                                            color = W25,
                                            lineHeight = 16.sp
                                        )
                                    }
                                    if (isFreePlan) {
                                        PlanLockPill(badgeText = "BASIC+", onClick = onOpenSubscription)
                                    } else {
                                        NeumorphicSwitch(
                                            checked = isProactiveIdleChatEnabled,
                                            onCheckedChange = { checked ->
                                                isProactiveIdleChatEnabled = checked
                                                prefs.isProactiveIdleChatEnabled = checked
                                            }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))

                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(HeroCyan.copy(.06f), RoundedCornerShape(12.dp))
                                        .border(0.5.dp, HeroCyan.copy(.18f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        "🔔 Jaise Swiggy khane ki yaad dilata hai, waise hi Vash 5 min shaanti rehne par sirf catchy notification bhejega bina aawaaz ke!",
                                        fontSize = 11.5.sp,
                                        color = HeroCyan.copy(.85f),
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            // SECTION 2: SOS & Contacts
            if (currentPage == SettingsPage.SOS_CONTACTS) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            // Priority Contacts Card
                            SettingsCard(accentColor = HeroYellow) {
                                CardHeader(
                                    label = "Priority Contacts",
                                    subtitle = "Prioritize contacts when matching duplicate names",
                                    accentColor = HeroYellow
                                )
                                if (favoriteContacts.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        favoriteContacts.forEach { fav ->
                                            FavoriteContactRow(
                                                contact = fav,
                                                onRemove = {
                                                    prefs.removeFavoriteContact(fav.number)
                                                    favoriteContacts = prefs.getFavoriteContacts()
                                                }
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(HeroYellow.copy(.12f), RoundedCornerShape(12.dp))
                                        .border(0.5.dp, HeroYellow.copy(.30f), RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(remember { MutableInteractionSource() }, null) {
                                            val intent = Intent(Intent.ACTION_PICK).apply {
                                                type = ContactsContract.Contacts.CONTENT_TYPE
                                            }
                                            contactPickerLauncher.launch(intent)
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Star,
                                            contentDescription = null,
                                            tint = HeroYellow.copy(.90f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            "Add Favorite Contact",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = HeroYellow.copy(.90f)
                                        )
                                    }
                                }
                            }
                            
                            // Emergency Contacts Card
                            SettingsCard(accentColor = Color(0xFFEF4444)) {
                                CardHeader(
                                    label = "Emergency Contacts",
                                    subtitle = "SMS alerts containing your location will be sent to these contacts",
                                    accentColor = Color(0xFFEF4444)
                                )
                                if (emergencyContacts.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        emergencyContacts.forEach { contact ->
                                            EmergencyContactRow(
                                                contact = contact,
                                                onRemove = {
                                                    prefs.removeEmergencyContact(contact.number)
                                                    emergencyContacts = prefs.getEmergencyContacts()
                                                }
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFFEF4444).copy(.12f), RoundedCornerShape(12.dp))
                                        .border(0.5.dp, Color(0xFFEF4444).copy(.30f), RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(remember { MutableInteractionSource() }, null) {
                                            val intent = Intent(Intent.ACTION_PICK).apply {
                                                type = ContactsContract.Contacts.CONTENT_TYPE
                                            }
                                            emergencyContactPickerLauncher.launch(intent)
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Phone,
                                            contentDescription = null,
                                            tint = Color(0xFFEF4444).copy(.90f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            "Add Emergency Contact",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFEF4444).copy(.90f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // SECTION: Find My Device
            if (currentPage == SettingsPage.FIND_MY_DEVICE) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            SettingsCard(accentColor = HeroGreen) {
                                CardHeader(
                                    label = "Find My Device Service",
                                    subtitle = "Trigger location & auto speaker callback via incoming message",
                                    accentColor = HeroGreen
                                )

                                // Master On/Off Switch Row
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .neumorphicCard(12)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.LocationOn,
                                                contentDescription = null,
                                                tint = if (findMyDeviceEnabled) HeroGreen else W100,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                if (findMyDeviceEnabled) "Find My Device Enabled" else "Find My Device Off",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (findMyDeviceEnabled) HeroGreen else W100
                                            )
                                            Text(
                                                if (findMyDeviceEnabled) "Listening for emergency trigger messages" else "Emergency triggers are inactive",
                                                fontSize = 11.sp,
                                                color = W25
                                            )
                                        }
                                    }
                                    if (!isProOrMax) {
                                        PlanLockPill(badgeText = "STANDARD+", onClick = onOpenSubscription)
                                    } else {
                                        NeumorphicSwitch(
                                            checked = findMyDeviceEnabled,
                                            onCheckedChange = { active ->
                                                findMyDeviceEnabled = active
                                                prefs.findMyDeviceEnabled = active
                                            }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))

                                // Explanation: "Kaise Kaam Karta Hai"
                                CardHeader(
                                    label = "Kaise Kaam Karta Hai",
                                    subtitle = "Fast direct on-device response without Gemini AI delay",
                                    accentColor = HeroCyan
                                )

                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(HeroCyan.copy(.06f), RoundedCornerShape(14.dp))
                                        .border(0.5.dp, HeroCyan.copy(.18f), RoundedCornerShape(14.dp))
                                        .padding(14.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "📲 1. Trigger Message\nKoi bhi is phone par SMS ya message me 'help max', 'max help' ya aapka custom keyword bhejta hai.",
                                            fontSize = 11.5.sp,
                                            color = W100.copy(alpha = 0.9f),
                                            lineHeight = 17.sp
                                        )
                                        Text(
                                            "📍 2. Live GPS & Battery SMS\nPhone turant current battery % aur live location link (Google Maps + Area address) sender ko SMS dwara bhej deta hai.",
                                            fontSize = 11.5.sp,
                                            color = W100.copy(alpha = 0.9f),
                                            lineHeight = 17.sp
                                        )
                                        Text(
                                            "📞 3. Automatic Loudspeaker Call\nSMS send hote hi sender ke number par loudspeaker par automatic call connect kar deta hai.",
                                            fontSize = 11.5.sp,
                                            color = W100.copy(alpha = 0.9f),
                                            lineHeight = 17.sp
                                        )
                                        Text(
                                            "🔒 4. Screen Off & Locked Ready\nYeh feature phone locked hone ya screen off hone par bhi direct hardware level par turant execute hota hai.",
                                            fontSize = 11.5.sp,
                                            color = HeroGreen,
                                            fontWeight = FontWeight.Medium,
                                            lineHeight = 17.sp
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))

                                // Trigger Keywords Card Section
                                CardHeader(
                                    label = "Trigger Keywords",
                                    subtitle = "Permanent fixed commands and optional custom secret keyword",
                                    accentColor = HeroPurple
                                )

                                Text(
                                    "Permanent Built-in Triggers (Always Active):",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = W25
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .background(HeroPurple.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                            .border(0.5.dp, HeroPurple.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            "help max  🔒 (Fixed)",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = HeroPurple
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(HeroPurple.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                            .border(0.5.dp, HeroPurple.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            "max help  🔒 (Fixed)",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = HeroPurple
                                        )
                                    }
                                }

                                Spacer(Modifier.height(2.dp))

                                Text(
                                    "Custom Trigger Keyword (Optional):",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = W25
                                )

                                GlassTextField(
                                    value = findMyDeviceCustomPhrase,
                                    onValueChange = {
                                        findMyDeviceCustomPhrase = it
                                        findMyDevicePhraseSaved = false
                                    },
                                    placeholder = "e.g. find my phone, lost device, emergency alert"
                                )

                                SaveButton(
                                    saved = findMyDevicePhraseSaved,
                                    label = "Save Custom Keyword",
                                    savedLabel = "✓  Custom Keyword Saved",
                                    onClick = {
                                        prefs.findMyDeviceCustomPhrase = findMyDeviceCustomPhrase.trim()
                                        findMyDevicePhraseSaved = true
                                    }
                                )

                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(HeroPurple.copy(.05f), RoundedCornerShape(10.dp))
                                        .border(0.5.dp, HeroPurple.copy(.15f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        "💡 'help max' aur 'max help' hamesha active rahenge. Agar aap apna secret keyword set karte hain, toh phone dono par respond karega.",
                                        fontSize = 10.5.sp,
                                        color = HeroPurple.copy(.8f),
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // SECTION 3: Tools & Behavior
            if (currentPage == SettingsPage.TOOLS_BEHAVIOR) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            // Call & Timeout Card
                            SettingsCard(accentColor = HeroGreen) {
                                CardHeader(
                                    label = "Incoming Call Control",
                                    subtitle = "Choose how Vash responds to incoming calls",
                                    accentColor = HeroGreen
                                )
                                CallControlToggleRow(
                                    checked = callControl,
                                    onToggle = {
                                        callControl = it
                                        prefs.callControlEnabled = it
                                    }
                                )
                                
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))
                                
                                CardHeader(
                                    label = "Active Timeout",
                                    subtitle = "Timeout duration for active voice listening",
                                    accentColor = HeroPurple
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Active Duration",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = W100.copy(.7f)
                                    )
                                    Text(
                                        "$maxActiveTimeout seconds",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HeroPurple
                                    )
                                }
                                Slider(
                                    value = maxActiveTimeout.toFloat(),
                                    onValueChange = {
                                        maxActiveTimeout = it.toInt()
                                        timeoutSaved = false
                                    },
                                    valueRange = 10f..60f,
                                    steps = 50,
                                    colors = SliderDefaults.colors(
                                        thumbColor = W100,
                                        activeTrackColor = HeroPurple,
                                        inactiveTrackColor = W10,
                                        activeTickColor = Color.Transparent,
                                        inactiveTickColor = Color.Transparent
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                SaveButton(
                                    saved = timeoutSaved,
                                    label = "Save Timeout",
                                    savedLabel = "✓  Timeout Saved",
                                    onClick = {
                                        prefs.maxActiveTimeout = maxActiveTimeout
                                        timeoutSaved = true
                                    }
                                )
                            }

                            // Smart Driving Mode Card
                            SettingsCard(accentColor = HeroOrange) {
                                CardHeader(
                                    label = "Smart Driving Mode",
                                    subtitle = "Auto-reject incoming calls and auto-reply via SMS while driving",
                                    accentColor = HeroOrange
                                )

                                // Driving Mode Master Toggle
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .neumorphicCard(12)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DirectionsCar,
                                                contentDescription = null,
                                                tint = if (isDrivingModeActive) HeroOrange else W100,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                if (isDrivingModeActive) "Driving Mode Active" else "Driving Mode Off",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isDrivingModeActive) HeroOrange else W100
                                            )
                                            Text(
                                                if (isDrivingModeActive) "Calls auto-rejected, SMS reply enabled" else "Hands-free call silencing during drives",
                                                fontSize = 11.sp,
                                                color = W25
                                            )
                                        }
                                    }
                                    if (!isProOrMax) {
                                        PlanLockPill(badgeText = "STANDARD+", onClick = onOpenSubscription)
                                    } else {
                                        NeumorphicSwitch(
                                            checked = isDrivingModeActive,
                                            onCheckedChange = { active ->
                                                isDrivingModeActive = active
                                                prefs.isDrivingModeActive = active
                                                if (active) {
                                                    prefs.drivingModeMissedCalls = "[]"
                                                    drivingMissedCallsJson = "[]"
                                                }
                                            }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))

                                // Auto SMS Reply Toggle
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .background(W04, RoundedCornerShape(10.dp))
                                                .border(0.5.dp, Color(0x33000000), RoundedCornerShape(10.dp))
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Sms,
                                                contentDescription = null,
                                                tint = W100,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Column {
                                            Text("SMS Auto-Reply", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = W100)
                                            Text("Send SMS informing callers you are driving", fontSize = 10.5.sp, color = W25)
                                        }
                                    }
                                    NeumorphicSwitch(
                                        checked = drivingModeAutoReply,
                                        onCheckedChange = {
                                            drivingModeAutoReply = it
                                            prefs.drivingModeAutoReply = it
                                        }
                                    )
                                }

                                if (drivingModeAutoReply) {
                                    Spacer(Modifier.height(4.dp))
                                    CardHeader(
                                        label = "Custom Auto-Reply Text",
                                        subtitle = "Leave blank for smart default emergency reply",
                                        accentColor = HeroOrange
                                    )
                                    GlassTextField(
                                        value = drivingModeCustomMsg,
                                        onValueChange = {
                                            drivingModeCustomMsg = it
                                            drivingModeMsgSaved = false
                                        },
                                        placeholder = "e.g. Boss is driving right now please wait"
                                    )
                                    SaveButton(
                                        saved = drivingModeMsgSaved,
                                        label = "Save Auto-Reply Message",
                                        savedLabel = "✓ Message Saved",
                                        onClick = {
                                            prefs.drivingModeCustomMessage = drivingModeCustomMsg.trim()
                                            drivingModeMsgSaved = true
                                        }
                                    )
                                }

                                // Missed calls log during driving
                                val missedCallsList = remember(drivingMissedCallsJson, isDrivingModeActive) {
                                    try {
                                        val json = org.json.JSONArray(prefs.drivingModeMissedCalls)
                                        val list = mutableListOf<Triple<String, String, Int>>()
                                        for (i in 0 until json.length()) {
                                            val obj = json.getJSONObject(i)
                                            val name = obj.optString("name", "Unknown")
                                            val num = obj.optString("number", "")
                                            val count = obj.optInt("count", 1)
                                            list.add(Triple(name, num, count))
                                        }
                                        list
                                    } catch (e: Exception) {
                                        emptyList<Triple<String, String, Int>>()
                                    }
                                }

                                if (missedCallsList.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                    Spacer(Modifier.height(4.dp))

                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Missed Calls During Driving (${missedCallsList.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = HeroOrange
                                        )
                                        Text(
                                            "Clear Log",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFEF4444),
                                            modifier = Modifier
                                                .clickable {
                                                    prefs.drivingModeMissedCalls = "[]"
                                                    drivingMissedCallsJson = "[]"
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        missedCallsList.forEach { (name, num, count) ->
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .background(W04, RoundedCornerShape(10.dp))
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column {
                                                    Text(name, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = W100)
                                                    if (num.isNotBlank() && num != name) {
                                                        Text(num, fontSize = 10.sp, color = W25)
                                                    }
                                                }
                                                Text(
                                                    "$count call${if (count > 1) "s" else ""}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = HeroOrange
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // WhatsApp Away Auto-Reply Card
                            SettingsCard(accentColor = HeroGreen) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .neumorphicCard(12)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Chat,
                                                contentDescription = null,
                                                tint = if (whatsAppAwayAutoReply) HeroGreen else W100,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                if (whatsAppAwayAutoReply) "WhatsApp Away Reply Active" else "WhatsApp Away Reply Off",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (whatsAppAwayAutoReply) HeroGreen else W100
                                            )
                                            Text(
                                                if (whatsAppAwayAutoReply) "Auto-replies when phone is locked or screen off" else "Reply automatically when you aren't using your phone",
                                                fontSize = 11.sp,
                                                color = W25
                                            )
                                        }
                                    }
                                    if (isFreePlan) {
                                        PlanLockPill(badgeText = "BASIC+", onClick = onOpenSubscription)
                                    } else {
                                        NeumorphicSwitch(
                                            checked = whatsAppAwayAutoReply,
                                            onCheckedChange = { enabled ->
                                                whatsAppAwayAutoReply = enabled
                                                prefs.whatsAppAwayAutoReply = enabled
                                            }
                                        )
                                    }
                                }

                                if (whatsAppAwayAutoReply) {
                                    Spacer(Modifier.height(4.dp))
                                    CardHeader(
                                        label = "Custom Away Reply Text",
                                        subtitle = "Leave blank for default: \"${prefs.callName} abhi phone nahi use kar rahe hain, main yeh message unko bata dunga.\"",
                                        accentColor = HeroGreen
                                    )
                                    GlassTextField(
                                        value = whatsAppAwayCustomMsg,
                                        onValueChange = {
                                            whatsAppAwayCustomMsg = it
                                            whatsAppAwayMsgSaved = false
                                        },
                                        placeholder = "e.g. ${prefs.callName} abhi phone nahi use kar rahe hain..."
                                    )
                                    SaveButton(
                                        saved = whatsAppAwayMsgSaved,
                                        label = "Save Away Reply",
                                        savedLabel = "✓ Message Saved",
                                        onClick = {
                                            prefs.whatsAppAwayCustomMessage = whatsAppAwayCustomMsg.trim()
                                            whatsAppAwayMsgSaved = true
                                        }
                                    )
                                }
                            }
                            
                            // Tool Permissions Card
                            SettingsCard(accentColor = HeroOrange) {
                                CardHeader(
                                    label = "Control Tools",
                                    subtitle = "Enable or disable assistant capabilities",
                                    accentColor = HeroOrange
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ToolToggleRow(Icons.Outlined.DirectionsCar, "Driving Mode", "Auto-reject calls & SMS reply", toolDrivingMode, { toolDrivingMode = it; prefs.toolDrivingMode = it }, HeroOrange, locked = !isProOrMax, lockBadge = "STANDARD+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(
                                        Icons.Outlined.Phone,
                                        "Call Announce",
                                        "Announce incoming caller name (off by default, no auto-answer)",
                                        toolCallAnnounce,
                                        { enabled ->
                                            if (enabled && !prefs.notificationConsentGranted) {
                                                pendingNotifAction = {
                                                    toolCallAnnounce = true
                                                    prefs.toolCallAnnounce = true
                                                }
                                                showNotificationDisclosure = true
                                            } else {
                                                toolCallAnnounce = enabled
                                                prefs.toolCallAnnounce = enabled
                                            }
                                        },
                                        HeroGreen,
                                        locked = isFreePlan,
                                        lockBadge = "BASIC+",
                                        onLockedClick = onOpenSubscription
                                    )
                                    ToolToggleRow(
                                        Icons.Outlined.Notifications,
                                        "Notifications",
                                        "Announce sender & app name (off by default, no auto-reply)",
                                        toolNotifications,
                                        { enabled ->
                                            if (enabled && !prefs.notificationConsentGranted) {
                                                pendingNotifAction = {
                                                    toolNotifications = true
                                                    prefs.toolNotifications = true
                                                }
                                                showNotificationDisclosure = true
                                            } else {
                                                toolNotifications = enabled
                                                prefs.toolNotifications = enabled
                                            }
                                        },
                                        HeroPink,
                                        locked = isFreePlan,
                                        lockBadge = "BASIC+",
                                        onLockedClick = onOpenSubscription
                                    )
                                    ToolToggleRow(
                                        Icons.Outlined.VolumeUp,
                                        "Read messages aloud",
                                        "When ON, message text is sent to Google Gemini to speak aloud (OTP & banking blocked)",
                                        readMessageTextAloud,
                                        { enabled ->
                                            if (enabled && !prefs.notificationConsentGranted) {
                                                pendingNotifAction = {
                                                    readMessageTextAloud = true
                                                    prefs.readMessageTextAloud = true
                                                }
                                                showNotificationDisclosure = true
                                            } else {
                                                readMessageTextAloud = enabled
                                                prefs.readMessageTextAloud = enabled
                                            }
                                        },
                                        HeroPink,
                                        locked = isFreePlan,
                                        lockBadge = "BASIC+",
                                        onLockedClick = onOpenSubscription
                                    )
                                    val notifColors = LocalAppColors.current
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (readMessageTextAloud) {
                                                "Message text is enabled: caller/sender name, app name, and message text are sent to Google Gemini (OTP & banking blocked)."
                                            } else {
                                                "Only caller/sender name and app name are sent to Google Gemini. Message text stays on-device."
                                            },
                                            fontSize = 11.sp,
                                            color = notifColors.textMuted,
                                            lineHeight = 15.sp
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF10B981).copy(alpha = 0.08f))
                                                .border(
                                                    width = 0.8.dp,
                                                    color = Color(0xFF10B981).copy(alpha = 0.28f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Lock,
                                                contentDescription = null,
                                                tint = Color(0xFF10B981),
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "Privacy Note: Hum koi bhi notification store nahi karte. Aapka data kahin save nahi hota aur privacy fully secure rehti hai.",
                                                fontSize = 10.5.sp,
                                                color = notifColors.textMuted,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                    ToolToggleRow(Icons.Outlined.CameraAlt, "Camera", "Camera & photo control", toolCamera, { toolCamera = it; prefs.toolCamera = it }, HeroBlue, locked = !isProOrMax, lockBadge = "STANDARD+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Lightbulb, "Flashlight", "Torch control", toolFlashlight, { toolFlashlight = it; prefs.toolFlashlight = it }, HeroPurple)
                                    ToolToggleRow(Icons.Outlined.Chat, "WhatsApp", "WhatsApp messages", toolWhatsApp, { toolWhatsApp = it; prefs.toolWhatsApp = it }, HeroGreen, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Sms, "SMS", "Send text messages", toolSMS, { toolSMS = it; prefs.toolSMS = it }, HeroBlue, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Map, "Maps", "Navigation & places", toolMaps, { toolMaps = it; prefs.toolMaps = it }, HeroPink, locked = !isProOrMax, lockBadge = "STANDARD+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.PlayArrow, "YouTube", "Video search & play", toolYouTube, { toolYouTube = it; prefs.toolYouTube = it }, Color(0xFFFF0000), locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.VolumeUp, "Volume Control", "Audio adjust control", toolVolumeControl, { toolVolumeControl = it; prefs.toolVolumeControl = it }, HeroOrange, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.WbSunny, "Brightness", "Screen brightness", toolBrightnessControl, { toolBrightnessControl = it; prefs.toolBrightnessControl = it }, HeroPurple, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Wifi, "Network Toggles", "WiFi/Bluetooth controls", toolNetworkToggles, { toolNetworkToggles = it; prefs.toolNetworkToggles = it }, HeroBlue, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.AccessTime, "Reminders", "Time-based alarms", toolReminders, { toolReminders = it; prefs.toolReminders = it }, HeroGreen, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.MusicNote, "Spotify", "Music playback controls", toolSpotify, { toolSpotify = it; prefs.toolSpotify = it }, Color(0xFF1DB954), locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Phone, "Phone Calls", "Make phone calls (Free)", toolPhoneCalls, { toolPhoneCalls = it; prefs.toolPhoneCalls = it }, HeroPink)
                                    ToolToggleRow(Icons.Outlined.Info, "System Info", "Device stats info", toolSystemInfo, { toolSystemInfo = it; prefs.toolSystemInfo = it }, HeroPurple, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.WbSunny, "Weather", "Current weather stats", toolWeather, { toolWeather = it; prefs.toolWeather = it }, HeroBlue, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Map, "Location", "GPS location query", toolLocation, { toolLocation = it; prefs.toolLocation = it }, HeroOrange, locked = !isProOrMax, lockBadge = "STANDARD+", onLockedClick = onOpenSubscription)
                                    ToolToggleRow(Icons.Outlined.Person, "App Launcher", "Launch installed apps", toolAppLauncher, { toolAppLauncher = it; prefs.toolAppLauncher = it }, HeroGreen, locked = isFreePlan, lockBadge = "BASIC+", onLockedClick = onOpenSubscription)
                                }
                            }
                        }
                    }
                }
            }

            // SECTION 4: Screen Awareness
            if (currentPage == SettingsPage.SCREEN_AWARENESS) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            // Look-Away Privacy Shield Card (Live Service + Start/Stop + Test Angles)
                            SettingsCard(accentColor = Color(0xFF0E8AA8)) {
                                val shieldRunning = privacyShieldStatus == PrivacyShieldRunStatus.ACTIVE
                                val shieldPaused = privacyShieldStatus == PrivacyShieldRunStatus.PAUSED
                                val statusColor = when (privacyShieldStatus) {
                                    PrivacyShieldRunStatus.ACTIVE -> Color(0xFF30D158)
                                    PrivacyShieldRunStatus.PAUSED, PrivacyShieldRunStatus.BLOCKED_BG -> Color(0xFFF3C64F)
                                    PrivacyShieldRunStatus.STOPPED -> Color(0xFF8E8E93)
                                }
                                val statusLabel = when (privacyShieldStatus) {
                                    PrivacyShieldRunStatus.ACTIVE -> "ACTIVE"
                                    PrivacyShieldRunStatus.PAUSED -> "PAUSED"
                                    PrivacyShieldRunStatus.BLOCKED_BG -> "TAP TO START"
                                    PrivacyShieldRunStatus.STOPPED -> "STOPPED"
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Privacy Shield",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = W100
                                        )
                                        Text(
                                            "On-device front camera • auto blackout when you look away",
                                            fontSize = 11.5.sp,
                                            color = W25
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(statusColor.copy(alpha = 0.16f))
                                            .border(0.7.dp, statusColor.copy(alpha = 0.5f), CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = statusLabel,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = statusColor,
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                }

                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Enable Privacy Shield",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = W100
                                    )
                                    LiquidSwitch(
                                        checked = privacyShieldEnabled,
                                        activeColor = Color(0xFF0E8AA8),
                                        onCheckedChange = { wantEnable ->
                                            if (wantEnable) {
                                                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                                    context,
                                                    android.Manifest.permission.CAMERA
                                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                                if (granted) {
                                                    privacyShieldEnabled = true
                                                    prefs.privacyShieldEnabled = true
                                                    PrivacyShieldService.startSafely(context)
                                                } else {
                                                    showPrivacyShieldDisclosure = true
                                                }
                                            } else {
                                                privacyShieldEnabled = false
                                                prefs.privacyShieldEnabled = false
                                                PrivacyShieldService.stop(context)
                                            }
                                        }
                                    )
                                }

                                Text(
                                    text = "Sensitivity (${privacyShieldSensitivity.label}: ±${privacyShieldSensitivity.awayYaw.toInt()}° / ±${privacyShieldSensitivity.awayPitch.toInt()}°)",
                                    fontSize = 12.sp,
                                    color = W25
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PrivacySensitivity.entries.forEach { preset ->
                                        val active = privacyShieldSensitivity == preset
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(
                                                    if (active) Color(0xFF0E8AA8)
                                                    else Color.White.copy(alpha = if (LocalAppColors.current.isDark) 0.08f else 0.7f)
                                                )
                                                .border(
                                                    0.8.dp,
                                                    if (active) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                                                    RoundedCornerShape(18.dp)
                                                )
                                                .clickable {
                                                    privacyShieldSensitivity = preset
                                                    prefs.privacyShieldSensitivity = preset.name
                                                    if (shieldRunning) {
                                                        PrivacyShieldService.sendAction(context, PrivacyShieldService.ACTION_RESUME)
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = preset.label,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                color = if (active) Color.White else W100
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    LiquidButton(
                                        onClick = {
                                            if (shieldRunning || shieldPaused) {
                                                privacyShieldEnabled = false
                                                PrivacyShieldService.stop(context)
                                            } else {
                                                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                                    context,
                                                    android.Manifest.permission.CAMERA
                                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                                if (granted) {
                                                    privacyShieldEnabled = true
                                                    prefs.privacyShieldEnabled = true
                                                    PrivacyShieldService.startSafely(context)
                                                } else {
                                                    showPrivacyShieldDisclosure = true
                                                }
                                            }
                                        },
                                        isPrimaryGold = !(shieldRunning || shieldPaused),
                                        modifier = Modifier.weight(1f),
                                        height = 44.dp,
                                        cornerRadius = 22.dp
                                    ) {
                                        Text(
                                            text = if (shieldRunning || shieldPaused) "Stop Shield" else "Start Shield",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (shieldRunning || shieldPaused) Color(0xFFFF453A) else Color(0xFF0A0B10)
                                        )
                                    }

                                    LiquidButton(
                                        onClick = { showPrivacyShieldTest = true },
                                        modifier = Modifier.weight(1f),
                                        height = 44.dp,
                                        cornerRadius = 22.dp
                                    ) {
                                        Text(
                                            text = "Test Angles",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = W100
                                        )
                                    }
                                }
                            }

                            // Screen Awareness Config Card
                            SettingsCard(accentColor = HeroGreen) {
                                CardHeader(
                                    label = "Continuous Monitoring",
                                    subtitle = "Allow Vash to read and reason about your screen in real-time",
                                    accentColor = HeroGreen
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Enable Screen Awareness", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = W100)
                                    if (!isProOrMax) {
                                        PlanLockPill(badgeText = "STANDARD+", onClick = onOpenSubscription)
                                    } else {
                                        NeumorphicSwitch(
                                            checked = screenAwarenessEnabled,
                                            onCheckedChange = {
                                                screenAwarenessEnabled = it
                                                prefs.screenAwarenessEnabled = it
                                                val service = WakeWordService.activeInstance
                                                if (service != null) {
                                                    if (it) service.startScreenMonitor() else service.stopScreenMonitor()
                                                }
                                            }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))

                                CardHeader(
                                    label = "Adaptive Sampling",
                                    subtitle = "Dynamically adjust capturing interval to save battery and network bandwidth",
                                    accentColor = HeroBlue
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Enable Adaptive Sampling", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = W100)
                                    NeumorphicSwitch(
                                        checked = adaptiveSamplingEnabled,
                                        onCheckedChange = {
                                            adaptiveSamplingEnabled = it
                                            prefs.adaptiveSamplingEnabled = it
                                        }
                                    )
                                }

                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))

                                CardHeader(
                                    label = "Selected Display",
                                    subtitle = "ID of the screen display to monitor (Default is 0)",
                                    accentColor = HeroCyan
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GlassTextField(
                                        modifier = Modifier.weight(1f),
                                        value = selectedDisplayId.toString(),
                                        onValueChange = {
                                            val id = it.toIntOrNull() ?: 0
                                            selectedDisplayId = id
                                            displaySaved = false
                                        },
                                        placeholder = "e.g. 0",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                    )
                                }
                                SaveButton(
                                    saved = displaySaved,
                                    label = "Save Display",
                                    savedLabel = "✓ Display Saved",
                                    onClick = {
                                        prefs.selectedDisplayId = selectedDisplayId
                                        displaySaved = true
                                    }
                                )

                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(W10))
                                Spacer(Modifier.height(4.dp))

                                CardHeader(
                                    label = "JPEG Quality",
                                    subtitle = "Higher quality sends clearer details but uses more data",
                                    accentColor = HeroPink
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Compression Quality",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = W100.copy(.7f)
                                    )
                                    Text(
                                        "$screenMonitorQuality%",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HeroPink
                                    )
                                }
                                Slider(
                                    value = screenMonitorQuality.toFloat(),
                                    onValueChange = {
                                        screenMonitorQuality = it.toInt()
                                        qualitySaved = false
                                    },
                                    valueRange = 10f..100f,
                                    steps = 9,
                                    colors = SliderDefaults.colors(
                                        thumbColor = W100,
                                        activeTrackColor = HeroPink,
                                        inactiveTrackColor = W10,
                                        activeTickColor = Color.Transparent,
                                        inactiveTickColor = Color.Transparent
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                SaveButton(
                                    saved = qualitySaved,
                                    label = "Save Quality",
                                    savedLabel = "✓ Quality Saved",
                                    onClick = {
                                        prefs.screenMonitorQuality = screenMonitorQuality
                                        qualitySaved = true
                                    }
                                )
                            }

                            // Real-time Visual Diagnostics Card
                            SettingsCard(accentColor = HeroCyan) {
                                CardHeader(
                                    label = "Visual Telemetry",
                                    subtitle = "Live feed diagnostics from background screen pipeline",
                                    accentColor = HeroCyan
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Status", fontSize = 12.sp, color = W25)
                                        val isServiceActive = MJAccessibilityService.instance != null
                                        val statusColor = when {
                                            !isServiceActive -> Color(0xFFF44336)
                                            WakeWordService.screenMonitorState.value == "ACTIVE" -> Color(0xFF4CAF50)
                                            WakeWordService.screenMonitorState.value == "PAUSED" -> Color(0xFFFF9800)
                                            WakeWordService.screenMonitorState.value == "ERROR" -> Color(0xFFF44336)
                                            else -> W100
                                        }
                                        val statusText = when {
                                            !isServiceActive -> "ERROR (Accessibility Off)"
                                            else -> WakeWordService.screenMonitorState.value
                                        }
                                        Text(statusText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = statusColor)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Active Resolution", fontSize = 12.sp, color = W25)
                                        Text(WakeWordService.diagnosticsResolution.value, fontSize = 12.sp, color = W100)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Captured FPS", fontSize = 12.sp, color = W25)
                                        Text("${WakeWordService.diagnosticsCapturedFps.value}", fontSize = 12.sp, color = W100)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Sent FPS", fontSize = 12.sp, color = W25)
                                        Text("${WakeWordService.diagnosticsSentFps.value}", fontSize = 12.sp, color = W100)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Skipped FPS", fontSize = 12.sp, color = W25)
                                        Text("${WakeWordService.diagnosticsSkippedFps.value}", fontSize = 12.sp, color = W100)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Screen Change Score", fontSize = 12.sp, color = W25)
                                        Text(String.format(java.util.Locale.US, "%.2f%%", WakeWordService.diagnosticsChangeScore.value * 100), fontSize = 12.sp, color = W100)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Visual Latency", fontSize = 12.sp, color = W25)
                                        Text("${WakeWordService.diagnosticsLatencyMs.value} ms", fontSize = 12.sp, color = W100)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // SECTION 4.5: Phone & Device Control Hub
            if (currentPage == SettingsPage.PHONE_CONTROL) item {
                val isExpanded = true
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
                    ) {
                        val audioManager = remember {
                            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        }
                        val maxMediaVol = remember {
                            audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                        }
                        val maxRingVol = remember {
                            audioManager?.getStreamMaxVolume(AudioManager.STREAM_RING)?.coerceAtLeast(1) ?: 7
                        }

                        var mediaVolFraction by remember {
                            mutableFloatStateOf(
                                (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.toFloat() ?: 7f) / maxMediaVol.toFloat()
                            )
                        }
                        var ringVolFraction by remember {
                            mutableFloatStateOf(
                                (audioManager?.getStreamVolume(AudioManager.STREAM_RING)?.toFloat() ?: 5f) / maxRingVol.toFloat()
                            )
                        }
                        var ringerMode by remember {
                            mutableIntStateOf(audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL)
                        }
                        var torchOn by remember { mutableStateOf(false) }
                        var brightnessFraction by remember {
                            val currentB = try {
                                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                            } catch (_: Exception) { 128 }
                            mutableFloatStateOf((currentB / 255f).coerceIn(0.05f, 1f))
                        }
                        var autoBrightness by remember {
                            val mode = try {
                                Settings.System.getInt(
                                    context.contentResolver,
                                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                                )
                            } catch (_: Exception) { Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC }
                            mutableStateOf(mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                        }
                        var ttsSpeed by remember { mutableFloatStateOf(prefs.offlineTtsSpeed) }

                        val isAccessibilityOn = MJAccessibilityService.instance != null
                        val isNotifAccessOn = MJNotificationListener.instance != null
                        val isOverlayOn = Settings.canDrawOverlays(context)
                        val isBatteryUnrestricted = remember(isExpanded) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                                    ?.isIgnoringBatteryOptimizations(context.packageName) == true
                            } else true
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            // 1. Hardware & Connectivity Quick Controls
                            SettingsCard(accentColor = HeroCyan) {
                                CardHeader(
                                    label = "Quick Hardware & Connectivity",
                                    subtitle = "Control phone hardware & wireless settings directly",
                                    accentColor = HeroCyan
                                )

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    QuickControlChip(
                                        label = "Wi-Fi",
                                        accentColor = HeroBlue,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                Intent(Settings.Panel.ACTION_WIFI)
                                            } else {
                                                Intent(Settings.ACTION_WIFI_SETTINGS)
                                            }
                                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(intent)
                                        }
                                    )
                                    QuickControlChip(
                                        label = "Bluetooth",
                                        accentColor = HeroCyan,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            NetworkToggleManager.toggleBluetooth(context) { ok ->
                                                Toast.makeText(
                                                    context,
                                                    if (ok) "Bluetooth toggled" else "Bluetooth settings opened",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                    QuickControlChip(
                                        label = if (torchOn) "Torch ON" else "Torch OFF",
                                        accentColor = if (torchOn) HeroYellow else HeroPurple,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val fm = FlashlightManager(context.applicationContext)
                                            torchOn = !torchOn
                                            if (torchOn) fm.turnOn() else fm.turnOff()
                                        }
                                    )
                                }

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    QuickControlChip(
                                        label = "Mobile Data",
                                        accentColor = HeroGreen,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                        }
                                    )
                                    QuickControlChip(
                                        label = "Hotspot",
                                        accentColor = HeroOrange,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }
                                    )
                                    QuickControlChip(
                                        label = "Airplane",
                                        accentColor = HeroPink,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }
                                    )
                                }

                                // Sound Mode Selector (Normal / Vibrate / Silent)
                                Text("Sound Profile", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = W100)
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val modes = listOf(
                                        Triple("Ring", AudioManager.RINGER_MODE_NORMAL, HeroGreen),
                                        Triple("Vibrate", AudioManager.RINGER_MODE_VIBRATE, HeroYellow),
                                        Triple("Silent", AudioManager.RINGER_MODE_SILENT, HeroPink)
                                    )
                                    modes.forEach { (title, modeVal, color) ->
                                        val selected = ringerMode == modeVal
                                        QuickControlChip(
                                            label = if (selected) "✓ $title" else title,
                                            accentColor = if (selected) color else W25,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                try {
                                                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
                                                    if (modeVal == AudioManager.RINGER_MODE_SILENT &&
                                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                                                        nm != null && !nm.isNotificationPolicyAccessGranted
                                                    ) {
                                                        context.startActivity(
                                                            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        )
                                                        Toast.makeText(context, "Do Not Disturb access allow karein", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        audioManager?.ringerMode = modeVal
                                                        ringerMode = modeVal
                                                    }
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, "Sound mode change failed: ${e.message}", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            // 2. Live Volume & Display Brightness Card
                            SettingsCard(accentColor = HeroBlue) {
                                CardHeader(
                                    label = "Audio & Display Controls",
                                    subtitle = "Adjust phone volume & screen brightness in real time",
                                    accentColor = HeroBlue
                                )

                                // Media Volume
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Media Volume", fontSize = 13.sp, color = W100)
                                    Text("${(mediaVolFraction * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HeroBlue)
                                }
                                Slider(
                                    value = mediaVolFraction,
                                    onValueChange = { frac ->
                                        mediaVolFraction = frac
                                        val vol = (frac * maxMediaVol).toInt().coerceIn(0, maxMediaVol)
                                        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = HeroBlue,
                                        activeTrackColor = HeroBlue,
                                        inactiveTrackColor = W25.copy(alpha = 0.2f)
                                    )
                                )

                                // Ring Volume
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Ringtone Volume", fontSize = 13.sp, color = W100)
                                    Text("${(ringVolFraction * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HeroGreen)
                                }
                                Slider(
                                    value = ringVolFraction,
                                    onValueChange = { frac ->
                                        ringVolFraction = frac
                                        val vol = (frac * maxRingVol).toInt().coerceIn(0, maxRingVol)
                                        try {
                                            audioManager?.setStreamVolume(AudioManager.STREAM_RING, vol, 0)
                                        } catch (_: Exception) {}
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = HeroGreen,
                                        activeTrackColor = HeroGreen,
                                        inactiveTrackColor = W25.copy(alpha = 0.2f)
                                    )
                                )

                                // Screen Brightness + Auto Brightness
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Auto Brightness", fontSize = 13.sp, color = W100)
                                        Text("Adaptive screen brightness", fontSize = 11.sp, color = W25)
                                    }
                                    LiquidSwitch(
                                        checked = autoBrightness,
                                        onCheckedChange = { enabled ->
                                            if (!Settings.System.canWrite(context)) {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                                Toast.makeText(context, "Modify System Settings permission allow karein", Toast.LENGTH_SHORT).show()
                                            } else {
                                                autoBrightness = enabled
                                                Settings.System.putInt(
                                                    context.contentResolver,
                                                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                                                    if (enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                                                )
                                            }
                                        },
                                        activeColor = HeroYellow
                                    )
                                }

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Screen Brightness", fontSize = 13.sp, color = W100)
                                    Text("${(brightnessFraction * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HeroYellow)
                                }
                                Slider(
                                    value = brightnessFraction,
                                    onValueChange = { frac ->
                                        if (!Settings.System.canWrite(context)) {
                                            context.startActivity(
                                                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } else {
                                            autoBrightness = false
                                            brightnessFraction = frac
                                            Settings.System.putInt(
                                                context.contentResolver,
                                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                                            )
                                            Settings.System.putInt(
                                                context.contentResolver,
                                                Settings.System.SCREEN_BRIGHTNESS,
                                                (frac * 255).toInt().coerceIn(10, 255)
                                            )
                                        }
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = HeroYellow,
                                        activeTrackColor = HeroYellow,
                                        inactiveTrackColor = W25.copy(alpha = 0.2f)
                                    )
                                )
                            }

                            // 3. Offline Google TTS Voice & System Permissions Hub
                            SettingsCard(accentColor = HeroPurple) {
                                CardHeader(
                                    label = "Offline Voice & System Permissions",
                                    subtitle = "Tune Indian Google TTS speed & manage phone permissions",
                                    accentColor = HeroPurple
                                )

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Offline Voice Speed", fontSize = 13.sp, color = W100)
                                    Text("${String.format(java.util.Locale.US, "%.2fx", ttsSpeed)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HeroPurple)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0.85f to "Slow", 1.02f to "Normal", 1.25f to "Fast").forEach { (spd, label) ->
                                        val selected = kotlin.math.abs(ttsSpeed - spd) < 0.08f
                                        QuickControlChip(
                                            label = label,
                                            accentColor = if (selected) HeroPurple else W25,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                ttsSpeed = spd
                                                prefs.offlineTtsSpeed = spd
                                            }
                                        )
                                    }
                                    QuickControlChip(
                                        label = "Test Voice",
                                        accentColor = HeroGreen,
                                        modifier = Modifier.weight(1.2f),
                                        onClick = {
                                            OfflineTTS.speak(context, "Namaste ${prefs.callName}, main Vash hoon. Aapki voice speed set ho gayi hai.")
                                        }
                                    )
                                }

                                // Permission & System Shortcuts
                                PermissionShortcutRow(
                                    title = "Accessibility Service",
                                    subtitle = "Required for WhatsApp, YouTube, Spotify & screen reading",
                                    isGranted = isAccessibilityOn,
                                    onClick = {
                                        // Always show full disclosure before opening Accessibility Settings if consent isn't saved
                                        if (isAccessibilityOn && prefs.accessibilityConsentGranted) {
                                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        } else {
                                            showAccessibilityDisclosure = true
                                        }
                                    }
                                )
                                PermissionShortcutRow(
                                    title = "Notification Access",
                                    subtitle = "Optional — announce caller/sender & app name with Gemini voice (off by default)",
                                    isGranted = isNotifAccessOn && prefs.notificationConsentGranted,
                                    onClick = {
                                        if (isNotifAccessOn && prefs.notificationConsentGranted) {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        } else {
                                            pendingNotifAction = null
                                            showNotificationDisclosure = true
                                        }
                                    }
                                )
                                PermissionShortcutRow(
                                    title = "Call Log / Caller ID Access",
                                    subtitle = "Optional — read incoming phone number on Android 9+ to announce saved contact name",
                                    isGranted = hasCallLogPermission && prefs.callLogConsentGranted,
                                    onClick = {
                                        if (hasCallLogPermission && prefs.callLogConsentGranted) {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } else {
                                            showCallLogDisclosure = true
                                        }
                                    }
                                )
                                PermissionShortcutRow(
                                    title = "Photos / Smart Gallery Access",
                                    subtitle = "Optional — search photos by description and create smart albums with Gemini Vision",
                                    isGranted = hasGalleryPermission && prefs.galleryConsentGranted,
                                    onClick = {
                                        if (hasGalleryPermission && prefs.galleryConsentGranted) {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } else {
                                            showGalleryDisclosure = true
                                        }
                                    }
                                )
                                PermissionShortcutRow(
                                    title = "Display Over Other Apps",
                                    subtitle = "Required for Vash floating orb & lock-screen overlay",
                                    isGranted = isOverlayOn,
                                    onClick = {
                                        context.startActivity(
                                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                )
                                PermissionShortcutRow(
                                    title = "Battery Settings (Optional)",
                                    subtitle = "Open Android battery settings if voice service stops in background",
                                    isGranted = isBatteryUnrestricted,
                                    actionLabel = "Open",
                                    onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } catch (_: Exception) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                    }
                                )
                                PermissionShortcutRow(
                                    title = "Google TTS Voice Settings",
                                    subtitle = "Download or change Indian/Global offline voice packs",
                                    isGranted = true,
                                    actionLabel = "Open",
                                    onClick = {
                                        try {
                                            context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        } catch (_: Exception) {
                                            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // SECTION 5: API & About (shown cleanly on API & Intelligence sub-page)
            if (currentPage == SettingsPage.API_INTELLIGENCE) item {
                SettingsCard(accentColor = SettingsPage.API_INTELLIGENCE.badgeColor) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "Vash AI Assistant",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = W100
                            )
                            Spacer(Modifier.height(1.dp))
                            Text("Powered by Gemini", fontSize = 11.sp, color = W25)
                        }
                        Column(
                            Modifier
                                .background(W04, RoundedCornerShape(10.dp))
                                .border(0.5.dp, W10, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                "VERSION",
                                fontSize = 8.sp,
                                color = W25,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                "v1.0",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = W100
                            )
                        }
                    }
                }
            }
                    }
                }
            }
        }
    }

    if (showPrivacyShieldDisclosure) {
        LiquidGlassDialog(
            title = "Camera Privacy Notice",
            icon = Icons.Outlined.CameraAlt,
            accentColor = Color(0xFFD4AF37),
            message = "Look-Away Privacy Shield uses the front camera strictly on your device to detect head angle and eye state. No photos, videos, or frames are ever saved or uploaded.",
            confirmText = "Allow Camera",
            cancelText = "Not Now",
            onConfirm = {
                showPrivacyShieldDisclosure = false
                privacyCameraPermLauncher.launch(android.Manifest.permission.CAMERA)
            },
            onDismiss = { showPrivacyShieldDisclosure = false }
        )
    }

    if (showGeminiKeySheet) {
        GeminiApiKeyBottomSheet(
            apiKey = apiKey,
            onApiKeyChange = { apiKey = it; apiSaved = false },
            showKey = showKey,
            onToggleShowKey = { showKey = !showKey },
            apiSaved = apiSaved,
            hasSavedKey = prefs.googleApiKey.isNotBlank(),
            onWatchYouTube = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.GEMINI_KEY_TUTORIAL_YOUTUBE_URL))
                    )
                }
            },
            onOpenAiStudio = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.GOOGLE_AI_STUDIO_URL))
                    )
                }
            },
            onSaveKey = {
                if (apiKey.isNotBlank()) {
                    prefs.googleApiKey = apiKey.trim()
                    apiKey = prefs.googleApiKey
                    apiSaved = true
                    OnboardingSyncManager.saveFullUserDetailsBackground(context)
                    onGeminiKeySaved()
                }
            },
            onDismiss = { showGeminiKeySheet = false }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selectedLanguage = selectedLanguage,
            accentColor = HeroCyan,
            onDismiss = { showLanguageDialog = false },
            onSelect = {
                selectedLanguage = it
                prefs.language = it
                languageSaved = true
                onLanguageChanged(it)
                OnboardingSyncManager.saveFullUserDetailsBackground(context)
                showLanguageDialog = false
            }
        )
    }

    if (showRemoveVoiceLockConfirm) {
        LiquidGlassDialog(
            title = "Remove Voice Lock?",
            icon = Icons.Outlined.Delete,
            accentColor = Color(0xFFF87171),
            message = "Kya aap sach mein apni saved voice profile delete karna chahte hain? Iske baad kisi ki bhi aawaaz se Max/Nova activate ho sakta hai.",
            confirmText = "Delete",
            cancelText = "Cancel",
            onConfirm = {
                showRemoveVoiceLockConfirm = false
                VoiceAuthManager.clearProfile(context)
                isVoiceAuthEnrolled = false
                isVoiceAuthEnabled = false
                requireHelloWakePhrase = false
                voiceAuthSampleCount = 0
            },
            onDismiss = { showRemoveVoiceLockConfirm = false }
        )
    }

    if (showGalleryDisclosure) {
        GalleryDisclosureDialog(
            onAgree = {
                prefs.galleryConsentGranted = true
                prefs.galleryConsentTimestampMs = System.currentTimeMillis()
                showGalleryDisclosure = false
                galleryPermissionLauncher.launch(SmartGalleryManager.requiredPermission())
            },
            onDecline = {
                prefs.galleryConsentGranted = false
                showGalleryDisclosure = false
            }
        )
    }

    if (showCallLogDisclosure) {
        CallLogDisclosureDialog(
            onAgree = {
                prefs.callLogConsentGranted = true
                prefs.callLogConsentTimestampMs = System.currentTimeMillis()
                showCallLogDisclosure = false
                callLogPermissionLauncher.launch(android.Manifest.permission.READ_CALL_LOG)
            },
            onDecline = {
                prefs.callLogConsentGranted = false
                showCallLogDisclosure = false
            }
        )
    }

    if (showNotificationDisclosure) {
        NotificationAccessDisclosureDialog(
            onAgree = {
                prefs.notificationConsentGranted = true
                prefs.notificationConsentTimestampMs = System.currentTimeMillis()
                showNotificationDisclosure = false
                if (pendingNotifAction != null) {
                    pendingNotifAction?.invoke()
                    pendingNotifAction = null
                } else {
                    // When agreeing directly from Notification Access row, enable both announcements
                    // (message body text stays OFF unless separately enabled).
                    toolCallAnnounce = true
                    prefs.toolCallAnnounce = true
                    toolNotifications = true
                    prefs.toolNotifications = true
                }
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onDecline = {
                prefs.notificationConsentGranted = false
                showNotificationDisclosure = false
                pendingNotifAction = null
            }
        )
    }

    if (showAccessibilityDisclosure) {
        AccessibilityProminentDisclosureDialog(
            onAgree = {
                prefs.accessibilityConsentGranted = true
                prefs.accessibilityConsentTimestampMs = System.currentTimeMillis()
                showAccessibilityDisclosure = false
                MJAccessibilityService.openAccessibilitySettings(context, skipDisclosure = true)
            },
            onDecline = {
                prefs.accessibilityConsentGranted = false
                showAccessibilityDisclosure = false
            }
        )
    }

    if (showClearOnboardingConfirm) {
        LiquidGlassDialog(
            title = "Clear Onboarding Data?",
            icon = Icons.Outlined.Delete,
            accentColor = Color(0xFFD4AF37),
            message = "Yeh sirf aapki onboarding details (name, language, call name aur setup steps) clear karega aur aapko wapas Onboarding par le jayega. Aapka active plan (${activePlan.title}) wahi rahega.",
            confirmText = "Clear & Restart",
            cancelText = "Cancel",
            isLoading = isClearingOnboarding,
            onConfirm = {
                isClearingOnboarding = true
                scope.launch {
                    OnboardingSyncManager.clearOnboardingDataOnly(context)
                    isClearingOnboarding = false
                    showClearOnboardingConfirm = false
                    onOnboardingCleared()
                }
            },
            onDismiss = { if (!isClearingOnboarding) showClearOnboardingConfirm = false }
        )
    }

    if (showLogoutConfirm) {
        LiquidGlassDialog(
            title = "Sign Out?",
            icon = Icons.Outlined.Lock,
            accentColor = Color(0xFFEF4444),
            message = "Are you sure you want to log out of your Vash AI account on this device?",
            confirmText = "Sign Out",
            cancelText = "Cancel",
            confirmGradient = listOf(Color(0xFFF87171), Color(0xFFDC2626), Color(0xFF991B1B)),
            confirmTextColor = Color.White,
            isLoading = isLoggingOutDirect,
            onConfirm = {
                isLoggingOutDirect = true
                scope.launch {
                    AuthManager.signOutAndAwait(context)
                    isLoggingOutDirect = false
                    showLogoutConfirm = false
                    onLoggedOut()
                }
            },
            onDismiss = { if (!isLoggingOutDirect) showLogoutConfirm = false }
        )
    }
}

@Composable
private fun QuickControlChip(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun PermissionShortcutRow(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    actionLabel: String? = null,
    onClick: () -> Unit
) {
    val badgeColor = if (isGranted) HeroGreen else HeroOrange
    val badgeText = actionLabel ?: if (isGranted) "ON" else "Enable"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(W100.copy(alpha = 0.04f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = W100)
            Text(subtitle, fontSize = 11.sp, color = W25, lineHeight = 15.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(badgeColor.copy(alpha = 0.18f))
                .border(1.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(badgeText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = badgeColor)
        }
    }
}

@Composable
private fun GeminiKeySetupSectionCard(
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    showKey: Boolean,
    onToggleShowKey: () -> Unit,
    apiSaved: Boolean,
    hasSavedKey: Boolean,
    isHighlighted: Boolean = false,
    onWatchYouTube: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onSaveKey: () -> Unit
) {
    val colors = LocalAppColors.current
    val green = Color(0xFF10B981)
    val highlightAmber = Color(0xFFF59E0B)
    val pulseTransition = rememberInfiniteTransition(label = "api_key_highlight")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "api_key_pulse"
    )

    Box(
        modifier = if (isHighlighted) {
            Modifier
                .fillMaxWidth()
                .background(highlightAmber.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                .border(2.dp, highlightAmber.copy(alpha = pulseAlpha), RoundedCornerShape(22.dp))
                .padding(3.dp)
        } else {
            Modifier.fillMaxWidth()
        }
    ) {
        SettingsCard(accentColor = if (isHighlighted) highlightAmber else HeroPurple) {
            if (isHighlighted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(highlightAmber.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⚠️ API Key Required — Paste your Gemini API key below & tap Save",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = highlightAmber
                    )
                }
            }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Google Gemini API Key",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textDark
                )
                Text(
                    text = "Single unified key powering Voice, Screen & Vision",
                    fontSize = 11.5.sp,
                    color = colors.textMuted
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        (if (hasSavedKey) green else HeroPurple).copy(alpha = 0.15f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (hasSavedKey) "✓ Connected" else "Setup Key",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasSavedKey) green else HeroPurple
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassTextField(
                modifier = Modifier.weight(1f),
                value = apiKey,
                onValueChange = onApiKeyChange,
                placeholder = "AIza...",
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
            IconBox(
                icon = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                onClick = onToggleShowKey
            )
        }
        if (apiKey.trim().startsWith("sk-")) {
            Text(
                text = "⚠️ Yeh OpenRouter/OpenAI key (sk-...) lag rahi hai. Yahan Google Gemini API key dalein (AI Studio se).",
                fontSize = 12.sp,
                color = Color(0xFFFF5252),
                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onWatchYouTube,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                YouTubeIcon(modifier = Modifier.size(width = 18.dp, height = 13.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "YouTube Video",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF3C64F),
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = onOpenAiStudio,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                GoogleGIcon(modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Get API Key",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textDark,
                    maxLines = 1
                )
            }
        }
        SaveButton(
            saved = apiSaved,
            label = "Save Gemini Key",
            savedLabel = "✓  Gemini Key Saved",
            onClick = onSaveKey
        )
        }
    }
}