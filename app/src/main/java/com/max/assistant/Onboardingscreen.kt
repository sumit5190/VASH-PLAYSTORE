package com.max.assistant

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.max.assistant.theme.AppFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlin.math.sqrt

// ─────────────────────────────────────────────────────────────
//  ONBOARDING COMPLETE CHECK
// ─────────────────────────────────────────────────────────────

fun isOnboardingComplete(ctx: Context): Boolean {
    val prefs = AppPreferences(ctx)
    return prefs.onboardingCompleted || (
        prefs.userName.isNotBlank() &&
            prefs.language.isNotBlank() &&
            prefs.isWakeWordTrained
        )
}

// ─────────────────────────────────────────────────────────────
//  KEY VERIFICATION — SERVER PROTOCOL
// ─────────────────────────────────────────────────────────────

sealed class KeyVerifyState {
    object Idle      : KeyVerifyState()
    object Verifying : KeyVerifyState()
    data class Success(val newKey: String? = null) : KeyVerifyState()
    data class Error(val message: String) : KeyVerifyState()
}

object AccessKeyVerifier {
    private val SERVER_URL = String(android.util.Base64.decode("aHR0cHM6Ly9hcGkubm92YXZvaWNlYXNzaXN0YW50LmNvbQ==", android.util.Base64.DEFAULT))

    private fun safeParseJson(bodyStr: String): JSONObject {
        return try {
            if (bodyStr.isNotBlank()) JSONObject(bodyStr) else JSONObject()
        } catch (e: Exception) {
            JSONObject()
        }
    }

    fun getMacAddress(): String {
        return try {
            val allInterfaces = java.net.NetworkInterface.getNetworkInterfaces()
            var mac: String? = null
            while (allInterfaces.hasMoreElements()) {
                val nif = allInterfaces.nextElement()
                if (nif.name.equals("wlan0", ignoreCase = true) || nif.name.equals("eth0", ignoreCase = true)) {
                    val bytes = nif.hardwareAddress ?: continue
                    val sb = StringBuilder()
                    for (b in bytes) {
                        sb.append(String.format("%02X:", b))
                    }
                    if (sb.isNotEmpty()) sb.deleteCharAt(sb.length - 1)
                    mac = sb.toString()
                    break
                }
            }
            mac ?: "02:00:00:00:00:00"
        } catch (e: Exception) {
            "02:00:00:00:00:00"
        }
    }

    suspend fun verify(context: Context, key: String, deviceId: String): KeyVerifyState {
        val trimmedKey = key.trim()
        if (trimmedKey.isBlank()) return KeyVerifyState.Error("Access key cannot be empty.")

        return withContext(Dispatchers.IO) {
            val client = OkHttpClient()
            val mediaType = "application/json; charset=utf-8".toMediaType()

            try {
                val json = JSONObject().apply {
                    put("key", trimmedKey)
                    put("deviceId", deviceId)
                    put("macAddress", getMacAddress())
                    put("product", "max")
                    put("migrate", false)
                    put("appSignature", getAppSignatureSHA256(context))
                }
                val body = json.toString().toRequestBody(mediaType)
                val request = Request.Builder()
                    .url("$SERVER_URL/api/verify")
                    .post(body)
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string() ?: ""
                    val responseJson = safeParseJson(bodyStr)

                    if (response.isSuccessful) {
                        val returnedKey = if (responseJson.has("key") && !responseJson.isNull("key")) responseJson.getString("key") else null
                        return@withContext KeyVerifyState.Success(returnedKey)
                    } else {
                        val msg = responseJson.optString("message", "Invalid access key. Please check and try again.")
                        return@withContext KeyVerifyState.Error(msg)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("AccessKeyVerifier", "Network error in verify: ${e.message}", e)
                return@withContext KeyVerifyState.Error("Network error. Please check your connection.")
            }
        }
    }

    fun ensureDeviceIdStored(context: Context, key: String, deviceId: String, onAccessDenied: (() -> Unit)? = null) {
        val trimmedKey = key.trim()
        if (trimmedKey.isBlank() || deviceId.isBlank()) return

        val client = OkHttpClient.Builder()
            .connectTimeout(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val mediaType = "application/json; charset=utf-8".toMediaType()

        val json = JSONObject().apply {
            put("key", trimmedKey)
            put("deviceId", deviceId)
            put("macAddress", getMacAddress())
            put("product", "max")
            put("migrate", false)
            put("appSignature", getAppSignatureSHA256(context))
        }
        val body = json.toString().toRequestBody(mediaType)
        val request = Request.Builder()
            .url("$SERVER_URL/api/verify")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                android.util.Log.e("AccessKeyVerifier", "ensureDeviceIdStored network failure: ${e.message}")
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                try {
                    response.use {
                        if (!response.isSuccessful) {
                            android.util.Log.w("AccessKeyVerifier", "ensureDeviceIdStored Access Denied: response code ${response.code}")
                            if (response.code == 401 || response.code == 403) {
                                onAccessDenied?.invoke()
                            }
                        } else {
                            android.util.Log.d("AccessKeyVerifier", "ensureDeviceIdStored verification success for device $deviceId")
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("AccessKeyVerifier", "ensureDeviceIdStored error during onResponse: ${e.message}")
                }
            }
        })
    }

    fun checkServiceStatus(context: Context, key: String, deviceId: String, onResult: (Boolean, String?) -> Unit) {
        val trimmedKey = key.trim()
        if (trimmedKey.isBlank()) {
            onResult(false, "Invalid access key.")
            return
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val mediaType = "application/json; charset=utf-8".toMediaType()

        val json = JSONObject().apply {
            put("key", trimmedKey)
            put("deviceId", deviceId)
            put("macAddress", getMacAddress())
            put("product", "max")
            put("migrate", false)
            put("appSignature", getAppSignatureSHA256(context))
        }
        val body = json.toString().toRequestBody(mediaType)
        val request = Request.Builder()
            .url("$SERVER_URL/api/verify")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                android.util.Log.w("AccessKeyVerifier", "checkServiceStatus network failure: ${e.message}. Failsafe: allowing service.")
                onResult(true, null)
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                try {
                    response.use {
                        val bodyStr = response.body?.string() ?: ""
                        val responseJson = safeParseJson(bodyStr)
                        if (response.isSuccessful) {
                            onResult(true, null)
                        } else {
                            if (response.code == 401 || response.code == 403) {
                                val message = responseJson.optString("message", "Service check failed.")
                                onResult(false, message)
                            } else {
                                android.util.Log.w("AccessKeyVerifier", "checkServiceStatus server error: ${response.code}. Failsafe: allowing service.")
                                onResult(true, null)
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("AccessKeyVerifier", "checkServiceStatus exception: ${e.message}. Failsafe: allowing service.")
                    onResult(true, null)
                }
            }
        })
    }

    private fun getAppSignatureSHA256(context: Context): String {
        return try {
            val pm = context.packageManager
            val certBytes = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo ?: return ""
                val sigs = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                sigs.firstOrNull()?.toByteArray() ?: return ""
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray() ?: return ""
            }
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.joinToString("") { "%02X".format(it) }
        } catch (e: Exception) {
            android.util.Log.w("AccessKeyVerifier", "Failed to compute app signature: ${e.message}")
            ""
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  ONBOARDING 10-SCENE STATE MACHINE
// ─────────────────────────────────────────────────────────────

enum class OnboardingScene(val stepIndex: Int) {
    ARRIVAL(0),
    INTRODUCTION(1),
    NAME_SETUP(2),
    LANGUAGE_SELECT(3),
    CALL_NAME_SETUP(4),
    GOOGLE_API_SETUP(5),
    PERMISSIONS(11),
    READY(6),
    ACCESS_KEY_SETUP(7),
    OPENROUTER_API_SETUP(8),
    MICROPHONE_TEST(9),
    CONFIRMATION(10)
}

// ─────────────────────────────────────────────────────────────
//  MANDATORY DARK THEME VISUAL SYSTEM (WCAG COMPLIANT)
// ─────────────────────────────────────────────────────────────

private object DarkTokens {
    // Surfaces
    val BgDeep        = Color(0xFF080A0F) // Luxury Obsidian Void background
    val CardSurface   = Color(0xFF121620) // Smoked obsidian glass surface
    val InputSurface  = Color(0xFF0C1018) // Sunken obsidian input surface
    val BorderSubtle  = Color(0xFF232938) // Low-contrast dark separator
    val BorderCard    = Color(0xFFF3C64F).copy(alpha = 0.24f) // Champagne gold glass edge
    val BorderGlow    = Color(0xFFF3C64F) // Focused champagne gold glow

    // Typography (High-Contrast Hierarchy)
    val TextPrimary   = Color(0xFFF8FAFC) // 98% Off-White for dialogue & headings
    val TextSecondary = Color(0xFF94A3B8) // Slate 400 for contextual descriptions
    val TextTertiary  = Color(0xFF64748B) // Slate 500 for placeholders and metadata

    // Accents (Synced Champagne Gold & Silver Liquid Glass)
    val AccentPurple  = Color(0xFFF3C64F)
    val AccentIndigo  = Color(0xFFD4AF37)
    val AccentCyan    = Color(0xFFE2E8F0)
    val BrandGradient = listOf(Color(0xFFF3C64F), Color(0xFFFDE68A), Color(0xFFE5A93C))

    // Semantic States
    val StateError    = Color(0xFFF87171) // Controlled red tone
    val StateSuccess  = Color(0xFF4ADE80) // Controlled green tone
    val StateWarning  = Color(0xFFFBBF24) // Controlled amber tone
}

// ─────────────────────────────────────────────────────────────
//  DARK CONVERSATIONAL INPUT FIELD WITH VISIBILITY TOGGLE
// ─────────────────────────────────────────────────────────────

@Composable
private fun DarkConversationalInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    isPassword: Boolean = false,
    showPasswordToggle: Boolean = false,
    readOnly: Boolean = false,
    focusRequester: FocusRequester? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    var isPasswordVisible by remember { mutableStateOf(!isPassword) }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) DarkTokens.BorderGlow else DarkTokens.BorderCard,
        animationSpec = tween(220),
        label = "border_c"
    )
    val fieldShape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = fieldShape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = DarkTokens.AccentPurple
            )
            .clip(fieldShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x26FFFFFF), Color(0x16141926), Color(0x240C1018))
                ),
                fieldShape
            )
            .border(
                width = if (isFocused) 1.3.dp else 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (isFocused) Color(0xFFFFF3C2).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.38f),
                        borderColor,
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = fieldShape
            )
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (isFocused) DarkTokens.AccentPurple else DarkTokens.TextSecondary,
                modifier = Modifier.size(20.dp)
            )

            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = DarkTokens.TextTertiary,
                        fontSize = 17.sp,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Normal
                    )
                }

                BasicTextField(
                    value = value,
                    onValueChange = { if (!readOnly) onValueChange(it) },
                    readOnly = readOnly,
                    singleLine = true,
                    visualTransformation = if (isPassword && !isPasswordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onDone?.invoke() }
                    ),
                    textStyle = TextStyle(
                        fontFamily = AppFontFamily,
                        color = if (readOnly) DarkTokens.TextSecondary else DarkTokens.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = if (isPassword && !isPasswordVisible && value.isNotEmpty()) 2.5.sp else 0.sp
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                )
            }

            if (readOnly) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Locked",
                    tint = DarkTokens.AccentPurple,
                    modifier = Modifier.size(18.dp)
                )
            } else if (showPasswordToggle && isPassword) {
                Icon(
                    imageVector = if (isPasswordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = "Toggle Visibility",
                    tint = DarkTokens.TextSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable { isPasswordVisible = !isPasswordVisible }
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  DARK CONVERSATIONAL LANGUAGE CARD
// ─────────────────────────────────────────────────────────────

@Composable
private fun DarkConversationalLanguageCard(
    selectedLanguage: String,
    onClick: () -> Unit
) {
    val currentLangObj = INDIAN_LANGUAGES.find { it.name.equals(selectedLanguage, ignoreCase = true) }
        ?: LanguageInfo(selectedLanguage.ifBlank { "English" }, "English", "Universal")

    val cardShape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = cardShape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = DarkTokens.AccentPurple
            )
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x28FFFFFF), Color(0x16151B28), Color(0x220D1119))
                ),
                cardShape
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.42f),
                        DarkTokens.AccentPurple.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = cardShape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .background(DarkTokens.AccentPurple.copy(alpha = 0.15f), CircleShape)
                        .border(1.dp, DarkTokens.AccentPurple.copy(alpha = 0.30f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Translate,
                        contentDescription = "Language",
                        tint = DarkTokens.AccentPurple,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = currentLangObj.name,
                            fontSize = 17.sp,
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = DarkTokens.TextPrimary
                        )
                        Text(
                            text = "(${currentLangObj.nativeName})",
                            fontSize = 14.sp,
                            fontFamily = AppFontFamily,
                            color = DarkTokens.AccentPurple
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = currentLangObj.region,
                        fontSize = 12.5.sp,
                        fontFamily = AppFontFamily,
                        color = DarkTokens.TextSecondary
                    )
                }
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Select",
                tint = DarkTokens.AccentPurple,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  DARK THEMED LANGUAGE PICKER DIALOG
