# Floral release rules.

# Chromaprint native wrapper (JNI method names must stay intact).
-keep class com.lalilu.fpcalc.** { *; }

# yt-dlp / bundled Python runtime.
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**
-dontwarn org.python.**

# Apache Commons Compress is used by youtubedl-android ZipUtils. R8 strips
# ZipExtraField implementations that are only instantiated by reflection, which
# crashes release builds with:
#   ExceptionInInitializerError / "class ... is not a concrete class"
# Keep the full compress/commons-io packages to preserve those classes.
-keep class org.apache.commons.compress.** { *; }
-keep class org.apache.commons.io.** { *; }
-dontwarn org.apache.commons.**

# Keep annotations and generic signatures used by Media3 and JSON parsing.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* *;
}
