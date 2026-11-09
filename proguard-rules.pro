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

# Keep JAudioTagger classes (uses reflection for tag/frame readers)
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# Keep M3U parser and logging classes
-keep class net.bjoernpetersen.m3u.** { *; }
-dontwarn org.slf4j.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Keep Android components & Tambourine entry points
-keep class io.github.mmarco94.tambourine.MainActivity { *; }
-keep class io.github.mmarco94.tambourine.audio.PlaybackService { *; }
-keep class io.github.mmarco94.tambourine.widget.CompactPlayerWidgetProvider { *; }
