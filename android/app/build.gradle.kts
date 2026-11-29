import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sequrin.cunner"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sequrin.cunner"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "1.0"
        // -PapiBase=http://10.0.2.2:8090 points a test build at a local copy of the API.
        val apiBase = providers.gradleProperty("apiBase").getOrElse("https://api-cunner.sequrin.com")
        buildConfigField("String", "API_BASE", "\"$apiBase\"")
        manifestPlaceholders["cleartext"] = apiBase.startsWith("http:").toString()
        // -Pintegrity=off makes the app send a placeholder integrity token (for an API running with
        // INTEGRITY_MODE=off, before the app is on Play). Release builds always use Play Integrity.
        buildConfigField("boolean", "INTEGRITY", (providers.gradleProperty("integrity").getOrElse("on") != "off").toString())
    }

    // Release signing with the upload key in keystore.properties beside this file (not committed; the keystore
    // lives outside the repository). Play App Signing holds the app key; this one only uploads.
    val ks = Properties()
    file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { ks.load(it) }
    signingConfigs {
        if (ks.getProperty("storeFile") != null) create("release") {
            storeFile = file(ks.getProperty("storeFile"))
            storePassword = ks.getProperty("storePassword")
            keyAlias = ks.getProperty("keyAlias")
            keyPassword = ks.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.biometric:biometric:1.2.0-alpha05")  // fingerprint or face as an alternative to the PIN
    implementation("androidx.security:security-crypto:1.1.0-alpha06")  // the install credential, encrypted at rest
    implementation("androidx.work:work-runtime-ktx:2.10.0")             // the trigger goes out when there is a network
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")  // await() on Play's tasks
    implementation("com.google.android.play:integrity:1.4.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
