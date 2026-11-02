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
