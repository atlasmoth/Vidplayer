-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations

-keep class ebuka.vidplayer.core.model.** { *; }
-keep class ebuka.vidplayer.core.data.network.** { *; }
-keep class ebuka.vidplayer.core.data.work.** { *; }
-keep class ebuka.vidplayer.feature.**.api.** { *; }

-keep,includedescriptorclasses class ebuka.vidplayer.**$$serializer { *; }
-keepclassmembers class ebuka.vidplayer.** {
    *** Companion;
}
-keepclasseswithmembers class ebuka.vidplayer.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
