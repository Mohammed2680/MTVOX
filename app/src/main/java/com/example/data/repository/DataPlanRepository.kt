package com.example.data.repository

import com.example.core.common.CycleCalculator
import com.example.core.database.MtvoxDatabase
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
            db.usageDao().observeDailySince(yearAgo)
        ) { plans, dailyRows ->
            val now = System.currentTimeMillis()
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
                    manualOffsetBytes = plan.manualOffsetBytes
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
        db.dataPlanDao().update(current.copy(manualOffsetBytes = planProgress.usedBytes))
    }

    suspend fun deletePlan(planId: Long) = withContext(Dispatchers.IO) {
        db.dataPlanDao().deleteById(planId)
    }
}
