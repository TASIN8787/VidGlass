# VidGlass R8 / ProGuard keep rules

# Keep Kotlinx Serialization generated serializers & Navigation type-safe routes
-keepattributes *Annotation*, InnerClasses, Signature
-keepclassmembers class com.vidglass.app.navigation.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer();
}
-keep,includedescriptorclasses class com.vidglass.app.navigation.**$$serializer { *; }
-dontnote kotlinx.serialization.AnnotationsKt

# Room generated implementations & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Media3 / ExoPlayer optional modules & AudioProcessor
-keep class com.vidglass.app.playback.audio.VidGlassAudioProcessor { *; }
-dontwarn androidx.media3.**

# Coil 3 VideoFrameDecoder & Biometric
-dontwarn coil3.**
-dontwarn androidx.biometric.**
