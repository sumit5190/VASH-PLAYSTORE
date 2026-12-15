package com.max.assistant

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log

class FlashlightManager(context: Context) {

    companion object {
        private const val TAG = "FlashlightManager"
    }

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var cameraId: String? = null
    private var isOn = false

    // ✅ TorchCallback — actual torch state track karo (system se sync)
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) {
                isOn = enabled
                Log.d(TAG, "TorchCallback: isOn=$enabled for cameraId=$id")
            }
        }
        override fun onTorchModeUnavailable(id: String) {
            Log.w(TAG, "Torch unavailable for cameraId=$id")
        }
    }

    init {
        cameraId = findFlashCameraId()
        Log.d(TAG, "Init — cameraId=$cameraId")
        try {
            cameraManager.registerTorchCallback(torchCallback, null)
        } catch (e: Exception) {
            Log.e(TAG, "TorchCallback register failed: ${e.message}")
        }
    }

    private fun findFlashCameraId(): String? {
        return try {
            // Pehle back camera with flash dhundo
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars    = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing   = chars.get(CameraCharacteristics.LENS_FACING)
                // Back camera prefer karo
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                // Fallback — koi bhi flash wala
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            Log.e(TAG, "findFlashCameraId error: ${e.message}")
            null
        }
    }

    fun turnOn(): Boolean {
        if (cameraId == null) {
            cameraId = findFlashCameraId()
        }
        if (cameraId == null) {
            Log.e(TAG, "turnOn FAILED — cameraId is null!")
            return false
        }
        return try {
            cameraManager.setTorchMode(cameraId!!, true)
            isOn = true
            Log.d(TAG, "✅ Torch ON success")
            true
        } catch (e: Exception) {
            Log.e(TAG, "turnOn ERROR: ${e.message}")
            try {
                val freshId = findFlashCameraId()
                if (freshId != null) {
                    cameraId = freshId
                    cameraManager.setTorchMode(freshId, true)
                    isOn = true
                    true
                } else false
            } catch (ex: Exception) {
                false
            }
        }
    }

    fun turnOff(): Boolean {
        if (cameraId == null) {
            cameraId = findFlashCameraId()
        }
        if (cameraId == null) {
            Log.e(TAG, "turnOff FAILED — cameraId is null!")
            return false
        }
        return try {
            cameraManager.setTorchMode(cameraId!!, false)
            isOn = false
            Log.d(TAG, "✅ Torch OFF success")
            true
        } catch (e: Exception) {
            Log.e(TAG, "turnOff ERROR: ${e.message}")
            try {
                val freshId = findFlashCameraId()
                if (freshId != null) {
                    cameraId = freshId
                    cameraManager.setTorchMode(freshId, false)
                    isOn = false
                    true
                } else false
            } catch (ex: Exception) {
                false
            }
        }
    }

    fun toggle(): Boolean {
        return if (isOn) { turnOff(); false } else { turnOn(); true }
    }

    fun isFlashlightOn() = isOn

    fun release() {
        try {
            if (isOn) turnOff()
            cameraManager.unregisterTorchCallback(torchCallback)
            Log.d(TAG, "Released")
        } catch (e: Exception) {
            Log.e(TAG, "release error: ${e.message}")
        }
    }
}