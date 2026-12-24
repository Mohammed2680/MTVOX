package com.example.core.common

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.domain.model.AnalyticsReportBundle
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private const val REPORTS_DIR = "reports"

    private fun ensureReportsDir(context: Context): File {
        val dir = File(context.cacheDir, REPORTS_DIR)
        if (!dir.exists()) dir.mkdirs()
        // Prune temporary reports older than 24 hours so cache does not grow unbounded
        val cutoff = System.currentTimeMillis() - 86_400_000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) {
                try { f.delete() } catch (_: Throwable) {}
            }
        }
        return dir
    }

    fun exportCsv(context: Context, bundle: AnalyticsReportBundle): File {
        val dir = ensureReportsDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(bundle.generatedAtMs))
        val file = File(dir, "netshield_report_$stamp.csv")
        val sb = StringBuilder()
        // UTF-8 BOM so Microsoft Excel displays Arabic app names properly
        sb.append('\uFEFF')
        sb.appendLine("NetShield Internet Usage Report")
        sb.appendLine("Period,${escapeCsv(bundle.periodLabel)}")
        sb.appendLine("Generated At,${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(bundle.generatedAtMs))}")
        sb.appendLine("Real Data Available,${bundle.hasRealData}")
        sb.appendLine("Total Wi-Fi (Bytes),${bundle.totalWifiBytes}")
        sb.appendLine("Total Mobile (Bytes),${bundle.totalMobileBytes}")
        sb.appendLine("Total Foreground (Bytes),${bundle.totalForegroundBytes}")
        sb.appendLine("Total Background (Bytes),${bundle.totalBackgroundBytes}")
        bundle.peakHour?.let { sb.appendLine("Peak Hour,${"%02d:00".format(it)}") }
        sb.appendLine()
        sb.appendLine("Top Applications")
        sb.appendLine("App Name,Package,UID,Wi-Fi Bytes,Mobile Bytes,Download Bytes,Upload Bytes,Foreground Bytes,Background Bytes,Total Bytes,Source")
        bundle.topApps.forEach { app ->
            sb.appendLine(
                listOf(
                    escapeCsv(app.appName),
                    escapeCsv(app.packageName),
                    app.uid.toString(),
                    app.wifiTotalBytes.toString(),
                    app.mobileTotalBytes.toString(),
                    app.totalRxBytes.toString(),
                    app.totalTxBytes.toString(),
                    app.foregroundBytes.toString(),
                    app.backgroundBytes.toString(),
                    app.totalBytes.toString(),
                    app.source.key
                ).joinToString(",")
            )
        }
        sb.appendLine()
        sb.appendLine("Series Breakdown")
        sb.appendLine("Label,Wi-Fi Bytes,Mobile Bytes,Total Bytes,Has Data")
        bundle.dailySeries.forEach { pt ->
            sb.appendLine("${escapeCsv(pt.label)},${pt.wifiBytes},${pt.mobileBytes},${pt.totalBytes},${pt.hasData}")
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun exportPdf(context: Context, bundle: AnalyticsReportBundle): File {
        val dir = ensureReportsDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(bundle.generatedAtMs))
        val file = File(dir, "netshield_report_$stamp.pdf")

        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val navy = Color.parseColor("#0A2457")
            val mint = Color.parseColor("#8FE8AE")
            val slate = Color.parseColor("#475569")
            val darkText = Color.parseColor("#0F172A")
            val lightBg = Color.parseColor("#F1F5F9")

            // Header Banner
            val headerPaint = Paint().apply { color = navy }
            canvas.drawRect(0f, 0f, 595f, 96f, headerPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("NetShield", 36f, 46f, titlePaint)

            val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mint
                textSize = 12f
            }
            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(bundle.generatedAtMs))
            canvas.drawText("Internet Usage Report  |  ${bundle.periodLabel}  |  $dateStr", 36f, 70f, subtitlePaint)

            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = navy
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = darkText
                textSize = 11f
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = slate
                textSize = 10f
            }
            val cardPaint = Paint().apply { color = lightBg }

            var y = 128f
            if (!bundle.hasRealData) {
                canvas.drawRoundRect(36f, y, 559f, y + 48f, 8f, 8f, cardPaint)
                canvas.drawText(
                    "Note: Usage Access permission was unavailable or no records exist for this period.",
                    48f, y + 28f, mutedPaint
                )
                y += 68f
            }

            // Summary KPI cards
            canvas.drawText("Summary", 36f, y, sectionPaint)
            y += 14f
            val kpis = listOf(
                "Total Usage" to ByteFormatter.format(bundle.totalWifiBytes + bundle.totalMobileBytes),
                "Wi-Fi" to ByteFormatter.format(bundle.totalWifiBytes),
                "Mobile Data" to ByteFormatter.format(bundle.totalMobileBytes),
                "Background" to ByteFormatter.format(bundle.totalBackgroundBytes)
            )
            val colW = (523f - 24f) / 4f
            kpis.forEachIndexed { idx, (label, value) ->
                val left = 36f + idx * (colW + 8f)
                canvas.drawRoundRect(left, y, left + colW, y + 60f, 8f, 8f, cardPaint)
                canvas.drawText(label, left + 10f, y + 22f, mutedPaint)
                canvas.drawText(
                    value,
                    left + 10f,
                    y + 44f,
                    Paint(bodyPaint).apply {
                        textSize = 13f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        color = navy
                    }
                )
            }
            y += 88f

            // Top apps table
            canvas.drawText("Top Applications", 36f, y, sectionPaint)
            y += 16f
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }
            canvas.drawText("Application", 36f, y, mutedPaint)
            canvas.drawText("Wi-Fi", 290f, y, mutedPaint)
            canvas.drawText("Mobile", 380f, y, mutedPaint)
            canvas.drawText("Total", 475f, y, mutedPaint)
            y += 6f
            canvas.drawLine(36f, y, 559f, y, linePaint)
            y += 16f

            if (bundle.topApps.isEmpty()) {
                canvas.drawText("No recorded application usage in this period.", 36f, y, mutedPaint)
            } else {
                bundle.topApps.take(16).forEach { app ->
                    if (y > 760f) return@forEach
                    val label = if (app.appName.length > 34) app.appName.take(31) + "..." else app.appName
                    canvas.drawText(label, 36f, y, bodyPaint)
                    canvas.drawText(ByteFormatter.format(app.wifiTotalBytes, 1), 290f, y, mutedPaint)
                    canvas.drawText(ByteFormatter.format(app.mobileTotalBytes, 1), 380f, y, mutedPaint)
                    canvas.drawText(ByteFormatter.format(app.totalBytes, 1), 475f, y, bodyPaint)
                    y += 20f
                }
            }

            // Footer
            val footerY = 812f
            canvas.drawLine(36f, footerY - 12f, 559f, footerY - 12f, linePaint)
            canvas.drawText(
                "NetShield Local-First Report • Data sourced strictly from device storage & Android system APIs.",
                36f,
                footerY,
                mutedPaint
            )

            doc.finishPage(page)
            FileOutputStream(file).use { out -> doc.writeTo(out) }
        } finally {
            doc.close()
        }
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun escapeCsv(value: String): String {
        val sanitized = if (
            value.startsWith("=") || value.startsWith("+") ||
            value.startsWith("-") || value.startsWith("@") ||
            value.startsWith("\t") || value.startsWith("\r")
        ) {
            "'$value"
        } else value
        return if (sanitized.contains(",") || sanitized.contains("\"") || sanitized.contains("\n") || sanitized.contains("\r")) {
            "\"${sanitized.replace("\"", "\"\"")}\""
        } else sanitized
    }
}
