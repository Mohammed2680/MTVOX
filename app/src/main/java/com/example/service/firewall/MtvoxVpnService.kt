package com.example.service.firewall

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.common.CycleCalculator
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.FirewallRuleEntity
import com.example.core.database.entity.NetworkEventEntity
import com.example.core.preferences.MtvoxPreferences
import com.example.domain.model.FirewallMode
import com.example.domain.model.NetworkType
import com.example.service.monitoring.AlertNotifier
import kotlinx.coroutines.*
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Local-only Android VpnService firewall.
 *
 * Security & Privacy design:
 * - Zero external VPN server; blocked app packets terminate locally inside the TUN sinkhole.
 * - Uses per-app addAllowedApplication (Blocklist) or addDisallowedApplication (Allowlist)
 *   so allowed apps bypass the tunnel entirely with full native IPv4/IPv6/DNS/TCP/UDP performance.
 * - Rebuilds rules cleanly when active transport changes between Wi-Fi and Mobile Data.
 * - Handles onRevoke() (conflict with another VPN) and build failures without breaking device internet.
 */
class MtvoxVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var readerJob: Job? = null
    private var scheduleTimerJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastAppliedNetwork: NetworkType = NetworkType.NONE
    private val blockedLogThrottle = ConcurrentHashMap<String, Long>()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFirewall(userInitiated = true)
                return START_NOT_STICKY
            }
            ACTION_RELOAD -> {
                if (_isRunning.value) {
                    scope.launch { rebuildTunnel() }
                }
                return START_STICKY
            }
            else -> {
                startAsForeground()
                registerTransportWatcher()
                scope.launch {
                    val ok = rebuildTunnel()
                    if (!ok) {
                        stopFirewall(userInitiated = false)
                    }
                }
                return START_STICKY
            }
        }
    }

    private fun startAsForeground() {
        AlertNotifier.ensureChannels(this)
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MtvoxVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, AlertNotifier.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.firewall_notif_title))
            .setContentText(getString(R.string.firewall_notif_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun registerTransportWatcher() {
        if (networkCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                val transport = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.MOBILE
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
                    else -> NetworkType.NONE
                }
                if (transport != lastAppliedNetwork && _isRunning.value) {
                    scope.launch { rebuildTunnel() }
                }
            }
        }
        try {
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        } catch (_: Throwable) {
        }
    }

    private suspend fun rebuildTunnel(): Boolean {
        return try {
            val db = MtvoxDatabase.getInstance(applicationContext)
            val prefs = MtvoxPreferences(applicationContext).preferencesFlow.first()
            val mode = prefs.firewallMode
            val rules = db.firewallRuleDao().getAll()
            val apps = db.installedAppDao().getAll().map { it.packageName }
            val activeNetwork = detectUnderlyingNetwork()
            lastAppliedNetwork = activeNetwork

            val selection = FirewallPolicyResolver.resolveTunnelSelection(
                allPackages = apps,
                rules = rules,
                mode = mode,
                activeNetwork = activeNetwork,
                selfPackage = packageName
            )

            // Close existing descriptor safely before recreating
            stopReaderLoop()
            val old = vpnInterface
            vpnInterface = null

            val builder = Builder()
                .setSession("MTVOX Local Firewall")
                .setMtu(1500)
                // Local-only sinkhole addresses for IPv4 and IPv6
                .addAddress("10.215.173.1", 30)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd00:1:fd00:1:fd00:1:fd00:1", 128)
                .addRoute("::", 0)
                .addDnsServer("10.215.173.2")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            if (selection.useAllowListMode) {
                // Allowlist: exempt allowed apps (plus self) from the local sinkhole
                selection.packages.forEach { pkg ->
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (_: Throwable) {
                    }
                }
                _blockedCount.value = (apps.size - selection.packages.size).coerceAtLeast(0)
            } else {
                // Blocklist: capture ONLY blocked apps into the sinkhole
                if (selection.packages.isEmpty()) {
                    // Nothing blocked right now — route a dummy disallowed state (self only allowed? No, keep self out)
                    // Only capture non-existent? Instead, add our own dummy sinkhole filter via disallowing all installed apps
                    apps.forEach { pkg ->
                        try {
                            builder.addDisallowedApplication(pkg)
                        } catch (_: Throwable) {
                        }
                    }
                } else {
                    selection.packages.forEach { pkg ->
                        try {
                            builder.addAllowedApplication(pkg)
                        } catch (_: Throwable) {
                        }
                    }
                }
                _blockedCount.value = selection.packages.size
            }

            val pfd = builder.establish()
            old?.close()
            if (pfd == null) {
                _lastError.value = getString(R.string.firewall_error_establish)
                _isRunning.value = false
                return false
            }

            vpnInterface = pfd
            _isRunning.value = true
            _lastError.value = null
            _activeNetworkState.value = activeNetwork
            startSinkholeReader(pfd, db)
            scheduleInServiceBoundary(rules)
            FirewallScheduleWorker.scheduleNext(applicationContext)

            db.networkEventDao().insertEvent(
                NetworkEventEntity(
                    eventType = "FIREWALL_STATE",
                    networkType = activeNetwork.key,
                    details = "Local firewall active (${mode.key}, ${_blockedCount.value} app(s) restricted)"
                )
            )
            true
        } catch (t: Throwable) {
            _lastError.value = t.message ?: getString(R.string.firewall_error_establish)
            _isRunning.value = false
            false
        }
    }

    /**
     * Reads blocked-app packets from the local TUN descriptor and safely drops them while logging
     * rate-limited per-app attribution (API 29+ getConnectionOwnerUid) and protocol/version telemetry.
     */
    private fun startSinkholeReader(pfd: ParcelFileDescriptor, db: MtvoxDatabase) {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val pm = packageManager
        readerJob = scope.launch {
            val buffer = ByteBuffer.allocate(32767)
            try {
                FileInputStream(pfd.fileDescriptor).use { input ->
                    val raw = buffer.array()
                    while (isActive) {
                        val length = input.read(raw)
                        if (length <= 0) {
                            delay(25)
                            continue
                        }
                        val parsed = PacketHeaderParser.parse(raw, length) ?: continue
                        val resolved = resolveOwnerApp(cm, pm, parsed)
                        val pkg = resolved?.first
                        val appLabel = resolved?.second
                        val dstPort = parsed.dstAddress?.port ?: 0
                        val key = "${pkg ?: "unknown"}-v${parsed.version}-${parsed.protocolName}"
                        val now = System.currentTimeMillis()
                        val lastLogged = blockedLogThrottle[key] ?: 0L
                        if (now - lastLogged >= 15_000L) {
                            blockedLogThrottle[key] = now
                            val portSuffix = if (dstPort > 0) " :$dstPort" else ""
                            val targetName = appLabel ?: pkg ?: "IPv${parsed.version}"
                            db.networkEventDao().insertEvent(
                                NetworkEventEntity(
                                    eventType = "FIREWALL_BLOCKED",
                                    packageName = pkg,
                                    networkType = lastAppliedNetwork.key,
                                    details = "Blocked $targetName (IPv${parsed.version} ${parsed.protocolName}$portSuffix, $length B)"
                                )
                            )
                        }
                        // Packet is intentionally dropped locally (never forwarded to any external server)
                    }
                }
            } catch (_: Throwable) {
                // Expected when descriptor closes on reload/stop
            }
        }
    }

    private fun resolveOwnerApp(
        cm: ConnectivityManager,
        pm: android.content.pm.PackageManager,
        parsed: ParsedPacketInfo
    ): Pair<String, String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (parsed.protocol != 6 && parsed.protocol != 17) return null
        val src = parsed.srcAddress ?: return null
        val dst = parsed.dstAddress ?: return null
        return try {
            val uid = cm.getConnectionOwnerUid(parsed.protocol, src, dst)
            if (uid <= 0) return null
            val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return null
            val label = try {
                val ai = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(ai).toString().ifBlank { pkg }
            } catch (_: Throwable) {
                pkg
            }
            pkg to label
        } catch (_: Throwable) {
            null
        }
    }

    private fun scheduleInServiceBoundary(rules: List<FirewallRuleEntity>) {
        scheduleTimerJob?.cancel()
        scheduleTimerJob = null
        val windows = rules
            .filter { it.scheduleEnabled }
            .map { it.scheduleStartMinutes to it.scheduleEndMinutes }
        val minutesUntil = CycleCalculator.minutesUntilNextScheduleTransition(
            nowMinutesOfDay = FirewallPolicyResolver.currentMinutesOfDay(),
            windows = windows
        ) ?: return
        val currentSeconds = Calendar.getInstance().get(Calendar.SECOND)
        val delayMs = (minutesUntil * 60_000L - currentSeconds * 1_000L + 1_500L).coerceAtLeast(2_000L)
        scheduleTimerJob = scope.launch {
            delay(delayMs)
            if (_isRunning.value) {
                rebuildTunnel()
            }
        }
    }

    private fun stopReaderLoop() {
        readerJob?.cancel()
        readerJob = null
        scheduleTimerJob?.cancel()
        scheduleTimerJob = null
    }

    private fun detectUnderlyingNetwork(): NetworkType {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return NetworkType.WIFI
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return NetworkType.MOBILE
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return NetworkType.ETHERNET
            }
            NetworkType.NONE
        } catch (_: Throwable) {
            NetworkType.NONE
        }
    }

    override fun onRevoke() {
        // Another VPN app claimed the system VPN slot
        scope.launch {
            val db = MtvoxDatabase.getInstance(applicationContext)
            db.networkEventDao().insertEvent(
                NetworkEventEntity(
                    eventType = "FIREWALL_CONFLICT",
                    networkType = lastAppliedNetwork.key,
                    details = "Local firewall stopped because another VPN app became active."
                )
            )
            MtvoxPreferences(applicationContext).setFirewallEnabled(false)
            AlertNotifier.showAlert(
                context = applicationContext,
                title = getString(R.string.alert_vpn_conflict_title),
                message = getString(R.string.alert_vpn_conflict_body),
                channelId = AlertNotifier.CHANNEL_ALERTS
            )
        }
        stopFirewall(userInitiated = false)
        super.onRevoke()
    }

    override fun onDestroy() {
        stopFirewall(userInitiated = false)
        scope.cancel()
        super.onDestroy()
    }

    private fun stopFirewall(userInitiated: Boolean) {
        stopReaderLoop()
        try {
            networkCallback?.let {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(it)
            }
        } catch (_: Throwable) {
        }
        networkCallback = null
        try {
            vpnInterface?.close()
        } catch (_: Throwable) {
        }
        vpnInterface = null
        _isRunning.value = false
        _blockedCount.value = 0
        if (userInitiated) {
            scope.launch {
                MtvoxPreferences(applicationContext).setFirewallEnabled(false)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_START = "com.aistudio.mtvox.dataguard.FIREWALL_START"
        const val ACTION_STOP = "com.aistudio.mtvox.dataguard.FIREWALL_STOP"
        const val ACTION_RELOAD = "com.aistudio.mtvox.dataguard.FIREWALL_RELOAD"
        private const val NOTIFICATION_ID = 4101

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _blockedCount = MutableStateFlow(0)
        val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        private val _activeNetworkState = MutableStateFlow(NetworkType.NONE)
        val activeNetworkState: StateFlow<NetworkType> = _activeNetworkState.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, MtvoxVpnService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MtvoxVpnService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }

        fun reload(context: Context) {
            if (_isRunning.value) {
                val intent = Intent(context, MtvoxVpnService::class.java).apply { action = ACTION_RELOAD }
                context.startService(intent)
            }
        }
    }
}
