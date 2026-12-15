# Nova / Max Release ProGuard Rules
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod

# Keep app components & reflection targets (ITelephony, BroadcastReceivers, Services)
-keep class com.max.assistant.** { *; }
-keepclassmembers class android.telephony.TelephonyManager { *; }
-keep interface com.android.internal.telephony.ITelephony { *; }

# Vosk & JNA native bindings
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# OkHttp, Java-WebSocket, Gson & JSON
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class org.java_websocket.** { *; }
-dontwarn org.java_websocket.**
-keep class com.google.gson.** { *; }

# ML Kit Barcode Scanning
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
