# --- Room ---
# Keep only Room's annotated schema contracts and the database entry points.
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# --- Hilt ---
-keep class * extends dagger.hilt.android.internal.managers.ActivityComponentManager
-keep class * extends dagger.hilt.android.internal.managers.FragmentComponentManager
-keep class * extends dagger.hilt.internal.GeneratedComponentManager
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.internal.GeneratedComponent
-keepclassmembers @dagger.hilt.android.HiltAndroidApp class * {
    dagger.hilt.internal.GeneratedComponent component();
}

# Retain runtime annotation and generic metadata consumed by Hilt/Room.
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes Exceptions
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# --- WorkManager ---
# Worker names are persisted in WorkManager's database and must remain stable.
# Keep the framework-required constructor, not the entire WorkManager package.
-keepnames class * extends androidx.work.ListenableWorker
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-dontwarn androidx.work.**

# --- MediaPipe ---
# Retain MediaPipe APIs reached through its native/task runtime.
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.auto.value.extension.memoized.Memoized
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate

# --- Kotlin Coroutines ---
# ServiceLoader-discovered implementations need stable names; ordinary call paths
# are kept by reachability and the library's consumer rules.
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# OkHttp, Compose, Coil, Coroutines and WorkManager provide their own consumer
# rules. No blanket package keeps are needed; application code is shrunk by reachability.
