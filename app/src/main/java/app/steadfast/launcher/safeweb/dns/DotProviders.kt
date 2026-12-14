package app.steadfast.launcher.safeweb.dns

import app.steadfast.launcher.model.DnsProvider
import app.steadfast.launcher.model.SafeWebSettings

/** A DNS-over-TLS server: the name its certificate must carry, and addresses to reach it without asking DNS first. */
data class DotTarget(val host: String, val addresses: List<String>)

/**
 * The encrypted-DNS providers the local filter can send its lookups to. Pure, so it is unit tested.
 *
 * The built-in providers carry their well-known addresses, so Steadfast never has to ask the filter itself where they are.
 * A custom host is looked up through the network's own DNS (see [DotBootstrap]).
 */
object DotProviders {
    const val PORT = 853

    private val cloudflare = DotTarget("one.one.one.one", listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001"))
    private val quad9 = DotTarget("dns.quad9.net", listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe", "2620:fe::9"))
    // The "unfiltered" AdGuard resolver: no ad blocking, so the only blocking is Steadfast's own list.
    private val adguard = DotTarget("unfiltered.adguard-dns.com", listOf("94.140.14.140", "94.140.14.141", "2a10:50c0::1:ff", "2a10:50c0::2:ff"))

    fun label(p: DnsProvider, customHost: String = ""): String = when (p) {
        DnsProvider.NETWORK -> "Your network's DNS"
        DnsProvider.CLOUDFLARE -> "Cloudflare"
        DnsProvider.QUAD9 -> "Quad9"
        DnsProvider.ADGUARD -> "AdGuard (no filtering)"
        DnsProvider.CUSTOM -> customHost.ifBlank { "Your own provider" }
    }

    /** The server to use for these settings, or null when the network's own DNS is used (or a custom host is missing or invalid). */
    fun target(p: DnsProvider, customHost: String): DotTarget? = when (p) {
        DnsProvider.NETWORK -> null
        DnsProvider.CLOUDFLARE -> cloudflare
        DnsProvider.QUAD9 -> quad9
        DnsProvider.ADGUARD -> adguard
        DnsProvider.CUSTOM -> cleanHost(customHost)?.let { DotTarget(it, emptyList()) }
    }

    fun target(s: SafeWebSettings): DotTarget? = target(s.dns, s.dnsHost)

    /**
     * A host name that can be used for a certificate check: letters, digits and hyphens in labels of 1 to 63 characters, at least two
     * labels, 253 characters at most. An address, a port or a path is refused. Returns the lower-case name, or null.
     */
    fun cleanHost(raw: String): String? {
        val h = raw.trim().trimEnd('.').lowercase()
        if (h.isEmpty() || h.length > 253) return null
        val labels = h.split('.')
        if (labels.size < 2) return null
        if (labels.any { it.isEmpty() || it.length > 63 || it.startsWith('-') || it.endsWith('-') || !it.all { c -> c in 'a'..'z' || c in '0'..'9' || c == '-' } }) return null
        // "1.1.1.1" is four labels of digits: that is an address, not a host name.
        if (labels.all { l -> l.all { it in '0'..'9' } }) return null
        if (labels.last().all { it in '0'..'9' }) return null
        return h
    }

    /** Settings that can't be honoured (a custom provider with a bad host) fall back to the network's DNS. */
    fun clean(s: SafeWebSettings): SafeWebSettings = when {
        s.dns == DnsProvider.CUSTOM -> cleanHost(s.dnsHost)?.let { s.copy(dnsHost = it) } ?: s.copy(dns = DnsProvider.NETWORK, dnsHost = "")
        else -> s.copy(dnsHost = "")
    }
}
