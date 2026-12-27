# Hush R8 / ProGuard rules
# Keep service and activity entry points referenced by AndroidManifest.xml
-keep class io.github.maksimverzakov.hush.MainActivity { *; }
-keep class io.github.maksimverzakov.hush.audio.service.HushPlaybackService { *; }

# Keep enum values used by name in Intent extras and SharedPreferences
-keepclassmembers enum io.github.maksimverzakov.hush.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
