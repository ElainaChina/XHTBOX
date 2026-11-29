-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-keep class io.github.sadami3066.sora.plugin.api.** { *; }
-keep class io.github.sadami3066.sora.design.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-keep class androidx.compose.** { *; }

# AndroidX libraries plugin UIs commonly reach through Compose.
-keep class androidx.lifecycle.** { *; }
-keep class androidx.activity.** { *; }
-keep class androidx.savedstate.** { *; }

-keep,includedescriptorclasses class io.github.sadami3066.sora.plugin.api.**$$serializer { *; }
-keepclasseswithmembers class io.github.sadami3066.sora.plugin.api.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