// ─────────────────────────────────────────────────────────────

@Composable
private fun DarkLanguagePickerDialog(
    selectedLanguage: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredLanguages = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            INDIAN_LANGUAGES
        } else {
            INDIAN_LANGUAGES.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                        it.nativeName.contains(searchQuery, ignoreCase = true) ||
                        it.region.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.70f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.82f)
                    .background(DarkTokens.CardSurface, RoundedCornerShape(24.dp))
                    .border(1.dp, DarkTokens.BorderCard, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* Prevent dismiss on dialog body click */ }
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Dialog Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "SELECT LANGUAGE",
                                fontSize = 11.sp,
                                fontFamily = AppFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = DarkTokens.AccentPurple,
                                letterSpacing = 1.5.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Choose assistant dialect",
                                fontSize = 16.sp,
                                fontFamily = AppFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = DarkTokens.TextPrimary
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .background(DarkTokens.InputSurface, CircleShape)
                                .border(1.dp, DarkTokens.BorderSubtle, CircleShape)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onDismiss() }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close",
                                tint = DarkTokens.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Search Box
                    DarkConversationalInputField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search language or state…",
                        leadingIcon = Icons.Outlined.Search
                    )

                    // Scrollable Languages List
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredLanguages) { lang ->
                            val isSelected = selectedLanguage.equals(lang.name, ignoreCase = true)
                            val itemBg = if (isSelected) DarkTokens.AccentPurple.copy(alpha = 0.16f) else DarkTokens.InputSurface
                            val itemBorder = if (isSelected) DarkTokens.AccentPurple.copy(alpha = 0.50f) else DarkTokens.BorderSubtle

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(itemBg, RoundedCornerShape(14.dp))
                                    .border(1.dp, itemBorder, RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onSelect(lang.name) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = lang.name,
                                                fontSize = 15.sp,
                                                fontFamily = AppFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                color = DarkTokens.TextPrimary
                                            )
                                            Text(
                                                text = "(${lang.nativeName})",
                                                fontSize = 13.sp,
                                                fontFamily = AppFontFamily,
                                                color = DarkTokens.AccentPurple
                                            )
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = lang.region,
                                            fontSize = 12.sp,
                                            fontFamily = AppFontFamily,
                                            color = DarkTokens.TextSecondary
                                        )
                                    }

                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = DarkTokens.AccentPurple,
                                            modifier = Modifier.size(18.dp)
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
}

// ─────────────────────────────────────────────────────────────
//  REAL-TIME MICROPHONE TESTING SECTION
// ─────────────────────────────────────────────────────────────

