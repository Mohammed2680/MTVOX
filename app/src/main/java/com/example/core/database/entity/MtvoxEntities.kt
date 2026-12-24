package com.example.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// 1. installed_apps
@Entity(
    tableName = "installed_apps",
    indices = [
        Index(value = ["uid"]),
        Index(value = ["app_name"])
    ]
)
data class InstalledAppEntity(
    @PrimaryKey @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "app_name") val appName: String,
    val uid: Int,
    @ColumnInfo(name = "shared_uid_count") val sharedUidCount: Int = 1,
    @ColumnInfo(name = "is_system_app") val isSystemApp: Boolean = false,
    @ColumnInfo(name = "is_uninstalled") val isUninstalled: Boolean = false,
    @ColumnInfo(name = "has_internet_permission") val hasInternetPermission: Boolean = true,
    @ColumnInfo(name = "stats_available") val statsAvailable: Boolean = true,
    @ColumnInfo(name = "last_seen_ms") val lastSeenMs: Long = System.currentTimeMillis()
)

// 2. usage_records (matches all columns required by spec section 13)
@Entity(
    tableName = "usage_records",
    indices = [
        Index(value = ["package_name", "network_type", "start_time"]),
        Index(value = ["uid", "start_time"]),
        Index(value = ["end_time"])
    ]
)
data class UsageRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: Int,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "network_type") val networkType: String,
    @ColumnInfo(name = "rx_bytes") val rxBytes: Long,
    @ColumnInfo(name = "tx_bytes") val txBytes: Long,
    @ColumnInfo(name = "start_time") val startTime: Long,
    @ColumnInfo(name = "end_time") val endTime: Long,
    @ColumnInfo(name = "foreground_bytes") val foregroundBytes: Long = 0L,
    @ColumnInfo(name = "background_bytes") val backgroundBytes: Long = 0L,
    val source: String
)

// 3. usage_daily
@Entity(
    tableName = "usage_daily",
    primaryKeys = ["day_key", "package_name", "network_type"],
    indices = [
        Index(value = ["day_key"]),
        Index(value = ["package_name"]),
        Index(value = ["day_start_ms"])
    ]
)
data class UsageDailyEntity(
    @ColumnInfo(name = "day_key") val dayKey: String,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "network_type") val networkType: String,
    val uid: Int,
    @ColumnInfo(name = "day_start_ms") val dayStartMs: Long,
    @ColumnInfo(name = "rx_bytes") val rxBytes: Long,
    @ColumnInfo(name = "tx_bytes") val txBytes: Long,
    @ColumnInfo(name = "foreground_bytes") val foregroundBytes: Long = 0L,
    @ColumnInfo(name = "background_bytes") val backgroundBytes: Long = 0L,
    val source: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long
)

// 4. usage_monthly
@Entity(
    tableName = "usage_monthly",
    primaryKeys = ["month_key", "network_type"],
    indices = [Index(value = ["month_key"])]
)
data class UsageMonthlyEntity(
    @ColumnInfo(name = "month_key") val monthKey: String,
    @ColumnInfo(name = "network_type") val networkType: String,
    @ColumnInfo(name = "rx_bytes") val rxBytes: Long,
    @ColumnInfo(name = "tx_bytes") val txBytes: Long,
    @ColumnInfo(name = "foreground_bytes") val foregroundBytes: Long = 0L,
    @ColumnInfo(name = "background_bytes") val backgroundBytes: Long = 0L,
    val source: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long
)

// 5. data_plans
@Entity(
    tableName = "data_plans",
    indices = [Index(value = ["network_type", "is_paused"])]
)
data class DataPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "network_type") val networkType: String,
    val cycle: String,
    @ColumnInfo(name = "quota_bytes") val quotaBytes: Long,
    @ColumnInfo(name = "start_date_ms") val startDateMs: Long,
    @ColumnInfo(name = "end_date_ms") val endDateMs: Long,
    @ColumnInfo(name = "reset_day_of_month") val resetDayOfMonth: Int = 1,
    @ColumnInfo(name = "is_paused") val isPaused: Boolean = false,
    @ColumnInfo(name = "manual_offset_bytes") val manualOffsetBytes: Long = 0L,
    @ColumnInfo(name = "alert_50_enabled") val alert50Enabled: Boolean = true,
    @ColumnInfo(name = "alert_80_enabled") val alert80Enabled: Boolean = true,
    @ColumnInfo(name = "alert_90_enabled") val alert90Enabled: Boolean = true,
    @ColumnInfo(name = "alert_100_enabled") val alert100Enabled: Boolean = true,
    @ColumnInfo(name = "custom_thresholds_csv") val customThresholdsCsv: String = "",
    @ColumnInfo(name = "created_at_ms") val createdAtMs: Long = System.currentTimeMillis()
)

