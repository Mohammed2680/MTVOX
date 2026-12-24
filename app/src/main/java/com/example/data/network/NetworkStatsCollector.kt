package com.example.data.network

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.core.common.CycleCalculator
import com.example.core.database.entity.InstalledAppEntity
import com.example.core.database.entity.UsageDailyEntity
import com.example.core.database.entity.UsageMonthlyEntity
import com.example.core.database.entity.UsageRecordEntity
import com.example.core.permissions.PermissionManager
import com.example.domain.model.DataSource
import com.example.domain.model.NetworkType

data class CollectedUsageBatch(
    val permissionGranted: Boolean,
    val records: List<UsageRecordEntity>,
    val dailyTotals: List<UsageDailyEntity>,
    val monthlyTotals: List<UsageMonthlyEntity>,
    val errorNote: String? = null
)

class NetworkStatsCollector(
    private val context: Context,
    private val permissionManager: PermissionManager
) {
    private val networkStatsManager: NetworkStatsManager? by lazy {
        context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
    }

    /**
     * Reads official device/per-UID statistics from NetworkStatsManager without double-counting
     * across data sources. Returns permissionGranted = false explicitly if Usage Access is missing.
     */
    fun collectDayRange(
        installedApps: List<InstalledAppEntity>,
        daysBack: Int = 30
    ): CollectedUsageBatch {
        if (!permissionManager.hasUsageAccess()) {
            return CollectedUsageBatch(
                permissionGranted = false,
                records = emptyList(),
                dailyTotals = emptyList(),
                monthlyTotals = emptyList(),
                errorNote = "Usage Access permission required"
            )
        }

        val nsm = networkStatsManager ?: return CollectedUsageBatch(
            permissionGranted = true,
            records = emptyList(),
            dailyTotals = emptyList(),
            monthlyTotals = emptyList(),
            errorNote = "NetworkStatsManager unavailable on this device"
        )

        val now = System.currentTimeMillis()
        val uidToPackages = installedApps.groupBy { it.uid }
        val dailyMap = linkedMapOf<String, UsageDailyEntity>()
        val monthlyMap = linkedMapOf<String, UsageMonthlyEntity>()
        val records = mutableListOf<UsageRecordEntity>()

        @Suppress("DEPRECATION")
        val transports = listOf(
            NetworkType.WIFI to ConnectivityManager.TYPE_WIFI,
            NetworkType.MOBILE to ConnectivityManager.TYPE_MOBILE
        )

        for (dayOffset in 0..daysBack) {
            val startMs = CycleCalculator.startOfDaysAgoMs(dayOffset, now)
            val endMs = if (dayOffset == 0) now else CycleCalculator.startOfDaysAgoMs(dayOffset - 1, now) - 1L
            val dayKey = CycleCalculator.dayEpochKey(startMs)
            val monthKey = CycleCalculator.monthEpochKey(startMs)

            for ((networkType, legacyType) in transports) {
                var deviceRx = 0L
                var deviceTx = 0L

                // 1) Official per-UID breakdown
                val perUidRx = mutableMapOf<Int, Long>()
                val perUidTx = mutableMapOf<Int, Long>()
                val perUidFg = mutableMapOf<Int, Long>()
                val perUidBg = mutableMapOf<Int, Long>()

                try {
                    val summary = nsm.querySummary(legacyType, null, startMs, endMs)
                    try {
                        val bucket = NetworkStats.Bucket()
                        while (summary.hasNextBucket()) {
                            summary.getNextBucket(bucket)
                            val uid = bucket.uid
                            if (uid < 0) continue
                            val rx = bucket.rxBytes.coerceAtLeast(0L)
                            val tx = bucket.txBytes.coerceAtLeast(0L)
                            if (rx == 0L && tx == 0L) continue

                            perUidRx[uid] = (perUidRx[uid] ?: 0L) + rx
                            perUidTx[uid] = (perUidTx[uid] ?: 0L) + tx

                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                when (bucket.state) {
                                    NetworkStats.Bucket.STATE_FOREGROUND -> {
                                        perUidFg[uid] = (perUidFg[uid] ?: 0L) + rx + tx
                                    }
                                    NetworkStats.Bucket.STATE_DEFAULT -> {
                                        perUidBg[uid] = (perUidBg[uid] ?: 0L) + rx + tx
                                    }
                                }
                            }
                        }
                    } finally {
                        summary.close()
                    }
                } catch (_: SecurityException) {
                    return CollectedUsageBatch(
                        permissionGranted = false,
                        records = emptyList(),
                        dailyTotals = emptyList(),
                        monthlyTotals = emptyList(),
                        errorNote = "Usage Access revoked"
                    )
                } catch (_: Throwable) {
                    // Continue gracefully if one transport query fails on a given OEM ROM
                }

                // Store per-app records (shared UIDs are annotated in installed_apps and split cleanly without double counting)
                for ((uid, rx) in perUidRx) {
                    val tx = perUidTx[uid] ?: 0L
                    val fg = perUidFg[uid] ?: 0L
                    val bg = perUidBg[uid] ?: 0L
                    deviceRx += rx
                    deviceTx += tx

                    val matches = uidToPackages[uid]
                    val pkgName = when {
                        !matches.isNullOrEmpty() -> matches.first().packageName
                        uid == NetworkStats.Bucket.UID_REMOVED -> "android.removed_apps"
                        uid == NetworkStats.Bucket.UID_TETHERING -> "android.tethering"
                        else -> "uid:$uid"
                    }

                    val dailyKey = "$dayKey|$pkgName|${networkType.key}"
                    val existing = dailyMap[dailyKey]
                    dailyMap[dailyKey] = UsageDailyEntity(
                        dayKey = dayKey,
                        packageName = pkgName,
                        networkType = networkType.key,
                        uid = uid,
                        dayStartMs = startMs,
                        rxBytes = (existing?.rxBytes ?: 0L) + rx,
                        txBytes = (existing?.txBytes ?: 0L) + tx,
                        foregroundBytes = (existing?.foregroundBytes ?: 0L) + fg,
                        backgroundBytes = (existing?.backgroundBytes ?: 0L) + bg,
                        source = DataSource.NETWORK_STATS_MANAGER.key,
                        updatedAtMs = now
                    )

                    if (dayOffset <= 7) {
                        records.add(
                            UsageRecordEntity(
                                uid = uid,
                                packageName = pkgName,
                                networkType = networkType.key,
                                rxBytes = rx,
                                txBytes = tx,
                                startTime = startMs,
                                endTime = endMs,
                                foregroundBytes = fg,
                                backgroundBytes = bg,
                                source = DataSource.NETWORK_STATS_MANAGER.key
                            )
                        )
                    }
                }

                // 2) Device total check (do NOT add blindly to per-UID; only record difference if system bucket hides overhead)
                try {
                    val deviceBucket = nsm.querySummaryForDevice(legacyType, null, startMs, endMs)
                    val sysRx = deviceBucket.rxBytes.coerceAtLeast(0L)
                    val sysTx = deviceBucket.txBytes.coerceAtLeast(0L)
                    val diffRx = (sysRx - deviceRx).coerceAtLeast(0L)
                    val diffTx = (sysTx - deviceTx).coerceAtLeast(0L)
                    if (diffRx + diffTx > 0L) {
                        val dailyKey = "$dayKey|android.system_other|${networkType.key}"
                        dailyMap[dailyKey] = UsageDailyEntity(
                            dayKey = dayKey,
                            packageName = "android.system_other",
                            networkType = networkType.key,
                            uid = 0,
                            dayStartMs = startMs,
                            rxBytes = diffRx,
                            txBytes = diffTx,
                            foregroundBytes = 0L,
                            backgroundBytes = diffRx + diffTx,
                            source = DataSource.NETWORK_STATS_MANAGER.key,
                            updatedAtMs = now
                        )
                        deviceRx += diffRx
                        deviceTx += diffTx
                    }
                } catch (_: Throwable) {
                }

                if (deviceRx + deviceTx > 0L) {
                    val mKey = "$monthKey|${networkType.key}"
                    val existingM = monthlyMap[mKey]
                    monthlyMap[mKey] = UsageMonthlyEntity(
                        monthKey = monthKey,
                        networkType = networkType.key,
                        rxBytes = (existingM?.rxBytes ?: 0L) + deviceRx,
                        txBytes = (existingM?.txBytes ?: 0L) + deviceTx,
                        foregroundBytes = (existingM?.foregroundBytes ?: 0L) + perUidFg.values.sum(),
                        backgroundBytes = (existingM?.backgroundBytes ?: 0L) + perUidBg.values.sum(),
                        source = DataSource.NETWORK_STATS_MANAGER.key,
                        updatedAtMs = now
                    )
                }
            }
        }

        return CollectedUsageBatch(
            permissionGranted = true,
            records = records,
            dailyTotals = dailyMap.values.toList(),
            monthlyTotals = monthlyMap.values.toList()
        )
    }

    /**
     * Collects genuine 1-hour device usage buckets for today (00:00 -> current hour)
     * strictly from NetworkStatsManager without estimation.
     */
    fun collectHourlyToday(): List<com.example.domain.model.UsagePoint> {
        if (!permissionManager.hasUsageAccess()) return emptyList()
        val nsm = networkStatsManager ?: return emptyList()
        val now = System.currentTimeMillis()
        val dayStart = CycleCalculator.startOfTodayMs(now)
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val currentHour = cal.get(java.util.Calendar.HOUR_OF_DAY)

        val result = mutableListOf<com.example.domain.model.UsagePoint>()
        for (h in 0..currentHour) {
            val hStart = dayStart + h * 3_600_000L
            val hEnd = minOf(hStart + 3_600_000L - 1L, now)
            if (hEnd <= hStart) continue

            var wifiRx = 0L
            var wifiTx = 0L
            var mobRx = 0L
            var mobTx = 0L
            @Suppress("DEPRECATION")
            try {
                val wb = nsm.querySummaryForDevice(ConnectivityManager.TYPE_WIFI, null, hStart, hEnd)
                wifiRx = wb.rxBytes.coerceAtLeast(0L)
                wifiTx = wb.txBytes.coerceAtLeast(0L)
            } catch (_: Throwable) {}
            @Suppress("DEPRECATION")
            try {
                val mb = nsm.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, hStart, hEnd)
                mobRx = mb.rxBytes.coerceAtLeast(0L)
                mobTx = mb.txBytes.coerceAtLeast(0L)
            } catch (_: Throwable) {}

            result.add(
                com.example.domain.model.UsagePoint(
                    label = "%02d".format(h),
                    timestampMs = hStart,
                    wifiBytes = wifiRx + wifiTx,
                    mobileBytes = mobRx + mobTx,
                    rxBytes = wifiRx + mobRx,
                    txBytes = wifiTx + mobTx,
                    hasData = (wifiRx + wifiTx + mobRx + mobTx) > 0L
                )
            )
        }
        return result
    }

    fun currentTransportType(): NetworkType {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return NetworkType.NONE
            val caps = cm.getNetworkCapabilities(network) ?: return NetworkType.NONE
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.MOBILE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
                else -> NetworkType.NONE
            }
        } catch (_: Throwable) {
            NetworkType.NONE
        }
    }
}
