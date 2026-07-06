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
