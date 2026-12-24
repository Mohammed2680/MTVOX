package com.example.feature.tools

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.ByteFormatter
import com.example.core.common.tr
import com.example.data.network.NetworkDiagnosticsClient
import com.example.ui.MtvoxViewModel
import com.example.ui.components.MtvoxCard
import com.example.ui.components.SpeedGaugeCanvas
import com.example.ui.components.TelemetryNumber
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkToolsScreen(
    viewModel: MtvoxViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val progress by viewModel.speedTestProgress.collectAsStateWithLifecycle()
    val pingResult by viewModel.pingResult.collectAsStateWithLifecycle()
    val testingPing by viewModel.isTestingPing.collectAsStateWithLifecycle()
    val reachability by viewModel.reachabilityResult.collectAsStateWithLifecycle()
    val checkingReach by viewModel.isCheckingReachability.collectAsStateWithLifecycle()
    val history by viewModel.speedTestHistory.collectAsStateWithLifecycle()
    val events by viewModel.recentEvents.collectAsStateWithLifecycle()
    val netStatus by viewModel.networkStatus.collectAsStateWithLifecycle()

    var showDataWarning by remember { mutableStateOf(false) }
    var hostInput by remember { mutableStateOf("1.1.1.1") }

    val isTestingSpeed = progress?.phase == "PING" || progress?.phase == "DOWNLOAD" || progress?.phase == "UPLOAD"
    val fmt = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }
    val haptics = LocalHapticFeedback.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("أدوات تشخيص الشبكة", "Network Tools")) },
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
            // Current Connection Summary
            item {
                MtvoxCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                if (netStatus.isConnected) Icons.Rounded.NetworkCheck else Icons.Rounded.WifiOff,
                                null,
                                tint = if (netStatus.isConnected) MtvoxThemeTokens.colors.mobile else MtvoxThemeTokens.colors.danger
                            )
                            Column {
                                Text(
                                    text = if (netStatus.isConnected) "${netStatus.activeNetwork.key} • ${tr("متصل", "Connected")}" else tr("غير متصل بالإنترنت", "Offline"),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = tr(
                                        "محدودة: ${if (netStatus.isMetered) "نعم" else "لا"} • مُحقّقة: ${if (netStatus.isValidated) "نعم" else "لا"}",
                                        "Metered: ${if (netStatus.isMetered) "Yes" else "No"} • Validated: ${if (netStatus.isValidated) "Yes" else "No"}"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Speed Test Card
            item {
                MtvoxCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(tr("اختبار سرعة الإنترنت", "Bandwidth Speed Test"), style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        SpeedGaugeCanvas(
                            currentMbps = progress?.currentMbps ?: 0.0,
                            label = when (progress?.phase) {
                                "PING" -> tr("قياس Ping...", "Measuring Ping...")
                                "DOWNLOAD" -> tr("اختبار التحميل...", "Testing Download...")
                                "UPLOAD" -> tr("اختبار الرفع...", "Testing Upload...")
                                "DONE" -> tr("اكتمل الاختبار", "Completed")
                                "ERROR" -> tr("تعذر الاختبار", "Failed")
                                else -> tr("جاهز", "Ready")
                            }
                        )
                        if (progress?.phase == "ERROR" && !progress?.errorMessage.isNullOrBlank()) {
                            Text(
                                text = progress?.errorMessage.orEmpty(),
                                color = MtvoxThemeTokens.colors.danger,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            MiniSpeedStat(tr("التحميل", "Download"), ByteFormatter.formatMbps(progress?.downloadMbps ?: 0.0))
                            MiniSpeedStat(tr("الرفع", "Upload"), ByteFormatter.formatMbps(progress?.uploadMbps ?: 0.0))
                            MiniSpeedStat("Ping", "${String.format(Locale.US, "%.0f", progress?.pingMs ?: 0.0)} ms")
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { showDataWarning = true },
                            enabled = !isTestingSpeed,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("run_speed_test_button")
                        ) {
                            Icon(Icons.Rounded.Speed, null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isTestingSpeed) tr("جارٍ الاختبار...", "Testing...")
                                else tr("بدء اختبار السرعة (~${NetworkDiagnosticsClient.ESTIMATED_TEST_MB} MB)", "Start Speed Test (~${NetworkDiagnosticsClient.ESTIMATED_TEST_MB} MB)")
                            )
                        }
                    }
                }
            }

            // Ping & Reachability
            item {
                MtvoxCard {
                    Text(tr("اختبار Ping والاستقرار", "Ping & Latency Test"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text(tr("الخادم / IP", "Host / IP")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.runPingTest(hostInput.trim().ifBlank { "1.1.1.1" })
                            },
                            enabled = !testingPing,
                            modifier = Modifier.height(54.dp).testTag("run_ping_button")
                        ) {
                            Text(if (testingPing) "..." else "Ping")
                        }
                    }
                    pingResult?.let { res ->
                        Spacer(Modifier.height(10.dp))
                        if (res.reachable) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                MiniSpeedStat("Avg", "${String.format(Locale.US, "%.1f", res.avgPingMs)} ms")
                                MiniSpeedStat("Jitter", "${String.format(Locale.US, "%.1f", res.jitterMs)} ms")
                                MiniSpeedStat("Loss", "${res.packetLossPercent}%")
                            }
                        } else {
                            Text(res.error ?: tr("تعذر الوصول للخادم", "Host unreachable"), color = MtvoxThemeTokens.colors.danger, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.checkReachability()
                        },
                        enabled = !checkingReach,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("check_reachability_button")
                    ) {
                        Icon(Icons.Rounded.Public, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (checkingReach) tr("جارٍ الفحص...", "Checking...")
                            else tr("فحص الوصول إلى الإنترنت (HTTP 204)", "Check Internet Reachability (HTTP 204)")
                        )
                    }
                    reachability?.let { (ok, ms) ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (ok) {
                                tr("الخادم الخارجي متاح (${String.format(Locale.US, "%.0f", ms)} ms)", "External server reachable (${String.format(Locale.US, "%.0f", ms)} ms)")
                            } else {
                                tr("تعذر الوصول إلى الخادم الخارجي", "External server unreachable")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MtvoxThemeTokens.colors.mobile else MtvoxThemeTokens.colors.danger
                        )
                    }
                }
            }

            // Speed History Comparison Chart
            if (history.any { it.success }) {
                item {
                    val successful = history.filter { it.success }.take(8).reversed()
                    val maxMbps = successful.maxOfOrNull { maxOf(it.downloadMbps, it.uploadMbps) }?.coerceAtLeast(1.0) ?: 1.0
                    MtvoxCard {
                        Text(tr("مقارنة نتائج السرعة", "Speed Test Comparison"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        val dlColor = MtvoxThemeTokens.colors.mobile
                        val ulColor = MtvoxThemeTokens.colors.wifi
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier.fillMaxWidth().height(110.dp)
                        ) {
                            val slotW = size.width / successful.size.coerceAtLeast(1)
                            val barW = (slotW * 0.3f).coerceIn(8f, 24f)
                            successful.forEachIndexed { idx, s ->
                                val xBase = idx * slotW + slotW / 2f
                                val dlH = ((s.downloadMbps / maxMbps) * (size.height - 8f)).toFloat().coerceAtLeast(4f)
                                val ulH = ((s.uploadMbps / maxMbps) * (size.height - 8f)).toFloat().coerceAtLeast(4f)
                                drawRoundRect(
                                    color = dlColor,
                                    topLeft = androidx.compose.ui.geometry.Offset(xBase - barW - 2f, size.height - dlH),
                                    size = androidx.compose.ui.geometry.Size(barW, dlH),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
                                )
                                drawRoundRect(
                                    color = ulColor,
                                    topLeft = androidx.compose.ui.geometry.Offset(xBase + 2f, size.height - ulH),
                                    size = androidx.compose.ui.geometry.Size(barW, ulH),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            Text("■ ${tr("تحميل", "Download")}  ", color = dlColor, style = MaterialTheme.typography.labelSmall)
                            Text("■ ${tr("رفع", "Upload")}", color = ulColor, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // History
            item {
                Text(tr("سجل الاختبارات السابقة", "Test History"), style = MaterialTheme.typography.titleMedium)
            }
            if (history.isEmpty()) {
                item {
                    MtvoxCard {
                        Text(tr("لا توجد اختبارات محفوظة بعد.", "No saved speed tests yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(history, key = { it.id }) { item ->
                    MtvoxCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(
                                    "${item.networkType} • ${fmt.format(Date(item.testedAtMs))}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    "${tr("استهلك", "Consumed")}: ${ByteFormatter.format(item.bytesConsumed, 1)} • ${item.serverHost}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (item.success) {
                                Column(horizontalAlignment = Alignment.End) {
                                    TelemetryNumber("↓ ${String.format(Locale.US, "%.1f", item.downloadMbps)} Mbps", fontSize = 13, color = MtvoxThemeTokens.colors.mobile)
                                    Text("↑ ${String.format(Locale.US, "%.1f", item.uploadMbps)} • ${item.pingMs.toInt()}ms", style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                Text(tr("فشل", "Failed"), color = MtvoxThemeTokens.colors.danger, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // Network events & transitions log
            if (events.isNotEmpty()) {
                item {
                    Text(tr("أحداث وتغيرات الشبكة", "Network Events & Outages"), style = MaterialTheme.typography.titleMedium)
                }
                items(events.take(10), key = { "ev_${it.id}" }) { ev ->
                    MtvoxCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ev.eventType.replace("_", " "), style = MaterialTheme.typography.labelLarge)
                                Text(ev.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(fmt.format(Date(ev.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }
    }

    if (showDataWarning) {
        AlertDialog(
            onDismissRequest = { showDataWarning = false },
            icon = { Icon(Icons.Rounded.DataUsage, null, tint = MtvoxThemeTokens.colors.warning) },
            title = { Text(tr("تنبيه استهلاك البيانات", "Data Usage Notice")) },
            text = {
                Text(
                    tr(
                        "سيستهلك اختبار السرعة الخفيف حوالي ${NetworkDiagnosticsClient.ESTIMATED_TEST_MB} MB من باقتك الحالية (${netStatus.activeNetwork.key}) للاتصال بخادم Cloudflare وقياس سرعة التحميل والرفع الفعلية.",
                        "This lightweight speed test will consume roughly ${NetworkDiagnosticsClient.ESTIMATED_TEST_MB} MB on your active ${netStatus.activeNetwork.key} connection to measure real download/upload throughput."
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showDataWarning = false
                    viewModel.runSpeedTest()
                }) { Text(tr("تشغيل الاختبار", "Run Test")) }
            },
            dismissButton = {
                TextButton(onClick = { showDataWarning = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun MiniSpeedStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
    }
}