// 6. plan_alerts (tracks fired alerts linked to cycle_key so alerts never duplicate across reboots)
@Entity(
    tableName = "plan_alerts",
    indices = [
        Index(value = ["plan_id", "cycle_key", "alert_type"], unique = true),
        Index(value = ["triggered_at_ms"])
    ]
)
data class PlanAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "plan_id") val planId: Long?,
    @ColumnInfo(name = "cycle_key") val cycleKey: String,
    @ColumnInfo(name = "alert_type") val alertType: String,
    val title: String,
    val message: String,
    @ColumnInfo(name = "package_name") val packageName: String? = null,
    @ColumnInfo(name = "triggered_at_ms") val triggeredAtMs: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "is_read") val isRead: Boolean = false
)

// 7. firewall_rules
@Entity(
    tableName = "firewall_rules",
    indices = [
        Index(value = ["uid"]),
        Index(value = ["action"])
    ]
)
data class FirewallRuleEntity(
    @PrimaryKey @ColumnInfo(name = "package_name") val packageName: String,
    val uid: Int,
    val action: String,
    @ColumnInfo(name = "schedule_enabled") val scheduleEnabled: Boolean = false,
    @ColumnInfo(name = "schedule_start_minutes") val scheduleStartMinutes: Int = 22 * 60,
    @ColumnInfo(name = "schedule_end_minutes") val scheduleEndMinutes: Int = 7 * 60,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long = System.currentTimeMillis()
)

// 8. network_sessions
@Entity(
    tableName = "network_sessions",
    indices = [Index(value = ["started_at_ms"])]
)
data class NetworkSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "network_type") val networkType: String,
    @ColumnInfo(name = "is_metered") val isMetered: Boolean,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "ended_at_ms") val endedAtMs: Long? = null,
    @ColumnInfo(name = "rx_bytes_delta") val rxBytesDelta: Long = 0L,
    @ColumnInfo(name = "tx_bytes_delta") val txBytesDelta: Long = 0L
)

// 9. network_events (connectivity transitions, outages, blocked firewall attempts, anomalies)
@Entity(
    tableName = "network_events",
    indices = [
        Index(value = ["timestamp_ms"]),
        Index(value = ["event_type"])
    ]
)
data class NetworkEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "package_name") val packageName: String? = null,
    @ColumnInfo(name = "network_type") val networkType: String = "NONE",
    val details: String,
    @ColumnInfo(name = "timestamp_ms") val timestampMs: Long = System.currentTimeMillis()
)

// 10. speed_tests
@Entity(
    tableName = "speed_tests",
    indices = [Index(value = ["tested_at_ms"])]
)
data class SpeedTestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "network_type") val networkType: String,
    @ColumnInfo(name = "download_mbps") val downloadMbps: Double,
    @ColumnInfo(name = "upload_mbps") val uploadMbps: Double,
    @ColumnInfo(name = "ping_ms") val pingMs: Double,
    @ColumnInfo(name = "jitter_ms") val jitterMs: Double,
    @ColumnInfo(name = "bytes_consumed") val bytesConsumed: Long,
    @ColumnInfo(name = "server_host") val serverHost: String,
    @ColumnInfo(name = "success") val success: Boolean = true,
    @ColumnInfo(name = "error_message") val errorMessage: String? = null,
    @ColumnInfo(name = "tested_at_ms") val testedAtMs: Long = System.currentTimeMillis()
)

// 11. app_settings (local key-value store mirrored in Room for schema completeness & backup)
@Entity(tableName = "app_settings")
data class AppSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long = System.currentTimeMillis()
)
