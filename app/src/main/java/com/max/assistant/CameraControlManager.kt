package com.max.assistant

import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.provider.MediaStore
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*

class CameraControlManager(private val context: Context) {

    companion object {
        private const val TAG = "CameraControlManager"

        const val CAMERA_FACING_BACK  = 0
        const val CAMERA_FACING_FRONT = 1

        private const val CAMERA_LOAD_WAIT_MS  = 3000L
        private const val SHUTTER_RETRY_WAIT_MS = 1500L

        private val KNOWN_CAMERA_PACKAGES = listOf(
            "com.google.android.GoogleCamera",
            "com.android.camera2",
            "com.android.camera",
            "com.sec.android.app.camera",       // Samsung
            "com.huawei.camera",                // Huawei
            "com.oppo.camera",                  // Oppo
            "com.vivo.camera",                  // Vivo
            "com.oneplus.camera",               // OnePlus
            "com.miui.camera",                  // Xiaomi MIUI
            "com.asus.camera",                  // Asus
            "com.motorola.camera2",             // Motorola
            "com.lge.camera",                   // LG
            "com.sonyericsson.android.camera",  // Sony
            "com.nokia.camera"                  // Nokia
        )

        private val SHUTTER_DESCRIPTIONS = listOf(
            "shutter", "take photo", "capture", "photo",
            "take picture", "shoot", "camera button",
            "shutter button", "take a photo", "snap",
            "capture button", "record",
            "फ़ोटो", "तस्वीर", "क्लिक"
        )
    }

    private var currentFacing = CAMERA_FACING_BACK
    private var launchedPackage: String? = null  // ✅ Kaun sa package khula — track karo

    // ─────────────────────────────────────────────────────────────
    // CAMERA OPEN
    // ─────────────────────────────────────────────────────────────

