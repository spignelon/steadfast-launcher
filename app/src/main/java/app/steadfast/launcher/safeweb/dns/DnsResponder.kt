package app.steadfast.launcher.safeweb.dns

/**
 * Turns one DNS question packet into the packet that answers it. The upstream resolver is a function, so this runs the same in
 * tests as on the phone. Never throws: any failure becomes "no answer" (the app retries) or a SERVFAIL.
 */
class DnsResponder(
    private val filter: () -> DnsFilter,
    private val upstream: suspend (ByteArray) -> ByteArray?,
    /** Largest IP packet that may go back into the tunnel (its MTU). */
    private val mtu: Int = 1500,
) {
    /** The reply packet for [q], or null when no reply should be sent. */
    suspend fun answer(q: Packet.Udp): ByteArray? {
        val f = filter()
        val wire: ByteArray = try {
            when (val a = f.judge(q.payload)) {
                DnsAction.Drop -> return null
                is DnsAction.Respond -> a.wire
                DnsAction.Forward -> upstream(q.payload) ?: f.servfail(q.payload) ?: return null
                is DnsAction.Rewrite -> upstream(a.upstreamQuery)?.let { f.complete(a, it) } ?: f.servfail(q.payload) ?: return null
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        val room = mtu - (if (q.version == 4) 20 else 40) - 8
        return IpPacket.buildUdp(q.version, q.dst, q.src, q.dstPort, q.srcPort, fit(wire, room))
    }

    /** An answer too big for the tunnel is cut down (with the "truncated" flag) instead of being lost. */
    internal fun fit(wire: ByteArray, room: Int): ByteArray {
        if (wire.size <= room) return wire
        val m = DnsFilter.parse(wire) ?: return wire.copyOf(room)
        return try { m.toWire(room) } catch (e: Exception) { wire.copyOf(room) }
    }
}
