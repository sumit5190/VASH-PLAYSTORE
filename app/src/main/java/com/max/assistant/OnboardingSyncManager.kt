package com.max.assistant

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class OnboardingProgress(
    val completed: Boolean = false,
    val currentStep: Int = 0,
    val currentScene: String = OnboardingScene.ARRIVAL.name,
    val fullName: String = "",
    val callName: String = "Boss",
    val language: String = "English",
    val accessKey: String = "",
    val googleApiKey: String = "",
    val isMicTested: Boolean = false,
    val isKeyVerified: Boolean = false,
    val updatedAt: Long = 0L,
    val completedAt: Long = 0L
)

data class HelpRequestResult(
    val success: Boolean,
    val ticketId: String = "",
    val errorMessage: String? = null
)

/**
 * Pure server-backed state synchronization manager.
 * Local AppPreferences act only as an offline cache; the backend server owns all Firebase reads/writes.
 */
object OnboardingSyncManager {
    private const val TAG = "OnboardingSyncManager"
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _userDataVersion = MutableStateFlow(0L)
    val userDataVersion: StateFlow<Long> = _userDataVersion.asStateFlow()

    @Volatile private var isApplyingServerPayload = false
    @Volatile private var pendingLocalSyncCount = 0
    @Volatile private var lastLocalWriteMs = 0L
    private var prefsChangeJob: Job? = null
    private var registeredPrefs: SharedPreferences? = null
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val IGNORED_AUTO_SYNC_KEYS = setOf(
        "favorite_contacts",
        "emergency_contacts",
        "free_credits_date",
        "free_credits_used",
        "free_talk_seconds_used",
        "free_credits_limit",
        "server_session_token",
        "last_synced_app_version",
        "last_synced_app_version_code",
        "service_enabled",
        "last_captured_photo_uri",
        "last_saved_latitude",
        "last_saved_longitude",
        "last_saved_location_time",
        "last_intruder_description",
        "driving_mode_missed_calls",
        "permissions_requested"
    )

    fun startAutoPrefsSync(context: Context) {
        val appCtx = context.applicationContext
        if (prefsListener != null) return
        val sp = appCtx.getSharedPreferences("max_app_prefs", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (isApplyingServerPayload || key.isNullOrBlank()) return@OnSharedPreferenceChangeListener
            if (key in IGNORED_AUTO_SYNC_KEYS ||
                key.startsWith("auth_") ||
                key.startsWith("onboarding_") ||
                key.startsWith("sub_")
            ) {
                return@OnSharedPreferenceChangeListener
            }
            val p = AppPreferences(appCtx)
            if (!p.isLoggedIn || p.serverSessionToken.isBlank()) return@OnSharedPreferenceChangeListener

            lastLocalWriteMs = System.currentTimeMillis()
            prefsChangeJob?.cancel()
            prefsChangeJob = syncScope.launch {
                delay(450L)
                syncAllUserDetailsToRtdb(appCtx)
            }
        }
        registeredPrefs = sp
        prefsListener = listener
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    fun stopAutoPrefsSync() {
        prefsChangeJob?.cancel()
        prefsChangeJob = null
        val sp = registeredPrefs
        val l = prefsListener
        if (sp != null && l != null) {
            runCatching { sp.unregisterOnSharedPreferenceChangeListener(l) }
        }
        registeredPrefs = null
        prefsListener = null
    }

    private fun resolveEffectiveCallName(context: Context, rawCallName: String): String {
        val prefs = AppPreferences(context)
        val isPaid = prefs.hasActiveSubscription() || SubscriptionManager.isSubscribed.value
        return if (!isPaid) "Boss" else rawCallName.trim().ifBlank { "Boss" }
    }

    /**
     * Immediately persists onboarding progress locally on the phone so backing out mid-step
     * always resumes cleanly at the exact step with all entered fields intact.
     */
    fun saveLocally(context: Context, progress: OnboardingProgress) {
        val prefs = AppPreferences(context)
        val uid = prefs.userUid
        if (uid.isNotBlank()) {
            prefs.onboardingOwnerUid = uid
        }
        val effectiveCallName = resolveEffectiveCallName(context, progress.callName)

        prefs.onboardingCurrentStep = progress.currentStep
        prefs.onboardingCurrentScene = progress.currentScene
        prefs.onboardingName = progress.fullName
        prefs.onboardingCallName = effectiveCallName
        prefs.onboardingLanguage = progress.language
        prefs.onboardingAccessKey = progress.accessKey
        prefs.onboardingGoogleApiKey = progress.googleApiKey
        prefs.onboardingMicTested = progress.isMicTested
        prefs.onboardingKeyVerified = progress.isKeyVerified
        prefs.onboardingCompleted = progress.completed

        if (progress.fullName.isNotBlank()) {
            prefs.fullName = progress.fullName.trim()
        }
        if (progress.googleApiKey.trim().length >= 8) {
            prefs.googleApiKey = progress.googleApiKey.trim()
        }
        if (progress.accessKey.isNotBlank()) {
            prefs.accessKey = progress.accessKey.trim()
        }
        if (progress.completed) {
            prefs.userName = effectiveCallName
            if (progress.language.isNotBlank()) prefs.language = progress.language.trim()
            prefs.isWakeWordTrained = true
        }
    }

    fun syncStepAsync(
        context: Context,
        progress: OnboardingProgress,
        completedStepName: String? = null
    ) {
        val appCtx = context.applicationContext
        saveLocally(appCtx, progress)
        syncScope.launch {
            syncToServer(appCtx, progress, completedStepName)
        }
    }

    suspend fun syncStepAndAwait(
        context: Context,
        progress: OnboardingProgress,
        completedStepName: String? = null
    ) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        saveLocally(appCtx, progress)
        syncToServer(appCtx, progress, completedStepName)
    }

