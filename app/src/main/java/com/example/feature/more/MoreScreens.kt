package com.example.feature.more

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.ByteFormatter
import com.example.core.common.tr
import com.example.domain.model.AppLanguage
import com.example.domain.model.ThemeMode
import com.example.ui.MtvoxViewModel
import com.example.ui.components.MtvoxCard
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MoreHubScreen(
    unreadAlerts: Int,
    onOpenTools: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(tr("المزيد", "More"), style = MaterialTheme.typography.headlineLarge)
            Text(
                tr("الأدوات المتقدمة، التقارير، الصلاحيات، والإعدادات.", "Diagnostics, reports, permissions, and settings."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
        }
        item { MoreRow(Icons.Rounded.Speed, tr("أدوات الشبكة", "Network Tools"), tr("اختبار سرعة الإنترنت", "Internet speed test"), onOpenTools) }
        item { MoreRow(Icons.Rounded.Analytics, tr("التحليلات والتقارير", "Analytics & Reports"), tr("تصدير PDF وCSV وتقارير الاستهلاك", "Export PDF/CSV & usage reports"), onOpenAnalytics) }
        item {
            MoreRow(
                Icons.Rounded.Notifications,
                tr("التنبيهات الذكية", "Smart Alerts"),
                if (unreadAlerts > 0) tr("$unreadAlerts تنبيه غير مقروء", "$unreadAlerts unread alert(s)") else tr("سجل تنبيهات الباقات والشبكة", "Quota & network alerts history"),
                onOpenNotifications
            )
        }
        item { MoreRow(Icons.Rounded.Security, tr("إدارة الصلاحيات", "Permissions"), tr("Usage Access، VPN، الإشعارات، البطارية", "Usage Access, VPN, Notifications, Battery"), onOpenPermissions) }
        item { MoreRow(Icons.Rounded.Settings, tr("الإعدادات والخصوصية", "Settings & Privacy"), tr("اللغة، المظهر، التحديث، ومسح السجلات", "Language, theme, sync & privacy"), onOpenSettings) }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    MtvoxCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(viewModel: MtvoxViewModel, onBack: () -> Unit) {
    BackHandler { onBack() }
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()
    val fmt = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("التنبيهات", "Alerts")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("رجوع", "Back")) }
                },
                actions = {
                    if (alerts.isNotEmpty()) {
                        IconButton(onClick = { viewModel.markAllAlertsRead() }) {
                            Icon(Icons.Rounded.DoneAll, tr("تحديد الكل كمقروء", "Mark all read"))
                        }
                        IconButton(onClick = { viewModel.clearAllAlerts() }) {
                            Icon(Icons.Rounded.DeleteSweep, tr("مسح الكل", "Clear all"))
                        }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (alerts.isEmpty()) {
                item {
                    MtvoxCard {
                        Text(tr("لا توجد تنبيهات مسجّلة حتى الآن.", "No smart alerts recorded yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(alerts, key = { it.id }) { alert ->
                    MtvoxCard(onClick = { viewModel.markAlertRead(alert.id) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (alert.isRead) Color.Transparent else MtvoxThemeTokens.colors.danger)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(alert.title, style = MaterialTheme.typography.titleMedium, fontWeight = if (alert.isRead) FontWeight.Normal else FontWeight.Bold)
                                Text(alert.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(fmt.format(Date(alert.triggeredAtMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(
    viewModel: MtvoxViewModel,
    onBack: () -> Unit,
    isInitialSetup: Boolean = false,
    onSkipOrContinue: (() -> Unit)? = null
) {
    BackHandler {
        if (isInitialSetup && onSkipOrContinue != null) {
            onSkipOrContinue()
        } else {
            onBack()
        }
    }
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val ext = MtvoxThemeTokens.colors
    var previousUsageAccess by remember { mutableStateOf(perms.hasUsageAccess) }
    var showRestrictedHelp by remember { mutableStateOf(viewModel.permissionManager.isRestrictedSettingsLikely()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                val nowHasUsage = viewModel.permissionManager.hasUsageAccess()
                if (nowHasUsage && !previousUsageAccess) {
                    viewModel.syncNow()
                }
                previousUsageAccess = nowHasUsage
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { viewModel.refreshPermissions() }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startFirewall()
        }
        viewModel.refreshPermissions()
    }

    val batteryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissions()
    }

    fun launchBatteryExemption() {
        try {
            val intent = viewModel.permissionManager.requestIgnoreBatteryOptimizationsIntent(newTask = false)
            batteryLauncher.launch(intent)
        } catch (_: Throwable) {
            viewModel.openBatterySettings()
        }
    }

    val grantedCount = listOf(
        perms.hasUsageAccess,
        perms.hasNotificationPermission,
        perms.isVpnPrepared,
        perms.isIgnoringBatteryOptimizations
    ).count { it }

    fun triggerNextPermission() {
        when {
            !perms.hasNotificationPermission -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.openNotificationSettings()
                }
            }
            !perms.hasUsageAccess -> viewModel.openUsageAccessSettings()
            !perms.isVpnPrepared -> {
                val intent = viewModel.prepareVpnIntent()
                if (intent != null) vpnLauncher.launch(intent)
            }
            !perms.isIgnoringBatteryOptimizations -> launchBatteryExemption()
        }
    }

    Scaffold(
        contentWindowInsets = if (isInitialSetup) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isInitialSetup) tr("إعداد الأذونات مرة واحدة", "One-Time Permissions Setup")
                        else tr("إدارة الصلاحيات", "Permissions")
                    )
                },
                navigationIcon = {
                    if (!isInitialSetup) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("رجوع", "Back")) }
                    }
                },
                actions = {
                    if (isInitialSetup && onSkipOrContinue != null) {
                        TextButton(
                            onClick = onSkipOrContinue,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("permissions_skip_top_button")
                        ) {
                            Text(tr("تخطي", "Skip"))
                        }
                    } else {
                        IconButton(onClick = { viewModel.refreshPermissions() }) {
                            Icon(Icons.Rounded.Refresh, tr("تحديث", "Refresh"))
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (isInitialSetup && onSkipOrContinue != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (grantedCount < 4) {
                            Button(
                                onClick = { triggerNextPermission() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("permissions_allow_next_button")
                            ) {
                                Icon(Icons.Rounded.CheckCircleOutline, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(tr("تفعيل الإذن التالي ($grantedCount/4)", "Grant Next Permission ($grantedCount/4)"))
                            }
                            OutlinedButton(
                                onClick = onSkipOrContinue,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("permissions_skip_continue_button")
                            ) {
                                Text(tr("تخطي والمتابعة إلى التطبيق", "Skip & Continue to App"))
                            }
                        } else {
                            Button(
                                onClick = onSkipOrContinue,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("permissions_continue_button")
                            ) {
                                Text(tr("تم! متابعة إلى الرئيسية", "All Set — Continue to Home"))
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isInitialSetup) {
                item {
                    MtvoxCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) {
                        Text(
                            text = tr(
                                "امنح الأذونات مرة واحدة فقط للعمل بدقة كاملة، ويمكنك تخطي أي إذن غير متاح أو ممنوع على جهازك والمتابعة فوراً.",
                                "Grant permissions once for full monitoring accuracy. You can skip any restricted or optional permission and continue anytime."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { grantedCount / 4f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }

            item {
                PermissionCard(
                    title = tr("إحصائيات الاستخدام (Usage Access)", "Usage Access"),
                    desc = tr("ضرورية لقراءة استهلاك Wi-Fi وبيانات الهاتف والتطبيقات الحقيقي عبر NetworkStatsManager. إذا كانت غير مفعلة فستعمل السرعة الحية وأدوات الشبكة فقط.", "Required to read real Wi-Fi, mobile, and per-app totals via NetworkStatsManager. Live speed and tools still work if skipped."),
                    granted = perms.hasUsageAccess,
                    buttonLabel = tr("فتح إعدادات الاستخدام", "Open Usage Access"),
                    onAction = { viewModel.openUsageAccessSettings() }
                )
            }

            if (!perms.hasUsageAccess) {
                item {
                    Surface(
                        color = ext.warningContainer,
                        shape = RoundedCornerShape(18.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ext.warningBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { showRestrictedHelp = !showRestrictedHelp },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.LockOpen, null, tint = ext.warning)
                                    Text(
                                        text = tr(
                                            "ممنوع أو مقيد على جهازك؟ (فك الإعدادات المقيّدة)",
                                            "Blocked as Restricted Setting? How to Unlock"
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ext.onWarningContainer
                                    )
                                }
                                Icon(
                                    if (showRestrictedHelp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    null,
                                    tint = ext.onWarningContainer
                                )
                            }
                            if (showRestrictedHelp) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = tr(
                                        "عندما تظهر رسالة «تم منع التطبيق من الوصول / يتحكم فيه إعداد محظور»، فهذا قيد أمني من Android 13+ للتطبيقات المثبتة خارج Google Play ولا يستطيع أي تطبيق تجاوزه تلقائياً.\n\nلفتح الإذن:\n1. اضغط «إغلاق» على رسالة المنع ثم ارجع إلى NetShield.\n2. اضغط «فتح معلومات التطبيق» بالأسفل.\n3. اضغط القائمة (⋮) أعلى الشاشة ثم اختر «السماح بالإعدادات المقيّدة / Allow restricted settings».\n4. ارجع واضغط «فتح إعدادات الاستخدام» وفعّل NetShield.\n\nملاحظة: في بعض الهواتف يظل الخيار مخفياً إلا بعد محاولة تفعيل الاستخدام مرة واحدة أولاً. ويمكنك الضغط على «تخطي» ليعمل باقي التطبيق فوراً.",
                                        "When Android shows 'Restricted setting / App was denied access', that is an Android 13+ security block for sideloaded APKs that no app can bypass automatically.\n\nTo unlock it:\n1. Tap 'Close' on the restriction popup and return to NetShield.\n2. Tap 'Open App Info' below.\n3. Tap the (⋮) menu in the top corner and choose 'Allow restricted settings'.\n4. Return, open Usage Access, and enable NetShield.\n\nTip: Some phones only show the (⋮) option after you tap Usage Access once. You can also tap 'Skip' to keep using the rest of the app immediately."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.onWarningContainer
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.openAppInfoSettings() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("permissions_open_app_info_button")
                                    ) {
                                        Text(tr("فتح معلومات التطبيق", "Open App Info"), maxLines = 1)
                                    }
                                    if (onSkipOrContinue != null) {
                                        TextButton(
                                            onClick = onSkipOrContinue,
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text(tr("تخطي الآن", "Skip"), color = ext.onWarningContainer)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                PermissionCard(
                    title = tr("الإشعارات (Notifications)", "Notifications"),
                    desc = tr("لإرسال تنبيهات نفاد الباقة وتعارض VPN وحالة جدار الحماية.", "Needed to deliver quota alerts, VPN conflict warnings, and firewall status."),
                    granted = perms.hasNotificationPermission,
                    buttonLabel = tr("منح الصلاحية", "Grant"),
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.openNotificationSettings()
                        }
                    }
                )
            }
            item {
                PermissionCard(
                    title = tr("موافقة VPN المحلي", "Local VPN Consent"),
                    desc = tr("تُستخدم محلياً فقط لتطبيق قواعد جدار الحماية دون إرسال أي بيانات إلى خادم خارجي.", "Used purely on-device for per-app firewall filtering with zero external server."),
                    granted = perms.isVpnPrepared,
                    buttonLabel = tr("تجهيز", "Authorize"),
                    onAction = {
                        val intent = viewModel.prepareVpnIntent()
                        if (intent != null) vpnLauncher.launch(intent)
                    }
                )
            }
            item {
                PermissionCard(
                    title = tr("استثناء تحسين البطارية", "Battery Optimization"),
                    desc = tr(
                        "اختياري لاستقرار المراقبة وجدار الحماية في الخلفية. لأن NetShield قد لا يظهر في قائمة البطارية العامة، سيفتح لك الزر نافذة السماح المباشرة أو صفحة معلومات التطبيق حيث تجد «البطارية ← غير مقيّد».",
                        "Optional for steadier background monitoring and firewall uptime. Since NetShield may be hidden in the filtered global battery list, this opens the direct allow dialog or NetShield's own App Info page where you can pick Battery -> Unrestricted."
                    ),
                    granted = perms.isIgnoringBatteryOptimizations,
                    buttonLabel = tr("السماح المباشر للبطارية", "Allow Directly"),
                    onAction = { launchBatteryExemption() },
                    secondaryLabel = tr("معلومات التطبيق (البطارية)", "App Info (Battery)"),
                    onSecondaryAction = { viewModel.openAppInfoSettings() }
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    desc: String,
    granted: Boolean,
    buttonLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val ext = MtvoxThemeTokens.colors
    MtvoxCard {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Surface(
                color = if (granted) ext.successContainer else ext.warningContainer,
                shape = RoundedCornerShape(99.dp)
            ) {
                Text(
                    text = if (granted) tr("مفعّلة", "Granted") else tr("مطلوبة", "Needed"),
                    color = if (granted) ext.onSuccessContainer else ext.onWarningContainer,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!granted) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onAction, modifier = Modifier.height(48.dp)) { Text(buttonLabel, maxLines = 1) }
                if (secondaryLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = onSecondaryAction,
                        modifier = Modifier.height(48.dp)
                    ) { Text(secondaryLabel, maxLines = 1) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MtvoxViewModel, onBack: () -> Unit) {
    BackHandler { onBack() }
    val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("الإعدادات", "Settings")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("رجوع", "Back")) }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Language
            item {
                MtvoxCard {
                    Text(tr("اللغة واتجاه الواجهة", "Language & Layout Direction"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.language == AppLanguage.ARABIC,
                            onClick = { viewModel.setLanguage(AppLanguage.ARABIC) },
                            label = { Text("العربية (RTL)") },
                            modifier = Modifier.testTag("lang_arabic_chip")
                        )
                        FilterChip(
                            selected = prefs.language == AppLanguage.ENGLISH,
                            onClick = { viewModel.setLanguage(AppLanguage.ENGLISH) },
                            label = { Text("English (LTR)") },
                            modifier = Modifier.testTag("lang_english_chip")
                        )
                    }
                }
            }

            // Theme
            item {
                MtvoxCard {
                    Text(tr("المظهر والألوان", "Appearance"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        tr("اختر المظهر المناسب للنهار أو الليل أو اتّبع إعدادات الجهاز.", "Pick Pearl Light, Obsidian Navy Dark, or follow system."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            Triple(ThemeMode.SYSTEM, tr("النظام", "System"), Icons.Rounded.BrightnessAuto),
                            Triple(ThemeMode.LIGHT, tr("فاتح", "Light"), Icons.Rounded.LightMode),
                            Triple(ThemeMode.DARK, tr("داكن", "Dark"), Icons.Rounded.DarkMode)
                        ).forEach { (mode, lbl, icon) ->
                            val selected = prefs.themeMode == mode
                            val swatchBg = when (mode) {
                                ThemeMode.LIGHT -> PearlBackground
                                ThemeMode.DARK -> DarkBackground
                                ThemeMode.SYSTEM -> MaterialTheme.colorScheme.surfaceVariant
                            }
                            val swatchAccent = when (mode) {
                                ThemeMode.LIGHT -> NavyPrimary
                                ThemeMode.DARK -> MintAccent
                                ThemeMode.SYSTEM -> MaterialTheme.colorScheme.primary
                            }
                            Surface(
                                onClick = { viewModel.setThemeMode(mode) },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("theme_option_${mode.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(swatchBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(icon, null, tint = swatchAccent, modifier = Modifier.size(16.dp))
                                    }
                                    Text(
                                        text = lbl,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Sync Interval & Daily Alert Limit
            item {
                MtvoxCard {
                    Text(tr("المزامنة والتنبيه اليومي", "Background Sync & Daily Limit"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            360 to tr("كل 6 ساعات", "Every 6h"),
                            720 to tr("كل 12 ساعة", "Every 12h"),
                            1440 to tr("كل 24 ساعة", "Every 24h")
                        ).forEach { (mins, lbl) ->
                            FilterChip(
                                selected = prefs.monitoringIntervalMinutes == mins,
                                onClick = { viewModel.setSyncIntervalMinutes(mins) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    if (prefs.monitoringIntervalMinutes == 720) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr(
                                "يتم التحديث تلقائياً كل 12 ساعة (مثال: 6:00 م و6:00 ص).",
                                "Updates automatically every 12 hours (e.g. 6:00 PM & 6:00 AM)."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr(
                            "حد التنبيه اليومي: ${if (prefs.dailyAlertLimitBytes > 0L) ByteFormatter.format(prefs.dailyAlertLimitBytes, 1) else "معطّل"}",
                            "Daily alert limit: ${if (prefs.dailyAlertLimitBytes > 0L) ByteFormatter.format(prefs.dailyAlertLimitBytes, 1) else "Off"}"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0L to tr("إيقاف", "Off"), ByteFormatter.gbToBytes(1.0) to "1 GB", ByteFormatter.gbToBytes(2.0) to "2 GB", ByteFormatter.gbToBytes(5.0) to "5 GB").forEach { (bytes, lbl) ->
                            FilterChip(
                                selected = prefs.dailyAlertLimitBytes == bytes,
                                onClick = { viewModel.setDailyAlertLimitBytes(bytes) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("تنبيهات الارتفاع غير المعتاد", "Anomaly Spike Alerts"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("إشعار عند قفزة مفاجئة في استهلاك تطبيق", "Alert when an app spikes above average"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.anomalyAlertsEnabled,
                            onCheckedChange = { viewModel.setAnomalyAlertsEnabled(it) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("تنبيهات تغير وانقطاع الشبكة", "Network Change Alerts"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("إشعار عند انقطاع Wi-Fi أو عودة الإنترنت", "Alert on Wi-Fi drop or internet restore"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.networkAlertsEnabled,
                            onCheckedChange = { viewModel.setNetworkAlertsEnabled(it) }
                        )
                    }
                }
            }

            // Architecture & Privacy transparency
            item {
                MtvoxCard {
                    Text(tr("الخصوصية والشفافية الهندسية", "Privacy & API Transparency"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr(
                            "• جميع السجلات والباقات والقواعد محفوظة محلياً داخل قاعدة بيانات Room/SQLite.\n• لا يوجد حساب مستخدم، ولا خادم خارجي، ولا اشتراكات أو قيود دفع.\n• تعتمد دقة عدادات التطبيقات على بيانات Android NetworkStatsManager؛ قد تختلف عن عداد شركة الاتصالات أو تتجمع للتطبيقات المشتركة في UID.",
                            "• All records, plans, and firewall rules stay locally inside Room/SQLite.\n• No user account, no external server, and no subscriptions or paywalls.\n• Per-app accuracy depends on Android NetworkStatsManager and may differ from carrier billing or group shared-UID packages."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    var showPrivacy by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { showPrivacy = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_privacy_policy_button")
                    ) {
                        Icon(Icons.Rounded.Policy, null)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("عرض سياسة الخصوصية المحلية", "View Local Privacy Policy"))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MtvoxThemeTokens.colors.danger),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("مسح سجل الاستهلاك المحلي", "Clear Local Usage History"))
                    }
                    if (showPrivacy) {
                        AlertDialog(
                            onDismissRequest = { showPrivacy = false },
                            icon = { Icon(Icons.Rounded.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary) },
                            title = { Text(tr("سياسة الخصوصية — NetShield", "Privacy Policy — NetShield")) },
                            text = {
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    Text(
                                        tr(
                                            "1. المعالجة المحلية فقط: تُحفظ جميع إحصائيات استهلاك الإنترنت، الباقات، التنبيهات، وقواعد جدار الحماية داخل قاعدة بيانات محلية على جهازك فقط.\n\n2. لا خوادم خارجية: لا يرسل التطبيق قائمة تطبيقاتك أو سجل التصفح أو كلمات المرور إلى أي خادم خارجي، ولا يستخدم حساب مستخدم أو تتبع إعلاني.\n\n3. جدار الحماية: يستخدم التطبيق Android VpnService فقط لعزل التطبيقات التي تختار حظرها داخل الجهاز، دون توجيه حركة الإنترنت إلى خادم VPN خارجي.\n\n4. تحكم المستخدم: يمكنك مسح السجل المحلي في أي وقت، أو إزالة صلاحية Usage Access أو VPN من إعدادات Android.",
                                            "1. On-device processing only: All usage statistics, plans, alerts, and firewall rules are stored strictly in a local SQLite/Room database on your device.\n\n2. Zero external servers: NetShield never uploads your installed app list, browsing content, or credentials, and uses no accounts or ad tracking.\n\n3. Firewall VPN: Android VpnService is used strictly on-device to drop traffic for blocked apps without forwarding traffic to any remote VPN server.\n\n4. User control: You can clear local history anytime or revoke Usage Access / VPN consent from Android Settings."
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            confirmButton = {
                                Button(onClick = { showPrivacy = false }) { Text(tr("حسناً", "Close")) }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(tr("تأكيد مسح السجل", "Clear Local History?")) },
            text = { Text(tr("سيتم حذف سجلات الاستهلاك والأحداث المحفوظة محلياً، مع الإبقاء على الباقات وقواعد جدار الحماية.", "This clears stored usage records and events while keeping your data plans and firewall rules.")) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllHistory()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) { Text(tr("مسح", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}
