# OptiCache ProGuard / R8 Rules
-keepattributes *Annotation*
-keep class com.opticache.cleaner.accessibility.CacheCleanerAccessibilityService { *; }
-keep class com.opticache.cleaner.Main { *; }

# Strip verbose debug logs in release builds for minimal size and overhead
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
