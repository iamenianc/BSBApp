# Keep Kotlinx Serialization generated serializers & models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.bsbapp.**$$serializer { *; }
-keepclassmembers class com.bsbapp.** {
    *** Companion;
}
-keepclasseswithmembers class com.bsbapp.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room databases and generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep BundledSQLiteDriver native methods
-keep class androidx.sqlite.driver.bundled.** { *; }

# Keep Navigation 3 route keys
-keep class com.bsbapp.ui.navigation.** { *; }
