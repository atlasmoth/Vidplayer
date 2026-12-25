-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations

-keep class ebuka.vidplayer.app.appfunctions.** { *; }
-keep class ebuka.vidplayer.core.model.** { *; }
-keep class ebuka.vidplayer.core.data.network.** { *; }
-keep class ebuka.vidplayer.core.data.work.** { *; }
-keep class ebuka.vidplayer.core.search.work.** { *; }
-keep class ebuka.vidplayer.core.data.local.vector.** { *; }
-keep class io.objectbox.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class ebuka.vidplayer.feature.**.api.** { *; }
-keep class androidx.media3.cast.DefaultCastOptionsProvider { *; }
-keep class com.google.android.gms.cast.framework.OptionsProvider { *; }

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
-dontwarn com.hierynomus.**
-dontwarn net.engio.**
-dontwarn javax.naming.**
-dontwarn javax.security.**
-dontwarn java.lang.management.**
