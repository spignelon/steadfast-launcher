package app.steadfast.launcher.safeweb.dns

/** One packet read from the tunnel, as much of it as the filter needs. */
sealed interface Packet {
    val version: Int
    val src: ByteArray
    val dst: ByteArray

    class Udp(override val version: Int, override val src: ByteArray, override val dst: ByteArray, val srcPort: Int, val dstPort: Int, val payload: ByteArray, val raw: ByteArray) : Packet

    class Tcp(
        override val version: Int, override val src: ByteArray, override val dst: ByteArray,
        val srcPort: Int, val dstPort: Int, val seq: Long, val ack: Long, val flags: Int, val payloadLength: Int,
    ) : Packet {
        val syn get() = flags and IpPacket.TCP_SYN != 0
        val fin get() = flags and IpPacket.TCP_FIN != 0
        val rst get() = flags and IpPacket.TCP_RST != 0
        val hasAck get() = flags and IpPacket.TCP_ACK != 0
    }

    /** Anything else (ICMP, fragments, extension headers): not handled. */
    class Other(override val version: Int, override val src: ByteArray, override val dst: ByteArray) : Packet
}

/**
 * Reading and writing the few packet shapes the DNS-only tunnel meets: UDP (the DNS questions and their answers), TCP (refused
 * with a reset) and ICMP "unreachable" (refusing UDP quickly). Every read is bounds-checked: a packet that doesn't add up is
 * null, never an exception. Checksums are not verified on the way in (the kernel may leave them to the network card) and are
 * always correct on the way out.
 */
object IpPacket {
    const val TCP_FIN = 0x01
    const val TCP_SYN = 0x02
    const val TCP_RST = 0x04
    const val TCP_ACK = 0x10
    private const val PROTO_TCP = 6
    private const val PROTO_UDP = 17
    private const val PROTO_ICMP = 1
    private const val PROTO_ICMP6 = 58

    fun parse(buf: ByteArray, len: Int): Packet? {
        if (len < 1 || len > buf.size) return null
        return when ((buf[0].toInt() ushr 4) and 0xF) {
            4 -> parse4(buf, len)
            6 -> parse6(buf, len)
            else -> null
        }
    }

    private fun parse4(b: ByteArray, len: Int): Packet? {
        if (len < 20) return null
        val ihl = (b[0].toInt() and 0xF) * 4
        val total = u16(b, 2)
        if (ihl < 20 || total < ihl || total > len) return null
        val src = b.copyOfRange(12, 16)
        val dst = b.copyOfRange(16, 20)
        val fragment = (u16(b, 6) and 0x3FFF) != 0 // more-fragments flag or a non-zero offset
        if (fragment) return Packet.Other(4, src, dst)
        return when (b[9].toInt() and 0xFF) {
            PROTO_UDP -> udp(4, b, ihl, total, src, dst)
            PROTO_TCP -> tcp(4, b, ihl, total, src, dst)
            else -> Packet.Other(4, src, dst)
        }
    }

    private fun parse6(b: ByteArray, len: Int): Packet? {
        if (len < 40) return null
        val payloadLen = u16(b, 4)
        val total = 40 + payloadLen
        if (total > len) return null
        val src = b.copyOfRange(8, 24)
        val dst = b.copyOfRange(24, 40)
        return when (b[6].toInt() and 0xFF) {
            PROTO_UDP -> udp(6, b, 40, total, src, dst)
            PROTO_TCP -> tcp(6, b, 40, total, src, dst)
            else -> Packet.Other(6, src, dst)
        }
    }

    private fun udp(v: Int, b: ByteArray, off: Int, total: Int, src: ByteArray, dst: ByteArray): Packet? {
        if (total - off < 8) return null
        val udpLen = u16(b, off + 4)
        if (udpLen < 8 || off + udpLen > total) return null
        val payload = b.copyOfRange(off + 8, off + udpLen)
        return Packet.Udp(v, src, dst, u16(b, off), u16(b, off + 2), payload, b.copyOfRange(0, total))
    }

    private fun tcp(v: Int, b: ByteArray, off: Int, total: Int, src: ByteArray, dst: ByteArray): Packet? {
        if (total - off < 20) return null
        val dataOff = ((b[off + 12].toInt() ushr 4) and 0xF) * 4
        if (dataOff < 20 || off + dataOff > total) return null
        return Packet.Tcp(v, src, dst, u16(b, off), u16(b, off + 2), u32(b, off + 4), u32(b, off + 8), b[off + 13].toInt() and 0x3F, total - off - dataOff)
    }

    // ---- building packets ----

    /** A UDP datagram from [src]:[srcPort] to [dst]:[dstPort] with [payload], as a complete IP packet. */
    fun buildUdp(version: Int, src: ByteArray, dst: ByteArray, srcPort: Int, dstPort: Int, payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val l4 = ByteArray(udpLen)
        put16(l4, 0, srcPort); put16(l4, 2, dstPort); put16(l4, 4, udpLen)
        payload.copyInto(l4, 8)
        var sum = checksum(version, src, dst, PROTO_UDP, l4)
        if (sum == 0) sum = 0xFFFF // zero means "no checksum" for UDP over IPv4 and is not allowed over IPv6
        put16(l4, 6, sum)
        return wrap(version, src, dst, PROTO_UDP, l4)
    }

