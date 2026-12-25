plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {

    namespace = "com.max.assistant"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.max.assistant"

        minSdk = 26
        targetSdk = 36

        versionCode = 11
        versionName = "1.10"

        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility =
            JavaVersion.VERSION_11

        targetCompatibility =
            JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {

    // Compose BOM
    implementation(
        platform(
            "androidx.compose:compose-bom:2024.09.00"
        )
    )
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.animation)

    androidTestImplementation(
        platform(
            "androidx.compose:compose-bom:2024.09.00"
        )
    )

    // Compose
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")

    implementation(
        "androidx.compose.ui:ui-tooling-preview"
    )

    implementation(
        "androidx.compose.foundation:foundation"
    )
    implementation("androidx.compose.ui:ui-text-google-fonts")

    // Material3 - ADD THESE EXPLICITLY
    implementation("androidx.compose.material3:material3:1.2.1")
    implementation("androidx.compose.material3:material3-window-size-class:1.2.1")

    // Material Icons Extended
    implementation(
        "androidx.compose.material:material-icons-extended:1.6.8"
    )

    debugImplementation(
        "androidx.compose.ui:ui-tooling"
    )

    debugImplementation(
        "androidx.compose.ui:ui-test-manifest"
    )

    androidTestImplementation(
        "androidx.compose.ui:ui-test-junit4"
    )

    // Android
    implementation(
        "androidx.core:core-ktx:1.13.1"
    )

    implementation(
        "androidx.appcompat:appcompat:1.7.0"
    )

    implementation(
        "com.google.android.material:material:1.12.0"
    )

    implementation(
        "androidx.constraintlayout:constraintlayout:2.2.1"
    )

    implementation(
        "androidx.lifecycle:lifecycle-runtime-ktx:2.8.3"
    )

    // ViewModel
    implementation(
        "androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3"
    )

    implementation(
        "androidx.lifecycle:lifecycle-runtime-compose:2.8.3"
    )

    // Navigation
    implementation(
        "androidx.navigation:navigation-compose:2.8.0"
    )

    // Location
    implementation(
        "com.google.android.gms:play-services-location:21.3.0"
    )

    // DataStore
    implementation(
        "androidx.datastore:datastore-preferences:1.1.1"
    )

    // ML Kit
    implementation(
        "com.google.mlkit:translate:17.0.3"
    )

    implementation(
        "com.google.mlkit:common:18.11.0"
    )

    implementation(
        "com.google.mlkit:barcode-scanning:17.3.0"
    )

    // Bundled on-device ML Kit Face Detection (offline, no network)
    implementation(
        "com.google.mlkit:face-detection:16.1.7"
    )

    // LifecycleService for camera-backed foreground service
    implementation(
        "androidx.lifecycle:lifecycle-service:2.8.3"
    )

    // CameraX
    val camera = "1.4.2"

    implementation(
        "androidx.camera:camera-core:$camera"
    )

    implementation(
        "androidx.camera:camera-camera2:$camera"
    )

    implementation(
        "androidx.camera:camera-lifecycle:$camera"
    )

    implementation(
        "androidx.camera:camera-video:$camera"
    )

    implementation(
        "androidx.camera:camera-view:$camera"
    )

    implementation(
        "androidx.camera:camera-extensions:$camera"
    )

    // Coroutines
    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1"
    )

    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1"
    )

    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1"
    )

    // Networking
    implementation(
        "com.squareup.okhttp3:okhttp:4.12.0"
    )

    implementation(
        "com.squareup.okhttp3:logging-interceptor:4.12.0"
    )

    // WebSocket
    implementation(
        "org.java-websocket:Java-WebSocket:1.5.4"
    )

    // JSON
    implementation(
        "org.json:json:20231013"
    )

    // Vosk (ASR + SpeakerModel x-vector)
    implementation(
        "com.alphacephei:vosk-android:0.3.75"
    )

    // Sherpa-ONNX (WeSpeaker CAM++ LM neural speaker verification)
    implementation(
        files("libs/sherpa-onnx-static-link-onnxruntime-2.0.4.aar")
    )

    // Google Sign-In (Gmail ID Token verified on backend server)
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    // Google Play Billing
    implementation("com.android.billingclient:billing-ktx:8.0.0")

    // Testing
    testImplementation(
        "junit:junit:4.13.2"
    )

    androidTestImplementation(
        "androidx.test.ext:junit:1.2.1"
    )

    androidTestImplementation(
        "androidx.test.espresso:espresso-core:3.6.1"
    )
}