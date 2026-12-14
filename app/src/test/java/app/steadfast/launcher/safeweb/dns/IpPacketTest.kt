package app.steadfast.launcher.safeweb.dns

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class IpPacketTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val a4 = byteArrayOf(10, 0, 0, 2)
    private val b4 = byteArrayOf(192.toByte(), 0, 2, 2)
    private val a6 = ByteArray(16) { (it + 1).toByte() }
    private val b6 = ByteArray(16) { (0xA0 + it).toByte() }

    @Test fun checksumsMatchPublishedVectors() {
        // RFC 1071 section 3 example
        assertEquals(0x220d, IpPacket.plainChecksum(hex("0001 f203 f4f5 f6f7")))
        // the classic IPv4 header example: checksum field zeroed, expected b861
        assertEquals(0xb861, IpPacket.plainChecksum(hex("4500 0073 0000 4000 4011 0000 c0a8 0001 c0a8 00c7")))
    }

    private fun udp4(payload: ByteArray) = IpPacket.buildUdp(4, a4, b4, 40000, 53, payload)
    private fun udp6(payload: ByteArray) = IpPacket.buildUdp(6, a6, b6, 40000, 53, payload)

    @Test fun builtUdpOverIpv4RoundTripsAndChecksumsAreValid() {
        val payload = "hello dns".toByteArray()
        val raw = udp4(payload)
        assertEquals(20 + 8 + payload.size, raw.size)
        assertEquals(0, IpPacket.plainChecksum(raw.copyOf(20))) // header with its checksum folds to zero
        val l4 = raw.copyOfRange(20, raw.size)
        assertEquals(0, IpPacket.checksum(4, a4, b4, 17, l4))
        val p = IpPacket.parse(raw, raw.size) as Packet.Udp
        assertEquals(40000, p.srcPort); assertEquals(53, p.dstPort)
        assertArrayEquals(payload, p.payload); assertArrayEquals(a4, p.src); assertArrayEquals(b4, p.dst)
    }

    @Test fun builtUdpOverIpv6RoundTripsAndChecksumIsValid() {
        val payload = ByteArray(33) { it.toByte() }
        val raw = udp6(payload)
        assertEquals(40 + 8 + payload.size, raw.size)
        assertEquals(0, IpPacket.checksum(6, a6, b6, 17, raw.copyOfRange(40, raw.size)))
        val p = IpPacket.parse(raw, raw.size) as Packet.Udp
        assertEquals(6, p.version); assertArrayEquals(payload, p.payload); assertArrayEquals(b6, p.dst)
    }

    @Test fun oddLengthPayloadsGetTheRightChecksum() {
        for (n in 0..40) {
            val raw = udp4(ByteArray(n) { (it * 7).toByte() })
            assertEquals("n=$n", 0, IpPacket.checksum(4, a4, b4, 17, raw.copyOfRange(20, raw.size)))
        }
    }

    @Test fun trailingBytesBeyondTheIpLengthAreIgnored() {
        val raw = udp4("abc".toByteArray())
        val padded = raw + ByteArray(10)
        val p = IpPacket.parse(padded, padded.size) as Packet.Udp
        assertEquals(3, p.payload.size)
    }

    @Test fun fragmentsAreNotHandled() {
        val raw = udp4("abc".toByteArray())
        raw[6] = (raw[6].toInt() or 0x20).toByte() // more fragments
        assertTrue(IpPacket.parse(raw, raw.size) is Packet.Other)
        val raw2 = udp4("abc".toByteArray())
        raw2[7] = 5 // fragment offset
        assertTrue(IpPacket.parse(raw2, raw2.size) is Packet.Other)
    }

    @Test fun malformedPacketsAreNullNotExceptions() {
        assertNull(IpPacket.parse(ByteArray(0), 0))
        assertNull(IpPacket.parse(ByteArray(10), 10))
        assertNull(IpPacket.parse(byteArrayOf(0x45), 1))
        val raw = udp4("abcdef".toByteArray())
        for (cut in 0 until raw.size) assertNull("cut $cut", IpPacket.parse(raw, cut)) // any prefix is shorter than the length it claims
        val bad = raw.copyOf(); bad[2] = 0; bad[3] = 5 // total length smaller than the header
        assertNull(IpPacket.parse(bad, bad.size))
        val bad2 = raw.copyOf(); bad2[0] = 0x4F // header length 60 bytes but only 34 there
        assertNull(IpPacket.parse(bad2, bad2.size))
        val bad3 = raw.copyOf(); bad3[24] = 0xFF.toByte(); bad3[25] = 0xFF.toByte() // udp length too large
        assertNull(IpPacket.parse(bad3, bad3.size))
    }

    @Test fun randomBytesNeverThrow() {
        val rnd = Random(7)
        repeat(5000) {
            val n = rnd.nextInt(120)
            val b = ByteArray(n).also { rnd.nextBytes(it) }
            if (n > 0 && rnd.nextBoolean()) b[0] = (if (rnd.nextBoolean()) 0x45 else 0x60).toByte()
            IpPacket.parse(b, n)
        }
    }

    // ---- TCP reset ----

    private fun tcpSyn(v: Int): ByteArray {
        val src = if (v == 4) a4 else a6; val dst = if (v == 4) b4 else b6
        val l4 = ByteArray(20)
        l4[0] = 0x9C.toByte(); l4[1] = 0x40 // port 40000
        l4[2] = 0x01; l4[3] = 0xBB.toByte() // 443
        l4[7] = 100 // seq 100
        l4[12] = 0x50; l4[13] = IpPacket.TCP_SYN.toByte()
        l4[14] = 0x10
        val sum = IpPacket.checksum(v, src, dst, 6, l4)
        l4[16] = (sum ushr 8).toByte(); l4[17] = sum.toByte()
        return if (v == 4) {
            ByteArray(20 + 20).also { o ->
                o[0] = 0x45; o[3] = 40; o[8] = 64; o[9] = 6
                src.copyInto(o, 12); dst.copyInto(o, 16); l4.copyInto(o, 20)
            }
        } else {
            ByteArray(40 + 20).also { o ->
                o[0] = 0x60; o[5] = 20; o[6] = 6; o[7] = 64
                src.copyInto(o, 8); dst.copyInto(o, 24); l4.copyInto(o, 40)
            }
        }
    }

    @Test fun aSynGetsAResetThatAcknowledgesIt() {
        for (v in listOf(4, 6)) {
            val syn = tcpSyn(v)
            val p = IpPacket.parse(syn, syn.size) as Packet.Tcp
            assertTrue(p.syn); assertEquals(100L, p.seq)
            val rst = IpPacket.buildReset(p)!!
            val off = if (v == 4) 20 else 40
            val r = IpPacket.parse(rst, rst.size) as Packet.Tcp
            assertTrue("v$v rst", r.rst); assertTrue(r.hasAck)
            assertEquals(101L, r.ack); assertEquals(0L, r.seq)
            assertEquals(443, r.srcPort); assertEquals(40000, r.dstPort)
            val src = if (v == 4) b4 else b6; val dst = if (v == 4) a4 else a6
            assertArrayEquals(src, r.src); assertArrayEquals(dst, r.dst)
            assertEquals("v$v tcp checksum", 0, IpPacket.checksum(v, src, dst, 6, rst.copyOfRange(off, rst.size)))
        }
    }

    @Test fun aResetIsNeverAnsweredWithAReset() {
        val syn = tcpSyn(4)
        syn[20 + 13] = IpPacket.TCP_RST.toByte()
        val p = IpPacket.parse(syn, syn.size) as Packet.Tcp
        assertNull(IpPacket.buildReset(p))
    }

    @Test fun aSegmentWithAckGetsAResetAtItsAckNumber() {
        val syn = tcpSyn(4)
        syn[20 + 13] = (IpPacket.TCP_ACK).toByte()
        syn[20 + 11] = 77 // ack number 77
        val p = IpPacket.parse(syn, syn.size) as Packet.Tcp
        val r = IpPacket.parse(IpPacket.buildReset(p)!!, 40) as Packet.Tcp
        assertEquals(77L, r.seq); assertFalse(r.hasAck)
    }

    // ---- ICMP unreachable ----

    @Test fun portUnreachableForIpv4QuotesTheOriginalAndHasAValidChecksum() {
        val raw = udp4("query".toByteArray())
        val p = IpPacket.parse(raw, raw.size) as Packet.Udp
        val icmp = IpPacket.buildPortUnreachable(p)
        assertEquals(1, icmp[9].toInt()) // protocol ICMP
        assertEquals(0, IpPacket.plainChecksum(icmp.copyOf(20)))
        val body = icmp.copyOfRange(20, icmp.size)
        assertEquals(3, body[0].toInt()); assertEquals(3, body[1].toInt())
        assertEquals(0, IpPacket.plainChecksum(body))
        assertArrayEquals(raw.copyOf(28), body.copyOfRange(8, body.size))
        assertArrayEquals(b4, icmp.copyOfRange(12, 16)); assertArrayEquals(a4, icmp.copyOfRange(16, 20))
    }

    @Test fun portUnreachableForIpv6HasAValidChecksumAndStaysInTheMinimumMtu() {
        val raw = udp6(ByteArray(1300) { it.toByte() }.copyOf(1200))
        val p = IpPacket.parse(raw, raw.size) as Packet.Udp
        val icmp = IpPacket.buildPortUnreachable(p)
        assertTrue(icmp.size <= 1280)
        val body = icmp.copyOfRange(40, icmp.size)
        assertEquals(1, body[0].toInt()); assertEquals(4, body[1].toInt())
        assertEquals(0, IpPacket.checksum(6, b6, a6, 58, body))
    }
}
