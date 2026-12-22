# Moshi codegen models
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class com.telefam.forrum.data.network.** { *; }

# The Compose viewModel() factory creates AndroidViewModel subclasses reflectively.
# Keep the complete startup ViewModel package so release builds retain constructors,
# sealed-state classes, and method references used by Compose callbacks.
-keep class com.telefam.forrum.ui.viewmodel.** { *; }

# Retain application data/repository classes used by Moshi, WorkManager, and the
# startup dependency graph. This still allows R8 to shrink unused third-party code.
-keep class com.telefam.forrum.data.** { *; }

# Keep AndroidX Credentials classes
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Strip debug logs in release builds to avoid leaking metadata
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
