# Nova / Max Release ProGuard Rules
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod

# Keep reflection & WebView JS bridge targets while letting R8 optimize & obfuscate app code
-keepattributes *Annotation*,JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.max.assistant.RazorpayCheckoutActivity$RazorpayBridge { *; }
-keepclassmembers class android.telephony.TelephonyManager { *; }
-keep interface com.android.internal.telephony.ITelephony { *; }

# Vosk & JNA native bindings
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# Sherpa-ONNX native bindings (Dual-Engine Voice Authentication)
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# OkHttp, Java-WebSocket, Gson & JSON
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class org.java_websocket.** { *; }
-dontwarn org.java_websocket.**
-keep class com.google.gson.** { *; }

# ML Kit Barcode Scanning
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Strip verbose/debug/info logs from release builds to prevent PII leakage
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
