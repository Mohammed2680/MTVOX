package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.domain.model.NetworkStatusSummary
import com.example.domain.model.NetworkType
import com.example.service.firewall.MtvoxVpnService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

class ConnectivityMonitor(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun currentStatus(): NetworkStatusSummary {
        return try {
            val active = connectivityManager.activeNetwork
                ?: return NetworkStatusSummary(activeNetwork = NetworkType.NONE, isConnected = false)
            val caps = connectivityManager.getNetworkCapabilities(active)
                ?: return NetworkStatusSummary(activeNetwork = NetworkType.NONE, isConnected = false)
            val linkProps = connectivityManager.getLinkProperties(active)

            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.MOBILE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
                else -> NetworkType.NONE
            }
            val hasVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val ourVpn = MtvoxVpnService.isRunning.value

            // When our own VPN is active, resolve underlying network from allNetworks
            val effectiveTransport = if (hasVpn && transport == NetworkType.NONE) {
                resolveUnderlyingTransport()
            } else transport

            NetworkStatusSummary(
                activeNetwork = effectiveTransport,
                isConnected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                linkDownKbps = caps.linkDownstreamBandwidthKbps.coerceAtLeast(0),
                linkUpKbps = caps.linkUpstreamBandwidthKbps.coerceAtLeast(0),
                isVpnActive = hasVpn || ourVpn,
                isForeignVpnActive = hasVpn && !ourVpn,
                interfaceName = linkProps?.interfaceName.orEmpty()
            )
        } catch (_: Throwable) {
            NetworkStatusSummary()
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveUnderlyingTransport(): NetworkType {
        return try {
            val networks = connectivityManager.allNetworks
            for (net in networks) {
                val c = connectivityManager.getNetworkCapabilities(net) ?: continue
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return NetworkType.WIFI
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return NetworkType.MOBILE
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return NetworkType.ETHERNET
            }
            NetworkType.NONE
        } catch (_: Throwable) {
            NetworkType.NONE
        }
    }

    fun observeStatus(): Flow<NetworkStatusSummary> = callbackFlow {
        trySend(currentStatus())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(currentStatus())
            }

            override fun onLost(network: Network) {
                trySend(currentStatus())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(currentStatus())
            }
        }
        try {
            connectivityManager.registerDefaultNetworkCallback(callback)
        } catch (_: Throwable) {
            trySend(NetworkStatusSummary())
        }
        awaitClose {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: Throwable) {
            }
        }
    }.distinctUntilChanged()
}
