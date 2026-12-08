# Keep AndroidManifest entry points, overlays & reflection targets
-keep public class com.gonobot.gonofiles.MainActivity { *; }
-keep public class com.gonobot.gonofiles.TextEditorOverlay { *; }
-keep class androidx.core.content.FileProvider { *; }
-keep class android.support.v4.content.FileProvider { *; }

# Keep Kotlin Coroutines Main Dispatcher & ServiceLoader (Fixes Release launch crash)
-keepnames class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# Keep custom author watermark from dead-code stripping
-keepclassmembers class com.gonobot.gonofiles.MainActivity {
    private java.lang.String decodeAuthorWatermark();
    private int[] authorWatermarkBytes;
}

# Strip all android.util.Log debug calls in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# Repackage all obfuscated classes into a single flat package to hide folder structure
-repackageclasses 'g'
-allowaccessmodification

# Hide original Kotlin source filenames while keeping crash line numbers
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Glide image loader & RecyclerView classes
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep public class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** { **[] $VALUES; public *; }
-keep class com.bumptech.glide.** { *; }
-dontwarn com.bumptech.glide.**
-keep class androidx.recyclerview.widget.** { *; }

-dontwarn kotlin.**