@Composable
private fun RealTimeMicrophoneTestSection(
    isTested: Boolean,
    onTestPassed: () -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    var audioLevel by remember { mutableStateOf(0f) }
    var isVoiceDetected by remember { mutableStateOf(isTested) }
    var consecutiveVoiceFrames by remember { mutableStateOf(0) }

    // Real AudioRecord live capture loop with strict lifecycle disposal
    DisposableEffect(hasPermission, isVoiceDetected) {
        var audioRecord: AudioRecord? = null
        val sampleRate = 16000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT
        val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat).coerceAtLeast(2048)

        val job = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            if (!hasPermission || isVoiceDetected) return@launch

            try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    audioRecord = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        channelConfig,
                        audioFormat,
                        bufferSize
                    )

                    if (audioRecord?.state == AudioRecord.STATE_INITIALIZED) {
                        audioRecord?.startRecording()
                        val audioBuffer = ShortArray(512)

                        while (isActive && !isVoiceDetected) {
                            val read = audioRecord?.read(audioBuffer, 0, audioBuffer.size) ?: 0
                            if (read > 0) {
                                var sum = 0.0
                                for (i in 0 until read) {
                                    sum += audioBuffer[i] * audioBuffer[i]
                                }
                                val rms = sqrt(sum / read)
                                val normalized = (rms / 3200.0).toFloat().coerceIn(0f, 1f)

                                withContext(Dispatchers.Main) {
                                    audioLevel = normalized
                                    if (normalized > 0.14f) {
                                        consecutiveVoiceFrames++
                                        if (consecutiveVoiceFrames >= 3) {
                                            isVoiceDetected = true
                                            onTestPassed()
                                        }
                                    } else {
                                        consecutiveVoiceFrames = (consecutiveVoiceFrames - 1).coerceAtLeast(0)
                                    }
                                }
                            }
                            delay(40)
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("MicrophoneTest", "AudioRecord test error: ${e.message}")
            }
        }

        onDispose {
            job.cancel()
            try {
                audioRecord?.stop()
                audioRecord?.release()
                audioRecord = null
            } catch (e: Exception) {
                // Safe release
            }
        }
    }

    val micShape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = micShape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = DarkTokens.AccentPurple
            )
            .clip(micShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x26FFFFFF), Color(0x16151B28), Color(0x220D1119))
                ),
                micShape
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.42f),
                        DarkTokens.AccentPurple.copy(alpha = 0.26f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = micShape
            )
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!hasPermission) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .background(DarkTokens.AccentPurple.copy(alpha = 0.15f), CircleShape)
                    .border(1.dp, DarkTokens.AccentPurple.copy(alpha = 0.35f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.MicOff,
                    contentDescription = "Permission Needed",
                    tint = DarkTokens.AccentPurple,
                    modifier = Modifier.size(24.dp)
                )
            }

            Text(
                text = "Microphone Permission Required",
                fontSize = 15.sp,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Bold,
                color = DarkTokens.TextPrimary
            )

            Text(
                text = "Grant audio access so Vash can hear your voice and test hardware levels.",
                fontSize = 13.sp,
                fontFamily = AppFontFamily,
                color = DarkTokens.TextSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            DarkPrimaryButton(
                label = "Grant Microphone Access",
                leadingIcon = Icons.Outlined.Mic,
                trailingIcon = null,
                onClick = {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            )
        } else {
            // Live Real-Time Equalizer Bars (Driven by microphone RMS level)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(48.dp)
            ) {
                val barCount = 7
                for (i in 0 until barCount) {
                    val multiplier = when (i) {
                        0, 6 -> 0.45f
                        1, 5 -> 0.70f
                        2, 4 -> 0.90f
                        else -> 1.0f
                    }
                    val targetHeight = if (isVoiceDetected) {
                        24.dp
                    } else {
                        (8.dp + (36f * audioLevel * multiplier).dp).coerceIn(8.dp, 44.dp)
                    }

                    val animatedHeight by animateDpAsState(
                        targetValue = targetHeight,
                        animationSpec = tween(60),
                        label = "eq_bar_$i"
                    )

                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(animatedHeight)
                            .background(
                                color = if (isVoiceDetected) DarkTokens.StateSuccess else DarkTokens.AccentPurple,
                                shape = RoundedCornerShape(100.dp)
                            )
                    )
                }
            }

            if (isVoiceDetected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Working",
                        tint = DarkTokens.StateSuccess,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Microphone is working perfectly",
                        fontSize = 14.5.sp,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = DarkTokens.StateSuccess
                    )
                }
                Text(
                    text = "Hardware input level is clear and responsive.",
                    fontSize = 12.5.sp,
                    fontFamily = AppFontFamily,
                    color = DarkTokens.TextSecondary
                )
            } else {
                Text(
                    text = "Say something…",
                    fontSize = 15.sp,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = DarkTokens.TextPrimary
                )
                Text(
                    text = "Listening for audio input to calibrate detection…",
                    fontSize = 12.5.sp,
                    fontFamily = AppFontFamily,
                    color = DarkTokens.TextSecondary
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  PREMIUM DARK BUTTON
// ─────────────────────────────────────────────────────────────

@Composable
private fun DarkPrimaryButton(
    label: String,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    loadingLabel: String = "Verifying…",
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = Icons.AutoMirrored.Outlined.ArrowForward,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 1.035f else 1.0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f),
        label = "btn_scale"
    )

    val alpha by animateFloatAsState(
        targetValue = if (enabled && !isLoading) 1.0f else 0.38f,
        animationSpec = tween(220),
        label = "btn_alpha"
    )

    val shimmerInf = rememberInfiniteTransition(label = "ob_btn_shimmer")
    val shimmerX by shimmerInf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ob_sx"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .alpha(alpha)
            .then(
                if (enabled && !isLoading) Modifier.novaInteractiveTouch { onClick() }
                else Modifier
            )
            .shadow(
                elevation = if (enabled && !isLoading) 14.dp else 0.dp,
                shape = RoundedCornerShape(100.dp),
                ambientColor = DarkTokens.AccentPurple.copy(alpha = 0.45f),
                spotColor = DarkTokens.AccentIndigo.copy(alpha = 0.45f)
            )
            .clip(RoundedCornerShape(100.dp))
            .background(
                brush = Brush.horizontalGradient(DarkTokens.BrandGradient),
                shape = RoundedCornerShape(100.dp)
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.45f),
                shape = RoundedCornerShape(100.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (enabled && !isLoading) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val sx = size.width * shimmerX
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.36f), Color.Transparent),
                        start = Offset(sx - 60f, 0f),
                        end = Offset(sx + 60f, size.height)
                    )
                )
            }
        }
        if (isLoading) {
            Row(
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color(0xFF14110A),
                    strokeWidth = 2.dp
                )
                Text(
                    text = loadingLabel,
                    fontSize = 15.sp,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF14110A)
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = Color(0xFF14110A),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = label,
                    fontSize = 16.sp,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF14110A),
                    letterSpacing = 0.3.sp
                )
                if (trailingIcon != null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = null,
                        tint = Color(0xFF14110A),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  DARK STEP INDICATOR (8 STEPS)
// ─────────────────────────────────────────────────────────────

@Composable
private fun DarkStepIndicator(currentScene: OnboardingScene) {
    val totalSteps = 5
    val activeIndex = (currentScene.stepIndex - 2).coerceIn(0, totalSteps - 1)

    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalSteps) { i ->
            val isCurrent = i == activeIndex
            val isPast = i < activeIndex

            val width by animateDpAsState(
                targetValue = if (isCurrent) 20.dp else 5.dp,
                animationSpec = tween(350, easing = EaseOutCubic),
                label = "step_w"
            )

            val color by animateColorAsState(
                targetValue = when {
                    isCurrent -> DarkTokens.AccentPurple
                    isPast -> DarkTokens.AccentIndigo.copy(alpha = 0.6f)
                    else -> DarkTokens.BorderSubtle
                },
                animationSpec = tween(300),
                label = "step_c"
            )

            Box(
                modifier = Modifier
                    .height(4.dp)
                    .width(width)
                    .background(color, RoundedCornerShape(100.dp))
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  MAIN CINEMATIC ONBOARDING SCREEN (ALL 10 SCENES)
// ─────────────────────────────────────────────────────────────

@SuppressLint("RememberInComposition")
@Composable
fun OnboardingScreen(
    startAtPermissionsOnly: Boolean = false,
    onBackToPlans: (() -> Unit)? = null,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val audioSystem = remember { OnboardingAudioSystem() }
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    // State Variables with auto-recovery from prefs (and Firestore on resume)
    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val isFreePlan = !isSubscribed && !prefs.hasActiveSubscription() && activePlan == PlanTier.FREE
    val isMaxPlan = activePlan == PlanTier.MAX

    var scene by remember {
        val initialScene = if (startAtPermissionsOnly) {
            OnboardingScene.PERMISSIONS
        } else {
            when (prefs.onboardingCurrentStep) {
                0 -> OnboardingScene.ARRIVAL
                1 -> OnboardingScene.INTRODUCTION
                2 -> OnboardingScene.NAME_SETUP
                3 -> OnboardingScene.LANGUAGE_SELECT
                4 -> OnboardingScene.CALL_NAME_SETUP
                5 -> OnboardingScene.GOOGLE_API_SETUP
                11 -> OnboardingScene.PERMISSIONS
                6 -> OnboardingScene.READY
                else -> OnboardingScene.ARRIVAL
            }
        }
        mutableStateOf(initialScene)
    }

    var fullName by remember { mutableStateOf(prefs.onboardingName.ifBlank { prefs.fullName.ifBlank { prefs.accountName } }) }
    var language by remember { mutableStateOf(prefs.onboardingLanguage.ifBlank { prefs.language.ifBlank { "English" } }) }
    var callName by remember {
        mutableStateOf(
            if (isFreePlan) "Boss"
            else prefs.onboardingCallName.ifBlank { prefs.userName }.ifBlank { "Boss" }
        )
    }
    var accessKey by remember { mutableStateOf(prefs.onboardingAccessKey.ifBlank { prefs.accessKey }) }
    var googleApiKey by remember { mutableStateOf(prefs.onboardingGoogleApiKey.ifBlank { prefs.googleApiKey }) }
    var openRouterApiKey by remember { mutableStateOf(prefs.onboardingOpenRouterApiKey.ifBlank { prefs.llamaVisionApiKey }) }
    var isMicTested by remember { mutableStateOf(prefs.onboardingMicTested || prefs.isWakeWordTrained) }

    var keyState by remember { mutableStateOf<KeyVerifyState>(KeyVerifyState.Idle) }
    var isKeyVerified by remember { mutableStateOf(prefs.onboardingKeyVerified || prefs.accessKey.isNotBlank()) }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showUpgradePaywall by remember { mutableStateOf(false) }

    // Keep callName forced to "Boss" while on Free Plan
    LaunchedEffect(isFreePlan) {
        if (isFreePlan) {
            callName = "Boss"
        }
    }

    // Controls whether the current scene's headline typewriter has completed
    var isHeadlineFinished by remember(scene) { mutableStateOf(false) }

    fun buildProgress(completed: Boolean = prefs.onboardingCompleted): OnboardingProgress {
        return OnboardingProgress(
            completed = completed,
            currentStep = scene.stepIndex,
            currentScene = scene.name,
            fullName = fullName.trim(),
            callName = if (isFreePlan) "Boss" else callName.trim().ifBlank { "Boss" },
            language = language.trim(),
            accessKey = accessKey.trim(),
            googleApiKey = googleApiKey.trim(),
            isMicTested = isMicTested,
            isKeyVerified = isKeyVerified
        )
    }

    // Audio & final local backup lifecycle
    val latestProgress by rememberUpdatedState(buildProgress())

    // Sequential onboarding disclosures (0 = none, 1 = AI Data, 2 = Accessibility, 3 = Notification Access, 4 = Call Log)
    var activeDisclosureStep by remember { mutableIntStateOf(0) }

    fun finishOnboardingDisclosures() {
        activeDisclosureStep = 0
        MainActivity.activeInstance?.requestAllPermissionsFromOnboarding()
        if (startAtPermissionsOnly) {
            onComplete()
            return
        }
        OnboardingSyncManager.syncStepAsync(
            context,
            buildProgress().copy(
                currentStep = OnboardingScene.READY.stepIndex,
                currentScene = OnboardingScene.READY.name
            ),
            completedStepName = OnboardingScene.PERMISSIONS.name
        )
        scene = OnboardingScene.READY
    }

    val onboardingCallLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Continue to next disclosure (Gallery) after Call Log result
        val next = if (!prefs.galleryConsentGranted) 5 else 0
        if (next == 0) finishOnboardingDisclosures() else activeDisclosureStep = next
    }

    val onboardingGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        finishOnboardingDisclosures()
    }

    fun advanceDisclosureFrom(current: Int) {
        val next = when {
            current < 1 && !prefs.aiDataConsentGranted -> 1
            current < 2 && !prefs.accessibilityConsentGranted -> 2
            current < 3 && !prefs.notificationConsentGranted -> 3
            current < 4 && !prefs.callLogConsentGranted -> 4
            current < 5 && !prefs.galleryConsentGranted -> 5
            else -> 0
        }
        if (next == 0) {
            finishOnboardingDisclosures()
        } else {
            activeDisclosureStep = next
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            audioSystem.release()
            if (!isOnboardingComplete(context)) {
                OnboardingSyncManager.saveLocally(context, latestProgress)
            }
        }
    }

    // Restore from Firestore if user resumes from another session/reinstall
    LaunchedEffect(Unit) {
        if (prefs.isLoggedIn && prefs.userUid.isNotBlank()) {
            val stepBefore = scene.stepIndex
            OnboardingSyncManager.syncUserProfileAndRestoreOnboarding(
                context = context,
                uid = prefs.userUid,
                name = prefs.accountName,
                email = prefs.userEmail,
                photoUrl = prefs.userPhotoUrl,
                provider = prefs.authProvider.ifBlank { "google" }
            )
            if (isOnboardingComplete(context)) {
                onComplete()
                return@LaunchedEffect
            }
            if (prefs.onboardingName.isNotBlank()) {
                fullName = prefs.onboardingName
            }
            if (prefs.onboardingLanguage.isNotBlank()) {
                language = prefs.onboardingLanguage
            }
            if (!isFreePlan && prefs.onboardingCallName.isNotBlank()) {
                callName = prefs.onboardingCallName
            }
            if (prefs.onboardingGoogleApiKey.isNotBlank() && googleApiKey.isBlank()) {
                googleApiKey = prefs.onboardingGoogleApiKey
            }
            if (!startAtPermissionsOnly && prefs.onboardingCurrentStep > stepBefore && prefs.onboardingCurrentStep <= OnboardingScene.READY.stepIndex) {
                scene = OnboardingScene.entries.firstOrNull { it.stepIndex == prefs.onboardingCurrentStep } ?: scene
            }
        }
    }

    // Step-by-step live save: phone (AppPreferences) + Firebase Firestore
    LaunchedEffect(scene) {
        OnboardingSyncManager.syncStepAsync(context, buildProgress())
    }
    LaunchedEffect(fullName) {
        prefs.onboardingName = fullName
        if (fullName.trim().length >= 2) {
            prefs.fullName = fullName.trim()
            delay(500)
            OnboardingSyncManager.syncStepAsync(context, buildProgress())
        }
    }
    LaunchedEffect(language) {
        prefs.onboardingLanguage = language
        prefs.language = language
        OnboardingSyncManager.syncStepAsync(context, buildProgress())
    }
    LaunchedEffect(callName, isFreePlan) {
        val effective = if (isFreePlan) "Boss" else callName
        prefs.onboardingCallName = effective
        if (effective.trim().length >= 2) {
            prefs.userName = effective.trim()
            delay(500)
            OnboardingSyncManager.syncStepAsync(context, buildProgress())
        }
    }
    LaunchedEffect(accessKey) {
        prefs.onboardingAccessKey = accessKey
        if (accessKey.isNotBlank()) {
            delay(500)
            OnboardingSyncManager.syncStepAsync(context, buildProgress())
        }
    }
    LaunchedEffect(googleApiKey) {
        prefs.onboardingGoogleApiKey = googleApiKey
        if (googleApiKey.trim().length >= 8) {
            prefs.googleApiKey = googleApiKey.trim()
            delay(500)
            OnboardingSyncManager.syncStepAsync(context, buildProgress())
        }
    }
    LaunchedEffect(openRouterApiKey) { prefs.onboardingOpenRouterApiKey = openRouterApiKey }
    LaunchedEffect(isMicTested) {
        prefs.onboardingMicTested = isMicTested
        if (isMicTested) OnboardingSyncManager.syncStepAsync(context, buildProgress())
    }
    LaunchedEffect(isKeyVerified) {
        prefs.onboardingKeyVerified = isKeyVerified
        if (isKeyVerified) OnboardingSyncManager.syncStepAsync(context, buildProgress())
    }

    // Eyebrow badge text
    val eyebrowText = when (scene) {
        OnboardingScene.ARRIVAL -> "SYSTEM INITIALIZATION"
        OnboardingScene.INTRODUCTION -> "VASH INTELLIGENCE"
        OnboardingScene.NAME_SETUP -> "STEP 01 / 05"
        OnboardingScene.LANGUAGE_SELECT -> "STEP 02 / 05"
        OnboardingScene.CALL_NAME_SETUP -> "STEP 03 / 05"
        OnboardingScene.GOOGLE_API_SETUP -> "STEP 04 / 05"
        OnboardingScene.PERMISSIONS -> "STEP 05 / 05 • PRIVACY & ACCESS"
        OnboardingScene.READY -> "FINAL STEP • BEGIN WITH MAX"
        else -> "SETUP"
    }

    // Headline typography
    val headlineText = when (scene) {
        OnboardingScene.ARRIVAL -> "HELLO.\nI AM VASH."
        OnboardingScene.INTRODUCTION -> "Designed to think\nwith you."
        OnboardingScene.NAME_SETUP -> "What's your\nname?"
        OnboardingScene.LANGUAGE_SELECT -> "Choose your\nlanguage."
        OnboardingScene.CALL_NAME_SETUP -> "What should Max\ncall you?"
        OnboardingScene.GOOGLE_API_SETUP -> "Connect your\nGoogle API key."
        OnboardingScene.PERMISSIONS -> "Allow tools\nto help you."
        OnboardingScene.READY -> "Begin with\nMax."
        else -> "Let's step in."
    }

    // Subtitle contextual dialogue
    val subtitleText = when (scene) {
        OnboardingScene.ARRIVAL -> "Your personal intelligence."
        OnboardingScene.INTRODUCTION -> "Adapts to how you live, manages system intelligence, and operates entirely around you."
        OnboardingScene.NAME_SETUP -> "Tell Max your name to personalize your profile."
        OnboardingScene.LANGUAGE_SELECT -> "Choose the primary language for voice and thought."
        OnboardingScene.CALL_NAME_SETUP -> if (isFreePlan) {
            "On the Free Plan, Max always addresses you as Boss. Upgrade anytime to customize."
        } else {
            "Pick any name or nickname Max will use when talking with you."
        }
        OnboardingScene.GOOGLE_API_SETUP -> "Powers real-time Gemini Live voice, search, and multimodal intelligence."
        OnboardingScene.PERMISSIONS -> "To run voice commands, calls, reminders, and smart tools, Vash needs these permissions."
        OnboardingScene.READY -> "Everything is saved and synced. Tap below to launch Max."
        else -> "Everything is ready."
    }

    // Auto-advance for Arrival scene only after typewriter finishes
    LaunchedEffect(scene, isHeadlineFinished) {
        if (scene == OnboardingScene.ARRIVAL && isHeadlineFinished) {
            delay(1400)
            audioSystem.playTransition()
            scene = OnboardingScene.INTRODUCTION
        }
    }

    // Root Dark Container (100% Dark Theme Guaranteed)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkTokens.BgDeep)
            .touchGoldenGlow(glowColor = DarkTokens.AccentPurple)
    ) {
        // Minimal, quiet atmospheric ambient glow at top
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-120).dp)
                .size(420.dp, 340.dp)
                .background(
                    Brush.radialGradient(
                        0.0f to DarkTokens.AccentPurple.copy(alpha = 0.15f),
                        0.6f to DarkTokens.AccentIndigo.copy(alpha = 0.05f),
                        1.0f to Color.Transparent
                    )
                )
        )

        // Main Text-First Cinematic Layout
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 26.dp)
        ) {
            Spacer(Modifier.height(20.dp))

            // Top Header: MAX Brand Wordmark + Dark Step Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VASH",
                    fontSize = 20.sp,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-1.0).sp,
                    style = TextStyle(
                        brush = Brush.linearGradient(
                            listOf(DarkTokens.AccentPurple, DarkTokens.AccentIndigo, DarkTokens.AccentCyan)
                        )
                    )
                )

                if (scene.stepIndex >= 2) {
                    DarkStepIndicator(currentScene = scene)
                } else {
                    Spacer(Modifier.width(1.dp))
                }
            }

            Spacer(Modifier.height(32.dp))

            // Scrollable Content Column
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .rubberStretchScrollFeedback()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Top
            ) {
                // Eyebrow Phase Tag
                AnimatedContent(
                    targetState = eyebrowText,
                    transitionSpec = { fadeIn(tween(680, easing = EaseOutCubic)) togetherWith fadeOut(tween(380, easing = EaseOutCubic)) },
                    label = "eyebrow_anim"
                ) { tag ->
                    Text(
                        text = tag,
                        fontSize = 11.sp,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = DarkTokens.AccentPurple,
                        letterSpacing = 2.0.sp
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Primary Cinematic Headline Typography (Progressive Character-by-Character Typewriter)
                Box(modifier = Modifier.fillMaxWidth()) {
                    ProgressiveTypewriterText(
                        text = headlineText,
                        dialogueKey = scene,
                        onFinished = {
                            isHeadlineFinished = true
                        },
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontSize = if (scene == OnboardingScene.ARRIVAL) 38.sp else 32.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = if (scene == OnboardingScene.ARRIVAL) 44.sp else 38.sp,
                            letterSpacing = (-1.5).sp,
                            color = DarkTokens.TextPrimary
                        ),
                        textColor = DarkTokens.TextPrimary,
                        cursorColor = DarkTokens.AccentPurple
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Subtitle / Contextual Dialogue
                AnimatedVisibility(
                    visible = isHeadlineFinished || scene == OnboardingScene.ARRIVAL,
                    enter = fadeIn(tween(650, easing = EaseOutCubic)) + slideInVertically(tween(650, easing = EaseOutCubic)) { it / 10 },
                    exit = fadeOut(tween(340, easing = EaseOutCubic))
                ) {
                    Text(
                        text = subtitleText,
                        fontSize = 14.5.sp,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Normal,
                        color = DarkTokens.TextSecondary,
                        lineHeight = 22.sp
                    )
                }

                Spacer(Modifier.height(36.dp))

                // Contextual Interaction Panels (Fade in smoothly once dialogue is ready)
                AnimatedVisibility(
                    visible = isHeadlineFinished || scene == OnboardingScene.ARRIVAL,
                    enter = fadeIn(tween(720, easing = EaseOutCubic)) + slideInVertically(tween(720, easing = EaseOutCubic)) { it / 10 },
                    exit = fadeOut(tween(340, easing = EaseOutCubic))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when (scene) {
                            OnboardingScene.ARRIVAL -> {
                                Spacer(Modifier.height(20.dp))
                            }

                            OnboardingScene.INTRODUCTION -> {
                                Spacer(Modifier.height(16.dp))
                                DarkPrimaryButton(
                                    label = "Begin Setup",
                                    onClick = {
                                        audioSystem.playButtonClick()
                                        audioSystem.playTransition()
                                        val nextScene = OnboardingScene.NAME_SETUP
                                        OnboardingSyncManager.syncStepAsync(
                                            context,
                                            buildProgress().copy(
                                                currentStep = nextScene.stepIndex,
                                                currentScene = nextScene.name
                                            ),
                                            completedStepName = OnboardingScene.INTRODUCTION.name
                                        )
                                        scene = nextScene
                                    }
                                )
                            }

                            OnboardingScene.NAME_SETUP -> {
                                val focusRequester = remember { FocusRequester() }
                                LaunchedEffect(Unit) {
                                    delay(350)
                                    runCatching { focusRequester.requestFocus() }
                                }

                                DarkConversationalInputField(
                                    value = fullName,
                                    onValueChange = { fullName = it },
                                    placeholder = "Enter your name (e.g. Ankit)",
                                    leadingIcon = Icons.Outlined.Person,
                                    focusRequester = focusRequester,
                                    onDone = {
                                        if (fullName.trim().length >= 2) {
                                            prefs.fullName = fullName.trim()
                                            keyboardController?.hide()
                                            audioSystem.playButtonClick()
                                            audioSystem.playTransition()
                                            val nextScene = OnboardingScene.LANGUAGE_SELECT
                                            OnboardingSyncManager.syncStepAsync(
                                                context,
                                                buildProgress().copy(
                                                    currentStep = nextScene.stepIndex,
                                                    currentScene = nextScene.name
                                                ),
                                                completedStepName = OnboardingScene.NAME_SETUP.name
                                            )
                                            scene = nextScene
                                        }
                                    }
                                )

                                Spacer(Modifier.height(24.dp))

                                DarkPrimaryButton(
                                    label = "Continue",
                                    enabled = fullName.trim().length >= 2,
                                    onClick = {
                                        prefs.fullName = fullName.trim()
                                        keyboardController?.hide()
                                        audioSystem.playButtonClick()
                                        audioSystem.playTransition()
                                        val nextScene = OnboardingScene.LANGUAGE_SELECT
                                        OnboardingSyncManager.syncStepAsync(
                                            context,
                                            buildProgress().copy(
                                                currentStep = nextScene.stepIndex,
                                                currentScene = nextScene.name
                                            ),
                                            completedStepName = OnboardingScene.NAME_SETUP.name
                                        )
                                        scene = nextScene
                                    }
                                )
                            }

                            OnboardingScene.LANGUAGE_SELECT -> {
                                DarkConversationalLanguageCard(
                                    selectedLanguage = language,
                                    onClick = {
                                        audioSystem.playSelectionClick()
                                        showLanguageDialog = true
                                    }
                                )

                                Spacer(Modifier.height(24.dp))

                                DarkPrimaryButton(
                                    label = "Continue",
                                    enabled = language.isNotBlank(),
                                    onClick = {
                                        prefs.language = language
                                        audioSystem.playButtonClick()
                                        audioSystem.playTransition()
                                        val nextScene = OnboardingScene.CALL_NAME_SETUP
                                        OnboardingSyncManager.syncStepAsync(
                                            context,
                                            buildProgress().copy(
                                                currentStep = nextScene.stepIndex,
                                                currentScene = nextScene.name
                                            ),
                                            completedStepName = OnboardingScene.LANGUAGE_SELECT.name
                                        )
                                        scene = nextScene
                                    }
                                )
                            }

                            OnboardingScene.CALL_NAME_SETUP -> {
                                val effectiveCallName = if (isFreePlan) "Boss" else callName

                                if (isFreePlan) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(100.dp))
                                                .background(DarkTokens.AccentPurple.copy(alpha = 0.14f))
                                                .border(0.8.dp, DarkTokens.AccentPurple.copy(alpha = 0.45f), RoundedCornerShape(100.dp))
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "FREE PLAN • LOCKED TO 'BOSS'",
                                                fontSize = 9.5.sp,
                                                fontFamily = AppFontFamily,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = DarkTokens.AccentPurple,
                                                letterSpacing = 0.9.sp
                                            )
                                        }

                                        Text(
                                            text = "Upgrade to customize",
                                            fontSize = 12.sp,
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DarkTokens.AccentPurple,
                                            modifier = Modifier.clickable {
                                                audioSystem.playSelectionClick()
                                                showUpgradePaywall = true
                                            }
                                        )
                                    }
                                }

                                DarkConversationalInputField(
                                    value = effectiveCallName,
                                    onValueChange = { callName = it },
                                    placeholder = "e.g. Boss, Bhai, ${fullName.ifBlank { "Sir" }}",
                                    leadingIcon = Icons.Outlined.RecordVoiceOver,
                                    readOnly = isFreePlan,
                                    onDone = {
                                        if (isFreePlan || callName.trim().length >= 2) {
                                            val finalCall = if (isFreePlan) "Boss" else callName.trim()
                                            prefs.userName = finalCall
                                            keyboardController?.hide()
                                            audioSystem.playButtonClick()
                                            audioSystem.playTransition()
                                            val nextScene = OnboardingScene.GOOGLE_API_SETUP
                                            OnboardingSyncManager.syncStepAsync(
                                                context,
                                                buildProgress().copy(
                                                    callName = finalCall,
                                                    currentStep = nextScene.stepIndex,
                                                    currentScene = nextScene.name
                                                ),
                                                completedStepName = OnboardingScene.CALL_NAME_SETUP.name
                                            )
                                            scene = nextScene
                                        }
                                    }
                                )

                                Spacer(Modifier.height(24.dp))

                                DarkPrimaryButton(
                                    label = "Continue",
                                    enabled = isFreePlan || callName.trim().length >= 2,
                                    onClick = {
                                        val finalCall = if (isFreePlan) "Boss" else callName.trim()
                                        prefs.userName = finalCall
                                        keyboardController?.hide()
                                        audioSystem.playButtonClick()
                                        audioSystem.playTransition()
                                        val nextScene = OnboardingScene.GOOGLE_API_SETUP
                                        OnboardingSyncManager.syncStepAsync(
                                            context,
                                            buildProgress().copy(
                                                callName = finalCall,
                                                currentStep = nextScene.stepIndex,
                                                currentScene = nextScene.name
                                            ),
                                            completedStepName = OnboardingScene.CALL_NAME_SETUP.name
                                        )
                                        scene = nextScene
                                    }
                                )
                            }

                            OnboardingScene.ACCESS_KEY_SETUP -> {
                                val isVerifying = keyState is KeyVerifyState.Verifying
                                val focusRequester = remember { FocusRequester() }

                                LaunchedEffect(Unit) {
                                    if (!isKeyVerified) {
                                        delay(350)
                                        runCatching { focusRequester.requestFocus() }
                                    }
                                }

                                DarkConversationalInputField(
                                    value = accessKey,
                                    onValueChange = {
                                        accessKey = it
                                        if (keyState is KeyVerifyState.Error) keyState = KeyVerifyState.Idle
                                    },
                                    placeholder = "••••••••••••••••",
                                    leadingIcon = Icons.Outlined.Key,
                                    isPassword = true,
                                    showPasswordToggle = true,
                                    focusRequester = focusRequester
                                )

                                // Verification status feedback
                                if (keyState is KeyVerifyState.Error) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ErrorOutline,
                                            contentDescription = "Error",
                                            tint = DarkTokens.StateError,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = (keyState as KeyVerifyState.Error).message,
                                            fontSize = 12.5.sp,
                                            fontFamily = AppFontFamily,
                                            color = DarkTokens.StateError,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                if (isKeyVerified) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Verified",
                                            tint = DarkTokens.StateSuccess,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Access key verified successfully",
                                            fontSize = 12.5.sp,
                                            fontFamily = AppFontFamily,
                                            color = DarkTokens.StateSuccess,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                // Purchase key button (Liquid Glass card)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidGlassElastic(
                                            shape = RoundedCornerShape(14.dp),
                                            intensity = LiquidGlassElasticIntensity.MEDIUM,
                                            glowColor = DarkTokens.AccentPurple
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x16151B28), Color(0x220D1119))),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), DarkTokens.BorderCard, Color.White.copy(alpha = 0.08f))),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            audioSystem.playSelectionClick()
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://novavoiceassistant.com")
                                            )
                                            context.startActivity(intent)
                                        }
                                        .padding(vertical = 14.dp, horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ShoppingCart,
                                            contentDescription = "Purchase",
                                            tint = DarkTokens.AccentPurple,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Don't have an access key? Purchase Access Key",
                                            fontSize = 13.sp,
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            color = DarkTokens.AccentPurple
                                        )
                                    }
                                }

                                Spacer(Modifier.height(20.dp))

                                DarkPrimaryButton(
                                    label = if (isKeyVerified) "Continue" else "Verify Access Key",
                                    enabled = (accessKey.trim().length >= 6) && !isVerifying,
                                    isLoading = isVerifying,
                                    onClick = {
                                        audioSystem.playButtonClick()
                                        if (isKeyVerified) {
                                            audioSystem.playTransition()
                                            scene = OnboardingScene.GOOGLE_API_SETUP
                                        } else {
                                            keyboardController?.hide()
                                            keyState = KeyVerifyState.Verifying
                                            coroutineScope.launch {
                                                val deviceId = android.provider.Settings.Secure.getString(
                                                    context.contentResolver,
                                                    android.provider.Settings.Secure.ANDROID_ID
                                                ) ?: ""
                                                val result = AccessKeyVerifier.verify(context, accessKey, deviceId)
                                                keyState = result
                                                if (result is KeyVerifyState.Success) {
                                                    result.newKey?.let { accessKey = it }
                                                    isKeyVerified = true
                                                    audioSystem.playSuccess()
                                                    delay(500)
                                                    audioSystem.playTransition()
                                                    scene = OnboardingScene.GOOGLE_API_SETUP
                                                }
                                            }
                                        }
                                    }
                                )
                            }

                            OnboardingScene.GOOGLE_API_SETUP -> {
                                val focusRequester = remember { FocusRequester() }
                                LaunchedEffect(Unit) {
                                    delay(350)
                                    runCatching { focusRequester.requestFocus() }
                                }

                                DarkConversationalInputField(
                                    value = googleApiKey,
                                    onValueChange = { googleApiKey = it },
                                    placeholder = "AIzaSy…",
                                    leadingIcon = Icons.Outlined.AutoAwesome,
                                    isPassword = true,
                                    showPasswordToggle = true,
                                    focusRequester = focusRequester,
                                    onDone = {
                                        if (googleApiKey.trim().length >= 8) {
                                            prefs.googleApiKey = googleApiKey.trim()
                                            keyboardController?.hide()
                                            audioSystem.playButtonClick()
                                            audioSystem.playSuccess()
                                            audioSystem.playTransition()
                                            val nextScene = if (isMaxPlan) OnboardingScene.MICROPHONE_TEST else OnboardingScene.PERMISSIONS
                                            OnboardingSyncManager.syncStepAsync(
                                                context,
                                                buildProgress().copy(
                                                    currentStep = nextScene.stepIndex,
                                                    currentScene = nextScene.name
                                                ),
                                                completedStepName = OnboardingScene.GOOGLE_API_SETUP.name
                                            )
                                            scene = nextScene
                                        }
                                    }
                                )

                                if (googleApiKey.trim().startsWith("sk-")) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "⚠️ Yeh OpenRouter/OpenAI key (sk-...) lag rahi hai. Yahan Google Gemini API key dalein (https://aistudio.google.com).",
                                        fontSize = 12.sp,
                                        fontFamily = AppFontFamily,
                                        color = Color(0xFFFF5252)
                                    )
                                }

                                Spacer(Modifier.height(14.dp))

                                // Google AI Studio Helper Link
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidGlassElastic(
                                            shape = RoundedCornerShape(14.dp),
                                            intensity = LiquidGlassElasticIntensity.MEDIUM,
                                            glowColor = DarkTokens.AccentPurple
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x16151B28), Color(0x220D1119))),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), DarkTokens.BorderCard, Color.White.copy(alpha = 0.08f))),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            audioSystem.playSelectionClick()
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://aistudio.google.com/app/apikey")
                                            )
                                            context.startActivity(intent)
                                        }
                                        .padding(vertical = 14.dp, horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Launch,
                                            contentDescription = "Get API Key",
                                            tint = DarkTokens.AccentIndigo,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Get free Gemini API Key from Google AI Studio",
                                            fontSize = 13.sp,
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            color = DarkTokens.AccentIndigo
                                        )
                                    }
                                }

                                Spacer(Modifier.height(20.dp))

                                DarkPrimaryButton(
                                    label = "Continue",
                                    enabled = googleApiKey.trim().length >= 8,
                                    onClick = {
                                        prefs.googleApiKey = googleApiKey.trim()
                                        keyboardController?.hide()
                                        audioSystem.playButtonClick()
                                        audioSystem.playSuccess()
                                        audioSystem.playTransition()
                                        val nextScene = if (isMaxPlan) OnboardingScene.MICROPHONE_TEST else OnboardingScene.PERMISSIONS
                                        OnboardingSyncManager.syncStepAsync(
                                            context,
                                            buildProgress().copy(
                                                currentStep = nextScene.stepIndex,
                                                currentScene = nextScene.name
                                            ),
                                            completedStepName = OnboardingScene.GOOGLE_API_SETUP.name
                                        )
                                        scene = nextScene
                                    }
                                )

                                Spacer(Modifier.height(14.dp))

                                Text(
                                    text = "I'll add this later",
                                    fontSize = 13.sp,
                                    fontFamily = AppFontFamily,
                                    color = DarkTokens.TextSecondary,
                                    modifier = Modifier
                                        .clickable {
                                            keyboardController?.hide()
                                            audioSystem.playSelectionClick()
                                            val nextScene = if (isMaxPlan) OnboardingScene.MICROPHONE_TEST else OnboardingScene.PERMISSIONS
                                            OnboardingSyncManager.syncStepAsync(
                                                context,
                                                buildProgress().copy(
                                                    currentStep = nextScene.stepIndex,
                                                    currentScene = nextScene.name
                                                ),
                                                completedStepName = OnboardingScene.GOOGLE_API_SETUP.name
                                            )
                                            scene = nextScene
                                        }
                                        .padding(vertical = 6.dp, horizontal = 12.dp)
                                )
                            }

                            OnboardingScene.OPENROUTER_API_SETUP -> {
                                val focusRequester = remember { FocusRequester() }
                                LaunchedEffect(Unit) {
                                    delay(350)
                                    runCatching { focusRequester.requestFocus() }
                                }

                                DarkConversationalInputField(
                                    value = openRouterApiKey,
                                    onValueChange = { openRouterApiKey = it },
                                    placeholder = "sk-or-v1-…",
                                    leadingIcon = Icons.Outlined.Visibility,
                                    isPassword = true,
                                    showPasswordToggle = true,
                                    focusRequester = focusRequester,
                                    onDone = {
                                        if (openRouterApiKey.trim().length >= 8) {
                                            keyboardController?.hide()
                                            audioSystem.playButtonClick()
                                            audioSystem.playSuccess()
                                            audioSystem.playTransition()
                                            scene = OnboardingScene.CONFIRMATION
                                        }
                                    }
                                )

                                Spacer(Modifier.height(14.dp))

                                // OpenRouter Key Helper Link
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidGlassElastic(
                                            shape = RoundedCornerShape(14.dp),
                                            intensity = LiquidGlassElasticIntensity.MEDIUM,
                                            glowColor = DarkTokens.AccentPurple
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x16151B28), Color(0x220D1119))),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), DarkTokens.BorderCard, Color.White.copy(alpha = 0.08f))),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            audioSystem.playSelectionClick()
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://openrouter.ai/keys")
                                            )
                                            context.startActivity(intent)
                                        }
                                        .padding(vertical = 14.dp, horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Launch,
                                            contentDescription = "OpenRouter Keys",
                                            tint = DarkTokens.AccentPurple,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Get free OpenRouter API Key from openrouter.ai",
                                            fontSize = 13.sp,
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            color = DarkTokens.AccentPurple
                                        )
                                    }
                                }

                                Spacer(Modifier.height(20.dp))

                                DarkPrimaryButton(
                                    label = "Continue",
                                    enabled = openRouterApiKey.trim().length >= 8,
                                    onClick = {
                                        keyboardController?.hide()
                                        audioSystem.playButtonClick()
                                        audioSystem.playSuccess()
                                        audioSystem.playTransition()
                                        scene = OnboardingScene.CONFIRMATION
                                    }
                                )
                            }

                            OnboardingScene.MICROPHONE_TEST -> {
                                if (isMaxPlan) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        VoiceAuthSetupContent(
                                            mode = VoiceAuthDialogMode.ENROLL,
                                            onEnrollmentCompleted = {
                                                isMicTested = true
                                                audioSystem.playSuccess()
                                                audioSystem.playTransition()
                                                scene = OnboardingScene.PERMISSIONS
                                            }
                                        )
                                        androidx.compose.material3.TextButton(
                                            onClick = {
                                                audioSystem.playButtonClick()
                                                audioSystem.playTransition()
                                                scene = OnboardingScene.PERMISSIONS
                                            }
                                        ) {
                                            Text(
                                                text = "Skip for now (set up later in Settings)",
                                                fontSize = 12.5.sp,
                                                fontFamily = AppFontFamily,
                                                color = DarkTokens.TextSecondary
                                            )
                                        }
                                    }
                                } else {
                                    LaunchedEffect(Unit) {
                                        scene = OnboardingScene.PERMISSIONS
                                    }
                                }
                            }

                            OnboardingScene.CONFIRMATION -> {
                                Spacer(Modifier.height(12.dp))

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidGlassElastic(
                                            shape = RoundedCornerShape(18.dp),
                                            intensity = LiquidGlassElasticIntensity.LARGE,
                                            glowColor = DarkTokens.AccentPurple
                                        )
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(
                                            Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x16151B28), Color(0x220D1119))),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.44f), DarkTokens.AccentPurple.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(13.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Name", fontSize = 14.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(fullName.ifBlank { "User" }, fontSize = 15.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, color = DarkTokens.TextPrimary)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Language", fontSize = 14.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(language, fontSize = 15.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, color = DarkTokens.AccentPurple)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Max Calls You", fontSize = 14.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(if (isFreePlan) "Boss" else callName.ifBlank { "Boss" }, fontSize = 14.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, color = DarkTokens.TextPrimary)
                                    }
                                }

                                Spacer(Modifier.height(24.dp))

                                DarkPrimaryButton(
                                    label = "Ready to Launch",
                                    onClick = {
                                        audioSystem.playButtonClick()
                                        audioSystem.playTransition()
                                        scene = OnboardingScene.PERMISSIONS
                                    }
                                )
                            }

                            OnboardingScene.PERMISSIONS -> {
                                val permItems = remember {
                                    listOf(
                                        Triple(Icons.Outlined.Mic, "Microphone", "Voice commands, wake word & live talk"),
                                        Triple(Icons.Outlined.Notifications, "Notifications", "Read & summarize notifications when asked"),
                                        Triple(Icons.Outlined.Phone, "Phone & Contacts", "Call contacts & announce incoming calls"),
                                        Triple(Icons.Outlined.Layers, "Display Over Apps", "Floating liquid glass voice bar"),
                                        Triple(Icons.Outlined.CameraAlt, "Camera", "Visual help, QR pay & Privacy Shield"),
                                        Triple(Icons.Outlined.LocationOn, "Location", "Local weather, maps & SOS safety"),
                                        Triple(Icons.Outlined.Alarm, "Alarms & System", "Reminders, brightness & background reliability")
                                    )
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    permItems.forEach { (icon, title, desc) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(DarkTokens.InputSurface.copy(alpha = 0.85f))
                                                .border(0.8.dp, DarkTokens.BorderSubtle, RoundedCornerShape(14.dp))
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(DarkTokens.AccentPurple.copy(alpha = 0.14f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = null,
                                                    tint = DarkTokens.AccentPurple,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = title,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = AppFontFamily,
                                                    color = DarkTokens.TextPrimary
                                                )
                                                Text(
                                                    text = desc,
                                                    fontSize = 11.sp,
                                                    fontFamily = AppFontFamily,
                                                    color = DarkTokens.TextSecondary
                                                )
                                            }
                                        }
                                    }

                                    // Privacy Notice Card
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(DarkTokens.AccentPurple.copy(alpha = 0.08f))
                                            .border(0.9.dp, DarkTokens.BorderCard, RoundedCornerShape(14.dp))
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Shield,
                                                contentDescription = null,
                                                tint = DarkTokens.AccentPurple,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Privacy Notice",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = AppFontFamily,
                                                color = DarkTokens.AccentPurple
                                            )
                                        }
                                        Text(
                                            text = "These permissions are used only to power the tools you ask Vash to run. We never sell or share your contacts, audio, notifications, or screen data. You can turn off or revoke any permission anytime in Android Settings.",
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            fontFamily = AppFontFamily,
                                            color = DarkTokens.TextSecondary
                                        )
                                    }

                                    Spacer(Modifier.height(6.dp))

                                    DarkPrimaryButton(
                                        label = "Allow & Continue",
                                        enabled = true,
                                        leadingIcon = Icons.Outlined.VerifiedUser,
                                        trailingIcon = Icons.AutoMirrored.Outlined.ArrowForward,
                                        onClick = {
                                            audioSystem.playButtonClick()
                                            advanceDisclosureFrom(0)
                                        }
                                    )

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(100.dp))
                                            .clickable {
                                                audioSystem.playButtonClick()
                                                scene = OnboardingScene.READY
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Skip for now",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            fontFamily = AppFontFamily,
                                            color = DarkTokens.TextTertiary
                                        )
                                    }
                                }
                            }

                            OnboardingScene.READY -> {
                                val effectiveCall = if (isFreePlan) "Boss" else callName.trim().ifBlank { "Boss" }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidGlassElastic(
                                            shape = RoundedCornerShape(18.dp),
                                            intensity = LiquidGlassElasticIntensity.LARGE,
                                            glowColor = DarkTokens.AccentPurple
                                        )
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(
                                            Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x16151B28), Color(0x220D1119))),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.44f), DarkTokens.AccentPurple.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Name", fontSize = 13.5.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(fullName.ifBlank { "User" }, fontSize = 14.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, color = DarkTokens.TextPrimary)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Language", fontSize = 13.5.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(language, fontSize = 14.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, color = DarkTokens.AccentPurple)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Max Calls You", fontSize = 13.5.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(effectiveCall, fontSize = 14.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, color = DarkTokens.TextPrimary)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Active Plan", fontSize = 13.5.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(activePlan.title, fontSize = 14.sp, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, color = DarkTokens.AccentPurple)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Google API Key", fontSize = 13.5.sp, fontFamily = AppFontFamily, color = DarkTokens.TextSecondary)
                                        Text(
                                            text = if (googleApiKey.trim().length >= 8) "Connected" else "Add later in Settings",
                                            fontSize = 13.5.sp,
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (googleApiKey.trim().length >= 8) DarkTokens.StateSuccess else DarkTokens.TextSecondary
                                        )
                                    }
                                }

                                Spacer(Modifier.height(24.dp))

                                var isLaunching by remember { mutableStateOf(false) }
                                DarkPrimaryButton(
                                    label = "Begin with Max",
                                    enabled = !isLaunching,
                                    isLoading = isLaunching,
                                    loadingLabel = "Launching Max…",
                                    leadingIcon = Icons.Outlined.AutoAwesome,
                                    trailingIcon = Icons.AutoMirrored.Outlined.ArrowForward,
                                    onClick = {
                                        if (isLaunching) return@DarkPrimaryButton
                                        isLaunching = true
                                        audioSystem.playButtonClick()
                                        audioSystem.playAscent()

                                        val cleanFull = fullName.trim()
                                        prefs.fullName = cleanFull
                                        prefs.userName = effectiveCall
                                        prefs.language = language
                                        if (googleApiKey.trim().length >= 8) {
                                            prefs.googleApiKey = googleApiKey.trim()
                                        }
                                        prefs.isWakeWordTrained = true
                                        prefs.onboardingCompleted = true
                                        val finalProgress = buildProgress(completed = true).copy(
                                            fullName = cleanFull,
                                            callName = effectiveCall,
                                            currentScene = "COMPLETED"
                                        )
                                        prefs.clearOnboardingCache()

                                        coroutineScope.launch {
                                            try {
                                                OnboardingSyncManager.syncStepAndAwait(
                                                    context = context,
                                                    progress = finalProgress,
                                                    completedStepName = OnboardingScene.READY.name
                                                )
                                                onComplete()
                                            } catch (_: Exception) {
                                                isLaunching = false
                                                onComplete()
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Navigation Row (Back available on EVERY step all the way to Choose Plan / Sign-In)
            val handleStepBack: () -> Unit = {
                audioSystem.playButtonClick()
                when (scene) {
                    OnboardingScene.ARRIVAL -> onBackToPlans?.invoke()
                    OnboardingScene.INTRODUCTION -> scene = OnboardingScene.ARRIVAL
                    OnboardingScene.NAME_SETUP -> scene = OnboardingScene.INTRODUCTION
                    OnboardingScene.LANGUAGE_SELECT -> scene = OnboardingScene.NAME_SETUP
                    OnboardingScene.CALL_NAME_SETUP -> scene = OnboardingScene.LANGUAGE_SELECT
                    OnboardingScene.GOOGLE_API_SETUP -> scene = OnboardingScene.CALL_NAME_SETUP
                    OnboardingScene.ACCESS_KEY_SETUP -> scene = OnboardingScene.CALL_NAME_SETUP
                    OnboardingScene.OPENROUTER_API_SETUP -> scene = OnboardingScene.GOOGLE_API_SETUP
                    OnboardingScene.MICROPHONE_TEST -> scene = OnboardingScene.GOOGLE_API_SETUP
                    OnboardingScene.CONFIRMATION -> scene = if (isMaxPlan) OnboardingScene.MICROPHONE_TEST else OnboardingScene.GOOGLE_API_SETUP
                    OnboardingScene.PERMISSIONS -> scene = if (isMaxPlan) OnboardingScene.MICROPHONE_TEST else OnboardingScene.GOOGLE_API_SETUP
                    OnboardingScene.READY -> scene = OnboardingScene.PERMISSIONS
                }
            }

            androidx.activity.compose.BackHandler(enabled = scene != OnboardingScene.ARRIVAL || onBackToPlans != null) {
                handleStepBack()
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (scene != OnboardingScene.ARRIVAL || onBackToPlans != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .liquidGlassElastic(
                                shape = RoundedCornerShape(100.dp),
                                intensity = LiquidGlassElasticIntensity.SMALL,
                                glowColor = DarkTokens.AccentPurple
                            )
                            .clip(RoundedCornerShape(100.dp))
                            .background(
                                Brush.verticalGradient(listOf(Color(0x22FFFFFF), Color(0x14141926))),
                                RoundedCornerShape(100.dp)
                            )
                            .border(
                                0.9.dp,
                                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.10f))),
                                RoundedCornerShape(100.dp)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                SoftSwitchSound.playTap(context)
                                handleStepBack()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = DarkTokens.TextPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (scene == OnboardingScene.ARRIVAL) "Plans" else "Back",
                            fontSize = 12.5.sp,
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Medium,
                            color = DarkTokens.TextPrimary
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                Text(
                    text = "Encrypted Connection",
                    fontSize = 11.sp,
                    fontFamily = AppFontFamily,
                    color = DarkTokens.TextTertiary,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Language Picker Dialog Overlay (Pure Dark Theme)
        if (showLanguageDialog) {
            DarkLanguagePickerDialog(
                selectedLanguage = language,
                onDismiss = { showLanguageDialog = false },
                onSelect = { selected ->
                    language = selected
                    showLanguageDialog = false
                    audioSystem.playSelectionClick()
                }
            )
        }

        if (showUpgradePaywall) {
            SubscriptionPaywallDialog(
                onDismiss = { showUpgradePaywall = false }
            )
        }

        // Sequential prominent disclosures shown one-by-one during Onboarding
        when (activeDisclosureStep) {
            1 -> {
                AiDataConsentDialog(
                    onAgree = {
                        prefs.aiDataConsentGranted = true
                        advanceDisclosureFrom(1)
                    },
                    onDecline = {
                        prefs.aiDataConsentGranted = false
                        advanceDisclosureFrom(1)
                    }
                )
            }
            2 -> {
                AccessibilityProminentDisclosureDialog(
                    onAgree = {
                        prefs.accessibilityConsentGranted = true
                        prefs.accessibilityConsentTimestampMs = System.currentTimeMillis()
                        advanceDisclosureFrom(2)
                        MJAccessibilityService.openAccessibilitySettings(context, skipDisclosure = true)
                    },
                    onDecline = {
                        prefs.accessibilityConsentGranted = false
                        advanceDisclosureFrom(2)
                    }
                )
            }
            3 -> {
                NotificationAccessDisclosureDialog(
                    onAgree = {
                        prefs.notificationConsentGranted = true
                        prefs.notificationConsentTimestampMs = System.currentTimeMillis()
                        prefs.toolCallAnnounce = true
                        prefs.toolNotifications = true
                        advanceDisclosureFrom(3)
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    onDecline = {
                        prefs.notificationConsentGranted = false
                        advanceDisclosureFrom(3)
                    }
                )
            }
            4 -> {
                CallLogDisclosureDialog(
                    onAgree = {
                        prefs.callLogConsentGranted = true
                        prefs.callLogConsentTimestampMs = System.currentTimeMillis()
                        onboardingCallLogLauncher.launch(Manifest.permission.READ_CALL_LOG)
                    },
                    onDecline = {
                        prefs.callLogConsentGranted = false
                        advanceDisclosureFrom(4)
                    }
                )
            }
            5 -> {
                GalleryDisclosureDialog(
                    onAgree = {
                        prefs.galleryConsentGranted = true
                        prefs.galleryConsentTimestampMs = System.currentTimeMillis()
                        onboardingGalleryLauncher.launch(SmartGalleryManager.requiredPermission())
                    },
                    onDecline = {
                        prefs.galleryConsentGranted = false
                        finishOnboardingDisclosures()
                    }
                )
            }
        }
    }
}