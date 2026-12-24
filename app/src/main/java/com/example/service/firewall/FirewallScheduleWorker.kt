package com.example.service.firewall

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.common.CycleCalculator
import com.example.core.database.MtvoxDatabase
import com.example.core.preferences.MtvoxPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Battery-friendly, Play Policy compliant backup worker (zero SCHEDULE_EXACT_ALARM)
 * that reloads the local firewall tunnel at the next scheduled rule boundary.
 */
class FirewallScheduleWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            if (MtvoxVpnService.isRunning.value) {
                MtvoxVpnService.reload(applicationContext)
            }
            scheduleNext(applicationContext)
            Result.success()
        } catch (_: Throwable) {
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "mtvox_firewall_schedule_boundary"

        suspend fun scheduleNext(context: Context) = withContext(Dispatchers.IO) {
            val firewallEnabled = try {
                MtvoxPreferences(context).preferencesFlow.first().firewallEnabled
            } catch (_: Throwable) {
                false
            }
            if (!firewallEnabled) {
                cancel(context)
                return@withContext
            }

            val rules = MtvoxDatabase.getInstance(context).firewallRuleDao().getAll()
            val windows = rules
                .filter { it.scheduleEnabled }
                .map { it.scheduleStartMinutes to it.scheduleEndMinutes }
            val minutesUntil = CycleCalculator.minutesUntilNextScheduleTransition(
                nowMinutesOfDay = FirewallPolicyResolver.currentMinutesOfDay(),
                windows = windows
            )
            try {
                val wm = WorkManager.getInstance(context)
                if (minutesUntil == null) {
                    wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                } else {
                    val request = OneTimeWorkRequestBuilder<FirewallScheduleWorker>()
                        .setInitialDelay(minutesUntil.toLong().coerceAtLeast(1L), TimeUnit.MINUTES)
                        .build()
                    wm.enqueueUniqueWork(
                        UNIQUE_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        request
                    )
                }
            } catch (_: IllegalStateException) {
                // WorkManager not initialized in isolated unit test host
            }
        }

        fun cancel(context: Context) {
            try {
                WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
            } catch (_: IllegalStateException) {
            }
        }
    }
}
