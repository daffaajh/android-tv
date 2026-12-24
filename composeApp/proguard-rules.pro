# AnyFilm Android ProGuard/R8 rules.
# Release builds currently keep isMinifyEnabled = false; these rules keep the
# app working if shrinking is enabled later.

# Ktor / OkHttp
-dontwarn org.slf4j.**
-dontwarn kotlinx.coroutines.debug.**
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
