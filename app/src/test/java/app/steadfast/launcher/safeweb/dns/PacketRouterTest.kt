package app.steadfast.launcher.safeweb.dns

import org.junit.Assert.*
import org.junit.Test

class PacketRouterTest {
    private val a = byteArrayOf(10, 0, 0, 2)
    private val b = byteArrayOf(8, 8, 8, 8)

    private fun udp(dstPort: Int, payload: ByteArray = "x".toByteArray()): Packet.Udp {
        val raw = IpPacket.buildUdp(4, a, b, 40000, dstPort, payload)
        return IpPacket.parse(raw, raw.size) as Packet.Udp
    }

    @Test fun anyUdpToPort53IsADnsQuestionNoMatterTheDestination() {
        val out = PacketRouter.route(udp(53))
        assertTrue(out is PacketRouter.Out.Query)
        assertArrayEquals(b, (out as PacketRouter.Out.Query).packet.dst)
    }

    @Test fun otherUdpIsRefusedWithPortUnreachable() {
        for (port in listOf(443, 853, 5353, 1, 65535)) {
            val out = PacketRouter.route(udp(port))
            assertTrue("port $port", out is PacketRouter.Out.Reply)
            val icmp = (out as PacketRouter.Out.Reply).bytes
            assertEquals(1, icmp[9].toInt()) // ICMP
            assertEquals(3, icmp[20].toInt()); assertEquals(3, icmp[21].toInt())
        }
    }

    @Test fun tcpIsReset() {
        val l4 = ByteArray(20).also { it[12] = 0x50; it[13] = IpPacket.TCP_SYN.toByte(); it[2] = 1; it[3] = 0xBB.toByte() }
        val raw = ByteArray(40).also { o -> o[0] = 0x45; o[3] = 40; o[8] = 64; o[9] = 6; a.copyInto(o, 12); b.copyInto(o, 16); l4.copyInto(o, 20) }
        val out = PacketRouter.route(IpPacket.parse(raw, raw.size))
        assertTrue(out is PacketRouter.Out.Reply)
        val r = IpPacket.parse((out as PacketRouter.Out.Reply).bytes, out.bytes.size) as Packet.Tcp
        assertTrue(r.rst)
    }

    @Test fun aResetAndEverythingElseGetsNoReply() {
        val l4 = ByteArray(20).also { it[12] = 0x50; it[13] = IpPacket.TCP_RST.toByte() }
        val raw = ByteArray(40).also { o -> o[0] = 0x45; o[3] = 40; o[9] = 6; a.copyInto(o, 12); b.copyInto(o, 16); l4.copyInto(o, 20) }
        assertTrue(PacketRouter.route(IpPacket.parse(raw, raw.size)) is PacketRouter.Out.None)
        assertTrue(PacketRouter.route(null) is PacketRouter.Out.None)
        val icmp = raw.copyOf().also { it[9] = 1 }
        assertTrue(PacketRouter.route(IpPacket.parse(icmp, icmp.size)) is PacketRouter.Out.None)
    }
}
