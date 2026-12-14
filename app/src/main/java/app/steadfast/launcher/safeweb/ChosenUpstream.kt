package app.steadfast.launcher.safeweb

import android.util.Log
import app.steadfast.launcher.model.SafeWebSettings
import app.steadfast.launcher.safeweb.dns.DotBootstrap
import app.steadfast.launcher.safeweb.dns.DotProviders
import app.steadfast.launcher.safeweb.dns.DotTarget
import java.io.Closeable
import java.net.InetAddress
import java.net.Socket

/**
 * Where the filter sends the lookups it lets through: the provider chosen in Safe web over encrypted DNS ([DotClient]), or the
 * network's own DNS ([network]). When the provider can't be reached the lookup is answered by the network's DNS instead (so the phone
 * keeps working; the blocking is done by Steadfast and is the same either way), and the provider is left alone for [pauseMs].
 * [SafeWebState.dnsFallback] says when that is happening. Safe to call from many threads.
 */
class ChosenUpstream(
    private val network: (ByteArray) -> ByteArray?,
    private val newSocket: () -> Socket,
    private val pauseMs: Long = 10_000,
    private val clock: () -> Long = System::currentTimeMillis,
    private val debug: Boolean = false,
    private val makeClient: ((DotTarget, DotBootstrap) -> DotClient)? = null,
) : Closeable {
    @Volatile private var client: DotClient? = null
    @Volatile private var chosen: DotTarget? = null
    @Volatile private var pausedUntil = 0L

    /** Follows the settings: a changed provider replaces the connection. */
    @Synchronized fun use(s: SafeWebSettings) {
        val t = DotProviders.target(s)
        if (t == chosen && (t == null || client != null)) return
        client?.close(); client = null
        chosen = t
        pausedUntil = 0L
        SafeWebState.dnsFallback(false)
        if (t == null) return
        val boot = DotBootstrap(t.host, ask = network)
        client = makeClient?.invoke(t, boot) ?: DotClient(
            host = t.host,
            addresses = { if (t.addresses.isNotEmpty()) t.addresses.map { InetAddress.getByName(it) } else boot.addresses() },
            newSocket = newSocket,
            onUnreachable = { boot.forget() },
        )
    }

    fun exchange(query: ByteArray): ByteArray? {
        val c = client
        if (c != null && clock() >= pausedUntil) {
            // Whatever goes wrong with the provider, the lookup is still answered by the network's DNS.
            val r = try { c.exchange(query) } catch (e: Exception) { null }
            if (r != null) { SafeWebState.dnsFallback(false); return r }
            pausedUntil = clock() + pauseMs
            SafeWebState.dnsFallback(true)
            if (debug) Log.w("SteadfastSafeWeb", "${c.host} didn't answer, using the network's DNS for a while")
        }
        return network(query)
    }

    @Synchronized override fun close() { client?.close(); client = null; chosen = null; SafeWebState.dnsFallback(false) }
}
