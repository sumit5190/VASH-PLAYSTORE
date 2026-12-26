package com.max.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ServerResponse(
    val ok: Boolean,
    val httpCode: Int,
    val json: JSONObject? = null,
    val errorMessage: String? = null,
    val code: String = ""
)

/**
 * Pure HTTP/JSON API client communicating with the Vash Backend Server.
 * Keeps all Firebase & Razorpay secrets 100% off the Android client.
 */
object ServerApiClient {
    private const val TAG = "ServerApiClient"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    var onSessionRevokedListener: ((String) -> Unit)? = null

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        return runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        }.getOrDefault("")
    }

    fun getDeviceModel(): String = Build.MODEL ?: ""

    fun getAppVersion(context: Context): String {
        return runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        }.getOrDefault("1.0")
    }

    fun getAppVersionCode(context: Context): Long {
        return AppControlManager.getCurrentVersionInfo(context).first
    }

    fun buildCheckoutUrl(context: Context, subscriptionId: String): String {
        val prefs = AppPreferences(context)
        val base = AppConfig.SERVER_BASE_URL.trimEnd('/')
        val encSub = URLEncoder.encode(subscriptionId, "UTF-8")
        val encToken = URLEncoder.encode(prefs.serverSessionToken, "UTF-8")
        return "$base/api/playstore/payments/checkout-page?subscription_id=$encSub&token=$encToken"
    }

    suspend fun get(
        context: Context,
        path: String,
        authenticated: Boolean = true
    ): ServerResponse = execute(context, "GET", path, null, authenticated)

    suspend fun post(
        context: Context,
        path: String,
        body: JSONObject? = null,
        authenticated: Boolean = true
    ): ServerResponse = execute(context, "POST", path, body ?: JSONObject(), authenticated)

    private suspend fun execute(
        context: Context,
        method: String,
        path: String,
        body: JSONObject?,
        authenticated: Boolean
    ): ServerResponse = withContext(Dispatchers.IO) {
        val base = AppConfig.SERVER_BASE_URL.trimEnd('/')
        val url = if (path.startsWith("/")) "$base$path" else "$base/$path"
        val prefs = AppPreferences(context)

        if (authenticated && prefs.serverSessionToken.isBlank()) {
            return@withContext ServerResponse(
                ok = false,
                httpCode = 401,
                errorMessage = "Session missing. Please sign in again.",
                code = "INVALID_SESSION"
            )
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/json")
            .addHeader("X-Device-Id", getDeviceId(context))
            .addHeader("X-Device-Model", getDeviceModel())
            .addHeader("X-App-Version", getAppVersion(context))

        if (authenticated) {
            reqBuilder.addHeader("Authorization", "Bearer ${prefs.serverSessionToken}")
        }

        if (method == "POST") {
            reqBuilder.post((body ?: JSONObject()).toString().toRequestBody(JSON_MEDIA))
        } else {
            reqBuilder.get()
        }

        return@withContext try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { if (raw.isNotBlank()) JSONObject(raw) else JSONObject() }.getOrNull()
                val errCode = json?.optString("code", "").orEmpty()
                val errMsg = json?.optString("errorMessage", "").orEmpty()
                    .ifBlank { json?.optString("error", "").orEmpty() }
                    .ifBlank { if (!resp.isSuccessful) "Server error (${resp.code})" else "" }

                if (resp.code == 401 && (errCode == "SESSION_REVOKED" || errCode == "INVALID_SESSION")) {
                    val reason = json?.optString("reason", "").orEmpty()
                        .ifBlank { errMsg.ifBlank { "Session expired. Please sign in again." } }
                    onSessionRevokedListener?.invoke(reason)
                }

                ServerResponse(
                    ok = resp.isSuccessful && (json?.optBoolean("success", true) != false),
                    httpCode = resp.code,
                    json = json,
                    errorMessage = errMsg.ifBlank { null },
                    code = errCode
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "HTTP $method $path failed: ${e.message}", e)
            ServerResponse(
                ok = false,
                httpCode = 0,
                errorMessage = "Unable to connect to server. Please check your internet."
            )
        }
    }
}
