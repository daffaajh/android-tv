# AnyFilm Android ProGuard/R8 rules.
# Release builds run R8 (minify + resource shrinking); keep rules below cover
# reflection / serialization / Media3 used by the shared and TV code.

# Ktor / OkHttp
-dontwarn org.slf4j.**
-dontwarn kotlinx.coroutines.debug.**
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
-dontwarn java.lang.management.**
-keep class io.ktor.** { *; }
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.anyfilm.app.**$$serializer { *; }
-keepclassmembers class com.anyfilm.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.anyfilm.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Media3 / ExoPlayer
-dontwarn androidx.media3.**
-keep class androidx.media3.** { *; }

# Backend device model is decoded reflectively by kotlinx.serialization.
-keep class com.anyfilm.app.data.backend.** { *; }

# Release builds must not write diagnostics (error messages, URLs, persisted
# paths, ...) to logcat: strip android.util.Log and Kotlin println/print calls.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static int println(...);
}
-assumenosideeffects class kotlin.io.ConsoleKt {
    public static *** print(...);
    public static *** println(...);
}
