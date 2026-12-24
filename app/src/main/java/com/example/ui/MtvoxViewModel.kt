package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MtvoxApplication
import com.example.core.common.CycleCalculator
import com.example.core.common.ReportExporter
import com.example.core.database.entity.DataPlanEntity
import com.example.core.database.entity.FirewallRuleEntity
import com.example.core.database.entity.NetworkEventEntity
import com.example.core.database.entity.NetworkSessionEntity
import com.example.core.database.entity.PlanAlertEntity
import com.example.core.database.entity.SpeedTestEntity
import com.example.core.database.entity.UsageDailyEntity
import com.example.core.preferences.UserPreferences
import com.example.data.network.PingResult
import com.example.data.network.SpeedTestProgress
import com.example.data.repository.SyncResult
import com.example.domain.model.*
import com.example.service.firewall.MtvoxVpnService
import com.example.service.monitoring.UsageSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DashboardUiState(
    val todayWifiBytes: Long = 0L,
    val todayMobileBytes: Long = 0L,
    val weekWifiBytes: Long = 0L,
    val weekMobileBytes: Long = 0L,
    val monthWifiBytes: Long = 0L,
    val monthMobileBytes: Long = 0L,
    val hasRealData: Boolean = false,
    val lastSyncMs: Long = 0L,
    val isSyncing: Boolean = false,
    val selectedRange: TimeRange = TimeRange.LAST_7D,
    val selectedNetwork: NetworkType = NetworkType.ALL,
    val chartPoints: List<UsagePoint> = emptyList()
) {
    val todayTotalBytes: Long get() = todayWifiBytes + todayMobileBytes
    val weekTotalBytes: Long get() = weekWifiBytes + weekMobileBytes
    val monthTotalBytes: Long get() = monthWifiBytes + monthMobileBytes
}

class MtvoxViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as MtvoxApplication).container
    val appsProvider = container.appsProvider
    val permissionManager = container.permissionManager

    private val _prefsLoaded = MutableStateFlow(false)
    val prefsLoaded: StateFlow<Boolean> = _prefsLoaded.asStateFlow()

    val userPreferences: StateFlow<UserPreferences> = container.preferences.preferencesFlow
        .onEach { _prefsLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _permissionStatus = MutableStateFlow(permissionManager.getStatus())
    val permissionStatus: StateFlow<PermissionStatus> = _permissionStatus.asStateFlow()

    val networkStatus: StateFlow<NetworkStatusSummary> = container.connectivityMonitor.observeStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), container.connectivityMonitor.currentStatus())

    private val _liveSpeed = MutableStateFlow(LiveSpeedSnapshot())
    val liveSpeed: StateFlow<LiveSpeedSnapshot> = _liveSpeed.asStateFlow()

    private val _speedHistory = MutableStateFlow<List<Long>>(emptyList())
    val speedHistory: StateFlow<List<Long>> = _speedHistory.asStateFlow()

    val isFirewallRunning: StateFlow<Boolean> = MtvoxVpnService.isRunning
    val firewallBlockedCount: StateFlow<Int> = MtvoxVpnService.blockedCount
    val firewallError: StateFlow<String?> = MtvoxVpnService.lastError

    private val _selectedRange = MutableStateFlow(TimeRange.LAST_7D)
    private val _selectedAppDays = MutableStateFlow(30)
    val selectedAppDays: StateFlow<Int> = _selectedAppDays.asStateFlow()
    private val _selectedNetwork = MutableStateFlow(NetworkType.ALL)
    private val _isSyncing = MutableStateFlow(false)

    val syncResult: StateFlow<SyncResult?> = container.usageRepository.lastSyncResult

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val appSummaries: StateFlow<List<AppUsageSummary>> = _selectedAppDays
        .flatMapLatest { days -> container.usageRepository.observeAppSummaries(days) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val firewallRules: StateFlow<List<FirewallRuleEntity>> = container.firewallRepository.observeRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dataPlans: StateFlow<List<PlanProgress>> = container.dataPlanRepository.observePlansWithProgress()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alerts: StateFlow<List<PlanAlertEntity>> = container.database.planAlertDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadAlertsCount: StateFlow<Int> = container.database.planAlertDao().observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val firewallLogs: StateFlow<List<NetworkEventEntity>> = container.firewallRepository.observeBlockedLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentEvents: StateFlow<List<NetworkEventEntity>> = container.database.networkEventDao().observeRecentEvents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val networkSessions: StateFlow<List<NetworkSessionEntity>> = container.database.networkEventDao().observeRecentSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val speedTestHistory: StateFlow<List<SpeedTestEntity>> = container.database.speedTestDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _speedTestProgress = MutableStateFlow<SpeedTestProgress?>(null)
    val speedTestProgress: StateFlow<SpeedTestProgress?> = _speedTestProgress.asStateFlow()

    private val _pingResult = MutableStateFlow<PingResult?>(null)
    val pingResult: StateFlow<PingResult?> = _pingResult.asStateFlow()

    private val _isTestingPing = MutableStateFlow(false)
    val isTestingPing: StateFlow<Boolean> = _isTestingPing.asStateFlow()

    private val _reachabilityResult = MutableStateFlow<Pair<Boolean, Double>?>(null)
    val reachabilityResult: StateFlow<Pair<Boolean, Double>?> = _reachabilityResult.asStateFlow()

    private val _isCheckingReachability = MutableStateFlow(false)
    val isCheckingReachability: StateFlow<Boolean> = _isCheckingReachability.asStateFlow()

    private val dailyFlow = container.usageRepository.observeDailySince(CycleCalculator.startOfDaysAgoMs(365))
    private val monthlyFlow = container.usageRepository.observeMonthly()

    val hourlyToday: StateFlow<List<UsagePoint>> = container.usageRepository.hourlyToday
    val peakHourToday: StateFlow<Int?> = container.usageRepository.peakHourToday

    val dashboardState: StateFlow<DashboardUiState> = combine(
        combine(
            dailyFlow,
            monthlyFlow,
            _selectedRange,
            _selectedNetwork,
            _isSyncing
        ) { daily, _, range, network, syncing ->
            Triple(daily, range, Triple(network, syncing, Unit))
        },
        userPreferences,
        hourlyToday
    ) { core, prefs, hourly ->
        val daily = core.first
        val range = core.second
        val network = core.third.first
        val syncing = core.third.second

        val now = System.currentTimeMillis()
        val todayStart = CycleCalculator.startOfTodayMs(now)
        val weekStart = CycleCalculator.startOfDaysAgoMs(6, now)
        val monthStart = CycleCalculator.startOfMonthMs(now)

        var todayWifi = 0L
        var todayMobile = 0L
        var weekWifi = 0L
        var weekMobile = 0L
        var monthWifi = 0L
        var monthMobile = 0L

        daily.forEach { row ->
            val total = row.rxBytes + row.txBytes
            val isWifi = row.networkType == NetworkType.WIFI.key
            val isMobile = row.networkType == NetworkType.MOBILE.key
            if (row.dayStartMs >= todayStart) {
                if (isWifi) todayWifi += total else if (isMobile) todayMobile += total
            }
            if (row.dayStartMs >= weekStart) {
                if (isWifi) weekWifi += total else if (isMobile) weekMobile += total
            }
            if (row.dayStartMs >= monthStart) {
                if (isWifi) monthWifi += total else if (isMobile) monthMobile += total
            }
        }

        val points = if (range == TimeRange.LAST_24H && hourly.isNotEmpty()) {
            hourly
        } else {
            buildChartSeries(daily, range, now)
        }
        DashboardUiState(
            todayWifiBytes = todayWifi,
            todayMobileBytes = todayMobile,
            weekWifiBytes = weekWifi,
            weekMobileBytes = weekMobile,
            monthWifiBytes = monthWifi,
            monthMobileBytes = monthMobile,
            hasRealData = daily.isNotEmpty(),
            lastSyncMs = prefs.lastSyncTimestampMs,
            isSyncing = syncing,
            selectedRange = range,
            selectedNetwork = network,
            chartPoints = points
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardUiState())

    init {
        refreshPermissions()
        syncNow()
        startLiveSpeedSampler()
        observeNetworkTransitions()
    }

    private fun startLiveSpeedSampler() {
        viewModelScope.launch {
            while (isActive) {
                if (_liveSpeed.subscriptionCount.value > 0) {
                    val snapshot = withContext(Dispatchers.IO) {
                        val status = container.connectivityMonitor.currentStatus()
                        container.trafficSampler.sample(status)
                    }
                    _liveSpeed.value = snapshot
                    _speedHistory.update { prev ->
                        (prev + snapshot.downloadBytesPerSec).takeLast(20)
                    }
                    delay(1500L)
                } else {
                    delay(2500L)
                }
            }
        }
    }

    private fun observeNetworkTransitions() {
        var prevNetwork: NetworkType? = null
        var prevVpnState: Boolean? = null
        var prevConnected: Boolean? = null
        var activeSessionId: Long? = null
        viewModelScope.launch {
            networkStatus.collect { status ->
                val now = System.currentTimeMillis()
                val prev = prevNetwork
                val networkChanged = prev == null || prev != status.activeNetwork
                if (networkChanged) {
                    activeSessionId?.let { id ->
                        container.database.networkEventDao().closeSession(id, now)
                    }
                    if (status.isConnected && status.activeNetwork != NetworkType.NONE) {
                        activeSessionId = container.database.networkEventDao().insertSession(
                            NetworkSessionEntity(
                                networkType = status.activeNetwork.key,
                                isMetered = status.isMetered,
                                startedAtMs = now
                            )
                        )
                    } else {
                        activeSessionId = null
                    }
                }
                if (prev != null && prev != status.activeNetwork) {
                    container.database.networkEventDao().insertEvent(
                        NetworkEventEntity(
                            eventType = "NETWORK_CHANGE",
                            networkType = status.activeNetwork.key,
                            details = "${prev.key} -> ${status.activeNetwork.key}"
                        )
                    )
                    container.alertEvaluator.emitNetworkTransitionAlert(prev, status.activeNetwork)
                }
                if (networkChanged || prevVpnState != status.isVpnActive || prevConnected != status.isConnected) {
                    _permissionStatus.value = withContext(Dispatchers.IO) { permissionManager.getStatus() }
                }
                prevNetwork = status.activeNetwork
                prevVpnState = status.isVpnActive
                prevConnected = status.isConnected
            }
        }
    }

    fun refreshPermissions() {
        _permissionStatus.value = permissionManager.getStatus()
    }

    fun syncNow(daysBack: Int = 30) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                refreshPermissions()
                container.usageRepository.syncUsage(daysBack = daysBack)
                container.alertEvaluator.evaluateAll()
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun selectRange(range: TimeRange) {
        _selectedRange.value = range
    }

    fun selectAppDays(days: Int) {
        _selectedAppDays.value = days
    }

    fun selectNetwork(networkType: NetworkType) {
        _selectedNetwork.value = networkType
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { container.preferences.setLanguage(language) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.preferences.setThemeMode(mode) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { container.preferences.setOnboardingCompleted(true) }
    }

    fun completePermissionSetup() {
        viewModelScope.launch { container.preferences.setPermissionSetupCompleted(true) }
    }

    fun setDailyAlertLimitBytes(bytes: Long) {
        viewModelScope.launch {
            container.preferences.setDailyAlertLimitBytes(bytes)
            container.alertEvaluator.evaluateAll()
        }
    }

    fun setAnomalyAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setAnomalyAlertsEnabled(enabled) }
    }

    fun setNetworkAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setNetworkAlertsEnabled(enabled) }
    }

    fun setSyncIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            container.preferences.setSyncIntervalMinutes(minutes)
            UsageSyncWorker.schedule(getApplication(), minutes)
        }
    }

    // Data Plans
    fun savePlan(entity: DataPlanEntity) {
        viewModelScope.launch {
            container.dataPlanRepository.savePlan(entity)
            container.alertEvaluator.evaluateAll()
        }
    }

    fun togglePlanPause(planId: Long, paused: Boolean) {
        viewModelScope.launch { container.dataPlanRepository.togglePause(planId, paused) }
    }

    fun resetPlanUsage(plan: PlanProgress) {
        viewModelScope.launch { container.dataPlanRepository.resetPlanUsage(plan) }
    }

    fun deletePlan(planId: Long) {
        viewModelScope.launch { container.dataPlanRepository.deletePlan(planId) }
    }

    // Firewall
    fun setFirewallRule(
        packageName: String,
        uid: Int,
        action: FirewallAction,
        scheduleEnabled: Boolean = false,
        scheduleStartMinutes: Int = 22 * 60,
        scheduleEndMinutes: Int = 7 * 60
    ) {
        viewModelScope.launch {
            container.firewallRepository.setRule(
                packageName = packageName,
                uid = uid,
                action = action,
                scheduleEnabled = scheduleEnabled,
                scheduleStartMinutes = scheduleStartMinutes,
                scheduleEndMinutes = scheduleEndMinutes
            )
        }
    }

    fun setFirewallMode(mode: FirewallMode) {
        viewModelScope.launch { container.firewallRepository.setMode(mode) }
    }

    fun startFirewall() {
        viewModelScope.launch { container.firewallRepository.enableFirewall() }
    }

    fun stopFirewall() {
        viewModelScope.launch { container.firewallRepository.disableFirewall() }
    }

    fun resetFirewallRules() {
        viewModelScope.launch { container.firewallRepository.resetAllRules() }
    }

    // Alerts
    fun markAlertRead(id: Long) {
        viewModelScope.launch { container.database.planAlertDao().markRead(id) }
    }

    fun markAllAlertsRead() {
        viewModelScope.launch { container.database.planAlertDao().markAllRead() }
    }

    fun clearAllAlerts() {
        viewModelScope.launch { container.database.planAlertDao().clearAll() }
    }

    // Network Diagnostics
    fun runPingTest(host: String = "1.1.1.1") {
        if (_isTestingPing.value) return
        viewModelScope.launch {
            _isTestingPing.value = true
            try {
                _pingResult.value = container.diagnosticsClient.runPing(host = host)
            } finally {
                _isTestingPing.value = false
            }
        }
    }

    fun checkReachability() {
        if (_isCheckingReachability.value) return
        viewModelScope.launch {
            _isCheckingReachability.value = true
            try {
                _reachabilityResult.value = container.diagnosticsClient.checkHttpReachability()
            } finally {
                _isCheckingReachability.value = false
            }
        }
    }

    fun runSpeedTest() {
        val currentPhase = _speedTestProgress.value?.phase
        if (currentPhase == "PING" || currentPhase == "DOWNLOAD" || currentPhase == "UPLOAD") return
        viewModelScope.launch {
            val activeNet = networkStatus.value.activeNetwork
            val result = container.diagnosticsClient.runSpeedTest { progress ->
                _speedTestProgress.value = progress
            }
            container.database.speedTestDao().insert(
                SpeedTestEntity(
                    networkType = activeNet.key,
                    downloadMbps = result.downloadMbps,
                    uploadMbps = result.uploadMbps,
                    pingMs = result.pingMs,
                    jitterMs = result.jitterMs,
                    bytesConsumed = result.bytesConsumed,
                    serverHost = result.serverHost,
                    success = result.phase == "DONE",
                    errorMessage = result.errorMessage
                )
            )
        }
    }

    // Analytics Export
    fun buildReportBundle(periodLabel: String): AnalyticsReportBundle {
        val apps = appSummaries.value
        val plans = dataPlans.value
        val dash = dashboardState.value
        return AnalyticsReportBundle(
            periodLabel = periodLabel,
            generatedAtMs = System.currentTimeMillis(),
            hasRealData = dash.hasRealData,
            totalWifiBytes = dash.monthWifiBytes,
            totalMobileBytes = dash.monthMobileBytes,
            totalForegroundBytes = apps.sumOf { it.foregroundBytes },
            totalBackgroundBytes = apps.sumOf { it.backgroundBytes },
            peakHour = peakHourToday.value,
            dailySeries = dash.chartPoints,
            topApps = apps.filter { it.totalBytes > 0L }.sortedByDescending { it.totalBytes }.take(20),
            exceededPlans = plans.filter { it.isExceeded }
        )
    }

    fun exportAndSharePdf(
        periodLabel: String,
        chooserTitle: String,
        onError: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val ok = try {
                val bundle = buildReportBundle(periodLabel)
                val file = withContext(Dispatchers.IO) { ReportExporter.exportPdf(ctx, bundle) }
                ReportExporter.shareFile(ctx, file, "application/pdf", chooserTitle)
            } catch (_: Throwable) {
                false
            }
            if (!ok) onError?.invoke()
        }
    }

    fun exportAndShareCsv(
        periodLabel: String,
        chooserTitle: String,
        onError: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val ok = try {
                val bundle = buildReportBundle(periodLabel)
                val file = withContext(Dispatchers.IO) { ReportExporter.exportCsv(ctx, bundle) }
                ReportExporter.shareFile(ctx, file, "text/csv", chooserTitle)
            } catch (_: Throwable) {
                false
            }
            if (!ok) onError?.invoke()
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch { container.usageRepository.clearUsageHistory() }
    }

    fun openUsageAccessSettings(): Boolean = permissionManager.openUsageAccessSafely()

    fun openAppInfoSettings(): Boolean = permissionManager.openAppDetailsSafely()

    fun openNotificationSettings(): Boolean = permissionManager.openNotificationSafely()

    fun openBatterySettings(): Boolean = permissionManager.openBatterySafely()

    fun prepareVpnIntent(): Intent? = android.net.VpnService.prepare(getApplication())

    fun observeAppDailyHistory(packageName: String): Flow<List<UsageDailyEntity>> =
        container.usageRepository.observeAppDaily(packageName, CycleCalculator.startOfDaysAgoMs(13))

    private fun buildChartSeries(
        dailyRows: List<UsageDailyEntity>,
        range: TimeRange,
        nowMs: Long
    ): List<UsagePoint> {
        val groupedByDay = dailyRows.groupBy { it.dayKey }
        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val numFmt = SimpleDateFormat("d/M", Locale.US)
        val monthFmt = SimpleDateFormat("MMM", Locale.getDefault())

        return when (range) {
            TimeRange.LAST_24H -> {
                val todayKey = CycleCalculator.dayEpochKey(nowMs)
                val rows = groupedByDay[todayKey].orEmpty()
                val wifi = rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.rxBytes + it.txBytes }
                val mob = rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.rxBytes + it.txBytes }
                val rx = rows.sumOf { it.rxBytes }
                val tx = rows.sumOf { it.txBytes }
                listOf(
                    UsagePoint("Wi-Fi", nowMs, wifi, 0L, rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.rxBytes }, rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.txBytes }, rows.isNotEmpty()),
                    UsagePoint("Mobile", nowMs, 0L, mob, rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.rxBytes }, rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.txBytes }, rows.isNotEmpty()),
                    UsagePoint("Total", nowMs, wifi, mob, rx, tx, rows.isNotEmpty())
                )
            }
            TimeRange.LAST_7D -> {
                (6 downTo 0).map { offset ->
                    val start = CycleCalculator.startOfDaysAgoMs(offset, nowMs)
                    val key = CycleCalculator.dayEpochKey(start)
                    val rows = groupedByDay[key].orEmpty()
                    UsagePoint(
                        label = dayFmt.format(Date(start)),
                        timestampMs = start,
                        wifiBytes = rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.rxBytes + it.txBytes },
                        mobileBytes = rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.rxBytes + it.txBytes },
                        hasData = rows.isNotEmpty()
                    )
                }
            }
            TimeRange.LAST_30D -> {
                (29 downTo 0 step 3).map { offset ->
                    var wifi = 0L
                    var mob = 0L
                    var any = false
                    for (sub in 0..2) {
                        val d = (offset - sub).coerceAtLeast(0)
                        val k = CycleCalculator.dayEpochKey(CycleCalculator.startOfDaysAgoMs(d, nowMs))
                        val rows = groupedByDay[k].orEmpty()
                        if (rows.isNotEmpty()) any = true
                        wifi += rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.rxBytes + it.txBytes }
                        mob += rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.rxBytes + it.txBytes }
                    }
                    val start = CycleCalculator.startOfDaysAgoMs(offset, nowMs)
                    UsagePoint(
                        label = numFmt.format(Date(start)),
                        timestampMs = start,
                        wifiBytes = wifi,
                        mobileBytes = mob,
                        hasData = any
                    )
                }
            }
            TimeRange.LAST_12M -> {
                val groupedMonth = dailyRows.groupBy { CycleCalculator.monthEpochKey(it.dayStartMs) }
                val cal = Calendar.getInstance()
                (11 downTo 0).map { monthsAgo ->
                    val c = (cal.clone() as Calendar).apply { add(Calendar.MONTH, -monthsAgo) }
                    val mKey = CycleCalculator.monthEpochKey(c.timeInMillis)
                    val rows = groupedMonth[mKey].orEmpty()
                    UsagePoint(
                        label = monthFmt.format(c.time),
                        timestampMs = c.timeInMillis,
                        wifiBytes = rows.filter { it.networkType == NetworkType.WIFI.key }.sumOf { it.rxBytes + it.txBytes },
                        mobileBytes = rows.filter { it.networkType == NetworkType.MOBILE.key }.sumOf { it.rxBytes + it.txBytes },
                        hasData = rows.isNotEmpty()
                    )
                }
            }
        }
    }
}