    private suspend fun syncToServer(
        context: Context,
        progress: OnboardingProgress,
        completedStepName: String?
    ) {
        val prefs = AppPreferences(context)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return

        val body = JSONObject().apply {
            put("completed", progress.completed)
            put("currentStep", progress.currentStep)
            put("currentScene", progress.currentScene)
            put("fullName", progress.fullName.trim())
            put("callName", resolveEffectiveCallName(context, progress.callName))
            put("language", progress.language.trim())
            put("accessKey", progress.accessKey.trim())
            put("googleApiKey", progress.googleApiKey.trim())
            put("isMicTested", progress.isMicTested)
            put("isKeyVerified", progress.isKeyVerified)
            put("completedAt", progress.completedAt)
            if (!completedStepName.isNullOrBlank()) {
                put("completedStepName", completedStepName)
            }
        }
        val resp = ServerApiClient.post(context, "/api/playstore/onboarding/sync", body, authenticated = true)
        if (resp.ok && resp.json != null) {
            resp.json.optJSONObject("snapshot")?.let { snap ->
                applyServerPayload(context, snap, resp.json.optJSONObject("appConfig"))
            }
        }
    }

    /**
     * Fetches the authoritative user snapshot & appConfig from the backend server.
     */
    suspend fun syncUserProfileAndRestoreOnboarding(
        context: Context,
        uid: String = "",
        name: String = "",
        email: String = "",
        photoUrl: String = "",
        provider: String = "google"
    ) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return@withContext

