package com.max.assistant

import android.content.Context
import android.util.Log
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class AuthResult(
    val success: Boolean,
    val errorMessage: String? = null,
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val isSubscribed: Boolean = false,
    val activeOnOtherDevice: Boolean = false,
    val activeDeviceModel: String = ""
)

/**
 * Pure server-backed Authentication & Session manager.
 * All Google token verification, Firebase user sync, and single-device session locking
 * execute strictly on the backend server.
 */
object AuthManager {
    private const val TAG = "AuthManager"

    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    private val _forcedLogoutReason = MutableStateFlow<String?>(null)
    val forcedLogoutReason: StateFlow<String?> = _forcedLogoutReason.asStateFlow()

    fun consumeForcedLogoutReason() {
        _forcedLogoutReason.value = null
    }

    /**
     * Sends the Google ID token to the backend server, which verifies it, enforces
     * single-device session locking, and returns a signed session token + full user snapshot.
     */
    suspend fun signInWithGoogleIdToken(
        context: Context,
        idToken: String,
        forceSwitchDevice: Boolean = false
    ): AuthResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        _forcedLogoutReason.value = null

        val currentVersion = ServerApiClient.getAppVersion(appCtx)
        val currentVersionCode = ServerApiClient.getAppVersionCode(appCtx)

        val body = JSONObject().apply {
            put("id_token", idToken)
            put("device_id", ServerApiClient.getDeviceId(appCtx))
            put("device_model", ServerApiClient.getDeviceModel())
            put("app_version", currentVersion)
            put("app_version_code", currentVersionCode)
            put("force_switch_device", forceSwitchDevice)
        }

        val resp = ServerApiClient.post(
            context = appCtx,
            path = "/api/playstore/auth/google",
            body = body,
            authenticated = false
        )
        val json = resp.json

        if (resp.ok && json != null) {
            val prefs = AppPreferences(appCtx)
            prefs.serverSessionToken = json.optString("sessionToken", "")
            prefs.authProvider = "google"
            prefs.lastSyncedAppVersion = currentVersion
            prefs.lastSyncedAppVersionCode = currentVersionCode

            val snapshot = json.optJSONObject("snapshot")
            val appConfig = json.optJSONObject("appConfig")
            OnboardingSyncManager.applyServerPayload(appCtx, snapshot, appConfig)
            AppControlManager.applyAppControlJson(appCtx, json.optJSONObject("appControl"))

            startSessionMonitor(appCtx)

            val subObj = snapshot?.optJSONObject("subscription")
            return@withContext AuthResult(
                success = true,
                uid = snapshot?.optString("uid", "").orEmpty(),
                name = snapshot?.optString("fullName", "").orEmpty()
                    .ifBlank { snapshot?.optString("accountName", "").orEmpty() },
                email = snapshot?.optString("email", "").orEmpty(),
                photoUrl = snapshot?.optString("photoUrl", "").orEmpty(),
                isSubscribed = subObj?.optBoolean("isSubscribed", false) ?: false
            )
        }

        if (json?.optBoolean("activeOnOtherDevice", false) == true) {
            signOutLocalOnly(appCtx)
            return@withContext AuthResult(
                success = false,
                errorMessage = resp.errorMessage,
                email = json.optString("email", ""),
                activeOnOtherDevice = true,
                activeDeviceModel = json.optString("activeDeviceModel", "")
            )
        }

