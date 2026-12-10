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

    // Release signing comes from environment variables set by the release workflow. Never commit the keystore.
    val keystorePath = System.getenv("ANTISCROLL_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANTISCROLL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANTISCROLL_KEY_ALIAS")
                keyPassword = System.getenv("ANTISCROLL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
        // Debug builds from PR checks install beside the release app and never self-update.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    // One rules file for the app and the JVM tests.
    sourceSets["main"].assets.srcDir(rootProject.file("rules").path)
    androidResources { ignoreAssetsPattern = "!golden:!sequences:!README.md" }

    testOptions { unitTests.isIncludeAndroidResources = true }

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
    val composeBom = platform("androidx.compose:compose-bom:2025.08.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test:core:1.6.1")
}
