plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "local.crux"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "local.crux"
        minSdk = 29
        targetSdk = 36
        versionCode = 6
        versionName = "1.5"
    }
    buildFeatures { compose = true }
    // The problem bank is shipped as plain text, straight from content/.
    sourceSets["main"].assets.directories.add("../content")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sideloaded personal build: this machine's ~/.android/debug.keystore is the signing key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // Leave out the Google-encrypted dependency list AGP embeds for the Play Store.
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    packaging { resources.excludes += setOf("META-INF/**", "DebugProbesKt.bin", "kotlin/**") }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
}
