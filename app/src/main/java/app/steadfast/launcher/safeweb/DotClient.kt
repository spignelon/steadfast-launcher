package app.steadfast.launcher.safeweb

import app.steadfast.launcher.safeweb.dns.DotProviders
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Sends the filter's lookups to one encrypted-DNS server (DNS-over-TLS, RFC 7858): each message goes out as two length bytes and the
 * wire data, over a TLS connection whose certificate must be valid for [host]. Blocking; call it from a worker thread.
 *
 * Connections are reused (opening one costs a TLS handshake): a few idle ones are kept for a short time, each used by one question at
 * a time. A connection the server has closed meanwhile is dropped and the question is asked again on a fresh one. Returns null when the
 * server can't be reached or doesn't answer: the caller then falls back to the network's DNS.
 *
 * [newSocket] gives an unconnected socket that already leaves outside the tunnel (protected, bound to the real network). [secure]
 * turns a connected socket into a TLS one; tests replace it with a plain one.
 */
class DotClient(
    val host: String,
    private val addresses: () -> List<InetAddress>,
    private val newSocket: () -> Socket,
    private val secure: (Socket, String) -> Socket = ::tls,
    private val connectMs: Int = 2_500,
    private val readMs: Int = 3_000,
    private val idleMs: Long = 20_000,
    private val maxIdle: Int = 4,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onUnreachable: () -> Unit = {},
) : Closeable {
    private class Conn(val socket: Socket, var lastUsed: Long) {
        val input = DataInputStream(socket.getInputStream().buffered())
        val output = socket.getOutputStream().buffered()
        fun close() { runCatching { socket.close() } }
    }

    private val idle = ArrayDeque<Conn>()
    @Volatile private var closed = false

    fun exchange(query: ByteArray): ByteArray? {
        if (closed || query.size > 65_535) return null
        // Once on an idle connection that may have gone stale, then on a fresh one.
        for (attempt in 0..1) {
            val taken = if (attempt == 0) takeIdle() else null
            val c = taken ?: open() ?: return null
            val reply = try { ask(c, query) } catch (e: IOException) { null } catch (e: RuntimeException) { null }
            if (reply != null) { give(c); return reply }
            c.close()
            if (taken == null) return null
        }
        return null
    }

    override fun close() {
        closed = true
        synchronized(idle) { idle.forEach { it.close() }; idle.clear() }
    }

    private fun ask(c: Conn, query: ByteArray): ByteArray? {
        c.socket.soTimeout = readMs
        c.output.write(byteArrayOf((query.size ushr 8).toByte(), query.size.toByte()))
        c.output.write(query); c.output.flush()
        // A reply for another question (never expected, as each connection carries one at a time) is not trusted.
        val len = c.input.readUnsignedShort()
        if (len < 12) return null
        val wire = ByteArray(len); c.input.readFully(wire)
        return if (UpstreamClient.matching(query, wire) != null) wire else null
    }

    private fun takeIdle(): Conn? = synchronized(idle) {
        val now = clock()
        while (idle.isNotEmpty()) {
            val c = idle.removeLast()
            if (now - c.lastUsed <= idleMs) return c
            c.close()
        }
        null
    }

    private fun give(c: Conn) {
        c.lastUsed = clock()
        synchronized(idle) {
            if (closed || idle.size >= maxIdle) { c.close(); return }
            idle.addLast(c)
        }
    }

    private fun open(): Conn? {
        val list = runCatching { addresses() }.getOrDefault(emptyList())
        for (a in list.take(3)) {
            val plain = try { newSocket() } catch (e: IOException) { continue }
            try {
                plain.connect(InetSocketAddress(a, DotProviders.PORT), connectMs)
                plain.soTimeout = readMs
                return Conn(secure(plain, host), clock())
            } catch (e: IOException) {
                runCatching { plain.close() }
            }
        }
        onUnreachable()
        return null
    }

    companion object {
        /** TLS on a connected socket, checking that the certificate is valid for [host]. Throws an IOException when it is not. */
        fun tls(plain: Socket, host: String): Socket {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val s = factory.createSocket(plain, host, DotProviders.PORT, true) as SSLSocket
            try {
                s.useClientMode = true
                val params = s.sslParameters
                params.endpointIdentificationAlgorithm = "HTTPS"
                s.sslParameters = params
                s.startHandshake()
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.session)) throw SSLPeerUnverifiedException("certificate is not valid for $host")
                return s
            } catch (e: IOException) {
                runCatching { s.close() }
                throw e
            }
        }
    }
}
