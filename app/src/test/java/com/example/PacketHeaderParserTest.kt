package com.example

import com.example.service.firewall.PacketHeaderParser
import org.junit.Assert.*
import org.junit.Test

class PacketHeaderParserTest {

    @Test
    fun parseIpv4Tcp_extractsIpsAndPorts() {
        val packet = ByteArray(24)
        packet[0] = 0x45.toByte() // IPv4, IHL = 5 (20 bytes)
        packet[9] = 6.toByte()    // TCP
        // Src IP: 10.215.173.1
        packet[12] = 10; packet[13] = 215.toByte(); packet[14] = 173.toByte(); packet[15] = 1
        // Dst IP: 1.1.1.1
        packet[16] = 1; packet[17] = 1; packet[18] = 1; packet[19] = 1
        // Src Port: 54321 (0xD431)
        packet[20] = 0xD4.toByte(); packet[21] = 0x31
        // Dst Port: 443 (0x01BB)
        packet[22] = 0x01; packet[23] = 0xBB.toByte()

        val parsed = PacketHeaderParser.parse(packet, packet.size)
        assertNotNull(parsed)
        assertEquals(4, parsed!!.version)
        assertEquals("TCP", parsed.protocolName)
        assertEquals("10.215.173.1", parsed.srcAddress?.address?.hostAddress)
        assertEquals(54321, parsed.srcAddress?.port)
        assertEquals("1.1.1.1", parsed.dstAddress?.address?.hostAddress)
        assertEquals(443, parsed.dstAddress?.port)
    }

    @Test
    fun parseIpv6Udp_extractsAddressesAndPorts() {
        val packet = ByteArray(44)
        packet[0] = 0x60.toByte() // IPv6
        packet[6] = 17.toByte()   // UDP
        packet[23] = 1.toByte()   // ::1 src
        packet[39] = 8.toByte()   // ::8 dst
        // Src Port: 12345 (0x3039)
        packet[40] = 0x30; packet[41] = 0x39
        // Dst Port: 53 (DNS)
        packet[42] = 0x00; packet[43] = 53

        val parsed = PacketHeaderParser.parse(packet, packet.size)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.version)
        assertEquals("UDP", parsed.protocolName)
        assertEquals(12345, parsed.srcAddress?.port)
        assertEquals(53, parsed.dstAddress?.port)
    }

    @Test
    fun parseMalformedPacket_returnsNullSafely() {
        assertNull(PacketHeaderParser.parse(ByteArray(0), 0))
        assertNull(PacketHeaderParser.parse(byteArrayOf(0x45), 1))
        assertNull(PacketHeaderParser.parse(byteArrayOf(0x60, 0x00), 2))
    }
}
