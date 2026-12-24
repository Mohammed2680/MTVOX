package com.example.feature.applications

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.ByteFormatter
import com.example.core.common.tr
import com.example.domain.model.*
import com.example.feature.firewall.ScheduleRuleDialog
import com.example.ui.MtvoxViewModel
import com.example.ui.components.*
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppUsageScreen(
    viewModel: MtvoxViewModel,
    onSelectApp: (String) -> Unit,
    onNavigateToPermissions: () -> Unit
) {
    val allApps by viewModel.appSummaries.collectAsStateWithLifecycle()
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val selectedDays by viewModel.selectedAppDays.collectAsStateWithLifecycle()
    val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var filterNet by remember { mutableStateOf(NetworkType.ALL) }
    var sortOption by remember { mutableStateOf(AppSortOption.TOTAL_DESC) }
    var showOnlyAnomalies by remember { mutableStateOf(false) }
    var showSystemApps by remember { mutableStateOf(true) }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

    val filteredApps = remember(allApps, query, filterNet, sortOption, showOnlyAnomalies, showSystemApps) {
        allApps
            .filter { app ->
                val matchesQuery = query.isBlank() ||
                    app.appName.contains(query, ignoreCase = true) ||
                    app.packageName.contains(query, ignoreCase = true)
                val matchesAnomaly = !showOnlyAnomalies || app.isAnomalous
                val matchesSystem = showSystemApps || !app.isSystemApp
                val matchesNet = when (filterNet) {
                    NetworkType.WIFI -> app.wifiTotalBytes > 0L || !perms.hasUsageAccess
                    NetworkType.MOBILE -> app.mobileTotalBytes > 0L || !perms.hasUsageAccess
                    else -> true
                }
                matchesQuery && matchesAnomaly && matchesSystem && matchesNet
            }
            .sortedWith(
                when (sortOption) {
                    AppSortOption.TOTAL_DESC -> compareByDescending<AppUsageSummary> { it.totalBytes }.thenBy { it.appName.lowercase() }
                    AppSortOption.DOWNLOAD_DESC -> compareByDescending<AppUsageSummary> { it.totalRxBytes }.thenBy { it.appName.lowercase() }
                    AppSortOption.UPLOAD_DESC -> compareByDescending<AppUsageSummary> { it.totalTxBytes }.thenBy { it.appName.lowercase() }
                    AppSortOption.WIFI_DESC -> compareByDescending<AppUsageSummary> { it.wifiTotalBytes }.thenBy { it.appName.lowercase() }
                    AppSortOption.MOBILE_DESC -> compareByDescending<AppUsageSummary> { it.mobileTotalBytes }.thenBy { it.appName.lowercase() }
                    AppSortOption.NAME_ASC -> compareBy<AppUsageSummary> { it.appName.lowercase() }
                }
            )
    }

    val maxBytes = filteredApps.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = tr("استهلاك التطبيقات", "App Data Usage"),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = buildString {
                val periodText = when (selectedDays) {
                    1 -> tr("آخر 24 ساعة", "Last 24h")
                    7 -> tr("آخر 7 أيام", "Last 7d")
                    else -> tr("آخر 30 يوماً", "Last 30d")
                }
                append(tr("${filteredApps.size} تطبيق • $periodText", "${filteredApps.size} apps • $periodText"))
                if (prefs.lastSyncTimestampMs > 0L) {
                    append(" • ${timeFmt.format(Date(prefs.lastSyncTimestampMs))}")
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(1 to tr("24 ساعة", "24h"), 7 to tr("7 أيام", "7d"), 30 to tr("30 يوماً", "30d")).forEach { (days, lbl) ->
                FilterChip(
                    selected = selectedDays == days,
                    onClick = { viewModel.selectAppDays(days) },
                    label = { Text(lbl) },
                    modifier = Modifier.testTag("apps_period_${days}d")
                )
            }
            FilterChip(
                selected = !showSystemApps,
                onClick = { showSystemApps = !showSystemApps },
                label = { Text(tr("تطبيقات المستخدم فقط", "User Apps Only")) }
            )
        }
        Spacer(Modifier.height(8.dp))

        if (!perms.hasUsageAccess) {
            PermissionBanner(
                title = tr("صلاحية إحصائيات التطبيقات غير مفعّلة", "App Stats Permission Off"),
                subtitle = tr("يتم عرض قائمة التطبيقات فقط حتى تمنح صلاحية Usage Access.", "Showing installed apps only until Usage Access is granted."),
                buttonLabel = tr("تفعيل", "Enable"),
                onAction = onNavigateToPermissions
            )
            Spacer(Modifier.height(10.dp))
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(tr("ابحث باسم التطبيق أو الحزمة...", "Search app name or package...")) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = tr("مسح", "Clear"))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apps_search_input")
        )
        Spacer(Modifier.height(8.dp))

        // Filter & sort chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filterNet == NetworkType.ALL,
                onClick = { filterNet = NetworkType.ALL },
                label = { Text(tr("الكل", "All")) }
            )
            FilterChip(
                selected = filterNet == NetworkType.WIFI,
                onClick = { filterNet = NetworkType.WIFI },
                label = { Text("Wi-Fi") }
            )
            FilterChip(
                selected = filterNet == NetworkType.MOBILE,
                onClick = { filterNet = NetworkType.MOBILE },
                label = { Text(tr("البيانات", "Mobile")) }
            )
            FilterChip(
                selected = showOnlyAnomalies,
                onClick = { showOnlyAnomalies = !showOnlyAnomalies },
                leadingIcon = { Icon(Icons.Rounded.WarningAmber, null, modifier = Modifier.size(16.dp)) },
                label = { Text(tr("مرتفع بشكل غير معتاد", "Spikes")) }
            )
            FilterChip(
                selected = sortOption == AppSortOption.MOBILE_DESC,
                onClick = {
                    sortOption = when (sortOption) {
                        AppSortOption.TOTAL_DESC -> AppSortOption.MOBILE_DESC
                        AppSortOption.MOBILE_DESC -> AppSortOption.WIFI_DESC
                        AppSortOption.WIFI_DESC -> AppSortOption.DOWNLOAD_DESC
                        AppSortOption.DOWNLOAD_DESC -> AppSortOption.UPLOAD_DESC
                        AppSortOption.UPLOAD_DESC -> AppSortOption.NAME_ASC
                        AppSortOption.NAME_ASC -> AppSortOption.TOTAL_DESC
                    }
                },
                leadingIcon = { Icon(Icons.Rounded.Sort, null, modifier = Modifier.size(16.dp)) },
                label = {
                    Text(
                        when (sortOption) {
                            AppSortOption.TOTAL_DESC -> tr("الأكثر استهلاكاً", "Sort: Total")
                            AppSortOption.DOWNLOAD_DESC -> tr("التحميل", "Sort: Download")
                            AppSortOption.UPLOAD_DESC -> tr("الرفع", "Sort: Upload")
                            AppSortOption.WIFI_DESC -> "Sort: Wi-Fi"
                            AppSortOption.MOBILE_DESC -> tr("البيانات", "Sort: Mobile")
                            AppSortOption.NAME_ASC -> tr("الاسم", "Sort: Name")
                        }
                    )
                }
            )
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (filteredApps.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("لا توجد تطبيقات مطابقة", "No matching applications"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { app ->
                    AppUsageRowCard(
                        app = app,
                        maxBytes = maxBytes,
                        hasPermission = perms.hasUsageAccess,
                        appsProvider = viewModel.appsProvider,
                        onClick = { onSelectApp(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppUsageRowCard(
    app: AppUsageSummary,
    maxBytes: Long,
    hasPermission: Boolean,
    appsProvider: com.example.data.network.InstalledAppsProvider,
    onClick: () -> Unit
) {
    MtvoxCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconImage(app.packageName, app.appName, appsProvider)
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (app.isAnomalous) {
                        Icon(Icons.Rounded.TrendingUp, contentDescription = "Anomaly", tint = MtvoxThemeTokens.colors.danger, modifier = Modifier.size(16.dp))
                    }
                    if (app.sharedUidCount > 1) {
                        Surface(color = MtvoxThemeTokens.colors.warningContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "UID×${app.sharedUidCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MtvoxThemeTokens.colors.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (hasPermission && app.totalBytes > 0L) (app.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.02f, 1f) else 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (app.firewallAction == FirewallAction.BLOCK) MtvoxThemeTokens.colors.danger else MtvoxThemeTokens.colors.wifi,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                TelemetryNumber(
                    text = if (hasPermission && app.statsAvailable) ByteFormatter.format(app.totalBytes, 1) else "—",
                    fontSize = 14
                )
                if (app.firewallAction != FirewallAction.ALLOW) {
                    Text(
                        text = when (app.firewallAction) {
                            FirewallAction.BLOCK -> tr("محظور", "Blocked")
                            FirewallAction.WIFI_ONLY -> "Wi-Fi"
                            FirewallAction.MOBILE_ONLY -> tr("بيانات", "Mobile")
                            FirewallAction.BLOCK_BACKGROUND -> tr("خلفية محظورة", "No BG")
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MtvoxThemeTokens.colors.danger
                    )
                } else {
                    Text(
                        text = "UID ${if (app.uid >= 0) app.uid else "?"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailsScreen(
    packageName: String,
    viewModel: MtvoxViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val apps by viewModel.appSummaries.collectAsStateWithLifecycle()
    val rules by viewModel.firewallRules.collectAsStateWithLifecycle()
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val selectedDays by viewModel.selectedAppDays.collectAsStateWithLifecycle()
    val dailyHistoryFlow = remember(packageName) { viewModel.observeAppDailyHistory(packageName) }
    val dailyHistory by dailyHistoryFlow.collectAsStateWithLifecycle(emptyList())
    val app = apps.firstOrNull { it.packageName == packageName }
    val existingRule = remember(rules, packageName) { rules.firstOrNull { it.packageName == packageName } }
    var showScheduleDialog by remember { mutableStateOf(false) }

    val haptics = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val msgRuleSaved = tr("تم تحديث قاعدة التطبيق", "App firewall rule updated")
    val msgScheduleSaved = tr("تم حفظ جدولة التطبيق", "App schedule saved")

    val points = remember(dailyHistory) {
        val grouped = dailyHistory.groupBy { it.dayKey }
        val fmt = SimpleDateFormat("d/M", Locale.US)
        grouped.entries.sortedBy { it.key }.map { (k, rows) ->
            UsagePoint(
                label = rows.firstOrNull()?.let { fmt.format(Date(it.dayStartMs)) } ?: k.takeLast(5),
                timestampMs = rows.firstOrNull()?.dayStartMs ?: 0L,
                wifiBytes = rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.rxBytes + it.txBytes },
                mobileBytes = rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.rxBytes + it.txBytes },
                hasData = true
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(app?.appName ?: packageName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("app_details_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("رجوع", "Back"))
                    }
                }
            )
        }
    ) { padding ->
        if (app == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(tr("التطبيق غير موجود", "Application not found"))
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                MtvoxCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AppIconImage(app.packageName, app.appName, viewModel.appsProvider, size = 56.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleLarge)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "UID: ${if (app.uid >= 0) app.uid else tr("غير متاح", "Unavailable")} • ${tr("المصدر", "Source")}: ${app.source.key}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    if (app.sharedUidCount > 1) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tr(
                                "ملاحظة: يشارك هذا التطبيق نفس UID مع ${app.sharedUidCount} حزم؛ إحصائيات Android مجمّعة على مستوى UID.",
                                "Note: This app shares its UID with ${app.sharedUidCount} packages; Android reports aggregated UID stats."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MtvoxThemeTokens.colors.warning
                        )
                    }
                }
            }

            // Metrics Grid
            item {
                MtvoxCard {
                    Text(
                        tr("ملخص الاستهلاك ($selectedDays يوماً)", "Usage Breakdown (${selectedDays}d)"),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    val show = perms.hasUsageAccess && app.statsAvailable
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        DetailMetric(tr("الإجمالي", "Total"), if (show) ByteFormatter.format(app.totalBytes) else "—", Modifier.weight(1f))
                        DetailMetric(tr("التحميل", "Download"), if (show) ByteFormatter.format(app.totalRxBytes) else "—", Modifier.weight(1f))
                        DetailMetric(tr("الرفع", "Upload"), if (show) ByteFormatter.format(app.totalTxBytes) else "—", Modifier.weight(1f))
                    }
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        DetailMetric("Wi-Fi", if (show) ByteFormatter.format(app.wifiTotalBytes) else "—", Modifier.weight(1f))
                        DetailMetric(tr("البيانات", "Mobile"), if (show) ByteFormatter.format(app.mobileTotalBytes) else "—", Modifier.weight(1f))
                        DetailMetric(tr("الخلفية", "Background"), if (show) ByteFormatter.format(app.backgroundBytes) else "—", Modifier.weight(1f))
                    }
                }
            }

            // Daily comparison chart
            item {
                MtvoxCard {
                    Text(tr("مقارنة الأيام", "Day-by-Day Comparison"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    UsageStackedBarChart(points = points, filter = NetworkType.ALL)
                }
            }

            // Direct Firewall Controls
            item {
                val scheduleLabel = existingRule?.takeIf { it.scheduleEnabled }?.let { r ->
                    "%02d:%02d–%02d:%02d".format(
                        r.scheduleStartMinutes / 60,
                        r.scheduleStartMinutes % 60,
                        r.scheduleEndMinutes / 60,
                        r.scheduleEndMinutes % 60
                    )
                }
                MtvoxCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("قاعدة جدار الحماية لهذا التطبيق", "Firewall Rule for This App"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { showScheduleDialog = true },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("app_details_schedule_button")
                        ) {
                            Icon(Icons.Rounded.Schedule, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(scheduleLabel ?: tr("جدولة", "Schedule"))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            FirewallAction.ALLOW to tr("سماح", "Allow"),
                            FirewallAction.BLOCK to tr("حظر", "Block"),
                            FirewallAction.WIFI_ONLY to tr("Wi-Fi فقط", "Wi-Fi Only"),
                            FirewallAction.MOBILE_ONLY to tr("بيانات فقط", "Mobile Only"),
                            FirewallAction.BLOCK_BACKGROUND to tr("منع الخلفية", "No Background")
                        ).forEach { (action, label) ->
                            FilterChip(
                                selected = app.firewallAction == action,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setFirewallRule(
                                        packageName = app.packageName,
                                        uid = app.uid,
                                        action = action,
                                        scheduleEnabled = existingRule?.scheduleEnabled ?: false,
                                        scheduleStartMinutes = existingRule?.scheduleStartMinutes ?: 22 * 60,
                                        scheduleEndMinutes = existingRule?.scheduleEndMinutes ?: 7 * 60
                                    )
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(msgRuleSaved, duration = SnackbarDuration.Short)
                                    }
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showScheduleDialog && app != null) {
        ScheduleRuleDialog(
            appName = app.appName,
            initialEnabled = existingRule?.scheduleEnabled ?: false,
            initialStartHour = (existingRule?.scheduleStartMinutes ?: (22 * 60)) / 60,
            initialEndHour = (existingRule?.scheduleEndMinutes ?: (7 * 60)) / 60,
            onDismiss = { showScheduleDialog = false },
            onSave = { enabled, startHour, endHour ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.setFirewallRule(
                    packageName = app.packageName,
                    uid = app.uid,
                    action = if (app.firewallAction == FirewallAction.ALLOW && enabled) FirewallAction.BLOCK else app.firewallAction,
                    scheduleEnabled = enabled,
                    scheduleStartMinutes = startHour.coerceIn(0, 23) * 60,
                    scheduleEndMinutes = endHour.coerceIn(0, 23) * 60
                )
                showScheduleDialog = false
                scope.launch { snackbarHostState.showSnackbar(msgScheduleSaved, duration = SnackbarDuration.Short) }
            }
        )
    }
}

@Composable
private fun DetailMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.labelLarge, fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
    }
}
