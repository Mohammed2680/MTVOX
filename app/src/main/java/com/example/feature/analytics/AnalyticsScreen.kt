package com.example.feature.analytics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.ByteFormatter
import com.example.core.common.TimeFormatter
import com.example.core.common.tr
import com.example.domain.model.NetworkType
import com.example.ui.MtvoxViewModel
import com.example.ui.components.AppIconImage
import com.example.ui.components.MtvoxCard
import com.example.ui.components.TelemetryNumber
import com.example.ui.components.UsageStackedBarChart
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    viewModel: MtvoxViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val dash by viewModel.dashboardState.collectAsStateWithLifecycle()
    val apps by viewModel.appSummaries.collectAsStateWithLifecycle()
    val plans by viewModel.dataPlans.collectAsStateWithLifecycle()
    val sessions by viewModel.networkSessions.collectAsStateWithLifecycle()
    val hourly by viewModel.hourlyToday.collectAsStateWithLifecycle()
    val peakHour by viewModel.peakHourToday.collectAsStateWithLifecycle()

    var reportFilter by remember { mutableStateOf(NetworkType.ALL) }

    val topApps = remember(apps, reportFilter) {
        apps.filter {
            when (reportFilter) {
                NetworkType.WIFI -> it.wifiTotalBytes > 0L
                NetworkType.MOBILE -> it.mobileTotalBytes > 0L
                else -> it.totalBytes > 0L
            }
        }.sortedByDescending {
            when (reportFilter) {
                NetworkType.WIFI -> it.wifiTotalBytes
                NetworkType.MOBILE -> it.mobileTotalBytes
                else -> it.totalBytes
            }
        }.take(10)
    }
    val totalFg = remember(apps) { apps.sumOf { it.foregroundBytes } }
    val totalBg = remember(apps) { apps.sumOf { it.backgroundBytes } }
    val exceeded = remember(plans) { plans.filter { it.isExceeded } }

    val periodLabel = tr("آخر 30 يوماً", "Last 30 Days")
    val shareTitle = tr("مشاركة تقرير NetShield", "Share NetShield Report")
    val msgPdfReady = tr("جارٍ تجهيز تقرير PDF للمشاركة...", "Preparing PDF report to share...")
    val msgCsvReady = tr("جارٍ تجهيز ملف CSV للمشاركة...", "Preparing CSV report to share...")
    val msgExportFailed = tr("تعذّر تصدير التقرير أو مشاركته.", "Unable to export or share report.")
    val haptics = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(tr("التحليلات والتقارير", "Analytics & Reports")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("رجوع", "Back"))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Export Actions
            item {
                MtvoxCard {
                    Text(tr("تصدير التقرير التفصيلي", "Export Detailed Report"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        tr("يعتمد التقرير على البيانات المحفوظة فعلياً على جهازك فقط.", "Generated strictly from real records saved locally on your device."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch { snackbarHostState.showSnackbar(msgPdfReady, duration = SnackbarDuration.Short) }
                                viewModel.exportAndSharePdf(
                                    periodLabel = periodLabel,
                                    chooserTitle = shareTitle,
                                    onError = {
                                        scope.launch { snackbarHostState.showSnackbar(msgExportFailed, duration = SnackbarDuration.Long) }
                                    }
                                )
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_pdf_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PDF")
                        }
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch { snackbarHostState.showSnackbar(msgCsvReady, duration = SnackbarDuration.Short) }
                                viewModel.exportAndShareCsv(
                                    periodLabel = periodLabel,
                                    chooserTitle = shareTitle,
                                    onError = {
                                        scope.launch { snackbarHostState.showSnackbar(msgExportFailed, duration = SnackbarDuration.Long) }
                                    }
                                )
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_csv_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.TableChart, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("CSV")
                        }
                    }
                }
            }

            // Network & FG/BG Split
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MtvoxCard(modifier = Modifier.weight(1f)) {
                        Text("Wi-Fi", style = MaterialTheme.typography.labelMedium, color = MtvoxThemeTokens.colors.wifi)
                        TelemetryNumber(if (dash.hasRealData) ByteFormatter.format(dash.monthWifiBytes, 1) else "—", fontSize = 19)
                    }
                    MtvoxCard(modifier = Modifier.weight(1f)) {
                        Text(tr("البيانات", "Mobile"), style = MaterialTheme.typography.labelMedium, color = MtvoxThemeTokens.colors.mobile)
                        TelemetryNumber(if (dash.hasRealData) ByteFormatter.format(dash.monthMobileBytes, 1) else "—", fontSize = 19)
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MtvoxCard(modifier = Modifier.weight(1f)) {
                        Text(tr("المقدمة", "Foreground"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TelemetryNumber(if (dash.hasRealData) ByteFormatter.format(totalFg, 1) else "—", fontSize = 19)
                    }
                    MtvoxCard(modifier = Modifier.weight(1f)) {
                        Text(tr("الخلفية", "Background"), style = MaterialTheme.typography.labelMedium, color = MtvoxThemeTokens.colors.upload)
                        TelemetryNumber(if (dash.hasRealData) ByteFormatter.format(totalBg, 1) else "—", fontSize = 19)
                    }
                }
            }

            // Trend chart with network report filter
            item {
                MtvoxCard {
                    Text(tr("نمط الاستهلاك", "Consumption Trend"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            NetworkType.ALL to tr("الكل", "All"),
                            NetworkType.WIFI to "Wi-Fi",
                            NetworkType.MOBILE to tr("البيانات", "Mobile")
                        ).forEach { (type, lbl) ->
                            FilterChip(
                                selected = reportFilter == type,
                                onClick = { reportFilter = type },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    UsageStackedBarChart(points = dash.chartPoints, filter = reportFilter)
                }
            }

            // Real Peak Hours card (sourced strictly from NetworkStatsManager hourly buckets)
            item {
                MtvoxCard {
                    val hourlyDisplay = remember(hourly) {
                        hourly.map { pt ->
                            val hr = pt.label.toIntOrNull()
                            if (hr != null) pt.copy(label = TimeFormatter.formatHourShort(hr)) else pt
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("أوقات الذروة اليوم", "Today's Peak Hours"), style = MaterialTheme.typography.titleMedium)
                        peakHour?.let { hr ->
                            val peakFormatted = TimeFormatter.formatHourMinute(hr, 0)
                            Surface(color = MtvoxThemeTokens.colors.successContainer, shape = RoundedCornerShape(99.dp)) {
                                Text(
                                    text = tr("الذروة: $peakFormatted", "Peak: $peakFormatted"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MtvoxThemeTokens.colors.onSuccessContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    UsageStackedBarChart(points = hourlyDisplay, filter = reportFilter)
                }
            }

            if (sessions.isNotEmpty()) {
                item {
                    MtvoxCard {
                        Text(tr("آخر جلسات الاتصال (${sessions.size})", "Recent Sessions (${sessions.size})"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        sessions.take(5).forEach { s ->
                            val status = if (s.endedAtMs == null) tr("نشطة", "Active") else tr("انتهت", "Ended")
                            Text(
                                "• ${s.networkType} (${if (s.isMetered) tr("محدودة", "Metered") else tr("غير محدودة", "Unmetered")}) • ${TimeFormatter.formatDateTime(s.startedAtMs)} — $status",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (exceeded.isNotEmpty()) {
                item {
                    MtvoxCard(containerColor = MtvoxThemeTokens.colors.dangerContainer) {
                        Text(
                            tr("الباقات المتجاوزة (${exceeded.size})", "Exceeded Plans (${exceeded.size})"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MtvoxThemeTokens.colors.onDangerContainer
                        )
                        exceeded.forEach { p ->
                            Text(
                                "• ${p.name}: ${ByteFormatter.format(p.effectiveUsedBytes, 1)} / ${ByteFormatter.format(p.quotaBytes, 1)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MtvoxThemeTokens.colors.onDangerContainer
                            )
                        }
                    }
                }
            }

            // Top apps list
            item {
                Text(tr("أعلى التطبيقات استهلاكاً", "Top Consuming Apps"), style = MaterialTheme.typography.titleMedium)
            }
            if (topApps.isEmpty()) {
                item {
                    MtvoxCard {
                        Text(
                            tr("لا توجد بيانات استهلاك كافية لعرض الترتيب.", "Not enough usage data yet to rank applications."),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(topApps, key = { it.packageName }) { app ->
                    MtvoxCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(
                                packageName = app.packageName,
                                appName = app.appName.ifBlank { app.packageName },
                                appsProvider = viewModel.appsProvider,
                                size = 40.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName.ifBlank { app.packageName },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Wi-Fi ${ByteFormatter.format(app.wifiTotalBytes, 1)} • ${tr("البيانات", "Mobile")} ${ByteFormatter.format(app.mobileTotalBytes, 1)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TelemetryNumber(ByteFormatter.format(app.totalBytes, 1), fontSize = 14)
                        }
                    }
                }
            }
        }
    }
}
