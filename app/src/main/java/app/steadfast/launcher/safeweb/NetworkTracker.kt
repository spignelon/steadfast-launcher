package app.steadfast.launcher.safeweb

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Keeps track of the phone's real networks (Wi-Fi, mobile, ethernet; never a VPN) and which one is best, so the filter can ask
 * that network's own DNS servers and send its questions out through it. [onChange] is called when the best network or its DNS
 * servers change.
 */
class NetworkTracker(context: Context, private val onChange: (best: Network?) -> Unit) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val nets = LinkedHashMap<Network, Info>()
    private class Info(var caps: NetworkCapabilities?, var props: LinkProperties?)

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { synchronized(nets) { nets.getOrPut(network) { Info(null, null) } }; changed() }
        override fun onLost(network: Network) { synchronized(nets) { nets.remove(network) }; changed() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { synchronized(nets) { nets.getOrPut(network) { Info(null, null) }.caps = caps }; changed() }
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { synchronized(nets) { nets.getOrPut(network) { Info(null, null) }.props = lp }; changed() }
    }

    fun start() {
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm.registerNetworkCallback(req, callback)
    }

    fun stop() { runCatching { cm.unregisterNetworkCallback(callback) }; synchronized(nets) { nets.clear() } }

    private fun changed() = onChange(best())

    /** The network to use: a working one (validated) first, then ethernet, Wi-Fi, mobile. */
    fun best(): Network? = synchronized(nets) {
        nets.entries.maxByOrNull { (_, i) -> score(i.caps) }?.key
    }

    private fun score(c: NetworkCapabilities?): Int {
        if (c == null) return 0
        var s = 1
        if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) s += 100
        s += when {
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 30
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 20
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 10
            else -> 0
        }
        return s
    }

    /** The best network's own DNS servers, IPv4 first (they answer fastest on most networks). */
    fun servers(): List<InetSocketAddress> {
        val n = best() ?: return emptyList()
        val lp = synchronized(nets) { nets[n]?.props } ?: return emptyList()
        return lp.dnsServers.sortedBy { if (it is Inet4Address) 0 else 1 }.map { InetSocketAddress(it, 53) }
    }

    /** The first three bytes ("a.b.c") of every IPv4 address and route on the phone's real networks, to avoid reusing them for the tunnel. */
    fun usedPrefixes(): Set<String> = synchronized(nets) {
        val out = HashSet<String>()
        for (i in nets.values) {
            val lp = i.props ?: continue
            lp.linkAddresses.forEach { a -> (a.address as? Inet4Address)?.hostAddress?.substringBeforeLast('.')?.let(out::add) }
            lp.routes.forEach { r -> (r.destination?.address as? Inet4Address)?.hostAddress?.substringBeforeLast('.')?.let(out::add) }
        }
        out
    }

    fun bind(s: DatagramSocket) { best()?.let { runCatching { it.bindSocket(s) } } }
    fun bind(s: Socket) { best()?.let { runCatching { it.bindSocket(s) } } }
}
