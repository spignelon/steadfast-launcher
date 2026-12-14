package app.steadfast.launcher.safeweb

import app.steadfast.launcher.safeweb.dns.DomainFilter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class BlocklistTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var file: File

    @Before fun setUp() { Blocklist.resetForTests(); file = File(tmp.root, "safeweb/list.bin") }
    @After fun tearDown() = Blocklist.resetForTests()

    private fun hosts(n: Int, prefix: String = "adult") = (1..n).joinToString("\n") { "0.0.0.0 $prefix$it.example$it.com" }
    private fun ok(n: Int, prefix: String = "adult"): (String) -> java.io.InputStream = { hosts(n, prefix).byteInputStream() }
    private val min = Blocklist.SOURCES.first().minNames

    @Test fun aGoodDownloadIsStoredAndUsed() {
        val r = Blocklist.refresh(file, ok(min + 100))
        assertEquals(Blocklist.Result.Updated(min + 100), r)
        assertTrue(file.isFile)
        assertTrue(Blocklist.current.value!!.isBlocked("adult5.example5.com"))
        // and it survives a restart: read from disk
        Blocklist.resetForTests()
        assertNotNull(Blocklist.load(file))
    }

    @Test fun aTooSmallListIsRefusedAndNothingIsStored() {
        val r = Blocklist.refresh(file, ok(50))
        assertTrue(r is Blocklist.Result.Failed)
        assertFalse(file.exists()); assertNull(Blocklist.current.value)
    }

    @Test fun aFailedDownloadKeepsTheOldList() {
        Blocklist.refresh(file, ok(min + 10))
        val before = file.readBytes()
        val r = Blocklist.refresh(file) { throw IOException("offline") }
        assertTrue(r is Blocklist.Result.Failed)
        assertTrue(before.contentEquals(file.readBytes()))
        assertTrue(Blocklist.current.value!!.isBlocked("adult1.example1.com"))
    }

    @Test fun aListThatSuddenlyShrinksIsNotAccepted() {
        Blocklist.refresh(file, ok(min * 3))
        val before = file.readBytes()
        val r = Blocklist.refresh(file, ok(min + 1)) // less than half
        assertTrue(r is Blocklist.Result.Failed)
        assertTrue(before.contentEquals(file.readBytes()))
    }

    @Test fun aReasonableChangeIsAccepted() {
        Blocklist.refresh(file, ok(min + 1000))
        assertTrue(Blocklist.refresh(file, ok(min + 500, "newer")) is Blocklist.Result.Updated)
        assertTrue(Blocklist.current.value!!.isBlocked("newer3.example3.com"))
    }

    @Test fun garbageInTheMiddleOfADownloadIsToleratedButBinaryJunkGivesTooFewNames() {
        val r = Blocklist.refresh(file) { ByteArray(5000) { (it * 31).toByte() }.inputStream() }
        assertTrue(r is Blocklist.Result.Failed)
    }

    @Test fun aDamagedStoredFileIsDeletedAndTreatedAsMissing() {
        file.parentFile!!.mkdirs(); file.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        assertNull(Blocklist.load(file))
        assertFalse(file.exists())
    }

    @Test fun staleAfterAWeekAndMissingNeedsARefresh() {
        assertTrue(Blocklist.needsRefresh(file))
        Blocklist.refresh(file, ok(min + 1))
        assertFalse(Blocklist.needsRefresh(file))
        assertTrue(Blocklist.needsRefresh(file, now = System.currentTimeMillis() + Blocklist.STALE_MS + 1000))
    }

    @Test fun retriesAreSpacedOut() {
        assertFalse(Blocklist.mayTry(hasList = true, sinceLastAttemptMs = 60_000))
        assertTrue(Blocklist.mayTry(hasList = true, sinceLastAttemptMs = 7 * 3600_000L))
        assertFalse(Blocklist.mayTry(hasList = false, sinceLastAttemptMs = 5_000))
        assertTrue(Blocklist.mayTry(hasList = false, sinceLastAttemptMs = 31_000))
    }

    @Test fun onlyHttpsGitHubRawAddressesAreEverFetched() {
        Blocklist.checkUrl("https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts")
        for (bad in listOf("http://raw.githubusercontent.com/x", "https://evil.example.com/hosts", "file:///etc/hosts", "https://raw.githubusercontent.com.evil.com/x"))
            try { Blocklist.checkUrl(bad); throw AssertionError("should refuse $bad") } catch (_: IllegalArgumentException) { } catch (_: java.net.MalformedURLException) { }
        for (s in Blocklist.SOURCES) Blocklist.checkUrl(s.url)
    }

    @Test fun theDownloadSizeLimitStopsABigStream() {
        val big = Blocklist.LimitedInputStream(ByteArray(1000).inputStream(), 100)
        try { big.readBytes(); throw AssertionError("should have stopped") } catch (_: IOException) { }
    }
}
