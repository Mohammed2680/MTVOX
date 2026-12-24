package com.example.feature.dashboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.common.ByteFormatter
import com.example.core.common.tr
import com.example.domain.model.FirewallAction
import com.example.domain.model.NetworkType
import com.example.domain.model.TimeRange
import com.example.ui.MtvoxViewModel
import com.example.ui.components.*
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MtvoxViewModel,
    onNavigateToPermissions: () -> Unit,
    onNavigateToPlans: () -> Unit,
    onNavigateToFirewall: () -> Unit,
    onNavigateToTools: () -> Unit,
    onNavigateToAnalytics: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToApps: () -> Unit = {},
    onSelectApp: (String) -> Unit = {}
) {
    val dash by viewModel.dashboardState.collectAsStateWithLifecycle()
    val netStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val speed by viewModel.liveSpeed.collectAsStateWithLifecycle()
    val speedHistory by viewModel.speedHistory.collectAsStateWithLifecycle()
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val plans by viewModel.dataPlans.collectAsStateWithLifecycle()
    val apps by viewModel.appSummaries.collectAsStateWithLifecycle()
    val firewallRunning by viewModel.isFirewallRunning.collectAsStateWithLifecycle()
    val unreadAlerts by viewModel.unreadAlertsCount.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    val primaryPlan = plans.firstOrNull { !it.isPaused }
    val topApps = remember(apps) {
        apps.filter { it.totalBytes > 0L }.sortedByDescending { it.totalBytes }.take(3)
    }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    PullToRefreshBox(
        isRefreshing = dash.isSyncing,
        onRefresh = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.syncNow()
        },
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        // Header row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "MTVOX",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        StatusPill(
                            connected = netStatus.isConnected,
                            networkType = netStatus.activeNetwork,
                            vpnActive = firewallRunning
                        )
                    }
                    Text(
                        text = if (dash.lastSyncMs > 0L) {
                            tr("آخر تحديث: ${timeFmt.format(Date(dash.lastSyncMs))}", "Updated: ${timeFmt.format(Date(dash.lastSyncMs))}")
                        } else {
                            tr("لم تُسجل مزامنة بعد", "Awaiting initial sync")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onNavigateToNotifications,
                        modifier = Modifier.testTag("dashboard_alerts_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (unreadAlerts > 0) {
                                    Badge { Text(unreadAlerts.coerceAtMost(99).toString()) }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Notifications, contentDescription = tr("التنبيهات", "Alerts"))
                        }
                    }
                    IconButton(
                        onClick = { viewModel.syncNow() },
                        modifier = Modifier.testTag("dashboard_refresh_button")
                    ) {
                        if (dash.isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = tr("تحديث", "Refresh"))
                        }
                    }
                }
            }
        }

        // Honest permission banner if Usage Access isn't granted
        if (!perms.hasUsageAccess) {
            item {
                PermissionBanner(
                    title = tr("صلاحية إحصائيات الاستخدام مطلوبة", "Usage Access Required"),
                    subtitle = tr(
                        "لمعرفة استهلاك Wi-Fi وبيانات الهاتف والتطبيقات الحقيقي دون تقديرات، فعّل صلاحية Usage Access.",
                        "Grant Usage Access so MTVOX can read real Wi-Fi, mobile, and per-app totals from Android."
                    ),
                    buttonLabel = tr("منح الصلاحية الآن", "Grant Usage Access"),
                    onAction = onNavigateToPermissions,
                    modifier = Modifier.testTag("dashboard_permission_banner")
                )
            }
        }

        // Hero Card
        item {
            val shownTotal = when (dash.selectedNetwork) {
                NetworkType.WIFI -> dash.todayWifiBytes
                NetworkType.MOBILE -> dash.todayMobileBytes
                else -> dash.todayTotalBytes
            }
            val ext = MtvoxThemeTokens.colors
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(ext.heroGradient))
                    .then(
                        if (ext.isDark) {
                            Modifier.border(1.dp, ext.heroBorder, RoundedCornerShape(24.dp))
                        } else {
                            Modifier
                        }
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.mtvox_hero_shield_1798073763113),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.22f,
                    modifier = Modifier.matchParentSize()
                )
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = tr("استهلاك اليوم", "Today's Usage"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MintAccent
                    )
                    Spacer(Modifier.height(4.dp))
                    TelemetryNumber(
                        text = if (perms.hasUsageAccess || dash.hasRealData) {
                            ByteFormatter.format(shownTotal)
                        } else {
                            "—"
                        },
                        color = Color.White,
                        fontSize = 32
                    )
                    Spacer(Modifier.height(14.dp))

                    // Live DL / UL row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HeroSpeedChip(
                            icon = Icons.Rounded.ArrowDownward,
                            label = tr("التحميل الآن", "Download"),
                            value = ByteFormatter.formatSpeed(speed.downloadBytesPerSec),
                            accent = MintAccent,
                            modifier = Modifier.weight(1f)
                        )
                        HeroSpeedChip(
                            icon = Icons.Rounded.ArrowUpward,
                            label = tr("الرفع الآن", "Upload"),
                            value = ByteFormatter.formatSpeed(speed.uploadBytesPerSec),
                            accent = Color(0xFFFFD166),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    SpeedSparklineCanvas(
                        samples = speedHistory,
                        lineColor = MintAccent
                    )
                    Spacer(Modifier.height(12.dp))
                    val showStats = perms.hasUsageAccess || dash.hasRealData
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MiniSummary("Wi-Fi", if (showStats) ByteFormatter.format(dash.todayWifiBytes, 1) else "—")
                        MiniSummary(tr("البيانات", "Mobile"), if (showStats) ByteFormatter.format(dash.todayMobileBytes, 1) else "—")
                        MiniSummary(
                            tr("الأسبوع", "Week"),
                            if (showStats) ByteFormatter.format(dash.weekTotalBytes, 1) else "—"
                        )
                        MiniSummary(
                            tr("الشهر", "Month"),
                            if (showStats) ByteFormatter.format(dash.monthTotalBytes, 1) else "—"
                        )
                    }
                    if (showStats && dash.todayTotalBytes > 0L) {
                        Spacer(Modifier.height(10.dp))
                        WifiMobileSplitBar(
                            wifiBytes = dash.todayWifiBytes,
                            mobileBytes = dash.todayMobileBytes
                        )
                    }
                }
            }
        }

        // Active Data Plan Snapshot
        item {
            MtvoxCard(onClick = onNavigateToPlans, modifier = Modifier.testTag("dashboard_plan_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AccountBalanceWallet, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = primaryPlan?.name ?: tr("لا توجد باقة مفعلة", "No Active Data Plan"),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = if (primaryPlan != null) "${primaryPlan.percentInt}%" else tr("إضافة باقة", "Add Plan"),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (primaryPlan?.isExceeded == true) MtvoxThemeTokens.colors.danger else MaterialTheme.colorScheme.secondary
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (primaryPlan != null) {
                    LinearProgressIndicator(
                        progress = { primaryPlan.ratio.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(6.dp)),
                        color = when {
                            primaryPlan.percentInt >= 100 -> MtvoxThemeTokens.colors.danger
                            primaryPlan.percentInt >= 80 -> MtvoxThemeTokens.colors.warning
                            else -> MtvoxThemeTokens.colors.mobile
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = tr(
                                "مستهلك: ${ByteFormatter.format(primaryPlan.effectiveUsedBytes, 1)}",
                                "Used: ${ByteFormatter.format(primaryPlan.effectiveUsedBytes, 1)}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr(
                                "متبقي: ${ByteFormatter.format(primaryPlan.remainingBytes, 1)}",
                                "Left: ${ByteFormatter.format(primaryPlan.remainingBytes, 1)}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    Text(
                        text = tr(
                            "أنشئ باقات مستقلة لـ Wi-Fi وبيانات الهاتف لتصلك تنبيهات ذكية قبل النفاد.",
                            "Create separate Wi-Fi and mobile plans to get smart alerts before running out."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Network filter pills + Time range chart
        item {
            MtvoxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("منحنى الاستهلاك", "Usage Timeline"),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(NetworkType.ALL to tr("الكل", "All"), NetworkType.WIFI to "Wi-Fi", NetworkType.MOBILE to tr("بيانات", "Mobile")).forEach { (type, lbl) ->
                            FilterChip(
                                selected = dash.selectedNetwork == type,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.selectNetwork(type)
                                },
                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("filter_net_${type.key.lowercase()}")
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        TimeRange.LAST_24H to tr("24 ساعة", "24h"),
                        TimeRange.LAST_7D to tr("7 أيام", "7d"),
                        TimeRange.LAST_30D to tr("30 يوماً", "30d"),
                        TimeRange.LAST_12M to tr("12 شهراً", "12m")
                    ).forEach { (range, lbl) ->
                        FilterChip(
                            selected = dash.selectedRange == range,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.selectRange(range)
                            },
                            label = { Text(lbl) },
                            modifier = Modifier.testTag("range_${range.key.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                UsageStackedBarChart(points = dash.chartPoints, filter = dash.selectedNetwork)
            }
        }

        // Quick Tools Row
        item {
            Text(
                text = tr("اختصارات سريعة", "Quick Actions"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ext = MtvoxThemeTokens.colors
                QuickActionTile(
                    icon = Icons.Rounded.Shield,
                    title = tr("الحماية", "Firewall"),
                    subtitle = if (firewallRunning) tr("نشط", "Active") else tr("متوقف", "Off"),
                    tint = if (firewallRunning) ext.mobile else MaterialTheme.colorScheme.primary,
                    onClick = onNavigateToFirewall,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Speed,
                    title = tr("اختبار السرعة", "Speed Test"),
                    subtitle = "Ping & Mbps",
                    tint = ext.wifi,
                    onClick = onNavigateToTools,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Analytics,
                    title = tr("التقارير", "Reports"),
                    subtitle = "PDF / CSV",
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = onNavigateToAnalytics,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Top 3 Consuming Apps Preview
        if (topApps.isNotEmpty() && perms.hasUsageAccess) {
            item {
                val maxTopBytes = topApps.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
                MtvoxCard(modifier = Modifier.testTag("dashboard_top_apps_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("أكثر التطبيقات استهلاكاً", "Top Apps"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(
                            onClick = onNavigateToApps,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(tr("عرض الكل", "See All"))
                        }
                    }
                    topApps.forEachIndexed { idx, app ->
                        if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectApp(app.packageName) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppIconImage(app.packageName, app.appName, viewModel.appsProvider, size = 36.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { (app.totalBytes.toFloat() / maxTopBytes.toFloat()).coerceIn(0.04f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = if (app.firewallAction == FirewallAction.BLOCK) MtvoxThemeTokens.colors.danger else MtvoxThemeTokens.colors.wifi,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                            TelemetryNumber(ByteFormatter.format(app.totalBytes, 1), fontSize = 13)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun StatusPill(connected: Boolean, networkType: NetworkType, vpnActive: Boolean) {
    val label = when {
        vpnActive -> tr("VPN محلي", "Local VPN")
        !connected -> tr("غير متصل", "Offline")
        networkType == NetworkType.WIFI -> "Wi-Fi"
        networkType == NetworkType.MOBILE -> tr("البيانات", "Mobile")
        else -> tr("متصل", "Online")
    }
    val ext = MtvoxThemeTokens.colors
    val bg = when {
        vpnActive -> ext.successContainer
        !connected -> ext.dangerContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val fg = when {
        vpnActive -> ext.onSuccessContainer
        !connected -> ext.onDangerContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(color = bg, shape = RoundedCornerShape(99.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun HeroSpeedChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.1f),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                TelemetryNumber(value, color = Color.White, fontSize = 14)
            }
        }
    }
}

@Composable
private fun MiniSummary(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
        Text(value, style = MaterialTheme.typography.labelLarge, color = Color.White, fontFamily = JetBrainsMono)
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.Start) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
