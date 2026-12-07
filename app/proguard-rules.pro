# Keep ONNX Runtime JNI & Java bridge classes (u2netp.onnx on-device inference)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Keep JNI native method signatures
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Keep COUI Navigation NavKey implementations for backStack identity & state restoration
-keep class * implements io.github.suqi8.coui.kmp.nav.core.NavKey { *; }

# Suppress optional JVM/desktop TLS provider warnings from OkHttp & apksig
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.android.apksig.**

# Keep AndroidSVG parser & CSS/Canvas renderer classes
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**
