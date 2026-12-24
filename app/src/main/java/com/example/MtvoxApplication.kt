package com.example

import android.app.Application
import android.content.Context
import com.example.core.database.MtvoxDatabase
import com.example.core.permissions.PermissionManager
import com.example.core.preferences.MtvoxPreferences
import com.example.data.network.ConnectivityMonitor
import com.example.data.network.InstalledAppsProvider
import com.example.data.network.NetworkDiagnosticsClient
import com.example.data.network.NetworkStatsCollector
import com.example.data.network.TrafficStatsSampler
import com.example.data.repository.DataPlanRepository
import com.example.data.repository.FirewallRepository
import com.example.data.repository.UsageRepository
import com.example.domain.usecase.EvaluateSmartAlertsUseCase
import com.example.service.monitoring.AlertNotifier
import com.example.service.monitoring.UsageSyncWorker

class AppContainer(context: Context) {
    val database: MtvoxDatabase = MtvoxDatabase.getInstance(context)
    val preferences: MtvoxPreferences = MtvoxPreferences(context)
    val permissionManager: PermissionManager = PermissionManager(context)
    val appsProvider: InstalledAppsProvider = InstalledAppsProvider(context)
    val statsCollector: NetworkStatsCollector = NetworkStatsCollector(context, permissionManager)
    val trafficSampler: TrafficStatsSampler = TrafficStatsSampler()
    val connectivityMonitor: ConnectivityMonitor = ConnectivityMonitor(context)
    val diagnosticsClient: NetworkDiagnosticsClient = NetworkDiagnosticsClient()

    val usageRepository: UsageRepository = UsageRepository(
        db = database,
        prefs = preferences,
        appsProvider = appsProvider,
        collector = statsCollector
    )
    val dataPlanRepository: DataPlanRepository = DataPlanRepository(database)
    val firewallRepository: FirewallRepository = FirewallRepository(context, database, preferences)
    val alertEvaluator: EvaluateSmartAlertsUseCase = EvaluateSmartAlertsUseCase(
        context = context,
        db = database,
        prefs = preferences,
        planRepository = dataPlanRepository
    )
}

class MtvoxApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AlertNotifier.ensureChannels(this)
        UsageSyncWorker.schedule(this, 15)
    }
}
