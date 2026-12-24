package com.example.core.common

import java.util.Locale
import kotlin.math.abs

object ByteFormatter {
    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0
    private const val TB = GB * 1024.0

    fun format(bytes: Long, decimals: Int = 2): String {
        val sign = if (bytes < 0) "-" else ""
        val value = abs(bytes).toDouble()
        return when {
            value >= TB -> String.format(Locale.US, "%s%.${decimals}f TB", sign, value / TB)
            value >= GB -> String.format(Locale.US, "%s%.${decimals}f GB", sign, value / GB)
            value >= MB -> String.format(Locale.US, "%s%.${decimals}f MB", sign, value / MB)
            value >= KB -> String.format(Locale.US, "%s%.1f KB", sign, value / KB)
            else -> "$sign${value.toLong()} B"
        }
    }

    fun formatCompact(bytes: Long): String {
        val value = abs(bytes).toDouble()
        return when {
            value >= GB -> String.format(Locale.US, "%.1fG", value / GB)
            value >= MB -> String.format(Locale.US, "%.0fM", value / MB)
            value >= KB -> String.format(Locale.US, "%.0fK", value / KB)
            else -> "${value.toLong()}B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        val v = bytesPerSec.coerceAtLeast(0L).toDouble()
        return when {
            v >= MB -> String.format(Locale.US, "%.2f MB/s", v / MB)
            v >= KB -> String.format(Locale.US, "%.1f KB/s", v / KB)
            else -> "${v.toLong()} B/s"
        }
    }

    fun formatMbps(mbps: Double): String = String.format(Locale.US, "%.2f Mbps", mbps.coerceAtLeast(0.0))

    fun gbToBytes(gb: Double): Long = (gb * GB).toLong().coerceAtLeast(0L)
    fun mbToBytes(mb: Double): Long = (mb * MB).toLong().coerceAtLeast(0L)
    fun bytesToGb(bytes: Long): Double = bytes.toDouble() / GB
}
