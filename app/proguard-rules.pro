# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-keep class com.example.MainActivity { *; }
-keep class com.example.automation.TaskPilotAccessibilityService { *; }
-keep class com.example.automation.KeepAliveForegroundService { *; }
-keepclassmembers enum com.example.automation.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.example.AutomationState { *; }
-keep class com.example.automation.AutomationState { *; }
-keep class com.example.automation.ScreenDecision** { *; }

# Keep Firebase initialization, App Check, reCAPTCHA Enterprise, Firebase AI, and component registrars intact under R8
-keep class com.example.BuildConfig { *; }
-keep class com.google.firebase.provider.FirebaseInitProvider { *; }
-keep class com.google.firebase.FirebaseApp { *; }
-keep class com.google.firebase.FirebaseOptions { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.firebase.appcheck.recaptcha.** { *; }
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-keepnames class com.google.android.recaptcha.**
-dontwarn com.google.android.recaptcha.**
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.android.play.** { *; }
-dontwarn com.google.android.play.**
-keep class com.example.support.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class kotlinx.serialization.** { *; }
-keep,includedescriptorclasses class com.google.firebase.ai.**$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.serialization.**
-keep class com.google.firebase.components.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.mlkit.** { *; }
-keepnames class com.google.mlkit.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

