package app.steadfast.launcher.safeweb.dns

import app.steadfast.launcher.model.DnsProvider
import app.steadfast.launcher.model.SafeWebSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DotProvidersTest {
    @Test fun theNetworkChoiceHasNoServer() {
        assertNull(DotProviders.target(DnsProvider.NETWORK, ""))
    }

    @Test fun everyBuiltInProviderHasAHostAndAddresses() {
        for (p in listOf(DnsProvider.CLOUDFLARE, DnsProvider.QUAD9, DnsProvider.ADGUARD)) {
            val t = DotProviders.target(p, "ignored")!!
            assertNotNull(DotProviders.cleanHost(t.host))
            assertTrue("$p needs addresses", t.addresses.size >= 2)
            // IPv4 first, so the common case connects at once.
            assertTrue(t.addresses.first().contains('.'))
        }
    }

    @Test fun aCustomHostIsCleanedAndHasNoBuiltInAddresses() {
        val t = DotProviders.target(DnsProvider.CUSTOM, "  DNS.Example.COM. ")!!
        assertEquals("dns.example.com", t.host)
        assertTrue(t.addresses.isEmpty())
    }

    @Test fun badCustomHostsAreRefused() {
        for (bad in listOf("", "  ", "localhost", "1.1.1.1", "999.1.1.1", "https://dns.example.com", "dns.example.com:853", "dns.example.com/path", "a b.com", "-a.com", "a-.com", "a..com", "exa_mple.com", ".com", "x".repeat(64) + ".com", ("a.".repeat(130)) + "com", "dns.example.123"))
            assertNull("'$bad' should be refused", DotProviders.cleanHost(bad))
    }

    @Test fun goodCustomHostsAreAccepted() {
        for (ok in listOf("dns.example.com", "one.one.one.one", "dns.quad9.net", "xn--bcher-kva.example", "a1.b2-c3.org", "dot.sub.example.co.uk"))
            assertEquals(ok, DotProviders.cleanHost(ok))
    }

    @Test fun aCustomProviderWithABadHostFallsBackToTheNetwork() {
        val s = SafeWebSettings(dns = DnsProvider.CUSTOM, dnsHost = "not a host")
        val c = DotProviders.clean(s)
        assertEquals(DnsProvider.NETWORK, c.dns)
        assertEquals("", c.dnsHost)
        assertNull(DotProviders.target(c))
    }

    @Test fun aGoodCustomHostIsKeptAndTidied() {
        val c = DotProviders.clean(SafeWebSettings(dns = DnsProvider.CUSTOM, dnsHost = "DNS.Example.com"))
        assertEquals(DnsProvider.CUSTOM, c.dns)
        assertEquals("dns.example.com", c.dnsHost)
    }

    @Test fun aStoredHostIsDroppedWhenAnotherProviderIsChosen() {
        val c = DotProviders.clean(SafeWebSettings(dns = DnsProvider.QUAD9, dnsHost = "dns.example.com"))
        assertEquals("", c.dnsHost)
    }

    @Test fun labelsAreReadable() {
        assertEquals("Cloudflare", DotProviders.label(DnsProvider.CLOUDFLARE))
        assertEquals("dns.example.com", DotProviders.label(DnsProvider.CUSTOM, "dns.example.com"))
        assertEquals("Your own provider", DotProviders.label(DnsProvider.CUSTOM, ""))
    }

    @Test fun settingsSavedByVersion141OrEarlierLoadWithTheNetworkChoice() {
        val old = """{"enabled":true,"level":"FAMILY","method":"LOCAL_VPN","strict":false,"pending":[]}"""
        val s = app.steadfast.launcher.data.AppJson.decodeFromString(SafeWebSettings.serializer(), old)
        assertEquals(DnsProvider.NETWORK, s.dns)
        assertEquals("", s.dnsHost)
    }

    @Test fun anUnknownProviderNameInAFileFallsBackToTheNetwork() {
        val odd = """{"enabled":true,"dns":"SOMETHING_NEW","dnsHost":"x"}"""
        val s = app.steadfast.launcher.data.AppJson.decodeFromString(SafeWebSettings.serializer(), odd)
        assertEquals(DnsProvider.NETWORK, s.dns)
    }
}
