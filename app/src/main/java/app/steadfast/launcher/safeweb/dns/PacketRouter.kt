package app.steadfast.launcher.safeweb.dns

/**
 * What to do with each packet the tunnel receives. Only traffic for the filter's own addresses (and the public resolvers it
 * takes over) ever reaches the tunnel, so everything here is either a DNS question or something to refuse quickly.
 */
object PacketRouter {
    sealed interface Out {
        /** A DNS question to answer. Any destination: a question to 8.8.8.8 is answered by the filter too. */
        class Query(val packet: Packet.Udp) : Out
        /** Send these bytes back into the tunnel at once. */
        class Reply(val bytes: ByteArray) : Out
        data object None : Out
    }

    const val DNS_PORT = 53

    fun route(p: Packet?): Out = when (p) {
        is Packet.Udp -> if (p.dstPort == DNS_PORT) Out.Query(p) else Out.Reply(IpPacket.buildPortUnreachable(p))
        // DNS over TCP, DNS-over-TLS and DNS-over-HTTPS all end here: refusing at once makes the app fall back to plain DNS.
        is Packet.Tcp -> IpPacket.buildReset(p)?.let { Out.Reply(it) } ?: Out.None
        else -> Out.None
    }
}
