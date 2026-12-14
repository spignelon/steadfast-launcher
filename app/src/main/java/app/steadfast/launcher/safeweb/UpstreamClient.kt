package app.steadfast.launcher.safeweb

import app.steadfast.launcher.safeweb.dns.DnsFilter
import java.io.DataInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Asks the phone's real DNS server on behalf of the filter. Blocking; call it from a worker thread.
 *
 * Each question gets its own socket (so a random source port) from [newUdp]/[newTcp], which on the phone are `protect()`-ed so they
 * leave outside the tunnel. A reply is only accepted when it comes from the server we asked (the socket is connected to it),
 * carries our question id and repeats our question; anything else is ignored until the time runs out. Several servers are tried
 * in turn. A truncated UDP answer is asked again over TCP.
 */
class UpstreamClient(
    private val servers: () -> List<InetSocketAddress>,
    private val newUdp: () -> DatagramSocket,
    private val newTcp: () -> Socket,
    private val perServerMs: Int = 2_000,
    private val maxServers: Int = 3,
) {
    fun exchange(query: ByteArray): ByteArray? {
        val asked = DnsFilter.parse(query) ?: return null
        for (server in servers().take(maxServers)) {
            val reply = try { viaUdp(server, query) } catch (e: IOException) { null } ?: continue
            if (!reply.truncated) return reply.wire
            val full = try { viaTcp(server, query) } catch (e: IOException) { null }
            return full ?: reply.wire
        }
        return null
    }

    private class Reply(val wire: ByteArray, val truncated: Boolean)

    private fun viaUdp(server: InetSocketAddress, query: ByteArray): Reply? {
        newUdp().use { s ->
            s.connect(server)
            s.send(DatagramPacket(query, query.size))
            val deadline = System.nanoTime() + perServerMs * 1_000_000L
            val buf = ByteArray(MAX_UDP)
            while (true) {
                val left = (deadline - System.nanoTime()) / 1_000_000L
                if (left <= 0) return null
                s.soTimeout = left.toInt().coerceAtLeast(1)
                val p = DatagramPacket(buf, buf.size)
                try { s.receive(p) } catch (e: SocketTimeoutException) { return null }
                val wire = buf.copyOf(p.length)
                val m = matching(query, wire) ?: continue
                return Reply(wire, m.header.getFlag(org.xbill.DNS.Flags.TC.toInt()))
            }
        }
    }

    private fun viaTcp(server: InetSocketAddress, query: ByteArray): ByteArray? {
        newTcp().use { s ->
            s.soTimeout = perServerMs
            s.connect(server, perServerMs)
            val out = s.getOutputStream()
            out.write(byteArrayOf((query.size ushr 8).toByte(), query.size.toByte()))
            out.write(query); out.flush()
            val din = DataInputStream(s.getInputStream())
            val len = din.readUnsignedShort()
            if (len < 12) return null
            val wire = ByteArray(len); din.readFully(wire)
            return if (matching(query, wire) != null) wire else null
        }
    }

    private fun matching(query: ByteArray, reply: ByteArray): org.xbill.DNS.Message? = Companion.matching(query, reply)

    companion object {
        private const val MAX_UDP = 4096

        /** The parsed reply when it answers [query] (same id and question), otherwise null. */
        internal fun matching(query: ByteArray, reply: ByteArray): org.xbill.DNS.Message? {
            val q = DnsFilter.parse(query) ?: return null
            val r = DnsFilter.parse(reply) ?: return null
            if (!r.header.getFlag(org.xbill.DNS.Flags.QR.toInt()) || r.header.id != q.header.id) return null
            val rq = r.question ?: return null
            val qq = q.question ?: return null
            if (rq.type != qq.type || rq.dClass != qq.dClass || !rq.name.toString().equals(qq.name.toString(), ignoreCase = true)) return null
            return r
        }
    }
}
