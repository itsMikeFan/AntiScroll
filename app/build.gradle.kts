plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

// CI passes -PversionCode / -PversionName; local builds are "dev".
val vCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
val vName = (findProperty("versionName") as String?) ?: "0.0.0-dev"

android {
    namespace = "io.github.itsmikefan.antiscroll"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.itsmikefan.antiscroll"
        minSdk = 26
        targetSdk = 36
        versionCode = vCode
        versionName = vName
        buildConfigField("String", "UPDATE_REPO", "\"itsMikeFan/AntiScroll\"")
    }

    signingConfigs {
        create("release") {
            // Set by the release workflow from GitHub secrets. Never commit the keystore.
            System.getenv("SIGNING_KEYSTORE")?.let { storeFile = file(it) }
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (System.getenv("SIGNING_KEYSTORE") != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    // One rules file for the app and the JVM tests.
    sourceSets["main"].assets.srcDir(rootProject.file("rules").path)
    androidResources { ignoreAssetsPattern = "!golden:!README.md" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
