# PaceGuard Wear Proguard Rules

# Keep kotlinx.serialization models & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.paceguard.shared.model.**$$serializer { *; }
-keepclassmembers class dev.paceguard.shared.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.paceguard.shared.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.paceguard.shared.model.** { *; }

# Keep Wear Room database, entities, and DAOs
-keep class dev.paceguard.app.wear.data.** { *; }

# Keep Wearable DataLayer service & Foreground Run service
-keep class dev.paceguard.app.wear.sync.** { *; }
-keep class dev.paceguard.app.wear.service.** { *; }
