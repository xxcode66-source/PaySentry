plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.paysentry.app"
    // 37 (not 34): Reown android-core 1.6.14 and transitive androidx
    // (core-ktx 1.19.0, compose 1.11.2, activity 1.12.4, okhttp 5.4.0)
    // require compileSdk >= 37 — see :app:checkDebugAarMetadata failure
    // 29 Nov 2026. targetSdk stays 34 on purpose.
    compileSdk = 37

    defaultConfig {
        applicationId = "com.paysentry.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")

    // Blockchain
    implementation("org.web3j:core:4.10.3")

    // Reown AppKit — WalletConnect v2 (BOM 1.6.14, published 2026-06-17).
    // Check for a newer BOM at https://central.sonatype.com/artifact/com.reown/android-bom
    implementation(platform("com.reown:android-bom:1.6.14"))
    implementation("com.reown:android-core")
    implementation("com.reown:appkit")

    // Encrypted storage for the in-app wallet seed (Android Keystore).
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // QR code for the WalletConnect pairing URI.
    implementation("com.google.zxing:core:3.5.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}