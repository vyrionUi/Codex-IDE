# CodeX IDE Release ProGuard / R8 Rules

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve kotlinx.serialization models, routes, and companion serializers
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static ** serializer(...);
}
-keep,includedescriptorclasses class com.example.model.**$$serializer { *; }
-keep class com.example.model.** { *; }

# Preserve Sora Editor classes used via reflection or custom styling
-keep class io.github.rosemoe.sora.** { *; }
-dontwarn io.github.rosemoe.sora.**

# Preserve AndroidX DocumentFile & DataStore
-keep class androidx.documentfile.** { *; }
-keep class androidx.datastore.** { *; }

# Discord Rich Presence: JNI y clases del Discord Social SDK
-keep class com.example.discord.DiscordNativeBridge { native <methods>; }
-keep class com.discord.socialsdk.** { *; }
-dontwarn com.discord.socialsdk.**

-keep class com.example.editor.LuauChecker { native <methods>; }
