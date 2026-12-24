package com.example.data.repository

import com.example.core.common.CycleCalculator
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.AppSettingEntity
import com.example.core.database.entity.DataPlanEntity
import com.example.domain.model.NetworkType
import com.example.domain.model.PlanCycle
import com.example.domain.model.PlanProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class DataPlanRepository(private val db: MtvoxDatabase) {

    fun observePlansWithProgress(): Flow<List<PlanProgress>> {
        val yearAgo = CycleCalculator.startOfDaysAgoMs(365)
        return combine(
            db.dataPlanDao().observeAll(),
            db.usageDao().observeDailySince(yearAgo),
            db.appSettingDao().observeAll()
        ) { plans, dailyRows, settings ->
            val now = System.currentTimeMillis()
            val settingsMap = settings.associateBy({ it.key }, { it.value })
            plans.map { plan ->
                val cycle = PlanCycle.fromKey(plan.cycle)
                val netType = NetworkType.fromKey(plan.networkType)
                val window = CycleCalculator.currentWindow(
                    cycle = cycle,
                    planStartMs = plan.startDateMs,
                    planEndMs = plan.endDateMs,
                    resetDayOfMonth = plan.resetDayOfMonth,
                    nowMs = now
                )
                val used = dailyRows
                    .asSequence()
                    .filter { row ->
                        row.dayStartMs >= window.startMs &&
                            row.dayStartMs < window.endMs &&
                            (netType == NetworkType.ALL || row.networkType == netType.key)
                    }
                    .sumOf { it.rxBytes + it.txBytes }

                val offsetCycleMs = settingsMap[offsetCycleKey(plan.id)]?.toLongOrNull()
                // Only apply manual offset within the same cycle where the user pressed Reset.
                val effectiveOffset = if (
                    plan.manualOffsetBytes > 0L &&
                    (offsetCycleMs == null || offsetCycleMs == window.startMs) &&
                    plan.manualOffsetBytes <= used
                ) {
                    plan.manualOffsetBytes
                } else {
                    0L
                }

                PlanProgress(
                    id = plan.id,
                    name = plan.name,
                    networkType = netType,
                    cycle = cycle,
                    quotaBytes = plan.quotaBytes,
                    usedBytes = used,
                    cycleStartMs = window.startMs,
                    cycleEndMs = window.endMs,
                    resetDayOfMonth = plan.resetDayOfMonth,
                    isPaused = plan.isPaused,
                    alert50 = plan.alert50Enabled,
                    alert80 = plan.alert80Enabled,
                    alert90 = plan.alert90Enabled,
                    alert100 = plan.alert100Enabled,
                    customThresholdsCsv = plan.customThresholdsCsv,
                    manualOffsetBytes = effectiveOffset
                )
            }
        }
    }

    suspend fun getPlansProgressSnapshot(): List<PlanProgress> = observePlansWithProgress().first()

    suspend fun savePlan(entity: DataPlanEntity): Long = withContext(Dispatchers.IO) {
        if (entity.id == 0L) db.dataPlanDao().insert(entity)
        else {
            db.dataPlanDao().update(entity)
            entity.id
        }
    }

    suspend fun togglePause(planId: Long, paused: Boolean) = withContext(Dispatchers.IO) {
        val current = db.dataPlanDao().getById(planId) ?: return@withContext
        db.dataPlanDao().update(current.copy(isPaused = paused))
    }

    suspend fun resetPlanUsage(planProgress: PlanProgress) = withContext(Dispatchers.IO) {
        val current = db.dataPlanDao().getById(planProgress.id) ?: return@withContext
        db.appSettingDao().put(
            AppSettingEntity(
                key = offsetCycleKey(planProgress.id),
                value = planProgress.cycleStartMs.toString(),
                updatedAtMs = System.currentTimeMillis()
            )
        )
        db.dataPlanDao().update(current.copy(manualOffsetBytes = planProgress.usedBytes))
    }

    suspend fun deletePlan(planId: Long) = withContext(Dispatchers.IO) {
        db.dataPlanDao().deleteById(planId)
    }

    private fun offsetCycleKey(planId: Long): String = "plan_offset_cycle_$planId"
}
