# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# What: Preserve line numbers in release stack traces for safer crash diagnostics.
# Why: R8 obfuscation strips source mapping unless attributes are kept.
# Live UI behavior: Zero user-facing change; keeps crash diagnostics readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# What: Keep Room @Database, @Dao, @Entity classes, generated _Impl classes, and TypeConverters.
# Why: Room instantiates AppDatabase_Impl via reflection at runtime when opening sylhex_focus.db.
# Live UI behavior: Guarantees local Tasks, Projects, Bookmarks, Sessions, Medicines, Habits, and Meditations load reliably.
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class com.example.data.** { *; }
-dontwarn androidx.room.**

# What: Keep enum values/valueOf and data models used across Room, DataStore, Encrypted Backup, and Strategist Export.
# Why: Enum.valueOf(...) and reflection-based JSON/KSP adapters fail if enum constants or model fields are renamed or stripped.
# Live UI behavior: Preserves v1/v2 encrypted backup restore, Strategist JSON/Markdown export, and DataStore preferences.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.example.data.model.** { *; }
-keep class com.example.data.repository.CustomTrack { *; }
-keep class com.example.data.repository.PrayerFocusPolicy { *; }
-keep class com.example.data.repository.TimerSnapshot { *; }
-keep class com.example.engine.BackupPreview { *; }
-keep class com.example.engine.TimerStatus { *; }
-keep class com.example.engine.AmbientPreset { *; }
-keep class com.example.engine.CalculationMethod { *; }
-keep class com.example.engine.AsrMethod { *; }

# Keep Gson/Kotlinx Serialization/Moshi annotations & classes if referenced transitively by dependencies.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-dontwarn com.google.gson.**
-dontwarn kotlinx.serialization.**

# What: Keep AndroidViewModel constructors instantiated by Jetpack Compose viewModel() reflection.
# Why: ViewModelProvider uses reflection on MainViewModel(Application) at MainActivity launch.
# Live UI behavior: Ensures Focus, Tasks, Rhythm, Listening, and Insights tabs launch without InstantiationException.
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}

# What: Keep Android manifest entry points (Application, Activity, Services, TileService, Receivers, AppWidgetProvider).
# Why: Android OS / SystemUI / Launcher invoke these classes by manifest class name or reflection.
# Live UI behavior: Ensures MainActivity, Focus timer notification, Listening media controls, QS Tile, Widget, and alarms work in release builds.
-keep public class com.example.SylhexApplication
-keep public class com.example.MainActivity
-keep public class * extends android.app.Service
-keep public class * extends android.service.quicksettings.TileService
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.appwidget.AppWidgetProvider
-keepclassmembers class * extends android.content.BroadcastReceiver {
    public void onReceive(android.content.Context, android.content.Intent);
}
