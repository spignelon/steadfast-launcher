package app.steadfast.launcher.safeweb.dns

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class DomainFilterTest {
    private val f = DomainFilter.of("example.com", "bad.example.org", "xn--80ak6aa92e.com")

    @Test fun hashMatchesThePythonBuilder() {
        // Values computed by tools/blocklist/build.py's fnv1a64; the two readers must agree or the asset is useless.
        assertEquals(6298361471204529350L, DomainFilter.hash("example.com"))
        assertEquals(-5518577871501868968L, DomainFilter.hash("pornhub.com"))
        assertEquals(-3750763034362895579L, DomainFilter.hash(""))
    }

    @Test fun listedNameAndEverySubdomainAreBlocked() {
        assertTrue(f.isBlocked("example.com"))
        assertTrue(f.isBlocked("www.example.com"))
        assertTrue(f.isBlocked("a.b.c.example.com"))
        assertTrue(f.isBlocked("bad.example.org"))
        assertTrue(f.isBlocked("x.bad.example.org"))
        assertTrue(f.isBlocked("xn--80ak6aa92e.com"))
    }

    @Test fun parentsAndSiblingsAreNotBlocked() {
        assertFalse(f.isBlocked("example.org"))
        assertFalse(f.isBlocked("good.example.org"))
        assertFalse(f.isBlocked("org"))
        assertFalse(f.isBlocked("com"))
    }

    @Test fun onlyWholeLabelsMatch() {
        assertFalse(f.isBlocked("notexample.com"))
        assertFalse(f.isBlocked("myexample.com"))
        assertFalse(f.isBlocked("example.com.evil.net"))
        assertFalse(f.isBlocked("example.company"))
    }

    @Test fun caseAndTrailingDotDontMatter() {
        assertTrue(f.isBlocked("WWW.Example.COM."))
        assertTrue(f.isBlocked("EXAMPLE.com"))
    }

    @Test fun oddInputsAreNeverBlockedAndNeverThrow() {
        for (s in listOf("", ".", "..", "a..b", ".example", "x".repeat(300), "éxample.com", "example.com\u0000")) {
            f.isBlocked(s)
        }
        assertFalse(f.isBlocked(""))
        assertFalse(f.isBlocked("."))
    }

    @Test fun aSingleLabelEntryNeverBlocksAWholeTld() {
        val tld = DomainFilter.of("com")
        assertFalse(tld.isBlocked("anything.com"))
    }

    @Test fun readsWhatTheBuilderWrites() {
        val hashes = listOf(5L, 9L, 700L)
        val bytes = ByteArrayOutputStream().also { o ->
            DataOutputStream(o).apply { write("SWBL".toByteArray()); writeInt(1); writeInt(3); hashes.forEach { writeLong(it) } }
        }.toByteArray()
        assertEquals(3, DomainFilter.read(ByteArrayInputStream(bytes)).size)
    }

    @Test fun refusesBrokenFiles() {
        fun file(magic: String, ver: Int, count: Int, vararg v: Long) = ByteArrayOutputStream().also { o ->
            DataOutputStream(o).apply { write(magic.toByteArray()); writeInt(ver); writeInt(count); v.forEach { writeLong(it) } }
        }.toByteArray()
        assertThrows { DomainFilter.read(ByteArrayInputStream(file("NOPE", 1, 0))) }
        assertThrows { DomainFilter.read(ByteArrayInputStream(file("SWBL", 2, 0))) }
        assertThrows { DomainFilter.read(ByteArrayInputStream(file("SWBL", 1, 2, 9L, 3L))) } // not sorted
        assertThrows { DomainFilter.read(ByteArrayInputStream(file("SWBL", 1, 3, 1L))) } // truncated
        assertThrows { DomainFilter.read(ByteArrayInputStream(file("SWBL", 1, -1))) }
    }

    private fun assertThrows(block: () -> Unit) {
        try { block(); fail("expected an exception") } catch (e: AssertionError) { throw e } catch (_: Exception) { }
    }

    // ---- a real snapshot of the list (src/test/resources/safeweb/porn.bin, from StevenBlack's porn-only hosts file; the app downloads its own) ----

    private val asset: DomainFilter by lazy { DomainFilterTest::class.java.getResourceAsStream("/safeweb/porn.bin")!!.use { DomainFilter.read(it) } }

    @Test fun aRealSnapshotOfTheListIsLargeAndBlocksKnownAdultSites() {
        assertTrue("list size ${asset.size}", asset.size > 40_000)
        for (d in listOf("pornhub.com", "www.pornhub.com", "xvideos.com", "cdn.xvideos.com", "xnxx.com", "xhamster.com", "onlyfans.com", "redtube.com"))
            assertTrue("$d should be blocked", asset.isBlocked(d))
    }

    @Test fun aRealSnapshotLeavesPopularSitesAlone() {
        val ok = ("google.com youtube.com facebook.com instagram.com twitter.com x.com reddit.com wikipedia.org amazon.com netflix.com " +
            "github.com stackoverflow.com microsoft.com apple.com linkedin.com whatsapp.com telegram.org t.me bing.com yahoo.com " +
            "duckduckgo.com cloudflare.com tumblr.com pinterest.com twitch.tv discord.com spotify.com medium.com quora.com imgur.com " +
            "giphy.com flickr.com deviantart.com patreon.com bbc.com cnn.com nytimes.com theguardian.com steamcommunity.com " +
            "archive.org dropbox.com blogspot.com wordpress.com blogger.com ytimg.com googlevideo.com fbcdn.net twimg.com redd.it " +
            "paypal.com ebay.com mozilla.org brave.com proton.me gmail.com outlook.com zoom.us slack.com notion.so figma.com canva.com " +
            "coursera.org khanacademy.org udemy.com edx.org nptel.ac.in steadfast.ujjawalsaini.com family.cloudflare-dns.com " +
            "ocw.mit.edu en.wikipedia.org docs.google.com play.google.com maps.google.com openstreetmap.org").split(" ")
        for (d in ok) assertFalse("$d must not be blocked", asset.isBlocked(d))
    }
}