    fun openCamera(facing: Int = currentFacing): Boolean {
        currentFacing = facing
        val isFront = facing == CAMERA_FACING_FRONT

        // Strategy 1: Known packages mein se jo installed ho
        for (pkg in KNOWN_CAMERA_PACKAGES) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.applyFacingExtras(isFront)
                return try {
                    context.startActivity(intent)
                    launchedPackage = pkg
                    Log.d(TAG, "✅ Camera opened: $pkg [${if (isFront) "FRONT" else "BACK"}]")
                    true
                } catch (e: Exception) {
                    Log.w(TAG, "Failed $pkg: ${e.message}")
                    continue
                }
            }
        }

        // Strategy 2: System camera intent
        return try {
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                applyFacingExtras(isFront)
            }
            if (isCameraAppAvailable(intent)) {
                context.startActivity(intent)
                launchedPackage = null
                Log.d(TAG, "✅ Camera opened via STILL_IMAGE_CAMERA intent")
                true
            } else {
                openCameraFallback(isFront)
            }
        } catch (e: Exception) {
            Log.e(TAG, "openCamera error: ${e.message}")
            openCameraFallback(isFront)
        }
    }

    fun openFrontCamera() = openCamera(CAMERA_FACING_FRONT)
    fun openBackCamera()  = openCamera(CAMERA_FACING_BACK)

    fun switchCamera(): Boolean {
        val newFacing = if (currentFacing == CAMERA_FACING_BACK)
            CAMERA_FACING_FRONT else CAMERA_FACING_BACK
        return openCamera(newFacing)
    }

    // ─────────────────────────────────────────────────────────────
    // OPEN + AUTO SHUTTER
    // ─────────────────────────────────────────────────────────────

    fun openCameraAndClickShutter(
        facing: Int = currentFacing,
        waitMs: Long = CAMERA_LOAD_WAIT_MS
    ) {
        val opened = openCamera(facing)
        if (!opened) {
            Log.e(TAG, "Camera open failed — shutter aborted")
            return
        }
        Log.d(TAG, "Camera opened, shutter click in ${waitMs}ms...")
        CoroutineScope(Dispatchers.Main).launch {
            delay(waitMs)
            clickShutter()
        }
    }

    // ─────────────────────────────────────────────────────────────
    // SHUTTER CLICK
    // ─────────────────────────────────────────────────────────────

    fun clickShutter() {
        val service = MJAccessibilityService.instance
        if (service == null) {
            Log.e(TAG, "Accessibility service not available")
            return
        }

        val root = service.rootInActiveWindow
        if (root == null) {
            Log.e(TAG, "No active window found")
            return
        }

        val metrics = context.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val clickX = screenW / 2
        val clickY = (screenH * 0.80).toInt()

        Log.d(TAG, "Screen: ${screenW}x${screenH} | Target: ($clickX, $clickY)")
        logAllClickableNodes(root)

        // Strategy 1: Content description se
        if (tryClickByDescription(root)) {
            root.recycle(); return
        }

        // Strategy 2: Size heuristic — bottom-center sabse bada button
        if (tryClickBySize(root, screenW, screenH)) {
            root.recycle(); return
        }

        // Strategy 3: Gesture coordinate click
        Log.d(TAG, "Trying gesture click at ($clickX, $clickY)")
        if (performGlobalClick(service, clickX, clickY)) {
            Log.d(TAG, "✅ Gesture click done")
            root.recycle(); return
        }

        // Strategy 4: Retry
        Log.w(TAG, "Shutter not found — retry in ${SHUTTER_RETRY_WAIT_MS}ms")
        root.recycle()

        CoroutineScope(Dispatchers.Main).launch {
            delay(SHUTTER_RETRY_WAIT_MS)
            val retryRoot = service.rootInActiveWindow ?: run {
                Log.e(TAG, "Retry: no window"); return@launch
            }
            logAllClickableNodes(retryRoot)

            val clicked = tryClickByDescription(retryRoot)
                    || tryClickBySize(retryRoot, screenW, screenH)
                    || performGlobalClick(service, clickX, clickY).also {
                if (it) Log.d(TAG, "✅ Retry gesture click at ($clickX, $clickY)")
            }

            if (!clicked) Log.e(TAG, "❌ Shutter failed after all retries")
            retryRoot.recycle()
        }
    }

    // ─────────────────────────────────────────────────────────────
    // CLOSE CAMERA
    // ─────────────────────────────────────────────────────────────

    fun closeCamera(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Log.d(TAG, "closeCamera — HOME sent")
            true
        } catch (e: Exception) {
            Log.e(TAG, "closeCamera error: ${e.message}")
            false
        }
    }

    fun getCurrentFacing() = currentFacing

    // ─────────────────────────────────────────────────────────────
    // PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────

    private fun tryClickByDescription(root: AccessibilityNodeInfo): Boolean {
        val node = findByDescription(root) ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Log.d(TAG, "✅ Shutter clicked via description: '${node.contentDescription}'")
        node.recycle()
        return true
    }

    private fun tryClickBySize(root: AccessibilityNodeInfo, screenW: Int, screenH: Int): Boolean {
        val node = findShutterBySize(root, screenW, screenH) ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Log.d(TAG, "✅ Shutter clicked via size: ${node.className}")
        node.recycle()
        return true
    }

    private fun findByDescription(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (desc in SHUTTER_DESCRIPTIONS) {
            val nodes = root.findAccessibilityNodeInfosByText(desc)
            if (!nodes.isNullOrEmpty()) {
                val node = nodes.firstOrNull { it.isClickable }
                if (node != null) {
                    Log.d(TAG, "Found by desc: '$desc'")
                    return node
                }
            }
        }
        return null
    }

    private fun findShutterBySize(
        root: AccessibilityNodeInfo,
        screenW: Int,
        screenH: Int
    ): AccessibilityNodeInfo? {
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        collectClickableNodes(root, candidates)

        val bottomZoneTop = screenH * 0.55
        val centerX = screenW / 2

        return candidates
            .filter { (node, _) ->
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                bounds.top >= bottomZoneTop &&
                        bounds.centerX() in
                        (centerX - screenW * 0.4).toInt()..(centerX + screenW * 0.4).toInt()
            }
            .maxByOrNull { (_, size) -> size }
            ?.first
    }

    private fun collectClickableNodes(
        node: AccessibilityNodeInfo,
        list: MutableList<Pair<AccessibilityNodeInfo, Int>>
    ) {
        if (node.isClickable) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val size = bounds.width() * bounds.height()
            if (size > 0) list.add(Pair(node, size))
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectClickableNodes(child, list)
        }
    }

    private fun performGlobalClick(service: MJAccessibilityService, x: Int, y: Int): Boolean {
        return try {
            val path = Path().apply {
                moveTo(x.toFloat(), y.toFloat())
                lineTo(x.toFloat(), y.toFloat())
            }
            val strokeDesc = GestureDescription
                .StrokeDescription(path, 0, 100)
            val gesture = GestureDescription.Builder()
                .addStroke(strokeDesc).build()
            service.dispatchGesture(gesture, null, null)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Gesture failed: ${e.message}")
            false
        }
    }

    private fun Intent.applyFacingExtras(isFront: Boolean): Intent {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra("android.intent.extras.CAMERA_FACING",
            if (isFront) CAMERA_FACING_FRONT else CAMERA_FACING_BACK)
        putExtra("android.intent.extras.LENS_FACING_FRONT", if (isFront) 1 else 0)
        putExtra("android.intent.extra.USE_FRONT_CAMERA", isFront)
        return this
    }

    private fun isCameraAppAvailable(intent: Intent): Boolean =
        context.packageManager
            .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .isNotEmpty()

    private fun openCameraFallback(isFront: Boolean = false): Boolean {
        return try {
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                applyFacingExtras(isFront)
            }
            context.startActivity(intent)
            Log.d(TAG, "✅ Camera fallback opened")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Camera fallback failed: ${e.message}")
            false
        }
    }

    private fun logAllClickableNodes(root: AccessibilityNodeInfo, depth: Int = 0) {
        if (root.isClickable) {
            val bounds = Rect()
            root.getBoundsInScreen(bounds)
            Log.d(TAG, "CLICKABLE[$depth] cls=${root.className} " +
                    "desc='${root.contentDescription}' bounds=$bounds")
        }
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            logAllClickableNodes(child, depth + 1)
            child.recycle()
        }
    }
}