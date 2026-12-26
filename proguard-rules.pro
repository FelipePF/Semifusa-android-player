# Aggressive R8 optimizations & package flattening
-repackageclasses ''
-allowaccessmodification

# Strip verbose/debug logs in release build
-assumenosideeffects class io.github.oshai.kotlinlogging.KLogger {
    boolean isTraceEnabled();
    boolean isDebugEnabled();
    void trace(...);
    void debug(...);
}

# JAudioTagger: let R8 shrink/obfuscate everything that is statically reachable, and keep only what
# the library reaches through reflection (verified by scanning the bytecode of the 606 classes):
#  - ID3 frame bodies are created by name: Class.forName("org.jaudiotagger.tag.id3.framebody.FrameBody" + id)
#  - tag/frame/datatype objects are cloned with getClass().getConstructor(getClass()).newInstance(this)
#  - ASF chunk readers are created with Class.newInstance()
# (enum values()/valueOf() are already kept by proguard-android-optimize.txt)
-keep class org.jaudiotagger.tag.id3.framebody.FrameBody* { <init>(...); }
-keepclassmembers class org.jaudiotagger.tag.** { <init>(...); }
-keepclassmembers class org.jaudiotagger.audio.asf.** { <init>(...); }
-dontwarn org.jaudiotagger.**

# Keep M3U parser and logging classes
-keep class net.bjoernpetersen.m3u.** { *; }
-dontwarn org.slf4j.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Keep Android components & Semifusa entry points
-keep class io.github.felipepf.semifusa.MainActivity { *; }
-keep class io.github.felipepf.semifusa.audio.PlaybackService { *; }
-keep class io.github.felipepf.semifusa.utils.UpdateCheckJobService { *; }
-keep class io.github.felipepf.semifusa.widget.CompactPlayerWidgetProvider { *; }
-keep class io.github.felipepf.semifusa.widget.DailyQuoteWidgetProvider { *; }
-keep class io.github.felipepf.semifusa.audio.SemifusaCastOptionsProvider { *; }

# Protect Jetpack WindowManager & OEM foldable extensions from -repackageclasses / R8 reflection breakage
-keep class androidx.window.** { *; }
-keep class androidx.window.extensions.** { *; }
-keep class androidx.window.sidecar.** { *; }
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**
