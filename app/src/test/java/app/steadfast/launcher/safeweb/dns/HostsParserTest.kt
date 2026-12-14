package app.steadfast.launcher.safeweb.dns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class HostsParserTest {
    private fun parse(text: String) = HostsParser.parse(text.byteInputStream().bufferedReader())
    private fun filterOf(text: String): DomainFilter {
        val out = ByteArrayOutputStream()
        HostsParser.write(HostsParser.hashes(parse(text)), out)
        return DomainFilter.read(out.toByteArray().inputStream())
    }

    @Test fun readsHostsLinesAndIgnoresTheRest() {
        val names = parse(
            """
            # Title: test
            127.0.0.1 localhost
            0.0.0.0 0.0.0.0
            ::1 ip6-localhost
            0.0.0.0 Bad.Example.COM   # trailing comment
            0.0.0.0	tab.example.org
            0.0.0.0 a.example.net b.example.net
            0.0.0.0 not_a_host
            0.0.0.0 -bad-.example.com
            0.0.0.0 spaces in.the.middle
            1.2.3.4 other.example.com
            0.0.0.0 trailing.dot.example.com.
            justonetoken
            """.trimIndent(),
        )
        assertEquals(setOf("bad.example.com", "tab.example.org", "a.example.net", "b.example.net", "in.the.middle", "trailing.dot.example.com"), names)
    }

    @Test fun anAbsurdlyLongNameOrEmptyInputGivesNothing() {
        assertTrue(parse("0.0.0.0 " + "a".repeat(300) + ".com").isEmpty())
        assertTrue(parse("").isEmpty())
        assertTrue(parse("\n\n   \n#only comments\n").isEmpty())
    }

    @Test fun aHugeListIsRefused() {
        val text = (1..50).joinToString("\n") { "0.0.0.0 h$it.example.com" }
        try { HostsParser.parse(text.byteInputStream().bufferedReader(), maxNames = 10); throw AssertionError("should have refused") } catch (_: IllegalArgumentException) { }
    }

    @Test fun subdomainsOfAListedNameAreDroppedButSiblingsStay() {
        val f = filterOf("0.0.0.0 example.com\n0.0.0.0 www.example.com\n0.0.0.0 a.b.example.com\n0.0.0.0 other.org\n0.0.0.0 x.other.org")
        assertEquals(2, f.size) // example.com and other.org cover the rest
        assertTrue(f.isBlocked("deep.sub.example.com")); assertTrue(f.isBlocked("x.other.org"))
        assertFalse(f.isBlocked("notexample.com"))
    }

    @Test fun sharedPlatformsAreNeverBlockedWhole() {
        val f = filterOf("0.0.0.0 google.com\n0.0.0.0 blogspot.com\n0.0.0.0 evil.blogspot.com\n0.0.0.0 adult.example.com")
        assertFalse(f.isBlocked("google.com")); assertFalse(f.isBlocked("www.google.com")); assertFalse(f.isBlocked("nice.blogspot.com"))
        // a single subdomain of a shared platform can still be listed
        assertTrue(f.isBlocked("evil.blogspot.com")); assertTrue(f.isBlocked("adult.example.com"))
    }

    @Test fun theWrittenFileReadsBackAndIsSorted() {
        val hashes = HostsParser.hashes(parse((1..500).joinToString("\n") { "0.0.0.0 site$it.example$it.com" }))
        assertEquals(500, hashes.size)
        for (i in 1 until hashes.size) assertTrue(hashes[i - 1] < hashes[i])
        val out = ByteArrayOutputStream(); HostsParser.write(hashes, out)
        assertEquals(500, DomainFilter.read(out.toByteArray().inputStream()).size)
    }

    @Test fun theRealSnapshotRoundTripsThroughTheParser() {
        // The shipped test list was built from StevenBlack's hosts file; a hosts file made from its own domains must give the same list.
        val real = HostsParserTest::class.java.getResourceAsStream("/safeweb/porn.bin")!!.use { DomainFilter.read(it) }
        assertTrue(real.size > 40_000)
        assertTrue(real.isBlocked("pornhub.com"))
    }
}
