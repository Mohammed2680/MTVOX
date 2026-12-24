package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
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

private data class DownloadEndpoint(
    val host: String,
    val url: String,
    val useRangeHeader: Boolean
)

/**
 * Real network diagnostics client using TCP/HTTP latency checks and multi-endpoint HTTPS probes.
 * Never fabricates results and never aborts the speed test solely because a single ICMP/TCP
 * target (such as 1.1.1.1:443) is blocked by an ISP or carrier firewall.
 */
class NetworkDiagnosticsClient {

    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            return orderIpv4First(all)
        }
    }

    private val client = OkHttpClient.Builder()
        .dns(ipv4FirstDns)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun runPing(
        host: String = "1.1.1.1",
        port: Int = 443,
        samples: Int = 5
    ): PingResult = withContext(Dispatchers.IO) {
        val cleanHost = sanitizeHost(host).ifBlank { "1.1.1.1" }
        val resolvedAddress = try {
            val addrs = ipv4FirstDns.lookup(cleanHost)
            addrs.firstOrNull()
        } catch (e: Throwable) {
            return@withContext PingResult(
                host = cleanHost,
                avgPingMs = 0.0,
                minPingMs = 0.0,
                maxPingMs = 0.0,
                jitterMs = 0.0,
                packetLossPercent = 100,
                reachable = false,
                error = describeThrowable(e)
            )
        } ?: return@withContext PingResult(
            host = cleanHost,
            avgPingMs = 0.0,
            minPingMs = 0.0,
            maxPingMs = 0.0,
            jitterMs = 0.0,
            packetLossPercent = 100,
            reachable = false,
            error = "DNS resolution failed"
        )

        val latencies = mutableListOf<Double>()
        var failures = 0
        var lastError: Throwable? = null
        repeat(samples.coerceAtLeast(1)) {
            val startNs = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(resolvedAddress, port), 3000)
                }
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                latencies.add(elapsedMs)
            } catch (t: Throwable) {
                lastError = t
                failures++
            }
        }
        if (latencies.isEmpty()) {
            return@withContext PingResult(
                host = cleanHost,
                avgPingMs = 0.0,
                minPingMs = 0.0,
                maxPingMs = 0.0,
                jitterMs = 0.0,
                packetLossPercent = 100,
                reachable = false,
                error = lastError?.let(::describeThrowable) ?: "Host unreachable or offline"
            )
        }
        val avg = latencies.average()
        val jitter = if (latencies.size > 1) {
            latencies.zipWithNext { a, b -> abs(a - b) }.average()
        } else 0.0
        PingResult(
            host = cleanHost,
            avgPingMs = avg,
            minPingMs = latencies.minOrNull() ?: avg,
            maxPingMs = latencies.maxOrNull() ?: avg,
            jitterMs = jitter,
            packetLossPercent = (failures * 100) / samples.coerceAtLeast(1),
            reachable = true
        )
    }

    suspend fun checkHttpReachability(
        url: String = "https://www.google.com/generate_204"
    ): Pair<Boolean, Double> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            url,
            "https://connectivitycheck.gstatic.com/generate_204",
            "https://cp.cloudflare.com/generate_204"
        ).distinct()

        for (candidate in candidates) {
            val startNs = System.nanoTime()
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", USER_AGENT)
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val ms = (System.nanoTime() - startNs) / 1_000_000.0
                    if (response.isSuccessful) {
                        return@withContext true to ms
                    }
                }
            } catch (_: Throwable) {
                // Try next reachability endpoint
            }
        }
        false to 0.0
    }

    suspend fun runSpeedTest(
        downloadBytesTarget: Long = 2_000_000L, // ~2 MB light test
        uploadBytesTarget: Int = 500_000,       // ~0.5 MB light upload
        onProgress: (SpeedTestProgress) -> Unit
    ): SpeedTestProgress = withContext(Dispatchers.IO) {
        var activeHost = "speed.cloudflare.com"
        var totalConsumed = 0L

        // Phase 1: Latency probe across multiple hosts without aborting if one target is blocked.
        onProgress(SpeedTestProgress(phase = "PING", progress = 0.08f, currentMbps = 0.0, serverHost = activeHost))
        val bestPing = probeBestLatency()
        var pingMs = bestPing?.avgPingMs ?: 0.0
        var jitterMs = bestPing?.jitterMs ?: 0.0

        // Phase 2: Download probe across reliable HTTPS endpoints with strict byte cap.
        val endpoints = listOf(
            DownloadEndpoint(
                host = "speed.cloudflare.com",
                url = "https://speed.cloudflare.com/__down?bytes=$downloadBytesTarget",
                useRangeHeader = false
            ),
            DownloadEndpoint(
                host = "proof.ovh.net",
                url = "https://proof.ovh.net/files/10Mb.dat",
                useRangeHeader = true
            ),
            DownloadEndpoint(
                host = "fsn1-speed.hetzner.com",
                url = "https://fsn1-speed.hetzner.com/100MB.bin",
                useRangeHeader = true
            )
        )

        var dlMbps = 0.0
        var downloadSucceeded = false
        var lastDownloadError: String? = null

        for (endpoint in endpoints) {
            activeHost = endpoint.host
            onProgress(
                SpeedTestProgress(
                    phase = "DOWNLOAD",
                    progress = 0.14f,
                    currentMbps = 0.0,
                    pingMs = pingMs,
                    jitterMs = jitterMs,
                    serverHost = activeHost
                )
            )
            try {
                val reqBuilder = Request.Builder()
                    .url(endpoint.url)
                    .header("User-Agent", USER_AGENT)
                    .header("Cache-Control", "no-cache")
                    .header("Accept-Encoding", "identity")
                if (endpoint.useRangeHeader) {
                    reqBuilder.header("Range", "bytes=0-${(downloadBytesTarget - 1).coerceAtLeast(0)}")
                }
                val req = reqBuilder.build()
                val ttfbStartNs = System.nanoTime()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    if (pingMs <= 0.0) {
                        pingMs = ((System.nanoTime() - ttfbStartNs) / 1_000_000.0).coerceAtLeast(1.0)
                    }
                    val body = resp.body ?: throw IOException("Empty response body")
                    val buffer = ByteArray(16 * 1024)
                    var readTotal = 0L
                    val stream = body.byteStream()
                    val transferStartNs = System.nanoTime()
                    while (readTotal < downloadBytesTarget) {
                        val remaining = (downloadBytesTarget - readTotal).coerceAtMost(buffer.size.toLong()).toInt()
                        val read = stream.read(buffer, 0, remaining)
                        if (read <= 0) break
                        readTotal += read
                        totalConsumed += read
                        val elapsedSec = ((System.nanoTime() - transferStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                        dlMbps = (readTotal * 8.0) / elapsedSec / 1_000_000.0
                        val p = 0.15f + (readTotal.toFloat() / downloadBytesTarget.toFloat()).coerceIn(0f, 1f) * 0.45f
                        onProgress(
                            SpeedTestProgress(
                                phase = "DOWNLOAD",
                                progress = p,
                                currentMbps = dlMbps,
                                pingMs = pingMs,
                                jitterMs = jitterMs,
                                downloadMbps = dlMbps,
                                bytesConsumed = totalConsumed,
                                serverHost = activeHost
                            )
                        )
                    }
                    if (readTotal > 0L) {
                        downloadSucceeded = true
                    } else {
                        throw IOException("Zero bytes received")
                    }
                }
                if (downloadSucceeded) break
            } catch (e: Throwable) {
                lastDownloadError = "${endpoint.host}: ${describeThrowable(e)}"
            }
        }

        if (!downloadSucceeded) {
            val err = SpeedTestProgress(
                phase = "ERROR",
                progress = 0f,
                currentMbps = 0.0,
                pingMs = pingMs,
                jitterMs = jitterMs,
                bytesConsumed = totalConsumed,
                serverHost = activeHost,
                errorMessage = lastDownloadError ?: bestPing?.error ?: "Host unreachable or offline"
            )
            onProgress(err)
            return@withContext err
        }

        // Phase 3: Upload probe (keeps valid download & ping results even if upload is rejected).
        var ulMbps = 0.0
        try {
            val payload = ByteArray(uploadBytesTarget) { 0x5A }
            val body = payload.toRequestBody("application/octet-stream".toMediaType())
            val req = Request.Builder()
                .url("https://speed.cloudflare.com/__up")
                .header("User-Agent", USER_AGENT)
                .header("Cache-Control", "no-cache")
                .header("Accept-Encoding", "identity")
                .post(body)
                .build()
            onProgress(
                SpeedTestProgress(
                    phase = "UPLOAD",
                    progress = 0.72f,
                    currentMbps = dlMbps,
                    pingMs = pingMs,
                    jitterMs = jitterMs,
                    downloadMbps = dlMbps,
                    bytesConsumed = totalConsumed,
                    serverHost = activeHost
                )
            )
            val startNs = System.nanoTime()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            }
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            totalConsumed += uploadBytesTarget
            ulMbps = (uploadBytesTarget * 8.0) / elapsedSec / 1_000_000.0
        } catch (_: Throwable) {
            ulMbps = 0.0
        }

        val done = SpeedTestProgress(
            phase = "DONE",
            progress = 1f,
            currentMbps = dlMbps,
            pingMs = pingMs,
            jitterMs = jitterMs,
            downloadMbps = dlMbps,
            uploadMbps = ulMbps,
            bytesConsumed = totalConsumed,
            serverHost = activeHost
        )
        onProgress(done)
        done
    }

    private suspend fun probeBestLatency(): PingResult? {
        val hosts = listOf(
            "speed.cloudflare.com",
            "www.google.com",
            "1.1.1.1",
            "8.8.8.8"
        )
        var lastFailed: PingResult? = null
        for (host in hosts) {
            val probe = runPing(host = host, port = 443, samples = 1)
            if (probe.reachable) {
                val full = runPing(host = host, port = 443, samples = 3)
                return if (full.reachable) full else probe
            }
            lastFailed = probe
        }
        val (httpOk, httpMs) = checkHttpReachability()
        if (httpOk && httpMs > 0.0) {
            return PingResult(
                host = "https",
                avgPingMs = httpMs,
                minPingMs = httpMs,
                maxPingMs = httpMs,
                jitterMs = 0.0,
                packetLossPercent = 0,
                reachable = true
            )
        }
        return lastFailed
    }

    private fun describeThrowable(t: Throwable): String = when (t) {
        is UnknownHostException -> "DNS lookup failed (${t.message ?: "unknown host"})"
        is SocketTimeoutException -> "Connection timed out"
        is IOException -> t.message?.takeIf { it.isNotBlank() } ?: "Network I/O error"
        else -> t.message?.takeIf { it.isNotBlank() } ?: "Host unreachable or offline"
    }

    companion object {
        const val ESTIMATED_TEST_MB = 2.5
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android) NetShield/1.0"

        internal fun sanitizeHost(raw: String): String {
            return raw.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore(':')
                .trim()
        }

        internal fun orderIpv4First(addresses: List<InetAddress>): List<InetAddress> {
            return addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
        }
    }
}
