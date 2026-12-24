package com.example.service.firewall

import java.net.InetAddress
import java.net.InetSocketAddress

data class ParsedPacketInfo(
    val version: Int,
    val protocol: Int,
    val protocolName: String,
    val srcAddress: InetSocketAddress?,
    val dstAddress: InetSocketAddress?
)

/**
 * Safe, bounds-checked IPv4/IPv6 + TCP/UDP header parser used by MtvoxVpnService
 * for per-app blocked packet attribution via ConnectivityManager.getConnectionOwnerUid (API 29+).
 */
object PacketHeaderParser {

    fun parse(raw: ByteArray, length: Int): ParsedPacketInfo? {
        if (length < 1) return null
        val version = (raw[0].toInt() shr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4(raw, length)
            6 -> parseIpv6(raw, length)
            else -> null
        }
    }

    private fun parseIpv4(raw: ByteArray, length: Int): ParsedPacketInfo? {
        if (length < 20) return null
        val ihlBytes = (raw[0].toInt() and 0x0F) * 4
        if (ihlBytes < 20 || length < ihlBytes) return null
        val proto = raw[9].toInt() and 0xFF
        val srcIp = try {
            InetAddress.getByAddress(raw.copyOfRange(12, 16))
        } catch (_: Throwable) { null }
        val dstIp = try {
            InetAddress.getByAddress(raw.copyOfRange(16, 20))
        } catch (_: Throwable) { null }

        var srcPort = 0
        var dstPort = 0
        if ((proto == 6 || proto == 17) && length >= ihlBytes + 4) {
            srcPort = readUInt16(raw, ihlBytes)
            dstPort = readUInt16(raw, ihlBytes + 2)
        }
        return ParsedPacketInfo(
            version = 4,
            protocol = proto,
            protocolName = protocolLabel(proto),
            srcAddress = srcIp?.let { InetSocketAddress(it, srcPort) },
            dstAddress = dstIp?.let { InetSocketAddress(it, dstPort) }
        )
    }

    private fun parseIpv6(raw: ByteArray, length: Int): ParsedPacketInfo? {
        if (length < 40) return null
        val proto = raw[6].toInt() and 0xFF
        val srcIp = try {
            InetAddress.getByAddress(raw.copyOfRange(8, 24))
        } catch (_: Throwable) { null }
        val dstIp = try {
            InetAddress.getByAddress(raw.copyOfRange(24, 40))
        } catch (_: Throwable) { null }

        var srcPort = 0
        var dstPort = 0
        if ((proto == 6 || proto == 17) && length >= 44) {
            srcPort = readUInt16(raw, 40)
            dstPort = readUInt16(raw, 42)
        }
        return ParsedPacketInfo(
            version = 6,
            protocol = proto,
            protocolName = protocolLabel(proto),
            srcAddress = srcIp?.let { InetSocketAddress(it, srcPort) },
            dstAddress = dstIp?.let { InetSocketAddress(it, dstPort) }
        )
    }

    private fun readUInt16(raw: ByteArray, offset: Int): Int {
        return ((raw[offset].toInt() and 0xFF) shl 8) or (raw[offset + 1].toInt() and 0xFF)
    }

    private fun protocolLabel(proto: Int): String = when (proto) {
        6 -> "TCP"
        17 -> "UDP"
        1, 58 -> "ICMP"
        else -> "IP"
    }
}
