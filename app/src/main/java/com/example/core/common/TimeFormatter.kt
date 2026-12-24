package com.example.core.common

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Display-only 12-hour Arabic time formatter.
 * Never alters how timestamps or schedules are stored internally.
 */
object TimeFormatter {
    private val arabicLocale: Locale = Locale.forLanguageTag("ar")

    /**
     * Formats an epoch timestamp to 12-hour time without seconds or leading hour zero.
     * Examples: 17:26:33 -> "5:26 م", 08:30:00 -> "8:30 ص".
     */
    fun formatTime(timestampMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        return formatHourMinute(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    /**
     * Formats a 24-hour (hour, minute) pair into 12-hour Arabic display format.
     * Examples: (17, 26) -> "5:26 م", (8, 30) -> "8:30 ص", (0, 5) -> "12:05 ص", (12, 0) -> "12:00 م".
     */
    fun formatHourMinute(hour24: Int, minute: Int = 0): String {
        val normalizedHour = ((hour24 % 24) + 24) % 24
        val normalizedMin = minute.coerceIn(0, 59)
        val hour12 = when (val h = normalizedHour % 12) {
            0 -> 12
            else -> h
        }
        val period = if (normalizedHour < 12) "ص" else "م"
        val minStr = normalizedMin.toString().padStart(2, '0')
        return "$hour12:$minStr $period"
    }

    /**
     * Compact 12-hour label for narrow chart axes (e.g. 17 -> "5 م", 8 -> "8 ص").
     */
    fun formatHourShort(hour24: Int): String {
        val normalizedHour = ((hour24 % 24) + 24) % 24
        val hour12 = when (val h = normalizedHour % 12) {
            0 -> 12
            else -> h
        }
        val period = if (normalizedHour < 12) "ص" else "م"
        return "$hour12 $period"
    }

    /**
     * Formats a start–end minute-of-day window (e.g. "10:00 م – 7:00 ص").
     */
    fun formatRange(startMinutes: Int, endMinutes: Int): String {
        val start = formatHourMinute(startMinutes / 60, startMinutes % 60)
        val end = formatHourMinute(endMinutes / 60, endMinutes % 60)
        return "$start – $end"
    }

    /**
     * Formats an epoch timestamp as Arabic day/month + 12-hour time (e.g. "24 ديسمبر 5:26 م").
     */
    fun formatDateTime(timestampMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = SimpleDateFormat("MMM", arabicLocale).format(Date(timestampMs))
        return "$day $month ${formatTime(timestampMs)}"
    }

    /**
     * Formats an epoch timestamp as numeric date + 12-hour Arabic time for exported reports.
     */
    fun formatReportDateTime(timestampMs: Long): String {
        val datePart = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))
        return "$datePart ${formatTime(timestampMs)}"
    }
}
