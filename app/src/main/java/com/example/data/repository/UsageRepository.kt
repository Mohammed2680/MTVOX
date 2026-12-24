package com.example.data.repository

import com.example.core.common.CycleCalculator
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.InstalledAppEntity
import com.example.core.database.entity.UsageDailyEntity
import com.example.core.database.entity.UsageMonthlyEntity
import com.example.core.preferences.MtvoxPreferences
import com.example.data.network.InstalledAppsProvider
import com.example.data.network.NetworkStatsCollector
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.DataSource
import com.example.domain.model.FirewallAction
import com.example.domain.model.NetworkType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

data class SyncResult(
    val permissionGranted: Boolean,
    val appCount: Int,
    val recordCount: Int,
    val timestampMs: Long,
    val errorNote: String? = null
)

class UsageRepository(
    private val db: MtvoxDatabase,
    private val prefs: MtvoxPreferences,
    private val appsProvider: InstalledAppsProvider,
    private val collector: NetworkStatsCollector
) {
    private val _lastSyncResult = MutableStateFlow<SyncResult?>(null)
    val lastSyncResult: StateFlow<SyncResult?> = _lastSyncResult.asStateFlow()

    private val _hourlyToday = MutableStateFlow<List<com.example.domain.model.UsagePoint>>(emptyList())
    val hourlyToday: StateFlow<List<com.example.domain.model.UsagePoint>> = _hourlyToday.asStateFlow()

    private val _peakHourToday = MutableStateFlow<Int?>(null)
    val peakHourToday: StateFlow<Int?> = _peakHourToday.asStateFlow()

    fun observeInstalledApps(): Flow<List<InstalledAppEntity>> = db.installedAppDao().observeAll()

    fun observeDailySince(sinceMs: Long): Flow<List<UsageDailyEntity>> = db.usageDao().observeDailySince(sinceMs)

    fun observeAppDaily(packageName: String, sinceMs: Long): Flow<List<UsageDailyEntity>> =
        db.usageDao().observeAppDaily(packageName, sinceMs)

    fun observeMonthly(): Flow<List<UsageMonthlyEntity>> = db.usageDao().observeMonthly()

    suspend fun syncUsage(daysBack: Int = 30): SyncResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val installed = appsProvider.queryInstalledApps()
        if (installed.isNotEmpty()) {
            db.installedAppDao().upsertAll(installed)
            db.installedAppDao().markRemovedNotIn(installed.map { it.packageName })
        }

        val batch = collector.collectDayRange(installed, daysBack = daysBack)
        if (batch.permissionGranted) {
            if (batch.dailyTotals.isNotEmpty()) {
                db.usageDao().upsertDaily(batch.dailyTotals)
            }
            if (batch.monthlyTotals.isNotEmpty()) {
                db.usageDao().upsertMonthly(batch.monthlyTotals)
            }
            if (batch.records.isNotEmpty()) {
                // Prune older granular records (keep 90 days) while preserving daily/monthly history
                db.usageDao().pruneOldRecords(now - 90L * 86_400_000L)
                db.usageDao().insertRecords(batch.records)
            }
            prefs.recordLastSync(now)
            val hourly = collector.collectHourlyToday()
            _hourlyToday.value = hourly
            val peak = hourly.filter { it.totalBytes > 0L }.maxByOrNull { it.totalBytes }
            _peakHourToday.value = peak?.label?.toIntOrNull()
        } else {
            _hourlyToday.value = emptyList()
            _peakHourToday.value = null
        }

        val res = SyncResult(
            permissionGranted = batch.permissionGranted,
            appCount = installed.size,
            recordCount = batch.dailyTotals.size,
            timestampMs = now,
            errorNote = batch.errorNote
        )
        _lastSyncResult.value = res
        res
    }

    suspend fun sumUsageBetween(startMs: Long, endMs: Long, networkType: NetworkType): Long =
        withContext(Dispatchers.IO) {
            db.usageDao().sumDailyBytes(startMs, endMs, networkType.key)
        }

    fun observeAppSummaries(daysBack: Int = 30): Flow<List<AppUsageSummary>> {
        val sinceMs = CycleCalculator.startOfDaysAgoMs(daysBack)
        return combine(
            db.installedAppDao().observeAll(),
            db.usageDao().observeDailySince(sinceMs),
            db.firewallRuleDao().observeAll()
        ) { apps, dailyRows, rules ->
            val rulesMap = rules.associateBy { it.packageName }
            val appsMap = apps.associateBy { it.packageName }
            val grouped = dailyRows.groupBy { it.packageName }

            val todayKey = CycleCalculator.dayEpochKey(System.currentTimeMillis())

            // Include all installed apps AND any packages that still have recorded history (e.g. removed apps)
            val allKeys = (apps.map { it.packageName } + grouped.keys).distinct()
            allKeys.map { pkg ->
                val appInfo = appsMap[pkg]
                val rows = grouped[pkg].orEmpty()

                var wifiRx = 0L
                var wifiTx = 0L
                var mobileRx = 0L
                var mobileTx = 0L
                var fg = 0L
                var bg = 0L
                var latestTs = 0L
                var source = DataSource.NETWORK_STATS_MANAGER

                // Track average previous daily usage for anomaly spike detection
                var todayBytes = 0L
                val prevDaysMap = mutableMapOf<String, Long>()

                rows.forEach { row ->
                    val net = NetworkType.fromKey(row.networkType)
                    if (net == NetworkType.WIFI) {
                        wifiRx += row.rxBytes
                        wifiTx += row.txBytes
                    } else if (net == NetworkType.MOBILE) {
                        mobileRx += row.rxBytes
                        mobileTx += row.txBytes
                    }
                    fg += row.foregroundBytes
                    bg += row.backgroundBytes
                    if (row.updatedAtMs > latestTs) latestTs = row.updatedAtMs
                    source = DataSource.fromKey(row.source)

                    val rowTotal = row.rxBytes + row.txBytes
                    if (row.dayKey == todayKey) {
                        todayBytes += rowTotal
                    } else {
                        prevDaysMap[row.dayKey] = (prevDaysMap[row.dayKey] ?: 0L) + rowTotal
                    }
                }

                val avgPrev = if (prevDaysMap.isNotEmpty()) prevDaysMap.values.average() else 0.0
                val isAnomalous = avgPrev >= 20L * 1024L * 1024L && todayBytes > avgPrev * 2.5

                val friendlyName = when {
                    appInfo != null -> appInfo.appName
                    pkg == "android.removed_apps" -> "Removed Apps"
                    pkg == "android.tethering" -> "Hotspot & Tethering"
                    pkg == "android.system_other" -> "System Overhead"
                    else -> pkg
                }

                AppUsageSummary(
                    packageName = pkg,
                    appName = friendlyName,
                    uid = appInfo?.uid ?: rows.firstOrNull()?.uid ?: -1,
                    sharedUidCount = appInfo?.sharedUidCount ?: 1,
                    isSystemApp = appInfo?.isSystemApp ?: pkg.startsWith("android."),
                    isUninstalled = appInfo?.isUninstalled ?: (pkg == "android.removed_apps"),
                    wifiRxBytes = wifiRx,
                    wifiTxBytes = wifiTx,
                    mobileRxBytes = mobileRx,
                    mobileTxBytes = mobileTx,
                    foregroundBytes = fg,
                    backgroundBytes = bg,
                    statsAvailable = rows.isNotEmpty() || (appInfo?.statsAvailable ?: false),
                    isAnomalous = isAnomalous,
                    source = if (rows.isEmpty()) DataSource.SYSTEM_UNAVAILABLE else source,
                    lastUpdatedMs = latestTs,
                    firewallAction = FirewallAction.fromKey(rulesMap[pkg]?.action)
                )
            }
        }
    }

    suspend fun clearUsageHistory() = withContext(Dispatchers.IO) {
        db.usageDao().clearRecords()
        db.usageDao().clearDaily()
        db.usageDao().clearMonthly()
        db.networkEventDao().clearEvents()
    }
}
