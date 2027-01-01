package com.max.assistant

import androidx.activity.compose.BackHandler

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.compose.foundation.border
import com.max.assistant.theme.BgDark
import com.max.assistant.theme.MJPurple
import com.max.assistant.theme.SubText
import com.max.assistant.theme.LiquidGlassBackground
import com.max.assistant.theme.LocalAppColors
import com.max.assistant.theme.neonGlassCard
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import kotlin.math.absoluteValue

// ═══════════════════════════════════════════════════════════════════════
//  SCREEN ENUM
// ═══════════════════════════════════════════════════════════════════════

private enum class AppScreen { SPLASH, LOGIN, ONBOARDING, CHOOSE_PLAN, MAIN }

// ═══════════════════════════════════════════════════════════════════════
//  MAIN ACTIVITY - OPTIMIZED (No Repeated Popups!)
// ═══════════════════════════════════════════════════════════════════════

class MainActivity : ComponentActivity() {

    companion object {
        var activeInstance: MainActivity? = null
        private const val KEY_BATTERY_ASKED = "battery_asked"
        private const val KEY_DND_ASKED = "dnd_asked"
    }

    private lateinit var db: DatabaseHelper
    lateinit var prefs: AppPreferences
    private val messagesState  = mutableStateListOf<Message>()
    private val isRunningState = mutableStateOf(false)
    private val isDarkModeState = mutableStateOf(true)
    private val isProcessingCommandState = mutableStateOf(false)
    private val redirectToInfoTrigger = mutableIntStateOf(0)
    private val appOpenTrigger = mutableIntStateOf(0)
    private val showOverlayExplainDialogState = mutableStateOf(false)
    private var overlayPromptDismissedThisSession = false

    // ✅ Permission tracking (SharedPreferences)
    private val permPrefs by lazy {
        getSharedPreferences("max_permissions", MODE_PRIVATE)
    }

    // Permission step counter for chained requests
    private var permStep = 0
    private var runPostChainExtras = false
    private var pendingStartAfterPermission = false
    private var pendingStartAfterOverlay = false

    /** Triggered only after the user taps "Allow" on the Onboarding Permissions & Privacy page. */
    fun requestAllPermissionsFromOnboarding() {
        runPostChainExtras = true
        startPermissionChain()
    }

    /** Called by WakeWordService if foreground service startup fails or is stopped due to permissions. */
    fun onServiceFailedToStart(reason: String) {
        runOnUiThread {
            isRunningState.value = false
            prefs.isServiceEnabled = false
            Toast.makeText(
                this,
                reason.ifBlank { "Unable to start voice assistant." },
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun isOverlayPromptVisible(): Boolean = showOverlayExplainDialogState.value
    fun onOverlayPromptAllow() = openOverlayPermissionSettingsForStart()
    fun onOverlayPromptSkip() = continueWithoutOverlay()

    // ══════════════════════════════════════════════════════════════════════════
    // Permission Launchers
    // ══════════════════════════════════════════════════════════════════════════

    /** Step 0 — RECORD_AUDIO */
    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (pendingStartAfterPermission) {
            pendingStartAfterPermission = false
            if (granted) {
                maybePromptOverlayOrStart()
            } else {
                Toast.makeText(
                    this,
                    "Microphone permission is required to start the voice assistant. Enable it in App Settings.",
                    Toast.LENGTH_LONG
                ).show()
            }
            return@registerForActivityResult
        }
        if (granted) {
            WakeWordService.activeInstance?.startRecordingIfPermitted()
        }
        nextPermStep()
    }

    /** Step 1 — POST_NOTIFICATIONS (Android 13+) */
    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> nextPermStep() }

    /** Step 2 — CALL_PHONE */
    private val callPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> nextPermStep() }

    /** Step 3 — READ_CONTACTS + WRITE_CONTACTS */
    private val contactPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> nextPermStep() }

    /** Step 4 — SYSTEM_ALERT_WINDOW overlay (optional, explained first) */
    private val overlayPermLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (pendingStartAfterOverlay) {
            pendingStartAfterOverlay = false
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
            prefs.overlayFeatureOptIn = granted
            Toast.makeText(
                this,
                if (granted) "Display over apps enabled. Starting voice assistant."
                else "Display over apps not enabled. Starting voice assistant without floating overlay.",
                Toast.LENGTH_LONG
            ).show()
            startWakeWord()
            return@registerForActivityResult
        }
        nextPermStep()
    }

    private fun openOverlayPermissionSettingsForStart() {
        overlayPromptDismissedThisSession = true
        showOverlayExplainDialogState.value = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
            startWakeWord()
            return
        }
        try {
            pendingStartAfterOverlay = true
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermLauncher.launch(intent)
        } catch (e: Exception) {
            pendingStartAfterOverlay = false
            Toast.makeText(
                this,
                "Could not open Overlay Settings (${e.message ?: "error"}). Starting voice assistant without floating overlay.",
                Toast.LENGTH_LONG
            ).show()
            startWakeWord()
        }
    }

    private fun continueWithoutOverlay() {
        overlayPromptDismissedThisSession = true
        showOverlayExplainDialogState.value = false
        Toast.makeText(
            this,
            "Starting voice assistant without floating overlay. You can enable it anytime in Settings.",
            Toast.LENGTH_SHORT
        ).show()
        startWakeWord()
    }

    private fun maybePromptOverlayOrStart() {
        val needsOverlay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)
        if (needsOverlay && !overlayPromptDismissedThisSession) {
            showOverlayExplainDialogState.value = true
            return
        }
        startWakeWord()
    }

    /** Step 5 — WRITE_SETTINGS (brightness control) */
    private val writeSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { nextPermStep() }

    /** Step 6 — SCHEDULE_EXACT_ALARM (Android 12+) */
    private val exactAlarmLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { nextPermStep() }

    /** Step 7 — SEND_SMS (Emergency SOS only; RECEIVE_SMS removed for Play policy compliance) */
    private val smsPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> nextPermStep() }

    /** Step 8 — ACCESS_FINE_LOCATION + ACCESS_COARSE_LOCATION */
    private val locationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> nextPermStep() }

    /** Step 10 — READ_PHONE_STATE + ANSWER_PHONE_CALLS */
    private val phoneStatePermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> nextPermStep() }

    /** Step 11 — BLUETOOTH_CONNECT + BLUETOOTH_ADMIN */
    private val bluetoothPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> nextPermStep() }

    // After other launchers (around line 50-100)

    /** Step 12 — CAMERA */
    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> nextPermStep() }

    /** Step 13 — STORAGE */
    private val storagePermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> nextPermStep() }

    // ══════════════════════════════════════════════════════════════════════════
    // ✅ SMART HELPERS (No Repeated Popups)
    // ══════════════════════════════════════════════════════════════════════════

    private fun checkNotificationListenerPermission() {
        // Notification Listener service removed from manifest in Play Store release.
    }

    /**
     * ✅ Battery Optimization - Ask ONLY ONCE
     * If already asked or already exempted → Skip silently
     */
    private fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(POWER_SERVICE) as PowerManager

            // Already exempted? Skip!
            if (pm.isIgnoringBatteryOptimizations(packageName)) {
                return
            }

            // Already asked? Skip!
            // Battery optimization request removed for Google Play compliance.
            return
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ✅ OPTIMIZED Permission Chain (DND Removed)
    // ══════════════════════════════════════════════════════════════════════════

    private fun startPermissionChain() {
        permStep = 0
        nextPermStep()
    }

    private fun nextPermStep() {
        when (permStep++) {

            // 0 — RECORD_AUDIO
            0 -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                else nextPermStep()
            }

            // 1 — POST_NOTIFICATIONS (Android 13+)
            1 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else nextPermStep()
            }

            // 2 — CALL_PHONE
            2 -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
                    != PackageManager.PERMISSION_GRANTED
                ) callPermLauncher.launch(Manifest.permission.CALL_PHONE)
                else nextPermStep()
            }

            // 3 — READ_CONTACTS (WRITE_CONTACTS removed since not declared in manifest)
            3 -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
                    != PackageManager.PERMISSION_GRANTED
                ) contactPermLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                else nextPermStep()
            }

            // 4 — SYSTEM_ALERT_WINDOW (optional, off by default; explained & enabled manually in Settings)
            4 -> nextPermStep()

            // 5 — WRITE_SETTINGS (optional, off by default; explained & enabled manually in Settings)
            5 -> nextPermStep()

            // 6 — SCHEDULE_EXACT_ALARM removed for Play policy compliance (reminders use inexact alarms)
            6 -> nextPermStep()

            // 7 — SMS REMOVED (SEND_SMS, RECEIVE_SMS, READ_SMS all removed for Play policy compliance)
            7 -> nextPermStep()

            // 8 — LOCATION (weather)
            8 -> {
                val needed = listOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ).filter {
                    ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                }
                if (needed.isNotEmpty()) locationPermLauncher.launch(needed.toTypedArray())
                else nextPermStep()
            }

            // ✅ 9 — DND REMOVED! (Was causing repeated popups)
            // Skip to step 10
            9 -> nextPermStep()

            // 10 — READ_PHONE_STATE + ANSWER_PHONE_CALLS (READ_CALL_LOG removed for Play policy compliance)
            10 -> {
                val needed = buildList {
                    if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_PHONE_STATE)
                        != PackageManager.PERMISSION_GRANTED)
                        add(Manifest.permission.READ_PHONE_STATE)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ANSWER_PHONE_CALLS)
                        != PackageManager.PERMISSION_GRANTED)
                        add(Manifest.permission.ANSWER_PHONE_CALLS)
                }
                if (needed.isNotEmpty()) phoneStatePermLauncher.launch(needed.toTypedArray())
                else nextPermStep()
            }

            // 11 — BLUETOOTH_CONNECT + BLUETOOTH_ADMIN
            11 -> {
                val needed = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED)
                        add(Manifest.permission.BLUETOOTH_CONNECT)

                    if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.BLUETOOTH_ADMIN)
                        != PackageManager.PERMISSION_GRANTED)
                        add(Manifest.permission.BLUETOOTH_ADMIN)
                }
                if (needed.isNotEmpty()) bluetoothPermLauncher.launch(needed.toTypedArray())
                else nextPermStep()
            }

            // After step 11 (Bluetooth), add:

