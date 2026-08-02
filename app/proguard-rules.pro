# kotlinx.serialization generates serializer companions reflectively addressed by name.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.example.musicshelf.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.musicshelf.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Glance resolves ActionCallback implementations by class name from the PendingIntent.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { *; }

# OkHttp ships optional platform integrations that R8 flags but never loads on Android.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
