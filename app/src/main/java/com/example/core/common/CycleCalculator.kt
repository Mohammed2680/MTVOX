package com.example.core.common

import com.example.domain.model.PlanCycle
import java.util.Calendar
import java.util.TimeZone

data class CycleWindow(
    val startMs: Long,
    val endMs: Long
)

object CycleCalculator {

    fun currentWindow(
        cycle: PlanCycle,
        planStartMs: Long,
        planEndMs: Long,
        resetDayOfMonth: Int,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): CycleWindow {
        return when (cycle) {
            PlanCycle.DAILY -> {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowMs
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_MONTH, 1)
                CycleWindow(start, cal.timeInMillis)
            }

            PlanCycle.WEEKLY -> {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowMs
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val firstDay = cal.firstDayOfWeek
                while (cal.get(Calendar.DAY_OF_WEEK) != firstDay) {
                    cal.add(Calendar.DAY_OF_MONTH, -1)
                }
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_MONTH, 7)
                CycleWindow(start, cal.timeInMillis)
            }

            PlanCycle.MONTHLY -> {
                val safeResetDay = resetDayOfMonth.coerceIn(1, 31)
                val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
                val startCal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowMs
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    val maxThisMonth = getActualMaximum(Calendar.DAY_OF_MONTH)
                    set(Calendar.DAY_OF_MONTH, safeResetDay.coerceAtMost(maxThisMonth))
                }
                if (startCal.timeInMillis > nowCal.timeInMillis) {
                    startCal.add(Calendar.MONTH, -1)
                    val maxPrevMonth = startCal.getActualMaximum(Calendar.DAY_OF_MONTH)
                    startCal.set(Calendar.DAY_OF_MONTH, safeResetDay.coerceAtMost(maxPrevMonth))
                }
                val start = startCal.timeInMillis
                val endCal = (startCal.clone() as Calendar).apply {
                    add(Calendar.MONTH, 1)
                    val maxNextMonth = getActualMaximum(Calendar.DAY_OF_MONTH)
                    set(Calendar.DAY_OF_MONTH, safeResetDay.coerceAtMost(maxNextMonth))
                }
                CycleWindow(start, endCal.timeInMillis)
            }

            PlanCycle.CUSTOM -> {
                val safeEnd = if (planEndMs > planStartMs) planEndMs else planStartMs + 30L * 86_400_000L
                CycleWindow(planStartMs, safeEnd)
            }
        }
    }

    fun startOfTodayMs(nowMs: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun startOfDaysAgoMs(daysAgo: Int, nowMs: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -daysAgo)
        }.timeInMillis
    }

    fun startOfMonthMs(nowMs: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun dayEpochKey(timestampMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = timestampMs }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return "%04d-%02d-%02d".format(y, m, d)
    }

    fun monthEpochKey(timestampMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = timestampMs }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        return "%04d-%02d".format(y, m)
    }

    fun isWithinSchedule(
        nowMinutesOfDay: Int,
        startMinutes: Int,
        endMinutes: Int
    ): Boolean {
        val now = ((nowMinutesOfDay % 1440) + 1440) % 1440
        val start = ((startMinutes % 1440) + 1440) % 1440
        val end = ((endMinutes % 1440) + 1440) % 1440
        return if (start == end) {
            true
        } else if (start < end) {
            now in start until end
        } else {
            // Overnight window e.g. 22:00 -> 07:00
            now >= start || now < end
        }
    }

    /**
     * Returns minutes (1..1440) until the earliest upcoming start or end boundary
     * among the provided (startMinutes, endMinutes) schedule windows, or null if none.
     */
    fun minutesUntilNextScheduleTransition(
        nowMinutesOfDay: Int,
        windows: List<Pair<Int, Int>>
    ): Int? {
        if (windows.isEmpty()) return null
        val now = ((nowMinutesOfDay % 1440) + 1440) % 1440
        var minDelta = Int.MAX_VALUE
        for ((rawStart, rawEnd) in windows) {
            val start = ((rawStart % 1440) + 1440) % 1440
            val end = ((rawEnd % 1440) + 1440) % 1440
            if (start == end) continue // always-on window has no transition
            for (boundary in intArrayOf(start, end)) {
                val rawDelta = (boundary - now + 1440) % 1440
                val delta = if (rawDelta == 0) 1440 else rawDelta
                if (delta < minDelta) minDelta = delta
            }
        }
        return if (minDelta == Int.MAX_VALUE) null else minDelta
    }
}

