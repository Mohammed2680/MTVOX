package com.example.data.network

import android.net.TrafficStats
import android.os.SystemClock
import com.example.domain.model.LiveSpeedSnapshot
import com.example.domain.model.NetworkStatusSummary

/**
 * Computes real-time RX/TX speeds using TrafficStats deltas.
 * Handles unsupported counters (UNSUPPORTED = -1) and reboot counter resets gracefully.
 */
class TrafficStatsSampler {

    private var prevRx: Long = -1L
    private var prevTx: Long = -1L
    private var prevElapsedMs: Long = 0L

    fun sample(status: NetworkStatusSummary): LiveSpeedSnapshot {
        val wallNow = System.currentTimeMillis()
        val elapsedNow = SystemClock.elapsedRealtime()
        val rawRx = TrafficStats.getTotalRxBytes()
        val rawTx = TrafficStats.getTotalTxBytes()

        if (rawRx == TrafficStats.UNSUPPORTED.toLong() || rawTx == TrafficStats.UNSUPPORTED.toLong()) {
            return LiveSpeedSnapshot(
                downloadBytesPerSec = 0L,
                uploadBytesPerSec = 0L,
                networkType = status.activeNetwork,
                isConnected = status.isConnected,
                isVpnActive = status.isVpnActive,
                isForeignVpnActive = status.isForeignVpnActive,
                sampledAtMs = wallNow
            )
        }

        val elapsedMs = (elapsedNow - prevElapsedMs).coerceAtLeast(1L)
        val rxPerSec: Long
        val txPerSec: Long

        if (prevRx < 0L || prevTx < 0L || prevElapsedMs == 0L || rawRx < prevRx || rawTx < prevTx || elapsedNow <= prevElapsedMs) {
            // First sample or counter reset after reboot
            rxPerSec = 0L
            txPerSec = 0L
        } else {
            val deltaRx = (rawRx - prevRx).coerceAtLeast(0L)
            val deltaTx = (rawTx - prevTx).coerceAtLeast(0L)
            rxPerSec = (deltaRx * 1000L) / elapsedMs
            txPerSec = (deltaTx * 1000L) / elapsedMs
        }

        prevRx = rawRx
        prevTx = rawTx
        prevElapsedMs = elapsedNow

        return LiveSpeedSnapshot(
            downloadBytesPerSec = rxPerSec,
            uploadBytesPerSec = txPerSec,
            networkType = status.activeNetwork,
            isConnected = status.isConnected,
            isVpnActive = status.isVpnActive,
            isForeignVpnActive = status.isForeignVpnActive,
            sampledAtMs = wallNow
        )
    }

    fun readRawTotals(): Pair<Long, Long> {
        val rx = TrafficStats.getTotalRxBytes().let { if (it < 0) -1L else it }
        val tx = TrafficStats.getTotalTxBytes().let { if (it < 0) -1L else it }
        return rx to tx
    }

    fun readMobileTotals(): Pair<Long, Long> {
        val rx = TrafficStats.getMobileRxBytes().let { if (it < 0) -1L else it }
        val tx = TrafficStats.getMobileTxBytes().let { if (it < 0) -1L else it }
        return rx to tx
    }
}
