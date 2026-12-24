package com.example.domain.usecase

import android.content.Context
import com.example.R
import com.example.core.common.ByteFormatter
import com.example.core.common.CycleCalculator
import com.example.core.common.trStatic
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.PlanAlertEntity
import com.example.core.preferences.MtvoxPreferences
import com.example.data.repository.DataPlanRepository
import com.example.domain.model.AlertType
import com.example.domain.model.AppLanguage
import com.example.domain.model.NetworkType
import com.example.service.monitoring.AlertNotifier
import kotlinx.coroutines.flow.first

/**
 * Evaluates smart quota (50/80/90/100% + custom CSV), daily limit, anomaly spike, and
 * network-transition alerts with strict cycle-scoped deduplication in Room.
 */
class EvaluateSmartAlertsUseCase(
    private val context: Context,
    private val db: MtvoxDatabase,
    private val prefs: MtvoxPreferences,
    private val planRepository: DataPlanRepository
) {
    suspend fun evaluateAll() {
        val userPrefs = prefs.preferencesFlow.first()
        val plans = planRepository.getPlansProgressSnapshot()

        for (plan in plans) {
            if (plan.isPaused || plan.quotaBytes <= 0L) continue
            val cycleKey = CycleCalculator.dayEpochKey(plan.cycleStartMs)
            val pct = plan.percentInt

            val checks = mutableListOf<Pair<Int, String>>()
            if (plan.alert50) checks.add(50 to AlertType.QUOTA_50.key)
            if (plan.alert80) checks.add(80 to AlertType.QUOTA_80.key)
            if (plan.alert90) checks.add(90 to AlertType.QUOTA_90.key)
            if (plan.alert100) checks.add(100 to AlertType.QUOTA_100.key)

            parseCustomThresholds(plan.customThresholdsCsv).forEach { customPct ->
                checks.add(customPct to "QUOTA_CUSTOM_$customPct")
            }

            for ((threshold, typeKey) in checks.distinctBy { it.second }) {
                if (pct >= threshold) {
                    emitOnce(
                        planId = plan.id,
                        cycleKey = cycleKey,
                        alertTypeKey = typeKey,
                        title = context.getString(R.string.alert_quota_title, plan.name, threshold),
                        message = context.getString(
                            R.string.alert_quota_body,
                            ByteFormatter.format(plan.effectiveUsedBytes),
                            ByteFormatter.format(plan.quotaBytes)
                        )
                    )
                }
            }
        }

        val todayStart = CycleCalculator.startOfTodayMs()
        val todayKey = CycleCalculator.dayEpochKey(todayStart)

        // Daily limit alert (end inclusive boundary excludes tomorrow's 00:00:00 row)
        if (userPrefs.dailyAlertLimitBytes > 0L) {
            val todayEnd = todayStart + 86_400_000L - 1L
            val todayTotal = db.usageDao().sumDailyBytes(todayStart, todayEnd, NetworkType.ALL.key)
            if (todayTotal >= userPrefs.dailyAlertLimitBytes) {
                emitOnce(
                    planId = null,
                    cycleKey = todayKey,
                    alertTypeKey = AlertType.DAILY_LIMIT_EXCEEDED.key,
                    title = context.getString(R.string.alert_daily_title),
                    message = context.getString(
                        R.string.alert_daily_body,
                        ByteFormatter.format(todayTotal),
                        ByteFormatter.format(userPrefs.dailyAlertLimitBytes)
                    )
                )
            }
        }

        // Per-app anomaly spike detection
        if (userPrefs.anomalyAlertsEnabled) {
            evaluateAppAnomalies(todayKey, todayStart, userPrefs.language)
        }
    }

    private suspend fun evaluateAppAnomalies(todayKey: String, todayStartMs: Long, language: AppLanguage) {
        val sinceMs = CycleCalculator.startOfDaysAgoMs(14, todayStartMs)
        val rows = db.usageDao().getDailySince(sinceMs)
        if (rows.isEmpty()) return

        val appsByPkg = db.installedAppDao().getAll().associateBy { it.packageName }
        rows.groupBy { it.packageName }.forEach { (pkg, pkgRows) ->
            if (pkg.startsWith("android.")) return@forEach
            val todayBytes = pkgRows.filter { it.dayKey == todayKey }.sumOf { it.rxBytes + it.txBytes }
            if (todayBytes < 50L * 1024L * 1024L) return@forEach

            val prevDays = pkgRows
                .filter { it.dayKey != todayKey }
                .groupBy { it.dayKey }
                .mapValues { (_, list) -> list.sumOf { it.rxBytes + it.txBytes } }
            val avgPrev = if (prevDays.isNotEmpty()) prevDays.values.average() else 0.0
            if (avgPrev >= 20L * 1024L * 1024L && todayBytes >= avgPrev * 2.5) {
                val appName = appsByPkg[pkg]?.appName ?: pkg
                emitOnce(
                    planId = null,
                    cycleKey = "$todayKey:$pkg",
                    alertTypeKey = AlertType.ANOMALY_SPIKE.key,
                    title = trStatic(language, "$appName • ارتفاع غير معتاد في الاستهلاك", "$appName • High Usage Spike"),
                    message = trStatic(
                        language,
                        "استهلك ${ByteFormatter.format(todayBytes, 1)} اليوم (المتوسط ${ByteFormatter.format(avgPrev.toLong(), 1)}/يوم).",
                        "${ByteFormatter.format(todayBytes, 1)} today (avg ${ByteFormatter.format(avgPrev.toLong(), 1)}/day)."
                    ),
                    packageName = pkg
                )
            }
        }
    }

    suspend fun emitNetworkTransitionAlert(previous: NetworkType, current: NetworkType) {
        val userPrefs = prefs.preferencesFlow.first()
        if (!userPrefs.networkAlertsEnabled) return
        val minuteBucket = System.currentTimeMillis() / 60_000L
        val lang = userPrefs.language

        if (previous == NetworkType.WIFI && current != NetworkType.WIFI) {
            emitOnce(
                planId = null,
                cycleKey = "net_wifi_lost_$minuteBucket",
                alertTypeKey = AlertType.WIFI_DISCONNECTED.key,
                title = trStatic(lang, "تم فصل Wi-Fi", "Wi-Fi Disconnected"),
                message = trStatic(lang, "تم التحويل إلى ${current.key}.", "Switched to ${current.key}."),
                channelId = AlertNotifier.CHANNEL_NETWORK
            )
        } else if (previous == NetworkType.NONE && current != NetworkType.NONE) {
            emitOnce(
                planId = null,
                cycleKey = "net_restored_$minuteBucket",
                alertTypeKey = AlertType.INTERNET_RESTORED.key,
                title = trStatic(lang, "عادت خدمة الإنترنت", "Internet Restored"),
                message = trStatic(lang, "الاتصال النشط: ${current.key}.", "Active connection: ${current.key}."),
                channelId = AlertNotifier.CHANNEL_NETWORK
            )
        }
    }

    private suspend fun emitOnce(
        planId: Long?,
        cycleKey: String,
        alertTypeKey: String,
        title: String,
        message: String,
        packageName: String? = null,
        channelId: String = AlertNotifier.CHANNEL_ALERTS
    ) {
        val exists = db.planAlertDao().countExisting(planId, cycleKey, alertTypeKey) > 0
        if (exists) return
        val insertedId = db.planAlertDao().insertIgnore(
            PlanAlertEntity(
                planId = planId,
                cycleKey = cycleKey,
                alertType = alertTypeKey,
                title = title,
                message = message,
                packageName = packageName
            )
        )
        if (insertedId > 0L) {
            AlertNotifier.showAlert(
                context = context,
                title = title,
                message = message,
                channelId = channelId
            )
        }
    }

    companion object {
        fun parseCustomThresholds(csv: String): List<Int> {
            return csv.split(",", ";", " ")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 1..200 }
                .distinct()
                .sorted()
        }
    }
}
