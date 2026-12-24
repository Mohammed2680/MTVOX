package com.example.domain.model

data class AppUsageSummary(
    val packageName: String,
    val appName: String,
    val uid: Int,
    val sharedUidCount: Int = 1,
    val isSystemApp: Boolean = false,
    val isUninstalled: Boolean = false,
    val wifiRxBytes: Long = 0L,
    val wifiTxBytes: Long = 0L,
    val mobileRxBytes: Long = 0L,
    val mobileTxBytes: Long = 0L,
    val foregroundBytes: Long = 0L,
    val backgroundBytes: Long = 0L,
    val statsAvailable: Boolean = true,
    val isAnomalous: Boolean = false,
    val source: DataSource = DataSource.NETWORK_STATS_MANAGER,
    val lastUpdatedMs: Long = 0L,
    val firewallAction: FirewallAction = FirewallAction.ALLOW
) {
    val wifiTotalBytes: Long get() = wifiRxBytes + wifiTxBytes
    val mobileTotalBytes: Long get() = mobileRxBytes + mobileTxBytes
    val totalRxBytes: Long get() = wifiRxBytes + mobileRxBytes
    val totalTxBytes: Long get() = wifiTxBytes + mobileTxBytes
    val totalBytes: Long get() = wifiTotalBytes + mobileTotalBytes
}

data class UsagePoint(
    val label: String,
    val timestampMs: Long,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val hasData: Boolean = true
) {
    val totalBytes: Long get() = wifiBytes + mobileBytes
}

data class PlanProgress(
    val id: Long,
    val name: String,
    val networkType: NetworkType,
    val cycle: PlanCycle,
    val quotaBytes: Long,
    val usedBytes: Long,
    val cycleStartMs: Long,
    val cycleEndMs: Long,
    val resetDayOfMonth: Int,
    val isPaused: Boolean,
    val alert50: Boolean,
    val alert80: Boolean,
    val alert90: Boolean,
    val alert100: Boolean,
    val customThresholdsCsv: String,
    val manualOffsetBytes: Long = 0L
) {
    val effectiveUsedBytes: Long get() = (usedBytes - manualOffsetBytes).coerceAtLeast(0L)
    val remainingBytes: Long get() = (quotaBytes - effectiveUsedBytes).coerceAtLeast(0L)
    val ratio: Float
        get() = if (quotaBytes > 0L) (effectiveUsedBytes.toDouble() / quotaBytes.toDouble()).toFloat().coerceIn(0f, 1.5f) else 0f
    val percentInt: Int
        get() = if (quotaBytes > 0L) ((effectiveUsedBytes.toDouble() / quotaBytes.toDouble()) * 100.0).toInt().coerceAtLeast(0) else 0
    val isExceeded: Boolean get() = quotaBytes > 0L && effectiveUsedBytes >= quotaBytes
}

data class LiveSpeedSnapshot(
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
    val networkType: NetworkType = NetworkType.NONE,
    val isConnected: Boolean = false,
    val isVpnActive: Boolean = false,
    val isForeignVpnActive: Boolean = false,
    val sampledAtMs: Long = System.currentTimeMillis()
)

data class PermissionStatus(
    val hasUsageAccess: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val isVpnPrepared: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isForeignVpnActive: Boolean = false
)

data class FirewallRuleModel(
    val packageName: String,
    val appName: String,
    val uid: Int,
    val action: FirewallAction,
    val scheduleEnabled: Boolean = false,
    val scheduleStartMinutes: Int = 22 * 60,
    val scheduleEndMinutes: Int = 7 * 60,
    val isScheduleActiveNow: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class NetworkStatusSummary(
    val activeNetwork: NetworkType = NetworkType.NONE,
    val isConnected: Boolean = false,
    val isMetered: Boolean = false,
    val isValidated: Boolean = false,
    val linkDownKbps: Int = 0,
    val linkUpKbps: Int = 0,
    val isVpnActive: Boolean = false,
    val isForeignVpnActive: Boolean = false,
    val interfaceName: String = ""
)

data class AnalyticsReportBundle(
    val periodLabel: String,
    val generatedAtMs: Long,
    val hasRealData: Boolean,
    val totalWifiBytes: Long,
    val totalMobileBytes: Long,
    val totalForegroundBytes: Long,
    val totalBackgroundBytes: Long,
    val peakHour: Int?,
    val dailySeries: List<UsagePoint>,
    val topApps: List<AppUsageSummary>,
    val exceededPlans: List<PlanProgress>
)
