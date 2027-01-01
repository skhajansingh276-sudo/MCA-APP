# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in C:\Users\intel\AppData\Local\Android\Sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools-proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Remove all Android Logs from the release build
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
}

# Remove System.out.println and print
-assumenosideeffects class java.io.PrintStream {
    public static *** println(...);
    public static *** print(...);
}

# Keep app's own classes from being obfuscated (helps debugging and prevents many R8 issues)
-keep class com.mca.csdepartment.** { *; }

# Fragment rules (Fragments are often accessed via reflection)
-keep public class * extends androidx.fragment.app.Fragment {
    public <init>();
}

# PDF Viewer Library rules
-keep class com.github.barteksc.pdfviewer.** { *; }
-keep class com.shockwave.** { *; }
-keep class org.benoitlibert.pdfium.** { *; }
-dontwarn com.github.barteksc.pdfviewer.**

# SplashScreen rules
-keep class androidx.core.splashscreen.** { *; }

# WorkManager and Room Rules (Required to fix InitializationProvider crash)
-keep class androidx.work.** { *; }
-keep class androidx.room.** { *; }
-keep class androidx.sqlite.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.sqlite.db.SupportSQLiteOpenHelper$Callback { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }

# OkHttp Rules
-keepattributes Signature
-keepattributes *Annotation*
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**

# Glide Rules
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep public class * extends com.bumptech.glide.module.AppGlideModule
-dontwarn com.bumptech.glide.**

# ViewBinding rules
-keep class com.mca.csdepartment.databinding.** { *; }

# Google Play In-App Update rules
-keep class com.google.android.play.core.** { *; }
-dontwarn com.google.android.play.**
