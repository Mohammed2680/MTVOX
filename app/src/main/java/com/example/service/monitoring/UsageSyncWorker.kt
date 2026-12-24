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

        fun schedule(context: Context, intervalMinutes: Int = 15) {
            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val request = PeriodicWorkRequestBuilder<UsageSyncWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(false)
                        .build()
                )
                .build()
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
