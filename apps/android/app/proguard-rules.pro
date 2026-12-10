-keep class io.github.sadami3066.sora.plugin.api.** { *; }
-keep class io.github.sadami3066.sora.design.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keepnames class io.github.muntashirakon.adb.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault

# Plugin ABI: plugins reuse the host's Kotlin/coroutines/Compose at runtime.
# keepnames (allowshrinking): R8 可裁剪宿主未使用的类/成员，幸存者保留原名以兼容插件 ABI。
-keepnames class kotlin.** { *; }
-keepnames class kotlinx.** { *; }
-keepnames class androidx.compose.** { *; }
-keepnames class androidx.lifecycle.** { *; }
-keepnames class androidx.activity.** { *; }
-keepnames class androidx.savedstate.** { *; }

-keep class androidx.compose.runtime.ComposeVersion { *; }
-keepnames class androidx.sqlite.driver.bundled.** { *; }

-dontwarn com.google.mlkit.**

# BouncyCastle 仅用于 relay 自签证书链路；JCE 按类名注册，保留幸存类名即可。
-keepnames class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# Wireless-debug shell daemon and virtual-screen helper are launched via app_process reflection.
-keep class io.github.sadami3066.sora.adb.ShellDaemon { *; }
-keep class io.github.sadami3066.sora.adb.ShellDaemon$* { *; }
-keep class io.github.sadami3066.sora.adb.ShellAuth { *; }
-keep class io.github.sadami3066.sora.vscreen.VirtualScreenHelperMain { *; }
-keep class io.github.sadami3066.sora.vscreen.VirtualScreenHelperMain$* { *; }

# WorkManager workers and Room prebuilt database are instantiated via reflection.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# kotlinx.serialization generated serializers and companions inside Sora and bundled SDK.
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class io.github.sadami3066.sora.**$$serializer { *; }
-keepclassmembers class io.github.sadami3066.sora.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.sadami3066.sora.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class * {
    void write$Self*(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