        signOutLocalOnly(appCtx)
        return@withContext AuthResult(
            success = false,
            errorMessage = resp.errorMessage ?: "Google Sign-In failed on server."
        )
    }

    /**
     * Refreshes session state, plan config, credits & profile from server on app launch/resume.
     */
    suspend fun refreshSessionIfLoggedIn(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return@withContext

        registerRevocationHandler(appCtx)
        val currentVersion = ServerApiClient.getAppVersion(appCtx)
        val currentVersionCode = ServerApiClient.getAppVersionCode(appCtx)
        val versionChanged = prefs.lastSyncedAppVersion != currentVersion ||
            prefs.lastSyncedAppVersionCode != currentVersionCode

        val sessionBody = JSONObject().apply {
            put("app_version", currentVersion)
            put("app_version_code", currentVersionCode)
            put("device_id", ServerApiClient.getDeviceId(appCtx))
            put("device_model", ServerApiClient.getDeviceModel())
        }

        val resp = ServerApiClient.post(
            context = appCtx,
            path = "/api/playstore/auth/session",
            body = sessionBody,
            authenticated = true
        )
        if (resp.ok && resp.json != null) {
            OnboardingSyncManager.applyServerPayload(
                context = appCtx,
                snapshot = resp.json.optJSONObject("snapshot"),
                appConfig = resp.json.optJSONObject("appConfig")
            )
            AppControlManager.applyAppControlJson(appCtx, resp.json.optJSONObject("appControl"))

            // If app version changed since last sync, push updated version in user/sync payload too
            if (versionChanged) {
                Log.i(TAG, "App version change detected (${prefs.lastSyncedAppVersion}/${prefs.lastSyncedAppVersionCode} -> $currentVersion/$currentVersionCode), syncing to server")
                OnboardingSyncManager.syncAllUserDetailsToRtdb(appCtx)
            }

            // Fetch broadcasts & automatic 3-day subscription expiry reminders
            ServerNotificationManager.syncFromServer(appCtx, force = true)
        }
    }

    private fun registerRevocationHandler(appContext: Context) {
        ServerApiClient.onSessionRevokedListener = { reason ->
            if (AppPreferences(appContext).isLoggedIn) {
                Log.w(TAG, "Server revoked session: $reason")
                stopSessionMonitor()
                signOutLocalOnly(appContext)
                _forcedLogoutReason.value = reason
            }
        }
    }

    /**
     * Periodically syncs live server state (credits, plan, profile, single-device lock)
     * while the app is open in the foreground. Stopped cleanly on onStop().
     */
    fun startSessionMonitor(context: Context) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        if (!prefs.isLoggedIn || prefs.serverSessionToken.isBlank()) return

        registerRevocationHandler(appCtx)
        OnboardingSyncManager.startAutoPrefsSync(appCtx)
        if (monitorJob?.isActive == true) return

        monitorJob = monitorScope.launch {
            while (isActive) {
                delay(5000L)
                val curPrefs = AppPreferences(appCtx)
                if (!curPrefs.isLoggedIn || curPrefs.serverSessionToken.isBlank()) break
                val resp = ServerApiClient.get(
                    context = appCtx,
                    path = "/api/playstore/user/sync",
                    authenticated = true
                )
                if (resp.ok && resp.json != null) {
                    OnboardingSyncManager.applyServerPayload(
                        context = appCtx,
                        snapshot = resp.json.optJSONObject("snapshot"),
                        appConfig = resp.json.optJSONObject("appConfig")
                    )
                    ServerNotificationManager.syncFromServer(appCtx)
                }
            }
        }
    }

    fun stopSessionMonitor() {
        monitorJob?.cancel()
        monitorJob = null
        OnboardingSyncManager.stopAutoPrefsSync()
    }

    private fun signOutLocalOnly(context: Context) {
        runCatching {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
            GoogleSignIn.getClient(context, gso).signOut()
        }
        AppPreferences(context).clearAuthSession()
    }

    /**
     * Syncs final local state & releases single-device lock on server before clearing local session.
     */
    suspend fun signOutAndAwait(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        stopSessionMonitor()
        _forcedLogoutReason.value = null

        val prefs = AppPreferences(appCtx)
        if (prefs.isLoggedIn && prefs.serverSessionToken.isNotBlank()) {
            val payload = OnboardingSyncManager.buildFullUserDetailsJson(appCtx)
            runCatching {
                ServerApiClient.post(
                    context = appCtx,
                    path = "/api/playstore/auth/logout",
                    body = payload,
                    authenticated = true
                )
            }
        }
        signOutLocalOnly(appCtx)
    }

    fun signOut(context: Context) {
        monitorScope.launch {
            signOutAndAwait(context)
        }
    }

    suspend fun deleteAccount(context: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        stopSessionMonitor()
        val resp = ServerApiClient.post(
            context = appCtx,
            path = "/api/playstore/auth/delete-account",
            authenticated = true
        )
        return@withContext if (resp.ok) {
            signOutLocalOnly(appCtx)
            Pair(true, "Account deleted.")
        } else {
            Pair(false, resp.errorMessage ?: "Unable to delete account right now.")
        }
    }

    /**
     * Reviewer email login (validated strictly on backend; zero hardcoded credentials or OTP).
     */
    suspend fun signInWithReviewerEmail(
        context: Context,
        email: String,
        password: String
    ): AuthResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        _forcedLogoutReason.value = null

        val body = JSONObject().apply {
            put("email", email.trim().lowercase())
            put("password", password)
            put("device_id", ServerApiClient.getDeviceId(appCtx))
            put("device_model", ServerApiClient.getDeviceModel())
            put("app_version", ServerApiClient.getAppVersion(appCtx))
            put("app_version_code", ServerApiClient.getAppVersionCode(appCtx))
        }

        val resp = ServerApiClient.post(
            context = appCtx,
            path = "/api/playstore/auth/email",
            body = body,
            authenticated = false
        )
        val json = resp.json
        if (resp.ok && json != null) {
            val prefs = AppPreferences(appCtx)
            prefs.serverSessionToken = json.optString("sessionToken", "")
            prefs.authProvider = "reviewer_email"
            prefs.isReviewerAccount = true
            val snapshot = json.optJSONObject("snapshot")
            OnboardingSyncManager.applyServerPayload(
                appCtx,
                snapshot,
                json.optJSONObject("appConfig")
            )
            AppControlManager.applyAppControlJson(appCtx, json.optJSONObject("appControl"))
            startSessionMonitor(appCtx)
            val subObj = snapshot?.optJSONObject("subscription")
            return@withContext AuthResult(
                success = true,
                uid = snapshot?.optString("uid", "").orEmpty(),
                name = snapshot?.optString("fullName", "Play Reviewer").orEmpty(),
                email = snapshot?.optString("email", email.trim()).orEmpty(),
                isSubscribed = subObj?.optBoolean("isSubscribed", true) ?: true
            )
        }
        return@withContext AuthResult(
            success = false,
            errorMessage = resp.errorMessage ?: "Invalid email or password."
        )
    }

    /**
     * Submits a user report for an AI-generated reply (Google Play Generative AI policy).
     */
    suspend fun reportAiResponse(
        context: Context,
        aiMessage: String,
        reason: String,
        details: String = "",
        userMessage: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val persona = if (AppPreferences.getInstance(appCtx).isNovaActive) "nova" else "max"
        val body = JSONObject().apply {
            put("ai_message", aiMessage.take(2000))
            put("user_message", userMessage.take(1000))
            put("reason", reason.take(80))
            put("details", details.take(1000))
            put("persona", persona)
        }
        val resp = ServerApiClient.post(
            context = appCtx,
            path = "/api/playstore/ai/report",
            body = body,
            authenticated = true
        )
        return@withContext if (resp.ok) {
            Pair(true, resp.json?.optString("message", "Report submitted. Thank you!").orEmpty())
        } else {
            Pair(false, resp.errorMessage ?: "Could not submit report right now.")
        }
    }
}
