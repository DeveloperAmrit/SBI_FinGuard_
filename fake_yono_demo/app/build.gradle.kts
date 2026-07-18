plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    // NOTE: deliberately NOT the official YONO namespace. The real app is
    // com.sbi.lotusintouch — this clone uses a look-alike package that FinGuard
    // flags as an impersonator. FOR DEMO / TESTING ONLY.
    namespace = "com.demo.fakeyono"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.demo.fakeyono"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
