package com.max.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scans a UPI QR code using the back camera and launches Google Pay (or fallback UPI app)
 * with the requested amount pre-filled so the user only needs to enter their UPI PIN.
 */
class QrPayScannerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_AMOUNT = "extra_amount"
        const val EXTRA_APP = "extra_app"
        private const val TAG = "QrPayScanner"
        private const val GPAY_PACKAGE = "com.google.android.apps.nbu.paisa.user"
        private const val PAYTM_PACKAGE = "net.one97.paytm"
        private const val PHONEPE_PACKAGE = "com.phonepe.app"
        private const val BHIM_PACKAGE = "in.org.npci.upiapp"
    }

    private lateinit var cameraExecutor: ExecutorService
    private lateinit var previewView: PreviewView
    private val hasHandledQr = AtomicBoolean(false)
    private var requestedAmount: String = ""
    private var requestedApp: String = ""
    private var statusMessage by mutableStateOf("Point back camera at UPI QR code")

    private val barcodeScanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestedAmount = sanitizeAmount(intent.getStringExtra(EXTRA_AMOUNT) ?: "")
        requestedApp = (intent.getStringExtra(EXTRA_APP) ?: "").trim().lowercase()
        cameraExecutor = Executors.newSingleThreadExecutor()
        previewView = PreviewView(this)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "Camera permission required to scan QR", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // Scan overlay
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .padding(top = 36.dp)
                            .background(Color(0x99000000), RoundedCornerShape(16.dp))
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Max QR Pay",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (requestedAmount.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Amount: ₹$requestedAmount • ${displayAppName(requestedApp)}",
                                color = Color(0xFF4ADE80),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Center QR target frame
                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .border(3.dp, Color(0xFF4ADE80), RoundedCornerShape(20.dp))
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(bottom = 28.dp)
                    ) {
                        Text(
                            text = statusMessage,
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .background(Color(0x99000000), RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xCCEF4444))
                                .clickable { finish() }
                                .padding(horizontal = 28.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "Cancel",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        startBackCamera()
    }

    private fun startBackCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            processImageProxy(imageProxy)
                        }
                    }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind back camera: ${e.message}")
                Toast.makeText(this, "Camera start failed", Toast.LENGTH_SHORT).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @OptIn(ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy) {
        if (hasHandledQr.get()) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees
        )

        barcodeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                for (barcode in barcodes) {
                    val raw = barcode.rawValue?.trim() ?: continue
                    if (raw.startsWith("upi://", ignoreCase = true)) {
                        if (hasHandledQr.compareAndSet(false, true)) {
                            handleUpiQrCode(raw)
                            break
                        }
                    } else {
                        statusMessage = "Not a UPI QR code — scan a payment QR"
                    }
                }
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "QR scan error: ${e.message}")
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun handleUpiQrCode(rawUpiUri: String) {
        val finalUri = buildUpiPayUri(rawUpiUri, requestedAmount)
        val payeeName = finalUri.getQueryParameter("pn")?.takeIf { it.isNotBlank() }
            ?: finalUri.getQueryParameter("pa")
            ?: "Merchant"
        val effectiveAmount = finalUri.getQueryParameter("am") ?: requestedAmount

        Log.i(TAG, "✅ Scanned UPI QR for '$payeeName', amount='$effectiveAmount'")

        runOnUiThread {
            val targetPackage = resolveUpiAppPackage(requestedApp)
            val appLabel = packageToDisplayName(targetPackage)

            statusMessage = if (effectiveAmount.isNotBlank()) {
                "Opening $appLabel for ₹$effectiveAmount..."
            } else {
                "Opening $appLabel..."
            }

            if (targetPackage != null) {
                try {
                    val targetedIntent = Intent(Intent.ACTION_VIEW, finalUri).apply {
                        setPackage(targetPackage)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(targetedIntent)
                    finish()
                    return@runOnUiThread
                } catch (e: Exception) {
                    Log.w(TAG, "Failed launching $targetPackage (${e.message}), trying fallback")
                }
            }

            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, finalUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(fallbackIntent)
            } catch (ex: Exception) {
                Toast.makeText(this, "No UPI app found to handle payment", Toast.LENGTH_LONG).show()
                OfflineTTS.speak(applicationContext, "Phone mein koi UPI app nahi mila Boss, payment nahi ho payegi.")
            }

            finish()
        }
    }

    private fun resolveUpiAppPackage(appHint: String): String? {
        val preferredPkg = when {
            appHint.contains("paytm") -> PAYTM_PACKAGE
            appHint.contains("phonepe") || appHint.contains("phone pe") || appHint.contains("phone pay") -> PHONEPE_PACKAGE
            appHint.contains("bhim") -> BHIM_PACKAGE
            appHint.contains("gpay") || appHint.contains("google") -> GPAY_PACKAGE
            else -> null
        }

        val candidates = buildList {
            if (preferredPkg != null) add(preferredPkg)
            add(GPAY_PACKAGE)
            add(PAYTM_PACKAGE)
            add(PHONEPE_PACKAGE)
        }.distinct()

        return candidates.firstOrNull { pkg -> isUpiAppInstalled(pkg) }
    }

    private fun isUpiAppInstalled(packageName: String): Boolean {
        return try {
            packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun displayAppName(appHint: String): String {
        return when {
            appHint.contains("paytm") -> "Paytm"
            appHint.contains("phonepe") || appHint.contains("phone pe") || appHint.contains("phone pay") -> "PhonePe"
            appHint.contains("bhim") -> "BHIM"
            else -> "Google Pay"
        }
    }

    private fun packageToDisplayName(pkg: String?): String {
        return when (pkg) {
            GPAY_PACKAGE -> "Google Pay"
            PAYTM_PACKAGE -> "Paytm"
            PHONEPE_PACKAGE -> "PhonePe"
            BHIM_PACKAGE -> "BHIM"
            else -> "UPI App"
        }
    }

    private fun buildUpiPayUri(rawUriString: String, amount: String): Uri {
        val parsed = Uri.parse(rawUriString)
        val builder = parsed.buildUpon().clearQuery()

        var hasCurrency = false
        for (name in parsed.queryParameterNames) {
            if (name.equals("am", ignoreCase = true) && amount.isNotBlank()) {
                continue
            }
            if (name.equals("cu", ignoreCase = true)) {
                hasCurrency = true
            }
            val value = parsed.getQueryParameter(name)
            if (value != null) {
                builder.appendQueryParameter(name, value)
            }
        }

        if (amount.isNotBlank()) {
            builder.appendQueryParameter("am", amount)
        }
        if (!hasCurrency) {
            builder.appendQueryParameter("cu", "INR")
        }
        return builder.build()
    }

    private fun sanitizeAmount(raw: String): String {
        val cleaned = raw.replace(Regex("[^0-9.]"), "")
        val parsed = cleaned.toDoubleOrNull() ?: return ""
        if (parsed <= 0.0) return ""
        return if (parsed % 1.0 == 0.0) parsed.toLong().toString() else String.format("%.2f", parsed)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            barcodeScanner.close()
        } catch (_: Exception) {}
        cameraExecutor.shutdown()
    }
}
