import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.zopulus.cosicons"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.zopulus.cosicons"
        minSdk = 33
        targetSdk = 36
        versionCode = 15001
        versionName = "v1.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("unified") {
            storeFile = file("cosicons.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("unified")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("unified")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    lint {
        checkReleaseBuilds = false
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        noCompress += listOf("onnx", "bin", "pk8", "der")
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/*.version",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // COUI (ColorOS 17 Design System for Compose)
    implementation("io.github.suqi8.coui.kmp:coui-ui:2.1.0")
    implementation("io.github.suqi8.coui.kmp:coui-nav:2.1.0")
    implementation("io.github.suqi8.coui.kmp:coui-preference:2.1.0")
    implementation("io.github.suqi8.coui.kmp:coui-icons:2.1.0")
    implementation("io.github.suqi8.coui.kmp:coui-squircle:2.1.0")
    implementation("io.github.suqi8.coui.kmp:coui-blur:2.1.0")

    // On-device AI inference (ONNX Runtime Android CPU EP)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    // Custom API Key Cloud AI Redraw HTTP client & deterministic native SVG Canvas renderer
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.caverock:androidsvg-aar:1.4")

    // On-device APK Signature Scheme v1/v2/v3 signer for Non-Root Companion Icon Pack
    implementation("com.android.tools.build:apksig:9.5.1")
}