    /** The reset that answers [p], or null when none is due (a reset is never answered). Makes the connection fail at once. */
    fun buildReset(p: Packet.Tcp): ByteArray? {
        if (p.rst) return null
        val l4 = ByteArray(20)
        put16(l4, 0, p.dstPort); put16(l4, 2, p.srcPort)
        val seq: Long
        val ack: Long
        val flags: Int
        if (p.hasAck) {
            seq = p.ack; ack = 0; flags = TCP_RST
        } else {
            seq = 0
            ack = (p.seq + p.payloadLength + (if (p.syn) 1 else 0) + (if (p.fin) 1 else 0)) and 0xFFFFFFFFL
            flags = TCP_RST or TCP_ACK
        }
        put32(l4, 4, seq); put32(l4, 8, ack)
        l4[12] = (5 shl 4).toByte()
        l4[13] = flags.toByte()
        put16(l4, 16, checksum(p.version, p.dst, p.src, PROTO_TCP, l4))
        return wrap(p.version, p.dst, p.src, PROTO_TCP, l4)
    }

    /** "Port unreachable" for the UDP datagram [p], so the sender gives up at once instead of waiting. */
    fun buildPortUnreachable(p: Packet.Udp): ByteArray {
        return if (p.version == 4) {
            val quoted = p.raw.copyOf(minOf(p.raw.size, ((p.raw[0].toInt() and 0xF) * 4) + 8))
            val l4 = ByteArray(8 + quoted.size)
            l4[0] = 3; l4[1] = 3
            quoted.copyInto(l4, 8)
            put16(l4, 2, plainChecksum(l4))
            wrap(4, p.dst, p.src, PROTO_ICMP, l4)
        } else {
            val quoted = p.raw.copyOf(minOf(p.raw.size, 1280 - 40 - 8))
            val l4 = ByteArray(8 + quoted.size)
            l4[0] = 1; l4[1] = 4
            quoted.copyInto(l4, 8)
            put16(l4, 2, checksum(6, p.dst, p.src, PROTO_ICMP6, l4))
            wrap(6, p.dst, p.src, PROTO_ICMP6, l4)
        }
    }

    private fun wrap(version: Int, src: ByteArray, dst: ByteArray, proto: Int, l4: ByteArray): ByteArray {
        return if (version == 4) {
            val out = ByteArray(20 + l4.size)
            out[0] = 0x45.toByte()
            put16(out, 2, out.size)
            out[8] = 64
            out[9] = proto.toByte()
            src.copyInto(out, 12); dst.copyInto(out, 16)
            put16(out, 10, plainChecksum(out.copyOf(20)))
            l4.copyInto(out, 20)
            out
        } else {
            val out = ByteArray(40 + l4.size)
            out[0] = 0x60.toByte()
            put16(out, 4, l4.size)
            out[6] = proto.toByte()
            out[7] = 64
            src.copyInto(out, 8); dst.copyInto(out, 24)
            l4.copyInto(out, 40)
            out
        }
    }

    // ---- checksums and numbers ----

    /** The Internet checksum of [data] (RFC 1071), with the checksum field itself zero. */
    fun plainChecksum(data: ByteArray): Int = fold(sum(data, 0L))

    /** The checksum of a TCP, UDP or ICMPv6 segment with its pseudo-header (RFC 768, 793, 8200). The checksum field of [l4] must be zero. */
    fun checksum(version: Int, src: ByteArray, dst: ByteArray, proto: Int, l4: ByteArray): Int {
        var s = sum(src, 0L)
        s = sum(dst, s)
        s += if (version == 4) (proto + l4.size).toLong() else (l4.size.toLong() + proto)
        s = sum(l4, s)
        return fold(s)
    }

    private fun sum(d: ByteArray, start: Long): Long {
        var s = start
        var i = 0
        while (i + 1 < d.size) { s += ((d[i].toInt() and 0xFF) shl 8 or (d[i + 1].toInt() and 0xFF)).toLong(); i += 2 }
        if (i < d.size) s += ((d[i].toInt() and 0xFF) shl 8).toLong()
        return s
    }

    private fun fold(sum: Long): Int {
        var s = sum
        while (s ushr 16 != 0L) s = (s and 0xFFFF) + (s ushr 16)
        return (s.inv() and 0xFFFF).toInt()
    }

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, o: Int) = (u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong()
    private fun put16(b: ByteArray, o: Int, v: Int) { b[o] = (v ushr 8).toByte(); b[o + 1] = v.toByte() }
    private fun put32(b: ByteArray, o: Int, v: Long) { put16(b, o, (v ushr 16).toInt() and 0xFFFF); put16(b, o + 2, v.toInt() and 0xFFFF) }
}
