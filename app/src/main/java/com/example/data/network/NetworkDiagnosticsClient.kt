package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class PingResult(
    val host: String,
    val avgPingMs: Double,
    val minPingMs: Double,
    val maxPingMs: Double,
    val jitterMs: Double,
    val packetLossPercent: Int,
    val reachable: Boolean,
    val error: String? = null
)

data class SpeedTestProgress(
    val phase: String, // "PING", "DOWNLOAD", "UPLOAD", "DONE", "ERROR"
    val progress: Float,
    val currentMbps: Double,
    val pingMs: Double = 0.0,
    val jitterMs: Double = 0.0,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val bytesConsumed: Long = 0L,
    val serverHost: String = "speed.cloudflare.com",
    val errorMessage: String? = null
)

/**
 * Real network diagnostics client using TCP socket latency checks and HTTP bandwidth probes.
 * Never executes automatically; callers always display estimated data usage warning before running.
 */
class NetworkDiagnosticsClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun runPing(
        host: String = "1.1.1.1",
        port: Int = 443,
        samples: Int = 5
    ): PingResult = withContext(Dispatchers.IO) {
        val latencies = mutableListOf<Double>()
        var failures = 0
        repeat(samples) {
            val startNs = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 2500)
                }
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                latencies.add(elapsedMs)
            } catch (_: Throwable) {
                failures++
            }
        }
        if (latencies.isEmpty()) {
            return@withContext PingResult(
                host = host,
                avgPingMs = 0.0,
                minPingMs = 0.0,
                maxPingMs = 0.0,
                jitterMs = 0.0,
                packetLossPercent = 100,
                reachable = false,
                error = "Host unreachable or offline"
            )
        }
        val avg = latencies.average()
        val jitter = if (latencies.size > 1) {
            latencies.zipWithNext { a, b -> abs(a - b) }.average()
        } else 0.0
        PingResult(
            host = host,
            avgPingMs = avg,
            minPingMs = latencies.minOrNull() ?: avg,
            maxPingMs = latencies.maxOrNull() ?: avg,
            jitterMs = jitter,
            packetLossPercent = (failures * 100) / samples,
            reachable = true
        )
    }

    suspend fun checkHttpReachability(url: String = "https://www.google.com/generate_204"): Pair<Boolean, Double> =
        withContext(Dispatchers.IO) {
            val startNs = System.nanoTime()
            try {
                val request = Request.Builder().url(url).head().build()
                client.newCall(request).execute().use { response ->
                    val ms = (System.nanoTime() - startNs) / 1_000_000.0
                    response.isSuccessful to ms
                }
            } catch (_: Throwable) {
                false to 0.0
            }
        }

    suspend fun runSpeedTest(
        downloadBytesTarget: Long = 2_000_000L, // ~2 MB light test
        uploadBytesTarget: Int = 500_000,       // ~0.5 MB light upload
        onProgress: (SpeedTestProgress) -> Unit
    ): SpeedTestProgress = withContext(Dispatchers.IO) {
        val host = "speed.cloudflare.com"
        var totalConsumed = 0L

        onProgress(SpeedTestProgress(phase = "PING", progress = 0.1f, currentMbps = 0.0, serverHost = host))
        val ping = runPing(host = "1.1.1.1", port = 443, samples = 4)
        if (!ping.reachable) {
            val err = SpeedTestProgress(
                phase = "ERROR",
                progress = 0f,
                currentMbps = 0.0,
                serverHost = host,
                errorMessage = ping.error ?: "No internet connection"
            )
            onProgress(err)
            return@withContext err
        }

        // Download phase
        var dlMbps = 0.0
        try {
            val dlUrl = "https://$host/__down?bytes=$downloadBytesTarget"
            val req = Request.Builder().url(dlUrl).build()
            val startNs = System.nanoTime()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val body = resp.body ?: throw IllegalStateException("Empty body")
                val buffer = ByteArray(16 * 1024)
                var readTotal = 0L
                val stream = body.byteStream()
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    readTotal += read
                    totalConsumed += read
                    val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                    dlMbps = (readTotal * 8.0) / elapsedSec / 1_000_000.0
                    val p = 0.15f + (readTotal.toFloat() / downloadBytesTarget.toFloat()).coerceIn(0f, 1f) * 0.45f
                    onProgress(
                        SpeedTestProgress(
                            phase = "DOWNLOAD",
                            progress = p,
                            currentMbps = dlMbps,
                            pingMs = ping.avgPingMs,
                            jitterMs = ping.jitterMs,
                            downloadMbps = dlMbps,
                            bytesConsumed = totalConsumed,
                            serverHost = host
                        )
                    )
                }
            }
        } catch (e: Throwable) {
            val err = SpeedTestProgress(
                phase = "ERROR",
                progress = 0.2f,
                currentMbps = 0.0,
                pingMs = ping.avgPingMs,
                jitterMs = ping.jitterMs,
                bytesConsumed = totalConsumed,
                serverHost = host,
                errorMessage = e.message ?: "Download probe failed"
            )
            onProgress(err)
            return@withContext err
        }

        // Upload phase
        var ulMbps = 0.0
        try {
            val payload = ByteArray(uploadBytesTarget) { 0x5A }
            val body = payload.toRequestBody("application/octet-stream".toMediaType())
            val req = Request.Builder().url("https://$host/__up").post(body).build()
            onProgress(
                SpeedTestProgress(
                    phase = "UPLOAD",
                    progress = 0.72f,
                    currentMbps = dlMbps,
                    pingMs = ping.avgPingMs,
                    jitterMs = ping.jitterMs,
                    downloadMbps = dlMbps,
                    bytesConsumed = totalConsumed,
                    serverHost = host
                )
            )
            val startNs = System.nanoTime()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            }
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            totalConsumed += uploadBytesTarget
            ulMbps = (uploadBytesTarget * 8.0) / elapsedSec / 1_000_000.0
        } catch (_: Throwable) {
            // Keep real download & ping result even if upload endpoint rejects
            ulMbps = 0.0
        }

        val done = SpeedTestProgress(
            phase = "DONE",
            progress = 1f,
            currentMbps = dlMbps,
            pingMs = ping.avgPingMs,
            jitterMs = ping.jitterMs,
            downloadMbps = dlMbps,
            uploadMbps = ulMbps,
            bytesConsumed = totalConsumed,
            serverHost = host
        )
        onProgress(done)
        done
    }

    companion object {
        const val ESTIMATED_TEST_MB = 2.5
    }
}
