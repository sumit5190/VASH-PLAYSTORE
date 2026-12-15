plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {

    namespace = "com.max.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.max.assistant"

        minSdk = 26
        targetSdk = 35

        versionCode = 1
        versionName = "1.0"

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
            isMinifyEnabled = false
            isShrinkResources = false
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
        "com.google.mlkit:translate:17.0.2"
    )

    implementation(
        "com.google.mlkit:common:18.10.0"
    )

    implementation(
        "com.google.mlkit:barcode-scanning:17.3.0"
    )

    // CameraX
    val camera = "1.3.4"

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

    // Vosk
    implementation(
        "com.alphacephei:vosk-android:0.3.47"
    )

    // Firebase (Auth + Realtime Database)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-database-ktx")

    // Google Sign-In (Gmail Login)
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    // Google Play Billing (1-Year Subscription)
    implementation("com.android.billingclient:billing-ktx:7.1.1")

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