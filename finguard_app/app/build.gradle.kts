plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
}

import java.io.FileInputStream
import java.util.Properties

android {
    namespace = "com.example.finguard"
    compileSdk = 34

    val localProperties = Properties()
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localProperties.load(FileInputStream(localPropertiesFile))
    }

    defaultConfig {
        applicationId = "com.example.finguard"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        val safeBrowsingKey = localProperties.getProperty("SAFE_BROWSING_API_KEY") ?: "\"\""
        buildConfigField("String", "SAFE_BROWSING_API_KEY", safeBrowsingKey)

        val geminiKey = localProperties.getProperty("GEMINI_API_KEY")?.removeSurrounding("\"") ?: ""
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
        
        val sarvamKey = localProperties.getProperty("SARVAM_API_KEY")?.removeSurrounding("\"") ?: ""
        buildConfigField("String", "SARVAM_API_KEY", "\"$sarvamKey\"")

        // ── YouTube Data API v3 key (optional) ───────────────────────────────
        // If set in local.properties (YOUTUBE_API_KEY="..."), the Learn "Shorts"
        // tab pulls fresh financial-awareness shorts via the Data API search.
        // If left blank, the app falls back to YouTube's public channel RSS feed
        // (no key required), so Shorts still works out of the box.
        val youtubeKey = localProperties.getProperty("YOUTUBE_API_KEY")?.removeSurrounding("\"") ?: ""
        buildConfigField("String", "YOUTUBE_API_KEY", "\"$youtubeKey\"")

        // Channel whose RSS feed powers the key-free Shorts fallback. Defaults to
        // the Reserve Bank of India's official financial-awareness channel.
        val ytChannel = localProperties.getProperty("YOUTUBE_AWARENESS_CHANNEL_ID")?.removeSurrounding("\"")
            ?: "UCIfCOl43tunZVNYafeC4RQA"
        buildConfigField("String", "YOUTUBE_AWARENESS_CHANNEL_ID", "\"$ytChannel\"")

        // ── FinGuard Bank service (DAL server-side service lock) ──────────────
        // BANK_BASE_URL: emulator host alias by default (bank dev server = :4000).
        val bankBaseUrl = localProperties.getProperty("BANK_BASE_URL")?.removeSurrounding("\"")
            ?: "http://10.0.2.2:4000/"
        buildConfigField("String", "BANK_BASE_URL", "\"$bankBaseUrl\"")

        // DAL_SERVICE_KEY: shared secret sent as X-Service-Key to lock/unlock.
        val dalServiceKey = localProperties.getProperty("DAL_SERVICE_KEY")?.removeSurrounding("\"") ?: ""
        buildConfigField("String", "DAL_SERVICE_KEY", "\"$dalServiceKey\"")

        // ── Central Server base URL (debug) ──────────────────────────────────
        // Emulator uses the host alias 10.0.2.2. On a PHYSICAL phone set this to
        // your laptop's LAN IP in local.properties, e.g.
        //   CENTRAL_BASE_URL="http://192.168.1.5:8080/api/"
        val centralBaseUrl = localProperties.getProperty("CENTRAL_BASE_URL")?.removeSurrounding("\"")
            ?: "http://10.0.2.2:8080/api/"
        buildConfigField("String", "CENTRAL_BASE_URL", "\"$centralBaseUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    
    buildFeatures {
        buildConfig = true
    }

    // Prevent AAPT from compressing the TFLite model file.
    // TFLite requires direct mmap access — compression breaks this.
    aaptOptions {
        noCompress += "tflite"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val room_version = "2.6.1"
    implementation("androidx.room:room-runtime:$room_version")
    kapt("androidx.room:room-compiler:$room_version")
    implementation("androidx.room:room-ktx:$room_version")

    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("androidx.activity:activity-ktx:1.8.2")
    
    // Retrofit & OkHttp
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.11.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    
    // WorkManager for background jobs
    val work_version = "2.9.0"
    implementation("androidx.work:work-runtime-ktx:$work_version")

    // Google Safe Browsing / SafetyNet API
    implementation("com.google.android.gms:play-services-safetynet:18.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // ── TensorFlow Lite — MobileBERT on-device inference (ASE Part 2) ──
    // Core TFLite runtime
    implementation("org.tensorflow:tensorflow-lite:2.14.0")
    // High-level support library: TextProcessor, tokenizers, tensor utils
    implementation("org.tensorflow:tensorflow-lite-support:0.4.4")
    // Metadata library: reads model metadata (vocab, labels) from .tflite
    implementation("org.tensorflow:tensorflow-lite-metadata:0.4.4")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
