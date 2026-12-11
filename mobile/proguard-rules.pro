# PaceGuard Mobile Proguard Rules

-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# Keep kotlinx.serialization models & serializers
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

# Keep mobile serialized models & entities
-keep,includedescriptorclasses class dev.paceguard.app.**$$serializer { *; }
-keepclassmembers class dev.paceguard.app.** {
    *** Companion;
}
-keepclasseswithmembers class dev.paceguard.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.paceguard.app.data.** { *; }
-keep class dev.paceguard.app.health.** { *; }
-keep class dev.paceguard.app.intervals.** { *; }
-keep class dev.paceguard.app.wearsync.** { *; }
-keep class dev.paceguard.app.widget.** { *; }
-keep class dev.paceguard.app.run.** { *; }
