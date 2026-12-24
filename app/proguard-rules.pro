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
-keep class com.example.afree.AFreeAccessibilityService { *; }
-keepclassmembers enum com.example.afree.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.example.automation.TaskPilotAccessibilityService { *; }
-keep class com.example.automation.KeepAliveForegroundService { *; }
-keepclassmembers enum com.example.automation.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.example.AutomationState { *; }
-keep class com.example.automation.AutomationState { *; }
-keep class com.example.automation.ScreenDecision** { *; }

# Keep ML Kit OCR, Firebase & App Check registrars/providers intact under R8
-keep class com.google.mlkit.** { *; }
-keep class com.google.firebase.provider.FirebaseInitProvider { *; }
-keep class com.google.firebase.FirebaseApp { *; }
-keep class com.google.firebase.FirebaseOptions { *; }
-keep class com.google.firebase.FirebaseOptions$Builder { *; }
-keep class com.google.firebase.components.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.firebase.ai.** { *; }
-keepnames class com.google.mlkit.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