        val resp = ServerApiClient.get(appCtx, "/api/playstore/user/sync", authenticated = true)
        if (resp.ok && resp.json != null) {
            if (pendingLocalSyncCount > 0 || (System.currentTimeMillis() - lastLocalWriteMs) < 2500L) {
                return@withContext
            }
            applyServerPayload(
                context = appCtx,
                snapshot = resp.json.optJSONObject("snapshot"),
                appConfig = resp.json.optJSONObject("appConfig")
            )
        }
    }

    /**
     * Fetches public live plans/credit limits from server (works even before login or on ChoosePlan).
     */
    suspend fun fetchLiveAppConfig(context: Context) = withContext(Dispatchers.IO) {
        val resp = ServerApiClient.get(context, "/api/playstore/plans", authenticated = false)
        if (resp.ok && resp.json != null) {
            applyServerPayload(context, null, resp.json.optJSONObject("appConfig"))
        }
    }

    /**
     * Applies authoritative `snapshot` & `appConfig` JSON from the backend server into local cache & StateFlows.
     */
    fun applyServerPayload(
        context: Context,
        snapshot: JSONObject?,
        appConfig: JSONObject?
    ) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)

        isApplyingServerPayload = true
        try {
        if (appConfig != null) {
            val freeLimit = appConfig.optInt("freeDailyCreditsLimit", -1).takeIf { it > 0 }
            val plansObj = appConfig.optJSONObject("plans")
            val planPrices = mutableMapOf<String, Int>()
            if (plansObj != null) {
                val keys = plansObj.keys()
                while (keys.hasNext()) {
                    val pid = keys.next()
                    val amt = plansObj.optJSONObject(pid)?.optInt("amountInr", -1) ?: -1
                    if (amt > 0) planPrices[pid] = amt
                }
            }
            SubscriptionManager.updateRemoteAppConfig(appCtx, freeLimit, planPrices)
        }

        if (snapshot != null) {
            val uid = snapshot.optString("uid", "").trim()
            if (uid.isNotBlank()) {
                val prevOwner = prefs.onboardingOwnerUid
                if (prevOwner.isNotBlank() && prevOwner != uid) {
                    prefs.clearOnboardingCache()
                    prefs.onboardingCompleted = false
                    prefs.isWakeWordTrained = false
                }
                prefs.isLoggedIn = true
                prefs.userUid = uid
                prefs.onboardingOwnerUid = uid
            }

            // Subscription first so callName lock checks know the active tier
            val subObj = snapshot.optJSONObject("subscription")
            if (subObj != null) {
                val prevSubscribed = prefs.isSubscribed
                val prevPlanId = prefs.activePlanId
                val prevPlanName = prefs.activePlanName

                val newIsSubscribed = subObj.optBoolean("isSubscribed", false)
                val newPlanId = subObj.optString("planId", "")
                val newStatus = subObj.optString("status", "").lowercase()
                val expiredAtMs = subObj.optLong("expiredAt", 0L)
                val serverPrevPlanId = subObj.optString("previousPlanId", "")

                val transitionedToFree = prevSubscribed && !newIsSubscribed &&
                    prevPlanId.isNotBlank() && !prevPlanId.equals("free", ignoreCase = true)
                val serverReportedExpiry = !newIsSubscribed &&
                    (newStatus == "expired" || newStatus == "cancelled" || newStatus == "halted" || newStatus == "completed") &&
                    expiredAtMs > 0L && expiredAtMs != prefs.lastShownExpiredAtMs

                if (transitionedToFree || serverReportedExpiry) {
                    val stoppedPlanTitle = when {
                        serverPrevPlanId.isNotBlank() -> PlanTier.fromId(serverPrevPlanId).title
                        prevPlanName.isNotBlank() -> prevPlanName
                        prevPlanId.isNotBlank() -> PlanTier.fromId(prevPlanId).title
                        else -> "Paid Plan"
                    }
                    prefs.expiredPreviousPlanName = stoppedPlanTitle
                    prefs.expiredPlanNoticePending = true
                    if (expiredAtMs > 0L) {
                        prefs.lastShownExpiredAtMs = expiredAtMs
                    }
                } else if (newIsSubscribed) {
                    prefs.expiredPlanNoticePending = false
                }

                prefs.hasSelectedInitialPlan = subObj.optBoolean("hasSelectedPlan", prefs.hasSelectedInitialPlan)
                newPlanId.takeIf { it.isNotBlank() }?.let { prefs.activePlanId = it }
                subObj.optString("planName", "").takeIf { it.isNotBlank() }?.let { prefs.activePlanName = it }
                prefs.isSubscribed = newIsSubscribed
                prefs.subscriptionExpiryMs = subObj.optLong("expiryMs", 0L)
                subObj.optString("paymentId", "").takeIf { it.isNotBlank() }?.let { prefs.lastPaymentId = it }
            }

            // Onboarding restored first; latest profile/settings below take precedence over historical onboarding
            val onbObj = snapshot.optJSONObject("onboarding")
            if (onbObj != null) {
                val progress = OnboardingProgress(
                    completed = onbObj.optBoolean("completed", false),
                    currentStep = onbObj.optInt("currentStep", 0),
                    currentScene = onbObj.optString("currentScene", "ARRIVAL"),
                    fullName = onbObj.optString("fullName", ""),
                    callName = onbObj.optString("callName", "Boss"),
                    language = onbObj.optString("language", "English"),
                    accessKey = onbObj.optString("accessKey", ""),
                    googleApiKey = onbObj.optString("googleApiKey", ""),
                    isMicTested = onbObj.optBoolean("isMicTested", false),
                    isKeyVerified = onbObj.optBoolean("isKeyVerified", false)
                )
                saveLocally(appCtx, progress)
            }

            snapshot.optString("email", "").takeIf { it.isNotBlank() }?.let { prefs.userEmail = it }
            snapshot.optString("accountName", "").takeIf { it.isNotBlank() }?.let { prefs.accountName = it }
            snapshot.optString("fullName", "").takeIf { it.isNotBlank() }?.let { prefs.fullName = it }
            snapshot.optString("phone", "").takeIf { it.isNotBlank() }?.let { prefs.userPhone = it }
            snapshot.optString("photoUrl", "").takeIf { it.isNotBlank() }?.let { prefs.userPhotoUrl = it }
            snapshot.optString("language", "").takeIf { it.isNotBlank() }?.let { prefs.language = it }
            snapshot.optString("googleApiKey", "").takeIf { it.trim().length >= 8 }?.let { prefs.googleApiKey = it.trim() }
            snapshot.optString("openWeatherApiKey", "").takeIf { it.isNotBlank() }?.let { prefs.openWeatherApiKey = it }
            snapshot.optString("weatherCity", "").takeIf { it.isNotBlank() }?.let { prefs.weatherCity = it }
            snapshot.optString("accessKey", "").takeIf { it.isNotBlank() }?.let { prefs.accessKey = it }

            val snapshotCallName = snapshot.optString("callName", "").trim()
            val onboardingCallName = onbObj?.optString("callName", "")?.trim().orEmpty()
            val rawCallName = when {
                snapshotCallName.isNotBlank() && !snapshotCallName.equals("Boss", ignoreCase = true) -> snapshotCallName
                onboardingCallName.isNotBlank() && !onboardingCallName.equals("Boss", ignoreCase = true) -> onboardingCallName
                snapshotCallName.isNotBlank() -> snapshotCallName
                else -> onboardingCallName
            }
            if (rawCallName.isNotBlank() || !prefs.hasActiveSubscription()) {
                prefs.userName = resolveEffectiveCallName(appCtx, rawCallName)
            }

            // Credits
            val fcObj = snapshot.optJSONObject("freeCredits")
            if (fcObj != null) {
                val limit = fcObj.optInt("limit", prefs.freeCreditsLimit).coerceAtLeast(1)
                val used = fcObj.optInt("used", 0).coerceIn(0, limit)
                val date = fcObj.optString("date", prefs.freeCreditsDate)
                val talkSec = fcObj.optInt("talkSecondsUsed", 0).coerceAtLeast(0)
                prefs.freeCreditsLimit = limit
                if (date.isNotBlank()) prefs.freeCreditsDate = date
                prefs.freeCreditsUsed = used
                prefs.freeTalkSecondsUsed = talkSec
            }

            // Settings
            val sObj = snapshot.optJSONObject("settings")
            if (sObj != null && sObj.length() > 0) {
                if (sObj.has("maxActiveTimeout")) prefs.maxActiveTimeout = sObj.optInt("maxActiveTimeout", prefs.maxActiveTimeout)
                if (sObj.has("offlineTtsSpeed")) prefs.offlineTtsSpeed = sObj.optDouble("offlineTtsSpeed", prefs.offlineTtsSpeed.toDouble()).toFloat()
                if (sObj.has("callControlEnabled")) prefs.callControlEnabled = sObj.optBoolean("callControlEnabled", prefs.callControlEnabled)
                if (sObj.has("isDrivingModeActive")) prefs.isDrivingModeActive = sObj.optBoolean("isDrivingModeActive", prefs.isDrivingModeActive)
                if (sObj.has("drivingModeAutoReply")) prefs.drivingModeAutoReply = sObj.optBoolean("drivingModeAutoReply", prefs.drivingModeAutoReply)
                if (sObj.has("drivingModeCustomMessage")) prefs.drivingModeCustomMessage = sObj.optString("drivingModeCustomMessage", prefs.drivingModeCustomMessage)
                if (sObj.has("whatsAppAwayAutoReply")) prefs.whatsAppAwayAutoReply = sObj.optBoolean("whatsAppAwayAutoReply", prefs.whatsAppAwayAutoReply)
                if (sObj.has("whatsAppAwayCustomMessage")) prefs.whatsAppAwayCustomMessage = sObj.optString("whatsAppAwayCustomMessage", prefs.whatsAppAwayCustomMessage)
                if (sObj.has("screenAwarenessEnabled")) prefs.screenAwarenessEnabled = sObj.optBoolean("screenAwarenessEnabled", prefs.screenAwarenessEnabled)
                if (sObj.has("screenMonitorQuality")) prefs.screenMonitorQuality = sObj.optInt("screenMonitorQuality", prefs.screenMonitorQuality)
                if (sObj.has("selectedDisplayId")) prefs.selectedDisplayId = sObj.optInt("selectedDisplayId", prefs.selectedDisplayId)
                if (sObj.has("adaptiveSamplingEnabled")) prefs.adaptiveSamplingEnabled = sObj.optBoolean("adaptiveSamplingEnabled", prefs.adaptiveSamplingEnabled)
                if (sObj.has("findMyDeviceEnabled")) prefs.findMyDeviceEnabled = sObj.optBoolean("findMyDeviceEnabled", prefs.findMyDeviceEnabled)
                if (sObj.has("findMyDeviceCustomPhrase")) prefs.findMyDeviceCustomPhrase = sObj.optString("findMyDeviceCustomPhrase", prefs.findMyDeviceCustomPhrase)
                if (sObj.has("isProactiveIdleChatEnabled")) prefs.isProactiveIdleChatEnabled = sObj.optBoolean("isProactiveIdleChatEnabled", prefs.isProactiveIdleChatEnabled)
                if (sObj.has("activeAssistantPersona")) prefs.activeAssistantPersona = sObj.optString("activeAssistantPersona", prefs.activeAssistantPersona)

                if (sObj.has("toolAutoType")) prefs.toolAutoType = sObj.optBoolean("toolAutoType", prefs.toolAutoType)
                if (sObj.has("toolScreenReader")) prefs.toolScreenReader = sObj.optBoolean("toolScreenReader", prefs.toolScreenReader)
                if (sObj.has("toolDrivingMode")) prefs.toolDrivingMode = sObj.optBoolean("toolDrivingMode", prefs.toolDrivingMode)
                if (sObj.has("toolCallAnnounce")) prefs.toolCallAnnounce = sObj.optBoolean("toolCallAnnounce", prefs.toolCallAnnounce)
                if (sObj.has("toolNotifications")) prefs.toolNotifications = sObj.optBoolean("toolNotifications", prefs.toolNotifications)
                if (sObj.has("toolCamera")) prefs.toolCamera = sObj.optBoolean("toolCamera", prefs.toolCamera)
                if (sObj.has("toolFlashlight")) prefs.toolFlashlight = sObj.optBoolean("toolFlashlight", prefs.toolFlashlight)
                if (sObj.has("toolWhatsApp")) prefs.toolWhatsApp = sObj.optBoolean("toolWhatsApp", prefs.toolWhatsApp)
                if (sObj.has("toolSMS")) prefs.toolSMS = sObj.optBoolean("toolSMS", prefs.toolSMS)
                if (sObj.has("toolMaps")) prefs.toolMaps = sObj.optBoolean("toolMaps", prefs.toolMaps)
                if (sObj.has("toolYouTube")) prefs.toolYouTube = sObj.optBoolean("toolYouTube", prefs.toolYouTube)
                if (sObj.has("toolVolumeControl")) prefs.toolVolumeControl = sObj.optBoolean("toolVolumeControl", prefs.toolVolumeControl)
                if (sObj.has("toolBrightnessControl")) prefs.toolBrightnessControl = sObj.optBoolean("toolBrightnessControl", prefs.toolBrightnessControl)
                if (sObj.has("toolNetworkToggles")) prefs.toolNetworkToggles = sObj.optBoolean("toolNetworkToggles", prefs.toolNetworkToggles)
                if (sObj.has("toolReminders")) prefs.toolReminders = sObj.optBoolean("toolReminders", prefs.toolReminders)
                if (sObj.has("toolSpotify")) prefs.toolSpotify = sObj.optBoolean("toolSpotify", prefs.toolSpotify)
                if (sObj.has("toolPhoneCalls")) prefs.toolPhoneCalls = sObj.optBoolean("toolPhoneCalls", prefs.toolPhoneCalls)
                if (sObj.has("toolSystemInfo")) prefs.toolSystemInfo = sObj.optBoolean("toolSystemInfo", prefs.toolSystemInfo)
                if (sObj.has("toolWeather")) prefs.toolWeather = sObj.optBoolean("toolWeather", prefs.toolWeather)
                if (sObj.has("toolLocation")) prefs.toolLocation = sObj.optBoolean("toolLocation", prefs.toolLocation)
                if (sObj.has("toolAppLauncher")) prefs.toolAppLauncher = sObj.optBoolean("toolAppLauncher", prefs.toolAppLauncher)
                if (sObj.has("toolNews")) prefs.toolNews = sObj.optBoolean("toolNews", prefs.toolNews)
                if (sObj.has("toolSearch")) prefs.toolSearch = sObj.optBoolean("toolSearch", prefs.toolSearch)
            }
        }

        SubscriptionManager.syncFromPrefs(appCtx)
        _userDataVersion.value = System.currentTimeMillis()
        } finally {
            isApplyingServerPayload = false
        }
    }

    fun buildFullUserDetailsJson(context: Context): JSONObject {
        val prefs = AppPreferences(context)
        val effectiveCallName = resolveEffectiveCallName(context, prefs.userName)

        val appVersion = ServerApiClient.getAppVersion(context)
        val appVersionCode = ServerApiClient.getAppVersionCode(context)

        val profileJson = JSONObject().apply {
            put("fullName", prefs.fullName)
            put("accountName", prefs.accountName)
            put("callName", effectiveCallName)
            put("email", prefs.userEmail)
            put("phone", prefs.userPhone)
            put("photoUrl", prefs.userPhotoUrl)
            put("language", prefs.language)
            put("googleApiKey", prefs.googleApiKey)
            put("openWeatherApiKey", prefs.openWeatherApiKey)
            put("weatherCity", prefs.weatherCity)
            put("accessKey", prefs.accessKey)
            put("appVersion", appVersion)
            put("appVersionCode", appVersionCode)
        }

        val settingsJson = JSONObject().apply {
            put("maxActiveTimeout", prefs.maxActiveTimeout)
            put("offlineTtsSpeed", prefs.offlineTtsSpeed.toDouble())
            put("callControlEnabled", prefs.callControlEnabled)
            put("isDrivingModeActive", prefs.isDrivingModeActive)
            put("drivingModeAutoReply", prefs.drivingModeAutoReply)
            put("drivingModeCustomMessage", prefs.drivingModeCustomMessage)
            put("whatsAppAwayAutoReply", prefs.whatsAppAwayAutoReply)
            put("whatsAppAwayCustomMessage", prefs.whatsAppAwayCustomMessage)
            put("screenAwarenessEnabled", prefs.screenAwarenessEnabled)
            put("screenMonitorQuality", prefs.screenMonitorQuality)
            put("selectedDisplayId", prefs.selectedDisplayId)
            put("adaptiveSamplingEnabled", prefs.adaptiveSamplingEnabled)
            put("findMyDeviceEnabled", prefs.findMyDeviceEnabled)
            put("findMyDeviceCustomPhrase", prefs.findMyDeviceCustomPhrase)
            put("isProactiveIdleChatEnabled", prefs.isProactiveIdleChatEnabled)
            put("activeAssistantPersona", prefs.activeAssistantPersona)
            put("toolAutoType", prefs.toolAutoType)
            put("toolScreenReader", prefs.toolScreenReader)
            put("toolDrivingMode", prefs.toolDrivingMode)
            put("toolCallAnnounce", prefs.toolCallAnnounce)
            put("toolNotifications", prefs.toolNotifications)
            put("toolCamera", prefs.toolCamera)
            put("toolFlashlight", prefs.toolFlashlight)
            put("toolWhatsApp", prefs.toolWhatsApp)
            put("toolSMS", prefs.toolSMS)
            put("toolMaps", prefs.toolMaps)
            put("toolYouTube", prefs.toolYouTube)
            put("toolVolumeControl", prefs.toolVolumeControl)
            put("toolBrightnessControl", prefs.toolBrightnessControl)
            put("toolNetworkToggles", prefs.toolNetworkToggles)
            put("toolReminders", prefs.toolReminders)
            put("toolSpotify", prefs.toolSpotify)
            put("toolPhoneCalls", prefs.toolPhoneCalls)
            put("toolSystemInfo", prefs.toolSystemInfo)
            put("toolWeather", prefs.toolWeather)
            put("toolLocation", prefs.toolLocation)
            put("toolAppLauncher", prefs.toolAppLauncher)
            put("toolNews", prefs.toolNews)
            put("toolSearch", prefs.toolSearch)
        }

        // Emergency & Favorite contacts stay strictly local on phone (not synced to server)
        return JSONObject().apply {
            put("app_version", appVersion)
            put("app_version_code", appVersionCode)
            put("profile", profileJson)
            put("settings", settingsJson)
        }
    }

    fun saveFullUserDetailsBackground(context: Context) {
        val appCtx = context.applicationContext
        lastLocalWriteMs = System.currentTimeMillis()
        prefsChangeJob?.cancel()
        syncScope.launch {
            syncAllUserDetailsToRtdb(appCtx)
        }
    }

    suspend fun syncAllUserDetailsToRtdb(context: Context) = withContext(Dispatchers.IO) {
        val prefs = AppPreferences(context)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return@withContext
        pendingLocalSyncCount++
        lastLocalWriteMs = System.currentTimeMillis()
        try {
            val payload = buildFullUserDetailsJson(context)
            val resp = ServerApiClient.post(context, "/api/playstore/user/sync", payload, authenticated = true)
            if (resp.ok && resp.json != null) {
                prefs.lastSyncedAppVersion = ServerApiClient.getAppVersion(context)
                prefs.lastSyncedAppVersionCode = ServerApiClient.getAppVersionCode(context)
                applyServerPayload(context, resp.json.optJSONObject("snapshot"), resp.json.optJSONObject("appConfig"))
            }
        } finally {
            pendingLocalSyncCount = (pendingLocalSyncCount - 1).coerceAtLeast(0)
        }
    }

    suspend fun consumeFreeCreditsOnServer(
        context: Context,
        deltaCredits: Int,
        deltaSeconds: Int
    ) = withContext(Dispatchers.IO) {
        val prefs = AppPreferences(context)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return@withContext

        val body = JSONObject().apply {
            put("delta_credits", deltaCredits)
            put("delta_seconds", deltaSeconds)
        }
        val resp = ServerApiClient.post(context, "/api/playstore/credits/consume", body, authenticated = true)
        if (resp.ok && resp.json != null) {
            val fc = resp.json.optJSONObject("freeCredits") ?: return@withContext
            val limit = fc.optInt("limit", prefs.freeCreditsLimit).coerceAtLeast(1)
            val used = fc.optInt("used", prefs.freeCreditsUsed).coerceIn(0, limit)
            val date = fc.optString("date", prefs.freeCreditsDate)
            val talkSec = fc.optInt("talkSecondsUsed", prefs.freeTalkSecondsUsed).coerceAtLeast(0)
            prefs.freeCreditsLimit = limit
            if (date.isNotBlank()) prefs.freeCreditsDate = date
            prefs.freeCreditsUsed = used
            prefs.freeTalkSecondsUsed = talkSec
            SubscriptionManager.syncFromPrefs(context)
        }
    }

    suspend fun clearOnboardingDataOnly(context: Context) = withContext(Dispatchers.IO) {
        val prefs = AppPreferences(context)
        prefs.onboardingCompleted = false
        prefs.isWakeWordTrained = false
        prefs.userName = ""
        prefs.fullName = ""
        prefs.language = ""
        prefs.clearOnboardingCache()

        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return@withContext
        val resp = ServerApiClient.post(context, "/api/playstore/onboarding/clear", authenticated = true)
        if (resp.ok && resp.json != null) {
            applyServerPayload(context, resp.json.optJSONObject("snapshot"), null)
        }
    }

    suspend fun submitHelpRequest(
        context: Context,
        category: String,
        message: String
    ): HelpRequestResult = withContext(Dispatchers.IO) {
        val cleanMsg = message.trim()
        if (cleanMsg.isBlank()) {
            return@withContext HelpRequestResult(false, errorMessage = "Kripya apna help message likhein.")
        }

        val body = JSONObject().apply {
            put("category", category.ifBlank { "General Help" })
            put("message", cleanMsg)
            put("device_model", ServerApiClient.getDeviceModel())
            put("app_version", ServerApiClient.getAppVersion(context))
        }
        val resp = ServerApiClient.post(context, "/api/playstore/help/submit", body, authenticated = true)
        return@withContext if (resp.ok && resp.json != null) {
            HelpRequestResult(success = true, ticketId = resp.json.optString("ticketId", "SENT"))
        } else {
            HelpRequestResult(
                success = false,
                errorMessage = resp.errorMessage ?: "Request send nahi ho paya. Dobara try karein."
            )
        }
    }
}
