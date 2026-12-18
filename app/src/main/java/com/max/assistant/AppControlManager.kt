package com.max.assistant

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class AppControlState(
    val isChecking: Boolean = false,
    val forceUpdateRequired: Boolean = false,
    val updateTitle: String = "Update Required",
    val updateMessage: String = "Aap purana version use kar rahe hain. Play Store se latest version update karein.",
    val minVersionCode: Long = 1L,
    val minVersionName: String = "1.0",
    val currentVersionCode: Long = 1L,
    val currentVersionName: String = "1.0",
    val playStoreUrl: String = "https://play.google.com/store/apps/details?id=com.max.assistant",
    val maintenanceActive: Boolean = false,
    val maintenanceTitle: String = "App Under Maintenance",
    val maintenanceMessage: String = "Vash AI par abhi scheduled maintenance chal raha hai.",
    val maintenanceStartText: String = "",
    val maintenanceEndText: String = ""
)

object AppControlManager {
    private const val TAG = "AppControlManager"

    private val _state = MutableStateFlow(AppControlState())
    val state: StateFlow<AppControlState> = _state.asStateFlow()

    fun getCurrentVersionInfo(context: Context): Pair<Long, String> {
        return runCatching {
            val pm = context.packageManager
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
            val name = pInfo.versionName ?: "1.0"
            code to name
        }.getOrDefault(1L to "1.0")
    }

    suspend fun checkAppStatus(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val (vc, vn) = getCurrentVersionInfo(appCtx)
        _state.value = _state.value.copy(
            isChecking = true,
            currentVersionCode = vc,
            currentVersionName = vn
        )
        try {
            val resp = ServerApiClient.get(
                context = appCtx,
                path = "/api/playstore/app-status?version_code=$vc",
                authenticated = false
            )
            val json = resp.json
            if (resp.ok && json != null) {
                applyAppControlJson(
                    context = appCtx,
                    appControlJson = json.optJSONObject("appControl"),
                    serverTimeMs = json.optLong("serverTimeMs", System.currentTimeMillis()),
                    explicitMaintenanceActive = if (json.has("maintenanceActive")) json.optBoolean("maintenanceActive") else null,
                    explicitForceUpdateRequired = if (json.has("forceUpdateRequired")) json.optBoolean("forceUpdateRequired") else null
                )
            } else {
                _state.value = _state.value.copy(isChecking = false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "checkAppStatus error: ${e.message}")
            _state.value = _state.value.copy(isChecking = false)
        }
    }

    fun applyAppControlJson(
        context: Context,
        appControlJson: JSONObject?,
        serverTimeMs: Long = System.currentTimeMillis(),
        explicitMaintenanceActive: Boolean? = null,
        explicitForceUpdateRequired: Boolean? = null
    ) {
        if (appControlJson == null) {
            _state.value = _state.value.copy(isChecking = false)
            return
        }
        val (vc, vn) = getCurrentVersionInfo(context.applicationContext)
        val fu = appControlJson.optJSONObject("forceUpdate")
        val mt = appControlJson.optJSONObject("maintenance")

        val fuEnabled = fu?.optBoolean("enabled", false) ?: false
        val minVc = fu?.optLong("minVersionCode", 1L) ?: 1L
        val minVn = fu?.optString("minVersionName", "1.0").orEmpty().ifBlank { "1.0" }
        val fuTitle = fu?.optString("title", "Update Required").orEmpty().ifBlank { "Update Required" }
        val fuMsg = fu?.optString("message", "").orEmpty().ifBlank {
            "Aap purana version use kar rahe hain. Play Store se latest version update karein."
        }
        val playStoreUrl = fu?.optString("playStoreUrl", "").orEmpty().ifBlank {
            "https://play.google.com/store/apps/details?id=${context.packageName}"
        }
        val fuRequired = explicitForceUpdateRequired ?: (fuEnabled && vc < minVc)

        val mtEnabled = mt?.optBoolean("enabled", false) ?: false
        val startMs = mt?.optLong("startAtMs", 0L) ?: 0L
        val endMs = mt?.optLong("endAtMs", 0L) ?: 0L
        val mtTitle = mt?.optString("title", "App Under Maintenance").orEmpty().ifBlank { "App Under Maintenance" }
        val mtMsg = mt?.optString("message", "").orEmpty().ifBlank {
            "Vash AI par abhi scheduled maintenance chal raha hai. Kripya thodi der baad try karein."
        }
        val startText = mt?.optString("startDateText", "").orEmpty()
        val endText = mt?.optString("endDateText", "").orEmpty()

        val computedMtActive = mtEnabled &&
            (startMs <= 0L || serverTimeMs >= startMs) &&
            (endMs <= 0L || serverTimeMs <= endMs)
        val mtActive = explicitMaintenanceActive ?: computedMtActive

        _state.value = AppControlState(
            isChecking = false,
            forceUpdateRequired = fuRequired,
            updateTitle = fuTitle,
            updateMessage = fuMsg,
            minVersionCode = minVc,
            minVersionName = minVn,
            currentVersionCode = vc,
            currentVersionName = vn,
            playStoreUrl = playStoreUrl,
            maintenanceActive = mtActive,
            maintenanceTitle = mtTitle,
            maintenanceMessage = mtMsg,
            maintenanceStartText = startText,
            maintenanceEndText = endText
        )
    }
}
