package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.ReportExporter
import com.example.domain.model.AnalyticsReportBundle
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.DataSource
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class ReportExporterRobolectricTest {

    @Test
    fun exportCsv_sanitizesFormulaInjectionAndWritesRealTotals() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = AnalyticsReportBundle(
            periodLabel = "Last 30 Days",
            generatedAtMs = 1_700_000_000_000L,
            hasRealData = true,
            totalWifiBytes = 1024L,
            totalMobileBytes = 2048L,
            totalForegroundBytes = 1500L,
            totalBackgroundBytes = 1572L,
            peakHour = null,
            dailySeries = emptyList(),
            topApps = listOf(
                AppUsageSummary(
                    packageName = "com.test.app",
                    appName = "=CMD('calc')",
                    uid = 10234,
                    wifiRxBytes = 512L,
                    wifiTxBytes = 512L,
                    mobileRxBytes = 1024L,
                    mobileTxBytes = 1024L,
                    source = DataSource.NETWORK_STATS_MANAGER
                )
            ),
            exceededPlans = emptyList()
        )
        val csvFile = ReportExporter.exportCsv(ctx, bundle)
        assertTrue(csvFile.exists())
        val content = csvFile.readText(Charsets.UTF_8)
        assertTrue(content.contains("Total Wi-Fi (Bytes),1024"))
        assertTrue(content.contains("Total Mobile (Bytes),2048"))
        // Leading '=' must be neutralized with single quote
        assertTrue(content.contains("'=CMD('calc')"))
        csvFile.delete()
    }
}
