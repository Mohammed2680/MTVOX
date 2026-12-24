# MTVOX Release / R8 Rules
# Preserve stack trace line numbers safely for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room Database entities, DAOs, and generated implementations
-keep class com.example.core.database.** { *; }
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}

# Local VPN Service, Boot receiver, and WorkManager workers
-keep class com.example.service.firewall.MtvoxVpnService { *; }
-keep class com.example.service.firewall.FirewallScheduleWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.service.monitoring.UsageSyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.service.monitoring.BootCompletedReceiver { *; }

# Keep domain enums referenced by serialized keys
-keepclassmembers enum com.example.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# DataStore Preferences / Coroutines
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
