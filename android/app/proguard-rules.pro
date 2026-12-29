# Safa — قواعد ProGuard/R8
# Retrofit models
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn retrofit2.**
-dontwarn okio.**
-dontwarn okhttp3.**

# Gson (نماذج الـ API)
-keep class com.safa.app.api.** { *; }

# Media3 / ExoPlayer
-dontwarn androidx.media3.**
-keep class androidx.media3.** { *; }

# TensorFlow Lite
-dontwarn org.tensorflow.lite.**
-keep class org.tensorflow.lite.** { *; }
-keepclasseswithmembernames class * {
    @org.tensorflow.lite.support.annotations.** *;
}
