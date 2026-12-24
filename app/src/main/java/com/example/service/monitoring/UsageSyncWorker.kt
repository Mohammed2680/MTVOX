package com.example.service.monitoring

import android.content.Context
import androidx.work.*
import com.example.MtvoxApplication
import com.example.service.firewall.FirewallScheduleWorker
import java.util.concurrent.TimeUnit

class UsageSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val container = (applicationContext as MtvoxApplication).container
            container.usageRepository.syncUsage(daysBack = 14)
            container.alertEvaluator.evaluateAll()
            FirewallScheduleWorker.scheduleNext(applicationContext)
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "mtvox_periodic_usage_sync"

        fun computeDelayToNextSixOClockMs(nowMs: Long = System.currentTimeMillis()): Long {
            val cal = java.util.Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
                set(java.util.Calendar.MINUTE, 0)
                val hour = get(java.util.Calendar.HOUR_OF_DAY)
                when {
                    hour < 6 -> set(java.util.Calendar.HOUR_OF_DAY, 6)
                    hour < 18 -> set(java.util.Calendar.HOUR_OF_DAY, 18)
                    else -> {
                        add(java.util.Calendar.DAY_OF_YEAR, 1)
                        set(java.util.Calendar.HOUR_OF_DAY, 6)
                    }
                }
            }
            val diff = cal.timeInMillis - nowMs
            return if (diff < 60_000L) diff + TimeUnit.HOURS.toMillis(12) else diff
        }

        fun schedule(context: Context, intervalMinutes: Int = 720) {
            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val builder = PeriodicWorkRequestBuilder<UsageSyncWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(false)
                        .build()
                )
            if (safeMinutes == 720L) {
                builder.setInitialDelay(computeDelayToNextSixOClockMs(), TimeUnit.MILLISECONDS)
            }
            val request = builder.build()
            try {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            } catch (_: IllegalStateException) {
                // Gracefully ignored if WorkManager is not initialized in an isolated test host
            }
        }
    }
}
