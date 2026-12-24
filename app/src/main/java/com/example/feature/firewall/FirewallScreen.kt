package com.example.feature.firewall

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.tr
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.FirewallAction
import com.example.domain.model.FirewallMode
import com.example.service.firewall.FirewallPolicyResolver
import com.example.ui.MtvoxViewModel
import com.example.ui.components.AppIconImage
import com.example.ui.components.MtvoxCard
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FirewallScreen(viewModel: MtvoxViewModel) {
    val apps by viewModel.appSummaries.collectAsStateWithLifecycle()
    val rules by viewModel.firewallRules.collectAsStateWithLifecycle()
    val rulesByPkg = remember(rules) { rules.associateBy { it.packageName } }
    val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val running by viewModel.isFirewallRunning.collectAsStateWithLifecycle()
    val blockedCount by viewModel.firewallBlockedCount.collectAsStateWithLifecycle()
    val lastError by viewModel.firewallError.collectAsStateWithLifecycle()
    val logs by viewModel.firewallLogs.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Rules, 1 = Logs
    var ruleFilter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Restricted, 2 = Scheduled
    var search by remember { mutableStateOf("") }
    var showVpnDisclosure by remember { mutableStateOf(false) }
    var schedulingApp by remember { mutableStateOf<AppUsageSummary?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val selfPackage = context.packageName
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val msgRulesReset = tr("تمت إعادة تعيين جميع قواعد الحماية", "All firewall rules reset")
    val msgRuleSaved = tr("تم تحديث قاعدة الحماية", "Firewall rule updated")
    val msgScheduleSaved = tr("تم حفظ جدولة الحماية", "Schedule saved")

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startFirewall()
        }
        viewModel.refreshPermissions()
    }

    val filteredApps = remember(apps, rulesByPkg, search, ruleFilter, selfPackage) {
        apps.filter { app ->
            val ruleEntity = rulesByPkg[app.packageName]
            val matchesSearch = !FirewallPolicyResolver.isProtectedPackage(app.packageName, selfPackage) &&
                (search.isBlank() || app.appName.contains(search, ignoreCase = true) || app.packageName.contains(search, ignoreCase = true))
            val matchesFilter = when (ruleFilter) {
                1 -> app.firewallAction != FirewallAction.ALLOW
                2 -> ruleEntity?.scheduleEnabled == true
                else -> true
            }
            matchesSearch && matchesFilter
        }.sortedBy { it.appName.lowercase() }
    }

    val restrictedCount = remember(apps) { apps.count { it.firewallAction != FirewallAction.ALLOW } }
    val scheduledCount = remember(rules) { rules.count { it.scheduleEnabled } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { scaffoldPadding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(scaffoldPadding)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Text(tr("جدار الحماية المحلي", "Local Firewall"), style = MaterialTheme.typography.headlineLarge)
        Text(
            tr("يتحكم باتصالات التطبيقات عبر VpnService محلي دون خادم خارجي.", "Controls app access via local on-device VpnService with no external server."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        // Master Switch Card
        val ext = MtvoxThemeTokens.colors
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (running) ext.firewallActiveBg else MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (running) ext.firewallActiveAccent.copy(alpha = 0.45f) else ext.cardBorder
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (running) ext.firewallActiveAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (running) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (running) ext.firewallActiveAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column {
                            Text(
                                text = if (running) tr("جدار الحماية نشط", "Firewall Active") else tr("جدار الحماية متوقف", "Firewall Stopped"),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (running) ext.firewallActiveOnBg else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (running) {
                                    tr("تطبيقات مقيدة حالياً: $blockedCount", "Currently restricted: $blockedCount app(s)")
                                } else {
                                    tr("اضغط لتفعيل التصفية المحلية", "Tap to enable local filtering")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (running) ext.firewallActiveAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = running,
                        onCheckedChange = { wantEnable ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (wantEnable) {
                                val intent = viewModel.prepareVpnIntent()
                                if (intent != null) {
                                    showVpnDisclosure = true
                                } else {
                                    viewModel.startFirewall()
                                }
                            } else {
                                viewModel.stopFirewall()
                            }
                        },
                        modifier = Modifier.testTag("firewall_master_switch")
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = prefs.firewallMode == FirewallMode.BLOCKLIST,
                        onClick = { viewModel.setFirewallMode(FirewallMode.BLOCKLIST) },
                        label = { Text(tr("قائمة الحظر", "Blocklist Mode")) }
                    )
                    FilterChip(
                        selected = prefs.firewallMode == FirewallMode.ALLOWLIST,
                        onClick = { viewModel.setFirewallMode(FirewallMode.ALLOWLIST) },
                        label = { Text(tr("السماح للمختار فقط", "Allowlist Only")) }
                    )
                }
            }
        }

        if (perms.isForeignVpnActive) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = ext.warningContainer,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, ext.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr(
                        "تنبيه تعارض: يوجد تطبيق VPN آخر نشط. يسمح Android بخدمة VPN نشطة واحدة فقط لكل مستخدم.",
                        "VPN conflict detected: Another VPN app is active. Android allows only one active VPN per user."
                    ),
                    color = ext.onWarningContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (!lastError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = ext.dangerContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = lastError.orEmpty(),
                    color = ext.onDangerContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(tr("قواعد التطبيقات", "App Rules")) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(tr("سجل الحظر (${logs.size})", "Blocked Log (${logs.size})")) }
            )
        }
        Spacer(Modifier.height(10.dp))

        if (selectedTab == 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(tr("ابحث عن تطبيق لضبط قاعدته...", "Search app to configure rule...")) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.testTag("firewall_reset_all_button")
                ) {
                    Icon(Icons.Rounded.RestartAlt, tr("إعادة تعيين القواعد", "Reset All Rules"))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = ruleFilter == 0,
                    onClick = { ruleFilter = 0 },
                    label = { Text(tr("الكل", "All")) },
                    modifier = Modifier.testTag("firewall_filter_all")
                )
                FilterChip(
                    selected = ruleFilter == 1,
                    onClick = { ruleFilter = 1 },
                    label = { Text(tr("مقيدة ($restrictedCount)", "Restricted ($restrictedCount)")) },
                    modifier = Modifier.testTag("firewall_filter_restricted")
                )
                FilterChip(
                    selected = ruleFilter == 2,
                    onClick = { ruleFilter = 2 },
                    label = { Text(tr("مجدولة ($scheduledCount)", "Scheduled ($scheduledCount)")) },
                    modifier = Modifier.testTag("firewall_filter_scheduled")
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                "القيود المعروفة: قد تعتمد قاعدة منع الخلفية على إمكانية تمييز حالة المقدمة في إصدار Android، ولا يمكن حظر مكونات النظام غير المرتبطة بحزمة تطبيق.",
                                "Known limits: Background-only blocking depends on foreground detection per Android version; non-app system traffic cannot be individually blocked."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                items(filteredApps, key = { it.packageName }) { app ->
                    val ruleEntity = rulesByPkg[app.packageName]
                    FirewallAppRuleCard(
                        app = app,
                        scheduleEnabled = ruleEntity?.scheduleEnabled == true,
                        scheduleLabel = ruleEntity?.let { r ->
                            if (r.scheduleEnabled) "%02d:%02d–%02d:%02d".format(
                                r.scheduleStartMinutes / 60,
                                r.scheduleStartMinutes % 60,
                                r.scheduleEndMinutes / 60,
                                r.scheduleEndMinutes % 60
                            ) else null
                        },
                        appsProvider = viewModel.appsProvider,
                        onSetAction = { action ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setFirewallRule(
                                packageName = app.packageName,
                                uid = app.uid,
                                action = action,
                                scheduleEnabled = ruleEntity?.scheduleEnabled ?: false,
                                scheduleStartMinutes = ruleEntity?.scheduleStartMinutes ?: 22 * 60,
                                scheduleEndMinutes = ruleEntity?.scheduleEndMinutes ?: 7 * 60
                            )
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(msgRuleSaved, duration = SnackbarDuration.Short)
                            }
                        },
                        onOpenSchedule = { schedulingApp = app }
                    )
                }
            }
        } else {
            val fmt = remember { SimpleDateFormat("HH:mm:ss  d/M", Locale.US) }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                if (logs.isEmpty()) {
                    item {
                        MtvoxCard {
                            Text(
                                tr(
                                    "لا توجد محاولات اتصال محظورة مسجّلة حتى الآن.",
                                    "No blocked packet attempts recorded yet."
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(logs, key = { it.id }) { event ->
                        MtvoxCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(event.details, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${event.networkType} • ${fmt.format(Date(event.timestampMs))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Rounded.Block, null, tint = MtvoxThemeTokens.colors.danger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    }

    if (showVpnDisclosure) {
        AlertDialog(
            onDismissRequest = { showVpnDisclosure = false },
            icon = { Icon(Icons.Rounded.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(tr("إفصاح VPN المحلي والخصوصية", "Local VPN Privacy Notice")) },
            text = {
                Text(
                    tr(
                        "يستخدم MTVOX واجهة Android VpnService محلياً بالكامل داخل جهازك لتطبيق قواعد حظر الإنترنت لكل تطبيق.\n\n• لا يتم إرسال أي بيانات أو حركة تصفح إلى خادم خارجي.\n• يتم عزل التطبيقات المحظورة فقط، بينما تعمل التطبيقات المسموحة بسرعة الشبكة الأصلية.\n• يسمح Android بخدمة VPN نشطة واحدة لكل مستخدم.",
                        "MTVOX uses Android's VpnService strictly on-device to enforce per-app firewall rules.\n\n• Zero traffic or browsing data is sent to any external server.\n• Only blocked apps enter the local sinkhole; allowed apps bypass it at full native speed.\n• Android allows only one active VPN service per user."
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showVpnDisclosure = false
                        val intent = viewModel.prepareVpnIntent()
                        if (intent != null) vpnPermissionLauncher.launch(intent) else viewModel.startFirewall()
                    },
                    modifier = Modifier.testTag("firewall_consent_agree")
                ) { Text(tr("موافق ومتابعة", "Agree & Enable")) }
            },
            dismissButton = {
                TextButton(onClick = { showVpnDisclosure = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(tr("إعادة تعيين جميع القواعد؟", "Reset All Firewall Rules?")) },
            text = { Text(tr("سيتم مسح جميع قواعد الحظر والجدولة والعودة إلى السماح التلقائي.", "This clears all block and schedule rules and returns apps to Allow.")) },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.resetFirewallRules()
                        showResetConfirm = false
                        scope.launch { snackbarHostState.showSnackbar(msgRulesReset, duration = SnackbarDuration.Short) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) { Text(tr("إعادة تعيين", "Reset")) }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text(tr("إلغاء", "Cancel")) } }
        )
    }

    schedulingApp?.let { app ->
        val existingRule = rulesByPkg[app.packageName]
        ScheduleRuleDialog(
            appName = app.appName,
            initialEnabled = existingRule?.scheduleEnabled ?: false,
            initialStartHour = (existingRule?.scheduleStartMinutes ?: (22 * 60)) / 60,
            initialEndHour = (existingRule?.scheduleEndMinutes ?: (7 * 60)) / 60,
            onDismiss = { schedulingApp = null },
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
                schedulingApp = null
                scope.launch { snackbarHostState.showSnackbar(msgScheduleSaved, duration = SnackbarDuration.Short) }
            }
        )
    }
}

@Composable
private fun FirewallAppRuleCard(
    app: AppUsageSummary,
    scheduleEnabled: Boolean,
    scheduleLabel: String?,
    appsProvider: com.example.data.network.InstalledAppsProvider,
    onSetAction: (FirewallAction) -> Unit,
    onOpenSchedule: () -> Unit
) {
    MtvoxCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppIconImage(app.packageName, app.appName, appsProvider, size = 38.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(app.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (scheduleEnabled && scheduleLabel != null) "${app.packageName} • ⏰ $scheduleLabel" else app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (scheduleEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onOpenSchedule) {
                Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = tr("جدولة القاعدة", "Schedule Rule"),
                    tint = if (scheduleEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                FirewallAction.ALLOW to tr("سماح", "Allow"),
                FirewallAction.BLOCK to tr("حظر", "Block"),
                FirewallAction.WIFI_ONLY to tr("Wi-Fi فقط", "Wi-Fi Only"),
                FirewallAction.MOBILE_ONLY to tr("بيانات فقط", "Mobile Only"),
                FirewallAction.BLOCK_BACKGROUND to tr("منع الخلفية", "No Background")
            ).forEach { (action, lbl) ->
                FilterChip(
                    selected = app.firewallAction == action,
                    onClick = { onSetAction(action) },
                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}

@Composable
internal fun ScheduleRuleDialog(
    appName: String,
    initialEnabled: Boolean,
    initialStartHour: Int,
    initialEndHour: Int,
    onDismiss: () -> Unit,
    onSave: (Boolean, Int, Int) -> Unit
) {
    var enabled by remember { mutableStateOf(initialEnabled) }
    var startHour by remember { mutableIntStateOf(initialStartHour) }
    var endHour by remember { mutableIntStateOf(initialEndHour) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("جدولة قاعدة الحظر", "Schedule Rule")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(appName, style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("تفعيل الجدولة اليومية", "Enable Daily Schedule"))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("من الساعة", "Start Hour"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { startHour = (startHour + 23) % 24 }) { Icon(Icons.Rounded.Remove, null) }
                        Text("%02d:00".format(startHour), fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { startHour = (startHour + 1) % 24 }) { Icon(Icons.Rounded.Add, null) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("إلى الساعة", "End Hour"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { endHour = (endHour + 23) % 24 }) { Icon(Icons.Rounded.Remove, null) }
                        Text("%02d:00".format(endHour), fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { endHour = (endHour + 1) % 24 }) { Icon(Icons.Rounded.Add, null) }
                    }
                }
                Text(
                    tr("يدعم النوافذ الليلية تلقائياً (مثلاً 22:00 إلى 07:00).", "Overnight windows (e.g. 22:00 to 07:00) are handled automatically."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(enabled, startHour, endHour) }) { Text(tr("حفظ", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء", "Cancel")) }
        }
    )
}
