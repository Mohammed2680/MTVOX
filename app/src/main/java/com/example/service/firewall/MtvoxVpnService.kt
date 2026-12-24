package com.example.service.firewall

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/**
 * Local-only Android VpnService firewall.
 *
 * Critical Wi-Fi & connectivity safety guarantees:
 * 1. Uses addAllowedApplication() exclusively in BOTH Blocklist and Allowlist modes so hidden
 *    Android/OEM networking, captive-portal, DNS, tethering, and Wi-Fi validation packages can
 *    NEVER enter the sinkhole tunnel (even without QUERY_ALL_PACKAGES).
 * 2. Never captures the whole device when zero apps are blocked: routes only an isolated
 *    /32 and /128 dummy address (no 0.0.0.0/0, no ::/0, no dead DNS server) so Wi-Fi stays native.
 * 3. Only verified app UIDs (>= FIRST_APPLICATION_UID) and non-protected packages are passed to
 *    addAllowedApplication(); if zero succeed, falls back to the isolated dummy route instead of
 *    accidentally capturing all apps.
 * 4. Tracks the best validated non-VPN underlying network (preferring Wi-Fi) and binds it via
 *    setUnderlyingNetworks() so Android preserves NET_CAPABILITY_VALIDATED.
 */
class MtvoxVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunnelMutex = Mutex()
    private var vpnInterface: ParcelFileDescriptor? = null
    private var readerJob: Job? = null
    private var scheduleTimerJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastAppliedNetwork: NetworkType = NetworkType.NONE
    private var lastUnderlyingNetwork: Network? = null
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
            .setSmallIcon(R.drawable.ic_stat_mtvox)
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
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshUnderlyingNetworkAndMaybeReload()
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                refreshUnderlyingNetworkAndMaybeReload()
            }

            override fun onLost(network: Network) {
                if (network == lastUnderlyingNetwork) {
                    lastUnderlyingNetwork = null
                }
                refreshUnderlyingNetworkAndMaybeReload()
            }
        }
        try {
            cm.registerNetworkCallback(request, cb)
            networkCallback = cb
        } catch (_: Throwable) {
        }
    }

    private fun refreshUnderlyingNetworkAndMaybeReload() {
        val pair = findUnderlyingNetworkPair()
        val bestNet = pair?.first
        val bestType = pair?.second ?: NetworkType.NONE
        if (bestNet != lastUnderlyingNetwork) {
            updateUnderlyingNetwork(bestNet)
        }
        if (bestType != lastAppliedNetwork && _isRunning.value) {
            scope.launch { rebuildTunnel() }
        }
    }

    private fun updateUnderlyingNetwork(network: Network?) {
        lastUnderlyingNetwork = network
        try {
            setUnderlyingNetworks(if (network != null) arrayOf(network) else null)
        } catch (_: Throwable) {
        }
    }

    private suspend fun rebuildTunnel(): Boolean = tunnelMutex.withLock {
        return try {
            val db = MtvoxDatabase.getInstance(applicationContext)
            val prefs = MtvoxPreferences(applicationContext).preferencesFlow.first()
            val mode = prefs.firewallMode
            val rules = db.firewallRuleDao().getAll()
            val apps = (db.installedAppDao().getAll().map { it.packageName } + rules.map { it.packageName }).distinct()
            val underlyingPair = findUnderlyingNetworkPair()
            val underlyingNetwork = underlyingPair?.first
            val activeNetwork = underlyingPair?.second ?: NetworkType.NONE
            lastAppliedNetwork = activeNetwork

            val candidateBlockedPackages = FirewallPolicyResolver.resolveBlockedPackages(
                allPackages = apps,
                rules = rules,
                mode = mode,
                activeNetwork = activeNetwork,
                selfPackage = packageName
            )

            // Close existing reader before recreating the TUN descriptor
            stopReaderLoop()
            val old = vpnInterface
            vpnInterface = null

            val builder = Builder()
                .setSession("MTVOX Local Firewall")
                .setMtu(1500)
                .addAddress(SINKHOLE_IPV4_CLIENT, 30)
                .addAddress(SINKHOLE_IPV6_CLIENT, 128)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            if (underlyingNetwork != null) {
                builder.setUnderlyingNetworks(arrayOf(underlyingNetwork))
            }

            // BOTH Blocklist and Allowlist modes use addAllowedApplication() exclusively for
            // verified user/app UIDs (>= FIRST_APPLICATION_UID). This ensures Android/OEM
            // Wi-Fi validation, captive portal, DNS, and system services are NEVER routed
            // into the local sinkhole — even on Android 11+ without QUERY_ALL_PACKAGES.
            val pm = packageManager
            var addedBlocked = 0
            for (pkg in candidateBlockedPackages) {
                if (FirewallPolicyResolver.isProtectedPackage(pkg, packageName)) continue
                val safeToBlock = try {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    ai.uid >= Process.FIRST_APPLICATION_UID
                } catch (_: Throwable) {
                    false
                }
                if (!safeToBlock) continue
                try {
                    builder.addAllowedApplication(pkg)
                    addedBlocked++
                } catch (_: Throwable) {
                }
            }

            val routeAllTraffic = addedBlocked > 0
            val effectiveBlockedCount = addedBlocked

            if (routeAllTraffic) {
                // Only route internet traffic for the exact blocked apps listed above.
                builder.addRoute("0.0.0.0", 0)
                builder.addRoute("::", 0)
            } else {
                // Standby safe mode: NO 0.0.0.0/0, NO ::/0, NO dead DNS server!
                // Zero real device traffic enters the TUN; Wi-Fi & Mobile remain 100% native & validated.
                builder.addRoute(SINKHOLE_IPV4_DUMMY, 32)
                builder.addRoute(SINKHOLE_IPV6_DUMMY, 128)
            }

            val pfd = builder.establish()
            old?.close()
            if (pfd == null) {
                _lastError.value = getString(R.string.firewall_error_establish)
                _isRunning.value = false
                return false
            }

            vpnInterface = pfd
            lastUnderlyingNetwork = underlyingNetwork
            try {
                setUnderlyingNetworks(if (underlyingNetwork != null) arrayOf(underlyingNetwork) else null)
            } catch (_: Throwable) {
            }

            _blockedCount.value = effectiveBlockedCount
            _isRunning.value = true
            _lastError.value = null
            _activeNetworkState.value = activeNetwork
            startSinkholeReader(pfd, db)
            scheduleInServiceBoundary(rules)
            FirewallScheduleWorker.scheduleNext(applicationContext)

            val standbyNote = if (!routeAllTraffic) ", standby" else ""
            db.networkEventDao().insertEvent(
                NetworkEventEntity(
                    eventType = "FIREWALL_STATE",
                    networkType = activeNetwork.key,
                    details = "Local firewall active (${mode.key}, $effectiveBlockedCount app(s) restricted$standbyNote)"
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

    private fun transportFromCaps(caps: NetworkCapabilities): NetworkType = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.MOBILE
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
        else -> NetworkType.NONE
    }

    private fun findUnderlyingNetworkPair(): Pair<Network, NetworkType>? {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            var validatedFallback: Pair<Network, NetworkType>? = null
            var unvalidatedFallback: Pair<Network, NetworkType>? = null
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                val type = transportFromCaps(caps)
                if (type == NetworkType.NONE) continue
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    if (type == NetworkType.WIFI) {
                        return net to type
                    }
                    if (validatedFallback == null) {
                        validatedFallback = net to type
                    }
                } else if (unvalidatedFallback == null || type == NetworkType.WIFI) {
                    unvalidatedFallback = net to type
                }
            }
            validatedFallback ?: unvalidatedFallback
        } catch (_: Throwable) {
            null
        }
    }

    override fun onRevoke() {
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
        lastUnderlyingNetwork = null
        try {
            setUnderlyingNetworks(null)
        } catch (_: Throwable) {
        }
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

        private const val SINKHOLE_IPV4_CLIENT = "10.215.173.1"
        private const val SINKHOLE_IPV4_DUMMY = "10.215.173.2"
        private const val SINKHOLE_IPV6_CLIENT = "fd00:1:fd00:1:fd00:1:fd00:1"
        private const val SINKHOLE_IPV6_DUMMY = "fd00:1:fd00:1:fd00:1:fd00:2"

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
