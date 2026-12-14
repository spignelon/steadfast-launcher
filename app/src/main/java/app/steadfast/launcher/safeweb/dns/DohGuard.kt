package app.steadfast.launcher.safeweb.dns

/**
 * What a browser or app would need to hide its look-ups from the filter: the host names of public encrypted-DNS services
 * (DNS-over-HTTPS and DNS-over-TLS), and the addresses of the big public resolvers.
 *
 * Browsers with their own "secure DNS" first look up the service's host name through the normal system DNS, so answering
 * those names with "no such host" stops it at the first step. Apps that talk to 8.8.8.8 or 1.1.1.1 directly are answered by the
 * filter itself (UDP port 53) or refused at once (TCP, which covers DoH and DoT). A list can't be complete: an unlisted
 * service reached by its address still gets through, and that is a documented limit.
 *
 * The family-filter hosts recommended for Private DNS are never listed here.
 */
object DohGuard {
    /** The host and everything below it. */
    private val hosts: List<String> = listOf(
        "use-application-dns.net", // Firefox looks this up first: "no such host" means "leave encrypted DNS off"
        "dns.google", "dns.google.com", "dns64.dns.google",
        "cloudflare-dns.com", "one.one.one.one", "1dot1dot1dot1.cloudflare-dns.com",
        "dns.quad9.net", "dns9.quad9.net", "dns10.quad9.net", "dns11.quad9.net", "dns12.quad9.net",
        "doh.opendns.com", "dns.opendns.com", "doh.familyshield.opendns.com",
        "dns.nextdns.io", "doh.nextdns.io", "dns.adguard-dns.com", "unfiltered.adguard-dns.com", "dns-unfiltered.adguard.com",
        "dns.adguard.com", "doh.cleanbrowsing.org",
        "dns.sb", "doh.dns.sb", "dot.sb", "dns.alidns.com", "doh.pub", "dot.pub", "dns.twnic.tw", "doh.libredns.gr",
        "dnsforge.de", "dns.mullvad.net", "doh.mullvad.net", "adblock.dns.mullvad.net", "base.dns.mullvad.net",
        "dns.switch.ch", "doh.applied-privacy.net", "dns.digitale-gesellschaft.ch", "odvr.nic.cz", "doh.li",
        "dns.controld.com", "freedns.controld.com", "dns0.eu", "dns.rubyfish.cn", "doh.centraleu.pi-dns.com",
        "mask.icloud.com", "mask-h2.icloud.com",
        "dns.brahma.world", "jp.tiar.app", "doh.tiar.app", "doh.xfinity.com", "doh.dnslify.com",
    )

    private val allowed: Set<String> = setOf("family.cloudflare-dns.com", "family.adguard-dns.com")

    /** True when [name] (lowercase, no trailing dot) is one of the listed services or below one, and not an allowed family host. */
    fun isBlockedHost(name: String): Boolean {
        if (name in allowed) return false
        var n = name
        while (true) {
            if (n in hostSet) return true
            val dot = n.indexOf('.')
            if (dot < 0) return false
            n = n.substring(dot + 1)
        }
    }

    private val hostSet: Set<String> = hosts.toSet()

    /** Public resolvers by address. Traffic to these is sent into the tunnel: UDP port 53 is answered by the filter, the rest is refused. */
    val resolversV4: List<String> = listOf(
        "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.0.0.2",
        "9.9.9.9", "149.112.112.112", "9.9.9.10", "149.112.112.10", "9.9.9.11", "149.112.112.11",
        "208.67.222.222", "208.67.220.220", "208.67.222.123", "208.67.220.123",
        "94.140.14.14", "94.140.15.15", "76.76.2.0", "76.76.10.0", "45.90.28.0", "45.90.30.0",
        "185.228.168.9", "185.228.169.9", "193.110.81.0", "185.253.5.0", "194.242.2.2", "91.239.100.100",
        "84.200.69.80", "84.200.70.40", "8.26.56.26", "8.20.247.20", "64.6.64.6", "64.6.65.6",
        "77.88.8.8", "77.88.8.1", "223.5.5.5", "223.6.6.6", "119.29.29.29", "180.76.76.76", "114.114.114.114", "114.114.115.115",
    )

    val resolversV6: List<String> = listOf(
        "2001:4860:4860::8888", "2001:4860:4860::8844", "2606:4700:4700::1111", "2606:4700:4700::1001",
        "2620:fe::fe", "2620:fe::9", "2620:fe::10", "2620:fe::fe:10", "2620:119:35::35", "2620:119:53::53",
        "2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff", "2a07:a8c0::", "2a07:a8c1::", "2a0d:2a00:1::2", "2a0d:2a00:2::2",
        "2001:4860:4860::6464", "2001:4860:4860::64",
    )
}