// 12 — CAMERA
            12 -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                    != PackageManager.PERMISSION_GRANTED
                ) cameraPermLauncher.launch(Manifest.permission.CAMERA)
                else nextPermStep()
            }

// 13 — STORAGE / GALLERY (READ_MEDIA_IMAGES on Android 13+ for Smart Gallery AI search & album creation)
            13 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        storagePermLauncher.launch(arrayOf(Manifest.permission.READ_MEDIA_IMAGES))
                    } else {
                        nextPermStep()
                    }
                } else {
                    val needed = listOf(
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        Manifest.permission.READ_EXTERNAL_STORAGE
                    ).filter {
                        ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (needed.isNotEmpty()) storagePermLauncher.launch(needed.toTypedArray())
                    else nextPermStep()
                }
            }

            // All done
            else -> {
                if (runPostChainExtras) {
                    runPostChainExtras = false
                    requestBatteryOptimizationExemption()
                    checkNotificationListenerPermission()
                }
                autoStartServiceIfNeeded()
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Service Control
    // ══════════════════════════════════════════════════════════════════════════

    private fun autoStartServiceIfNeeded() {
        if (prefs.isServiceEnabled) startWakeWord()
    }

    private fun handleStartStop() {
        if (isRunningState.value) {
            runCatching { stopService(Intent(this, WakeWordService::class.java)) }
            isRunningState.value   = false
            prefs.isServiceEnabled = false
            return
        }

        if (!prefs.aiDataConsentGranted) {
            Toast.makeText(
                this,
                "Please review and accept the AI Data Processing Consent first.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (prefs.googleApiKey.isBlank()) {
            val apiMsg = if (prefs.isReviewerAccount) {
                "Reviewer Gemini API key is not configured on the server yet (REVIEWER_GEMINI_API_KEY). Add a key in Settings to test voice."
            } else {
                "Please add your Gemini API key in Settings to start Vash."
            }
            Toast.makeText(this, apiMsg, Toast.LENGTH_LONG).show()
            redirectToInfoTrigger.intValue += 1
            return
        }

        if (!allCorePermsGranted()) {
            Toast.makeText(
                this,
                "Microphone permission is required to start the voice assistant.",
                Toast.LENGTH_SHORT
            ).show()
            pendingStartAfterPermission = true
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        maybePromptOverlayOrStart()
    }

    private fun allCorePermsGranted(): Boolean {
        // Overlay (SYSTEM_ALERT_WINDOW) is optional and OFF by default in Play Store builds.
        // Only RECORD_AUDIO is required to start the voice assistant.
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    private fun startWakeWord() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(
                this,
                "Microphone permission is required to start the voice assistant.",
                Toast.LENGTH_LONG
            ).show()
            pendingStartAfterPermission = true
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        try {
            val intent = Intent(this, WakeWordService::class.java).apply {
                putExtra("START_IMMEDIATELY", false)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            isRunningState.value   = true
            prefs.isServiceEnabled = true
            WakeWordService.activeInstance?.startRecordingIfPermitted()
            Toast.makeText(this, "Vash voice assistant started.", Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            isRunningState.value   = false
            prefs.isServiceEnabled = false
            Toast.makeText(
                this,
                "Unable to start microphone service: ${e.message ?: "permission denied"}.",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            isRunningState.value   = false
            prefs.isServiceEnabled = false
            Toast.makeText(
                this,
                "Could not start voice assistant: ${e.message ?: e.javaClass.simpleName}.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Lifecycle
    // ══════════════════════════════════════════════════════════════════════════

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = this

        ToolHandler.initialize(this)
        SubscriptionManager.initialize(this)
        db    = DatabaseHelper(this)
        prefs = AppPreferences(this)
        ProactiveIdleNotifier.recordInteraction(this)
        BackgroundNotificationJobService.schedule(this)
        messagesState.addAll(db.getRecentMessages(2))
        lifecycleScope.launch(Dispatchers.IO) {
            OnboardingSyncManager.fetchLiveAppConfig(this@MainActivity)
            AuthManager.refreshSessionIfLoggedIn(this@MainActivity)
            SubscriptionManager.syncFromPrefs(this@MainActivity)
            val fullHistory = db.getRecentMessages(50)
            withContext(Dispatchers.Main) {
                messagesState.clear()
                messagesState.addAll(fullHistory)
            }
        }

        isRunningState.value = prefs.isServiceEnabled
        prefs.isDarkMode = true
        isDarkModeState.value = true

        setContent {
            var appLanguage by remember { mutableStateOf(prefs.language.ifBlank { "English" }) }
            com.max.assistant.theme.NovaTheme(darkTheme = true) {
                CompositionLocalProvider(LocalAppLanguage provides appLanguage) {
                    AppRoot(
                        messages       = messagesState,
                        isRunning      = isRunningState.value,
                        prefs          = prefs,
                        onStartStop    = { handleStartStop() },
                        onClearHistory = { db.clearAll(); messagesState.clear() },
                        onDeleteMessages = { toDelete ->
                            if (toDelete.isEmpty()) return@AppRoot
                            val idSet = toDelete.mapNotNull { m -> m.id.takeIf { it > 0L } }.toSet()
                            val refSet = toDelete.toSet()
                            val removedSnapshot = messagesState.filter { msg ->
                                (msg.id > 0L && msg.id in idSet) || msg in refSet
                            }
                            messagesState.removeAll { msg ->
                                (msg.id > 0L && msg.id in idSet) || msg in refSet
                            }
                            lifecycleScope.launch(Dispatchers.IO) {
                                try {
                                    db.deleteMessages(toDelete.map { it.id })
                                } catch (e: Exception) {
                                    android.util.Log.e("MainActivity", "Failed to delete messages: ${e.message}", e)
                                    withContext(Dispatchers.Main) {
                                        // Bring failed items back in chronological order & inform user
                                        val existingIds = messagesState.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
                                        val toRestore = removedSnapshot.filter { m ->
                                            m.id <= 0L || m.id !in existingIds
                                        }
                                        if (toRestore.isNotEmpty()) {
                                            messagesState.addAll(toRestore)
                                            messagesState.sortBy { it.timestamp }
                                        }
                                        Toast.makeText(
                                            this@MainActivity,
                                            "Failed to delete messages. Please try again.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        },
                        onToggleDarkMode = {
                            prefs.isDarkMode = true
                            isDarkModeState.value = true
                        },
                        onLanguageChanged = { newLang ->
                            appLanguage = newLang
                        },
                        onSendMessage = { text -> handleSendChatMessage(text) },
                        isProcessing = isProcessingCommandState.value,
                        redirectToInfoTrigger = redirectToInfoTrigger.intValue,
                        appOpenTrigger = appOpenTrigger.intValue,
                        onStopServiceOnLogout = {
                            WakeWordService.activeInstance?.stopSelf()
                            stopService(Intent(this@MainActivity, WakeWordService::class.java))
                            isRunningState.value = false
                        }
                    )
                }
            }
        }

        // Permissions are now requested only when the user taps "Allow" on the
        // Onboarding Permissions & Privacy page (or when starting the service).
    }

    override fun onStart() {
        super.onStart()
        appOpenTrigger.intValue++
    }

    override fun onResume() {
        super.onResume()
        if (prefs.isLoggedIn) {
            AuthManager.startSessionMonitor(this@MainActivity)
        }
        messagesState.clear()
        lifecycleScope.launch(Dispatchers.IO) {
            AppControlManager.checkAppStatus(this@MainActivity)
            if (prefs.isLoggedIn) {
                AuthManager.refreshSessionIfLoggedIn(this@MainActivity)
            }
            val fullHistory = db.getRecentMessages(50)
            withContext(Dispatchers.Main) {
                if (messagesState.size != fullHistory.size ||
                    messagesState.lastOrNull()?.id != fullHistory.lastOrNull()?.id
                ) {
                    messagesState.clear()
                    messagesState.addAll(fullHistory)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        AuthManager.stopSessionMonitor()
        if (prefs.isLoggedIn) {
            OnboardingSyncManager.saveFullUserDetailsBackground(this)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AuthManager.stopSessionMonitor()
        if (activeInstance == this) {
            activeInstance = null
        }
    }

    fun refreshMessages() {
        runOnUiThread {
            messagesState.clear()
            messagesState.addAll(db.getRecentMessages(2))
            lifecycleScope.launch(Dispatchers.IO) {
                val fullHistory = db.getRecentMessages(50)
                withContext(Dispatchers.Main) {
                    messagesState.clear()
                    messagesState.addAll(fullHistory)
                }
            }
        }
    }

    fun updateLiveUserMessage(text: String) {
        runOnUiThread {
            val lastIndex = messagesState.indexOfLast { it.role == "user" && it.id == -1L }
            if (lastIndex != -1) {
                messagesState[lastIndex] = Message(id = -1L, role = "user", content = text)
            } else {
                messagesState.add(Message(id = -1L, role = "user", content = text))
            }
        }
    }

    fun updateLiveAssistantMessage(text: String) {
        runOnUiThread {
            val lastIndex = messagesState.indexOfLast { it.role == "assistant" && it.id == -2L }
            if (lastIndex != -1) {
                messagesState[lastIndex] = Message(id = -2L, role = "assistant", content = text)
            } else {
                messagesState.add(Message(id = -2L, role = "assistant", content = text))
            }
        }
    }

    fun clearLiveMessages() {
        runOnUiThread {
            messagesState.removeAll { it.id == -1L || it.id == -2L }
        }
    }

    fun handleSendChatMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return

        if (!prefs.aiDataConsentGranted) {
            Toast.makeText(
                this,
                "Please review and accept the AI Data Processing Consent first.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (prefs.googleApiKey.isBlank()) {
            Toast.makeText(
                this,
                "Please add your Gemini API key in Settings first.",
                Toast.LENGTH_LONG
            ).show()
            redirectToInfoTrigger.intValue += 1
            return
        }

        val userMsgId = db.saveMessage("user", trimmed)
        val userMsg = Message(id = userMsgId, role = "user", content = trimmed)
        messagesState.add(userMsg)

        isProcessingCommandState.value = true
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val assistantReply = TextCommandManager.processChatMessage(
                    rawInput = trimmed,
                    context = this@MainActivity,
                    prefs = prefs,
                    db = db
                )

                val assistantMsgId = db.saveMessage("assistant", assistantReply)
                val assistantMsg = Message(id = assistantMsgId, role = "assistant", content = assistantReply)
                withContext(Dispatchers.Main) {
                    messagesState.add(assistantMsg)
                    isProcessingCommandState.value = false
                }
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Failed to process text command: ${e.message}", e)
                val errMsg = "Sorry, command process karne mein error aaya: ${e.message}"
                val errId = db.saveMessage("assistant", errMsg)
                withContext(Dispatchers.Main) {
                    messagesState.add(Message(id = errId, role = "assistant", content = errMsg))
                    isProcessingCommandState.value = false
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// ─────────────────────────────────────────────────────────────
//  APP ROOT - Splash | Onboarding | Main
// ─────────────────────────────────────────────────────────────

@Composable
fun AppRoot(
    messages: List<Message>,
    isRunning: Boolean,
    prefs: AppPreferences,
    onStartStop: () -> Unit,
    onClearHistory: () -> Unit,
    onDeleteMessages: (List<Message>) -> Unit = {},
    onToggleDarkMode: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    onSendMessage: (String) -> Unit = {},
    isProcessing: Boolean = false,
    redirectToInfoTrigger: Int = 0,
    appOpenTrigger: Int = 0,
    onStopServiceOnLogout: () -> Unit = {}
) {
    val context = LocalContext.current
    var screen  by remember { mutableStateOf(AppScreen.SPLASH) }
    var askNicknameAfterLogin by remember { mutableStateOf(false) }

    val forcedLogoutReason by AuthManager.forcedLogoutReason.collectAsState()
    val appControl by AppControlManager.state.collectAsState()
    val gateScope = rememberCoroutineScope()
    val isGateBlocked = appControl.maintenanceActive || appControl.forceUpdateRequired

    LaunchedEffect(Unit) {
        AppControlManager.checkAppStatus(context)
    }

    LaunchedEffect(forcedLogoutReason, screen) {
        if (!forcedLogoutReason.isNullOrBlank() && screen != AppScreen.SPLASH && screen != AppScreen.LOGIN) {
            onStopServiceOnLogout()
            screen = AppScreen.LOGIN
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(LocalAppColors.current.bgDeep)
    ) {
        val reduceMotion = Motion.isReduceMotion()
        fun screenOrder(s: AppScreen): Int = when (s) {
            AppScreen.SPLASH -> 0
            AppScreen.LOGIN -> 1
            AppScreen.CHOOSE_PLAN -> 2
            AppScreen.ONBOARDING -> 3
            AppScreen.MAIN -> 4
        }

        AnimatedContent(
            targetState = screen,
            modifier = Modifier.then(if (isGateBlocked) Modifier.blur(16.dp) else Modifier),
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (initialState == AppScreen.SPLASH) {
                    fadeIn(Motion.FadeSpec) togetherWith fadeOut(Motion.FadeSpec)
                } else {
                    val isForward = screenOrder(targetState) >= screenOrder(initialState)
                    if (isForward) {
                        // Forward: new screen slides in from right + slight fade; previous moves slightly left
                        (slideInHorizontally(Motion.MoveOffsetSpring) { fullW -> fullW / 3 } +
                            fadeIn(Motion.FadeSpec)) togetherWith
                            (slideOutHorizontally(Motion.MoveOffsetSpring) { fullW -> -fullW / 5 } +
                                fadeOut(Motion.FadeSpec))
                    } else {
                        // Back: exact reverse
                        (slideInHorizontally(Motion.MoveOffsetSpring) { fullW -> -fullW / 5 } +
                            fadeIn(Motion.FadeSpec)) togetherWith
                            (slideOutHorizontally(Motion.MoveOffsetSpring) { fullW -> fullW / 3 } +
                                fadeOut(Motion.FadeSpec))
                    }
                }
            },
            label = "root_nav"
        ) { s ->
        var forcePermissionsOnboarding by remember { mutableStateOf(false) }

        fun needsPostLoginPermissionsCheck(): Boolean {
            val corePerms = mutableListOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.ANSWER_PHONE_CALLS
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                corePerms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            val missingRuntimePerm = corePerms.any { perm ->
                ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
            }
            val missingCoreConsent = !prefs.aiDataConsentGranted
            return missingRuntimePerm || missingCoreConsent
        }

        fun resolveAfterLoginOrSplash(): AppScreen {
            return when {
                !prefs.isLoggedIn -> AppScreen.LOGIN
                !prefs.hasSelectedInitialPlan -> AppScreen.CHOOSE_PLAN
                !isOnboardingComplete(context) -> {
                    forcePermissionsOnboarding = false
                    AppScreen.ONBOARDING
                }
                needsPostLoginPermissionsCheck() -> {
                    forcePermissionsOnboarding = true
                    AppScreen.ONBOARDING
                }
                else -> AppScreen.MAIN
            }
        }

        when (s) {
            AppScreen.SPLASH -> SplashScreen {
                screen = resolveAfterLoginOrSplash()
            }

            AppScreen.LOGIN -> LoginScreen {
                screen = resolveAfterLoginOrSplash()
            }

            AppScreen.CHOOSE_PLAN -> {
                val goBackToLogin = {
                    onStopServiceOnLogout()
                    AuthManager.signOut(context)
                    screen = AppScreen.LOGIN
                }
                BackHandler { goBackToLogin() }
                ChoosePlanScreen(
                    onBackClick = goBackToLogin,
                    onPlanSelectedAndReady = {
                        screen = resolveAfterLoginOrSplash()
                    }
                )
            }

            AppScreen.ONBOARDING -> OnboardingScreen(
                startAtPermissionsOnly = forcePermissionsOnboarding,
                onBackToPlans = { screen = AppScreen.CHOOSE_PLAN },
                onComplete = {
                    forcePermissionsOnboarding = false
                    screen = AppScreen.MAIN
                }
            )

            AppScreen.MAIN -> MainShell(
                messages       = messages,
                isRunning      = isRunning,
                prefs          = prefs,
                onStartStop    = onStartStop,
                onClearHistory = onClearHistory,
                onDeleteMessages = onDeleteMessages,
                onToggleDarkMode = onToggleDarkMode,
                onLanguageChanged = onLanguageChanged,
                onSendMessage  = onSendMessage,
                isProcessing   = isProcessing,
                redirectToInfoTrigger = redirectToInfoTrigger,
                appOpenTrigger = appOpenTrigger,
                askNicknameAfterLogin = askNicknameAfterLogin,
                onNicknamePromptDismissed = { askNicknameAfterLogin = false },
                onLoggedOut = {
                    onStopServiceOnLogout()
                    screen = AppScreen.LOGIN
                },
                onOnboardingCleared = {
                    screen = AppScreen.ONBOARDING
                }
            )
        }
        }

        if (isGateBlocked) {
            val colors = LocalAppColors.current
            val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
            BackHandler(enabled = true) { /* Blocked until maintenance ends or app updates */ }
            DynamicGlassModal(
                accent = goldAccent,
                onDismiss = { /* Non-dismissible gate */ }
            ) {
                if (appControl.maintenanceActive) {
                    Text(
                        text = "SCHEDULED MAINTENANCE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = goldAccent,
                        letterSpacing = 1.3.sp
                    )
                    Text(
                        text = appControl.maintenanceTitle,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark
                    )
                    if (appControl.maintenanceStartText.isNotBlank() || appControl.maintenanceEndText.isNotBlank()) {
                        val windowText = listOf(appControl.maintenanceStartText, appControl.maintenanceEndText)
                            .filter { it.isNotBlank() }
                            .joinToString("  →  ")
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(goldAccent.copy(alpha = 0.14f))
                                .border(0.8.dp, goldAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "⏳ $windowText",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = goldAccent
                            )
                        }
                    }
                    Text(
                        text = appControl.maintenanceMessage,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textMuted
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !appControl.isChecking) {
                                gateScope.launch { AppControlManager.checkAppStatus(context) }
                            }
                            .background(
                                Brush.horizontalGradient(listOf(goldAccent, Color(0xFFFDE68A), Color(0xFFE5A93C))),
                                RoundedCornerShape(14.dp)
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (appControl.isChecking) "Checking..." else "Refresh Status",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF0A0B10)
                        )
                    }
                } else if (appControl.forceUpdateRequired) {
                    Text(
                        text = "UPDATE REQUIRED • v${appControl.minVersionName}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = goldAccent,
                        letterSpacing = 1.3.sp
                    )
                    Text(
                        text = appControl.updateTitle,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textDark
                    )
                    Text(
                        text = "${appControl.updateMessage}\n\nCurrent: v${appControl.currentVersionName} (${appControl.currentVersionCode}) • Required: v${appControl.minVersionName} (${appControl.minVersionCode})",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textMuted
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(appControl.playStoreUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            .background(
                                Brush.horizontalGradient(listOf(goldAccent, Color(0xFFFDE68A), Color(0xFFE5A93C))),
                                RoundedCornerShape(14.dp)
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Update on Play Store",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF0A0B10)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !appControl.isChecking) {
                                gateScope.launch { AppControlManager.checkAppStatus(context) }
                            }
                            .background(colors.inputBg, RoundedCornerShape(14.dp))
                            .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (appControl.isChecking) "Verifying..." else "I've Updated • Verify",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textMuted
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  MAIN SHELL - Bottom nav wrapper
// ─────────────────────────────────────────────────────────────

@Composable
fun MainShell(
    messages: List<Message>,
    isRunning: Boolean,
    prefs: AppPreferences,
    onStartStop: () -> Unit,
    onClearHistory: () -> Unit,
    onDeleteMessages: (List<Message>) -> Unit = {},
    onToggleDarkMode: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    onSendMessage: (String) -> Unit = {},
    isProcessing: Boolean = false,
    redirectToInfoTrigger: Int = 0,
    appOpenTrigger: Int = 0,
    askNicknameAfterLogin: Boolean = false,
    onNicknamePromptDismissed: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    onOnboardingCleared: () -> Unit = {}
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 4 })
    val navScope = rememberCoroutineScope()
    val selectedTab = pagerState.currentPage
    val tabBackStack = remember { mutableStateListOf<Int>() }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var showFreeLaunchUpgradePopup by remember { mutableStateOf(false) }
    var showNovaMaxPickerDialog by remember { mutableStateOf(false) }
    var highlightGeminiGuide by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val isSubscribed by SubscriptionManager.isSubscribed.collectAsState()
    val activePlan by SubscriptionManager.activePlan.collectAsState()
    val freeCreditsUsed by SubscriptionManager.freeCreditsUsed.collectAsState()
    val freeCreditsLimit by SubscriptionManager.freeCreditsLimit.collectAsState()
    val planExpiredNotice by SubscriptionManager.planExpiredNotice.collectAsState()

    LaunchedEffect(isSubscribed, activePlan) {
        if (isSubscribed || activePlan != PlanTier.FREE) {
            showFreeLaunchUpgradePopup = false
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != 2) {
            highlightGeminiGuide = false
        }
    }

    val navigateToTab: (Int) -> Unit = { target ->
        val clamped = target.coerceIn(0, 3)
        if (clamped != pagerState.currentPage) {
            if (clamped == 0) {
                tabBackStack.clear()
            } else {
                if (tabBackStack.lastOrNull() != pagerState.currentPage) {
                    tabBackStack.add(pagerState.currentPage)
                }
            }
            val dist = kotlin.math.abs(clamped - pagerState.currentPage)
            navScope.launch {
                if (dist > 1) {
                    // Non-adjacent tab jump (e.g. Home <-> Profile): jump directly
                    // so intermediate tabs (Chat/Settings) never flash or compose unnecessarily!
                    pagerState.scrollToPage(clamped)
                } else {
                    pagerState.animateScrollToPage(
                        page = clamped,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    BackHandler(enabled = showSubscriptionDialog || tabBackStack.isNotEmpty() || pagerState.currentPage != 0) {
        when {
            showSubscriptionDialog -> showSubscriptionDialog = false
            tabBackStack.isNotEmpty() -> {
                val previous = tabBackStack.removeAt(tabBackStack.lastIndex).coerceIn(0, 3)
                if (previous != 2) highlightGeminiGuide = false
                val dist = kotlin.math.abs(previous - pagerState.currentPage)
                navScope.launch {
                    if (dist > 1) pagerState.scrollToPage(previous)
                    else pagerState.animateScrollToPage(
                        page = previous,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                    )
                }
            }
            pagerState.currentPage != 0 -> {
                highlightGeminiGuide = false
                val dist = kotlin.math.abs(pagerState.currentPage)
                navScope.launch {
                    if (dist > 1) pagerState.scrollToPage(0)
                    else pagerState.animateScrollToPage(
                        page = 0,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    LaunchedEffect(redirectToInfoTrigger) {
        if (redirectToInfoTrigger > 0) {
            highlightGeminiGuide = true
            navigateToTab(2)
        }
    }

    val pendingInAppNav by InAppNavigator.pendingTabCommand.collectAsState()
    LaunchedEffect(pendingInAppNav?.id) {
        val cmd = pendingInAppNav ?: return@LaunchedEffect
        navigateToTab(cmd.tabIndex)
        if (cmd.openSubscription) {
            showSubscriptionDialog = true
        }
        InAppNavigator.consumeTabCommand(cmd.id)
    }

    var showAiConsentDialog by remember { mutableStateOf(!prefs.aiDataConsentGranted) }
    var pendingStartAfterConsent by remember { mutableStateOf(false) }
    val handleHomeStartStop: () -> Unit = {
        when {
            !prefs.aiDataConsentGranted -> {
                pendingStartAfterConsent = true
                showAiConsentDialog = true
            }
            prefs.googleApiKey.isBlank() -> {
                val apiMsg = if (prefs.isReviewerAccount) {
                    "Reviewer Gemini API key is not configured on the server yet (REVIEWER_GEMINI_API_KEY). Add a key in Settings to test voice."
                } else {
                    "Please add your Gemini API key in Settings to start Vash."
                }
                Toast.makeText(context, apiMsg, Toast.LENGTH_LONG).show()
                highlightGeminiGuide = true
                navigateToTab(2)
            }
            !isRunning && activePlan == PlanTier.MAX && isSubscribed && !prefs.hideNovaMaxActivatedPopup -> {
                onStartStop()
                showNovaMaxPickerDialog = true
            }
            else -> onStartStop()
        }
    }

    val handleRequireApiKey: () -> Unit = {
        Toast.makeText(
            context,
            "Please add your Gemini API key in Settings first.",
            Toast.LENGTH_LONG
        ).show()
        highlightGeminiGuide = true
        navigateToTab(2)
    }

    val shimmerInf = rememberInfiniteTransition(label = "global_shimmer_clock")
    val sharedShimmerState = shimmerInf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shared_sheen_x"
    )

    val anyModalVisible = showSubscriptionDialog ||
        showFreeLaunchUpgradePopup ||
        showNovaMaxPickerDialog ||
        (planExpiredNotice != null) ||
        askNicknameAfterLogin

    val livePagePos = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceAtLeast(0f)
    val homeBgFade = (1f - livePagePos).coerceIn(0f, 1f)
    LiquidGlassBackground(
        homeFade = homeBgFade,
        reactorActive = isRunning
    ) {
        CompositionLocalProvider(LocalNovaShimmerState provides sharedShimmerState) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (anyModalVisible) Modifier.blur(14.dp) else Modifier)
        ) {
            // Smooth horizontal swipe & tab-click slide transition behind the curved liquid BottomNav
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 0,
                userScrollEnabled = !anyModalVisible
            ) { tab ->
                when (tab) {
                    0    -> HomeScreen(
                        isRunning = isRunning,
                        onStartStop = handleHomeStartStop,
                        onToggleDarkMode = onToggleDarkMode,
                        onNavigateTab = navigateToTab,
                        onRequireApiKey = handleRequireApiKey,
                        onOpenSubscription = { showSubscriptionDialog = true }
                    )
                    1    -> HistoryScreen(
                        messages = messages,
                        onClearHistory = onClearHistory,
                        onDeleteMessages = onDeleteMessages,
                        onSendMessage = onSendMessage,
                        isProcessing = isProcessing
                    )
                    2    -> SettingsScreen(
                        prefs = prefs,
                        onLanguageChanged = onLanguageChanged,
                        onOpenSubscription = { showSubscriptionDialog = true },
                        onLoggedOut = onLoggedOut,
                        onOnboardingCleared = onOnboardingCleared,
                        highlightGeminiSetup = highlightGeminiGuide,
                        onGeminiKeySaved = { highlightGeminiGuide = false }
                    )
                    3    -> ProfileScreen(
                        prefs = prefs,
                        highlightGeminiSetup = highlightGeminiGuide,
                        onOpenSubscription = { showSubscriptionDialog = true },
                        onLoggedOut = onLoggedOut,
                        onGeminiKeySaved = { highlightGeminiGuide = false }
                    )
                    else -> HomeScreen(
                        isRunning = isRunning,
                        onStartStop = handleHomeStartStop,
                        onToggleDarkMode = onToggleDarkMode,
                        onNavigateTab = navigateToTab,
                        onRequireApiKey = handleRequireApiKey,
                        onOpenSubscription = { showSubscriptionDialog = true }
                    )
                }
            }

            val livePagePos = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 3f)
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                BottomNav(
                    selectedTab = selectedTab,
                    livePagePosition = livePagePos,
                    isRunning = isRunning,
                    onTabSelected = {
                        if (it != 2) highlightGeminiGuide = false
                        navigateToTab(it)
                    },
                    onCenterOrbClick = handleHomeStartStop
                )
            }
        }
        }

        if (showAiConsentDialog) {
            AiDataConsentDialog(
                onAgree = {
                    prefs.aiDataConsentGranted = true
                    showAiConsentDialog = false
                    if (pendingStartAfterConsent) {
                        pendingStartAfterConsent = false
                        if (prefs.googleApiKey.isBlank()) {
                            Toast.makeText(
                                context,
                                if (prefs.isReviewerAccount) {
                                    "Reviewer Gemini API key is not configured on the server yet (REVIEWER_GEMINI_API_KEY)."
                                } else {
                                    "Please add your Gemini API key in Settings to start Vash."
                                },
                                Toast.LENGTH_LONG
                            ).show()
                            highlightGeminiGuide = true
                            navigateToTab(2)
                        } else {
                            onStartStop()
                        }
                    }
                },
                onDecline = {
                    prefs.aiDataConsentGranted = false
                    pendingStartAfterConsent = false
                    showAiConsentDialog = false
                    Toast.makeText(
                        context,
                        "AI Data Consent declined. Voice and screen AI stay off until accepted.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }

        if (showSubscriptionDialog) {
            SubscriptionPaywallDialog(onDismiss = { showSubscriptionDialog = false })
        }

        // Global mandatory on-screen confirmation for sensitive actions (send, delete, call)
        val pendingConfirm by ActionConfirmationManager.pending.collectAsState()
        pendingConfirm?.let { req ->
            LiquidGlassDialog(
                title = req.title,
                icon = Icons.Outlined.Info,
                accentColor = Color(0xFFF3C64F),
                message = req.details,
                confirmText = req.confirmLabel,
                cancelText = req.cancelLabel,
                onConfirm = { ActionConfirmationManager.respond(true) },
                onDismiss = { ActionConfirmationManager.respond(false) }
            )
        }

        val showOverlayExplain = MainActivity.activeInstance?.let { act ->
            act.isOverlayPromptVisible()
        } ?: false
        if (showOverlayExplain) {
            LiquidGlassDialog(
                title = "Display Over Other Apps (Optional)",
                icon = Icons.Outlined.Info,
                accentColor = Color(0xFFF3C64F),
                message = "Allow \"Display over other apps\" so Vash AI can show its floating listening wave and status bar over other apps.\n\nYou can also tap \"Not Now\" — voice chat still works inside the app without overlay.",
                confirmText = "Allow Overlay",
                cancelText = "Not Now",
                onConfirm = { MainActivity.activeInstance?.onOverlayPromptAllow() },
                onDismiss = { MainActivity.activeInstance?.onOverlayPromptSkip() }
            )
        }

        if (showFreeLaunchUpgradePopup && !showSubscriptionDialog && !askNicknameAfterLogin && planExpiredNotice == null) {
            val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
            val freeRemaining = (freeCreditsLimit - freeCreditsUsed).coerceAtLeast(0)
            FreePlanUpgradePromptModal(
                freeRemaining = freeRemaining,
                freeLimit = freeCreditsLimit,
                goldAccent = goldAccent,
                onUpgradeClick = {
                    showFreeLaunchUpgradePopup = false
                    showSubscriptionDialog = true
                },
                onContinueFree = { showFreeLaunchUpgradePopup = false },
                onDismiss = { showFreeLaunchUpgradePopup = false }
            )
        }

        if (showNovaMaxPickerDialog) {
            NovaMaxActivatedModal(
                onDismiss = { dontAskAgain ->
                    if (dontAskAgain) {
                        prefs.hideNovaMaxActivatedPopup = true
                    }
                    showNovaMaxPickerDialog = false
                }
            )
        }

        if (planExpiredNotice != null && !showSubscriptionDialog) {
            val stoppedName = planExpiredNotice ?: "Paid Plan"
            val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
            DynamicGlassModal(
                accent = goldAccent,
                onDismiss = { SubscriptionManager.dismissPlanExpiredNotice(context) }
            ) {
                Text(
                    text = "SUBSCRIPTION ENDED",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = goldAccent,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "Your Plan Has Stopped",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.textDark
                )
                Text(
                    text = "Aapka $stoppedName band ho gaya hai. Active features aur no daily Vash credit cap wapis pane ke liye Google Play par re-activate karein (aapki apni Gemini API key ki Google limits apply hoti hain).",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = colors.textMuted
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            SubscriptionManager.dismissPlanExpiredNotice(context)
                            showSubscriptionDialog = true
                        }
                        .background(
                            Brush.horizontalGradient(listOf(goldAccent, Color(0xFFFDE68A), Color(0xFFE5A93C))),
                            RoundedCornerShape(14.dp)
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Re-activate Plan",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0A0B10)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { SubscriptionManager.dismissPlanExpiredNotice(context) }
                        .background(colors.inputBg, RoundedCornerShape(14.dp))
                        .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Continue on Free Plan",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textMuted
                    )
                }
            }
        }

        if (askNicknameAfterLogin) {
            var nicknameInput by remember { mutableStateOf(prefs.userName) }
            val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
            DynamicGlassModal(
                accent = goldAccent,
                onDismiss = { onNicknamePromptDismissed() }
            ) {
                Text(
                    text = "PERSONALIZE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = goldAccent,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "What should Vash call you?",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.textDark
                )
                Text(
                    text = "Enter your preferred nickname (separate from your login name).",
                    fontSize = 12.5.sp,
                    color = colors.textMuted
                )
                OutlinedTextField(
                    value = nicknameInput,
                    onValueChange = { nicknameInput = it },
                    singleLine = true,
                    placeholder = { Text("e.g. Boss, Bhai, Sir, Nickname") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textDark,
                        unfocusedTextColor = colors.textDark,
                        focusedBorderColor = goldAccent,
                        unfocusedBorderColor = colors.lineCol
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                val canSave = nicknameInput.trim().length >= 2
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = canSave) {
                            val trimmed = nicknameInput.trim()
                            if (trimmed.isNotEmpty()) {
                                prefs.userName = trimmed
                            }
                            onNicknamePromptDismissed()
                        }
                        .background(
                            if (canSave) Brush.horizontalGradient(listOf(goldAccent, Color(0xFFFDE68A), Color(0xFFE5A93C)))
                            else Brush.horizontalGradient(listOf(colors.inputBg, colors.inputBg)),
                            RoundedCornerShape(14.dp)
                        )
                        .border(0.9.dp, if (canSave) Color.White.copy(alpha = 0.5f) else colors.lineCol, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Save Nickname",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (canSave) Color(0xFF0A0B10) else colors.textMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onNicknamePromptDismissed() }
                        .background(colors.inputBg, RoundedCornerShape(14.dp))
                        .border(0.8.dp, colors.lineCol, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Skip", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun NovaMaxActivatedModal(
    onDismiss: (Boolean) -> Unit
) {
    val colors = LocalAppColors.current
    val goldAccent = if (colors.isDark) Color(0xFFF3C64F) else colors.glowColor
    val champagneAccent = Color(0xFFFDE68A)
    var dontAskAgain by remember { mutableStateOf(false) }

    DynamicGlassModal(accent = goldAccent, onDismiss = { onDismiss(dontAskAgain) }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "MAX × NOVA ACTIVATED",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = goldAccent,
                letterSpacing = 1.4.sp
            )
            Text(
                text = "Max & Nova Both Activated",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textDark
            )
        }
        Text(
            text = "For Max say \"Max\", and for Nova say \"Nova\". Dono voice assistants ab active hain.",
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = colors.textMuted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(goldAccent.copy(alpha = 0.22f), goldAccent.copy(alpha = 0.08f))
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .border(
                        1.2.dp,
                        goldAccent.copy(alpha = 0.85f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "MAX",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = goldAccent
                )
                Text(
                    text = "Soft, Warm & Caring",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = colors.textMuted
                )
                Text(
                    text = "Say \"Max\"",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = goldAccent
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(champagneAccent.copy(alpha = 0.22f), goldAccent.copy(alpha = 0.08f))
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .border(
                        1.2.dp,
                        champagneAccent.copy(alpha = 0.85f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "NOVA",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = champagneAccent
                )
                Text(
                    text = "Sharp & Intelligent",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = colors.textMuted
                )
                Text(
                    text = "Say \"Nova\"",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = champagneAccent
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { dontAskAgain = !dontAskAgain }
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Checkbox(
                checked = dontAskAgain,
                onCheckedChange = { dontAskAgain = it },
                colors = CheckboxDefaults.colors(
                    checkedColor = goldAccent,
                    uncheckedColor = colors.textMuted,
                    checkmarkColor = Color(0xFF0A0B10)
                ),
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Do not ask again",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textMuted
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onDismiss(dontAskAgain) }
                .background(
                    Brush.horizontalGradient(listOf(goldAccent.copy(alpha = 0.24f), champagneAccent.copy(alpha = 0.16f))),
                    RoundedCornerShape(14.dp)
                )
                .border(0.9.dp, goldAccent.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Got It",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textDark
            )
        }
    }
}

@Composable
fun BottomNav(
    selectedTab: Int,
    livePagePosition: Float = selectedTab.toFloat(),
    isRunning: Boolean = false,
    onTabSelected: (Int) -> Unit,
    onCenterOrbClick: () -> Unit = {}
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val goldAccent = if (isDark) Color(0xFFF3C64F) else colors.glowColor
    val champagne = Color(0xFFFFF2CC)
    val scope = rememberCoroutineScope()

    val clampedPos = livePagePosition.coerceIn(0f, 3f)
    val activeSlotIndex = when {
        clampedPos <= 1f -> clampedPos
        clampedPos <= 2f -> 1f + (clampedPos - 1f) * 2f
        else -> clampedPos + 1f
    }
    val travellingSlot by animateFloatAsState(
        targetValue = activeSlotIndex,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 700f),
        label = "wave_travel"
    )
    val activeGlow by animateFloatAsState(
        targetValue = if (isRunning) 1f else 0f,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "mic_glow"
    )

    // Seamless 2π infinite phase (all wave harmonics use exact integer multiples so loop never jumps/resets)
    val inf = rememberInfiniteTransition(label = "liquid_wave_single")
    val masterPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "master"
    )
    // Gentle secondary phase for active mic energy without breaking 2π phase continuity
    val activeShimmer by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "active_shimmer"
    )

    // Reused Path instances (zero per-frame GC allocation)
    val fillPath = remember { Path() }
    val edgePath = remember { Path() }
    val backWavePath = remember { Path() }

    val rippleProgress = remember { Animatable(1f) }
    var rippleOriginX by remember { mutableFloatStateOf(0.5f) }
    var centerPressed by remember { mutableStateOf(false) }

    val centerScale by animateFloatAsState(
        targetValue = if (centerPressed) 1.12f else if (isRunning) 1.06f else 1.0f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "center_scl"
    )

    val navContext = LocalContext.current
    fun triggerRipple(normX: Float) {
        rippleOriginX = normX
        SoftSwitchSound.vibrateTick(navContext)
        scope.launch {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, tween(680, easing = FastOutSlowInEasing))
        }
    }

    // Measure real system navigation bar height once so layout is identical on
    // gesture-nav (16-24dp), 3-button nav (~48dp), and edgeless (0dp) phones.
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val iconRowHeight = 52.dp
    val waveCrestZone = 30.dp
    val waveBoxHeight = iconRowHeight + waveCrestZone + navBarInset
    val outerHeight = waveBoxHeight + 6.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(outerHeight),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Zero-Allocation Organic Liquid Wave Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(waveBoxHeight)
                .align(Alignment.BottomCenter)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val baseTop = 20.dp.toPx()
                val centerRise = 13.dp.toPx()
                val activeNormX = (travellingSlot + 0.5f) / 5f
                val waveAmp = (2.6f + 1.8f * activeGlow).dp.toPx()
                val twoPi = (2.0 * Math.PI).toFloat()

                fillPath.reset()
                edgePath.reset()
                backWavePath.reset()

                val steps = 48
                var prevX = 0f
                var prevY = 0f
                var prevBackY = 0f

                for (i in 0..steps) {
                    val nx = i.toFloat() / steps
                    val x = nx * w
                    val distCenter = (nx - 0.5f) / 0.16f
                    val centerCrest = kotlin.math.exp((-distCenter * distCenter).toDouble()).toFloat() * centerRise
                    val distActive = (nx - activeNormX) / 0.10f
                    val activeDeform = kotlin.math.exp((-distActive * distActive).toDouble()).toFloat() * 5.2.dp.toPx()
                    // Integer-multiple harmonics of masterPhase & activeShimmer -> mathematically 100% seamless loop (zero reset!)
                    val organic = (kotlin.math.sin(masterPhase + nx * twoPi) * 0.72f +
                        kotlin.math.sin(activeShimmer + nx * twoPi * 1.5f) * (0.28f * (0.5f + 0.5f * activeGlow))) * waveAmp
                    val backOrganic = (kotlin.math.cos(masterPhase - nx * twoPi) * 0.70f +
                        kotlin.math.sin(activeShimmer - nx * twoPi * 1.5f) * (0.30f * (0.5f + 0.5f * activeGlow))) * (waveAmp * 1.05f)
                    val edgeDrop = ((nx - 0.5f) * 2f).let { it * it } * 4.5.dp.toPx()

                    val y = (baseTop - centerCrest - activeDeform + organic + edgeDrop)
                        .coerceIn(4.dp.toPx(), h - 10.dp.toPx())
                    val backY = (baseTop - 4.dp.toPx() - centerCrest * 1.05f + backOrganic + edgeDrop)
                        .coerceIn(2.dp.toPx(), h - 12.dp.toPx())

                    if (i == 0) {
                        fillPath.moveTo(0f, h)
                        fillPath.lineTo(0f, y)
                        edgePath.moveTo(0f, y)
                        backWavePath.moveTo(0f, h)
                        backWavePath.lineTo(0f, backY)
                    } else {
                        val midX = (prevX + x) * 0.5f
                        val midY = (prevY + y) * 0.5f
                        val midBackY = (prevBackY + backY) * 0.5f
                        fillPath.quadraticTo(prevX, prevY, midX, midY)
                        edgePath.quadraticTo(prevX, prevY, midX, midY)
                        backWavePath.quadraticTo(prevX, prevBackY, midX, midBackY)
                    }
                    prevX = x
                    prevY = y
                    prevBackY = backY
                }
                fillPath.lineTo(w, prevY)
                fillPath.lineTo(w, h)
                fillPath.close()
                edgePath.lineTo(w, prevY)
                backWavePath.lineTo(w, prevBackY)
                backWavePath.lineTo(w, h)
                backWavePath.close()

                // Secondary translucent back-wave for 3D water depth
                drawPath(
                    path = backWavePath,
                    brush = Brush.verticalGradient(
                        0f to goldAccent.copy(alpha = if (isDark) 0.14f else 0.18f),
                        0.4f to (if (isDark) Color(0x66121622) else Color(0x66FFF4D6)),
                        1f to Color.Transparent
                    )
                )

                clipPath(fillPath) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to (if (isDark) Color(0xCC171C28) else Color(0xEBFFFFFF)),
                            0.55f to (if (isDark) Color(0xDC0B0E15) else Color(0xD9FFF9EC)),
                            1f to (if (isDark) Color(0xEC06070A) else Color(0xE6F7EFE0))
                        )
                    )

                    // Center core light pool reflected onto surrounding liquid surface
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to goldAccent.copy(alpha = 0.24f + 0.22f * activeGlow),
                            0.6f to champagne.copy(alpha = 0.08f),
                            1f to Color.Transparent,
                            center = Offset(w * 0.5f, baseTop - 6.dp.toPx()),
                            radius = w * 0.28f
                        ),
                        radius = w * 0.28f,
                        center = Offset(w * 0.5f, baseTop - 6.dp.toPx())
                    )

                    // Active tab golden illumination pool
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to goldAccent.copy(alpha = if (isDark) 0.26f else 0.30f),
                            1f to Color.Transparent,
                            center = Offset(w * activeNormX, h * 0.62f),
                            radius = 54.dp.toPx()
                        ),
                        radius = 54.dp.toPx(),
                        center = Offset(w * activeNormX, h * 0.62f)
                    )

                    // Smooth back-and-forth sinusoidal water reflection (never snaps on loop)
                    val sweepNorm = 0.5f + 0.42f * kotlin.math.sin(masterPhase)
                    val shimmerX = w * sweepNorm
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (isDark) 0.06f else 0.24f),
                                goldAccent.copy(alpha = if (isDark) 0.10f else 0.16f),
                                Color.Transparent
                            ),
                            start = Offset(shimmerX - 90.dp.toPx(), 0f),
                            end = Offset(shimmerX + 90.dp.toPx(), h)
                        )
                    )
                }

                // Soft ambient gold halo along the wave crest for liquid depth
                drawPath(
                    path = edgePath,
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.2f to goldAccent.copy(alpha = if (isDark) 0.18f else 0.24f),
                        0.5f to goldAccent.copy(alpha = 0.34f + 0.20f * activeGlow),
                        0.8f to goldAccent.copy(alpha = if (isDark) 0.18f else 0.24f),
                        1f to Color.Transparent
                    ),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                )

                // Crisp specular wave rim highlight
                drawPath(
                    path = edgePath,
                    brush = Brush.horizontalGradient(
                        0f to goldAccent.copy(alpha = 0.22f),
                        0.28f to Color.White.copy(alpha = if (isDark) 0.48f else 0.88f),
                        0.5f to goldAccent.copy(alpha = 0.90f + 0.10f * activeGlow),
                        0.72f to Color.White.copy(alpha = if (isDark) 0.48f else 0.88f),
                        1f to goldAccent.copy(alpha = 0.22f)
                    ),
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 5-Slot Navigation Row — fixed 64dp height pinned cleanly ABOVE system nav bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarInset)
                    .height(iconRowHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    NavItem(
                        icon = Icons.Outlined.Home,
                        label = "Home",
                        selected = selectedTab == 0,
                        goldAccent = goldAccent,
                        onClick = {
                            triggerRipple(0.10f)
                            onTabSelected(0)
                        }
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    NavItem(
                        icon = Icons.Outlined.History,
                        label = "Chat",
                        selected = selectedTab == 1,
                        goldAccent = goldAccent,
                        onClick = {
                            triggerRipple(0.30f)
                            onTabSelected(1)
                        }
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    NavItem(
                        icon = Icons.Outlined.Settings,
                        label = "Setting",
                        selected = selectedTab == 2,
                        goldAccent = goldAccent,
                        onClick = {
                            triggerRipple(0.70f)
                            onTabSelected(2)
                        }
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    NavItem(
                        icon = Icons.Outlined.PersonOutline,
                        label = "Profile",
                        selected = selectedTab == 3,
                        goldAccent = goldAccent,
                        onClick = {
                            triggerRipple(0.90f)
                            onTabSelected(3)
                        }
                    )
                }
            }
        }

        // Seamless Liquid-Integrated Center Waveform (always centered above system nav bar)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp + navBarInset)
                .size(width = 76.dp, height = 64.dp)
                .graphicsLayer {
                    val breath = 1f + 0.035f * kotlin.math.sin(masterPhase * 4f)
                    scaleX = centerScale * breath
                    scaleY = centerScale * breath
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    centerPressed = true
                    triggerRipple(0.50f)
                    onCenterOrbClick()
                },
            contentAlignment = Alignment.Center
        ) {
            LaunchedEffect(centerPressed) {
                if (centerPressed) {
                    kotlinx.coroutines.delay(180)
                    centerPressed = false
                }
            }

            // Soft volumetric light pool & rising micro-particles emerging from the liquid surface
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)

                drawCircle(
                    brush = Brush.radialGradient(
                        0f to goldAccent.copy(alpha = 0.36f + 0.34f * activeGlow),
                        0.45f to champagne.copy(alpha = 0.14f + 0.14f * activeGlow),
                        1f to Color.Transparent,
                        center = c,
                        radius = size.minDimension * 0.52f
                    ),
                    radius = size.minDimension * 0.52f,
                    center = c
                )

                // Rising liquid sparks
                for (p in 0 until 6) {
                    val ang = masterPhase * (1.4f + (p % 3) * 0.4f) + p * 1.05f
                    val rx = 20.dp.toPx() * (0.45f + 0.4f * kotlin.math.sin(masterPhase * 2f + p))
                    val px = c.x + kotlin.math.cos(ang) * rx
                    val py = c.y + kotlin.math.sin(ang * 0.8f) * 14.dp.toPx()
                    drawCircle(
                        color = (if (p % 2 == 0) champagne else goldAccent).copy(alpha = 0.50f + 0.40f * activeGlow),
                        radius = 1.3.dp.toPx(),
                        center = Offset(px, py)
                    )
                }
            }

            // Signature 7-bar glowing waveform resting directly in the liquid crest
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val silverIdle = if (isDark) Color(0xFFE2E8F0) else Color(0xFF64748B)
                val barColor = if (isRunning) goldAccent else silverIdle
                val baseHeights = listOf(10f, 18f, 26f, 34f, 24f, 16f, 9f)
                val waveT = masterPhase * (if (isRunning) 7f else 3.5f)
                baseHeights.forEachIndexed { idx, baseH ->
                    val dyn = if (isRunning) {
                        0.55f + 0.60f * ((kotlin.math.sin(waveT + idx * 0.9f) + 1f) * 0.5f)
                    } else {
                        0.85f + 0.15f * kotlin.math.sin(waveT + idx * 0.7f)
                    }
                    Box(
                        modifier = Modifier
                            .width(2.8.dp)
                            .height((baseH * dyn).dp)
                            .background(
                                Brush.verticalGradient(listOf(Color.White, barColor, Color.White.copy(alpha = 0.8f))),
                                CircleShape
                            )
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  NAV ITEM (Spring Scale, Gold Glow & Label Slide/Fade)
// ─────────────────────────────────────────────────────────────

@Composable
fun NavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    goldAccent: Color = LocalAppColors.current.glowColor,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val activeFactor by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "nav_item_factor"
    )

    val tintColor = lerp(
        start = colors.textMuted,
        stop = if (colors.isDark) Color.White else colors.textDark,
        fraction = activeFactor
    )

    val scale = 1f + (0.16f * activeFactor)
    val floatOffset = (-2.dp) * activeFactor

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = floatOffset.toPx()
            }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) goldAccent else tintColor,
                modifier = Modifier.size(21.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 9.5.sp,
                color = tintColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.graphicsLayer {
                    alpha = 0.72f + 0.28f * activeFactor
                    translationY = (2.dp.toPx()) * (1f - activeFactor)
                }
            )
        }
    }
}
