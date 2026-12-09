import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localSigningProps = Properties().apply {
    val lp = rootProject.file("local.properties")
    if (lp.isFile) {
        lp.inputStream().use { load(it) }
    }
}
val customStoreFile = localSigningProps.getProperty("signing.storeFile")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?.let(::file)
    ?.takeIf { it.isFile }
val resolvedStoreFile = customStoreFile ?: file("cosicons.jks")
val resolvedStorePassword = if (customStoreFile != null) {
    localSigningProps.getProperty("signing.storePassword")?.trim().orEmpty()
} else {
    "android"
}
val resolvedKeyAlias = if (customStoreFile != null) {
    localSigningProps.getProperty("signing.keyAlias")?.trim().orEmpty()
} else {
    "androiddebugkey"
}
val resolvedKeyPassword = if (customStoreFile != null) {
    localSigningProps.getProperty("signing.keyPassword")?.trim().ifNullOrEmpty { resolvedStorePassword }
} else {
    "android"
}

fun String?.ifNullOrEmpty(fallback: () -> String): String =
    if (this.isNullOrEmpty()) fallback() else this

android {
    namespace = "io.github.zopulus.cosicons"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.zopulus.cosicons"
        minSdk = 33
        targetSdk = 36
        versionCode = 17100
        versionName = "v1.2"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("unified") {
            storeFile = resolvedStoreFile
            storePassword = resolvedStorePassword
            keyAlias = resolvedKeyAlias
            keyPassword = resolvedKeyPassword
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

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        localeFilters += listOf("zh", "zh-rCN", "zh-rHK", "zh-rTW", "b+zh+Hans", "b+zh+Hant", "en")
        noCompress += listOf("onnx")
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/*.version",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/LICENSE*",
                "META-INF/**/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/**/NOTICE*",
                "**/NOTICE",
                "META-INF/version-control-info.textproto",
                "META-INF/**/verification.properties",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "kotlin/**",
            )
        }
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { variantBuilder ->
        variantBuilder.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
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

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
