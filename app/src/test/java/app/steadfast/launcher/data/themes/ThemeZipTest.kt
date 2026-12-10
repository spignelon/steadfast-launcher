package app.steadfast.launcher.data.themes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemeZipTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }
    private fun json(s: String = """{"id":"demo","name":"Demo"}""") = "theme.json" to s.toByteArray()
    private fun extract(bytes: ByteArray): File = ThemeZip.extract(ByteArrayInputStream(bytes), tmp.newFolder())
    private fun failure(block: () -> Unit): String = try { block(); fail("expected a ThemeException"); "" } catch (e: ThemeException) { e.message.orEmpty() }

    @Test fun aGoodZipUnpacksAndValidates() {
        val dir = extract(zip(json(), "img/bg.jpg" to ByteArray(10)))
        assertTrue(File(dir, "img/bg.jpg").isFile)
        assertEquals("demo", ThemeZip.validate(dir).id)
    }

    @Test fun aWrappingFolderIsFine() {
        val dir = extract(zip("My Theme/theme.json" to """{"id":"demo","name":"Demo"}""".toByteArray(), "My Theme/a.png" to ByteArray(3)))
        assertEquals("demo", ThemeZip.validate(dir).id)
    }

    @Test fun zipSlipIsRefused() {
        assertTrue(failure { extract(zip(json(), "../evil.png" to ByteArray(1))) }.contains("unsafe"))
        assertTrue(failure { extract(zip(json(), "a/../../evil.png" to ByteArray(1))) }.contains("unsafe"))
    }

    @Test fun codeAndOtherFilesAreRefused() {
        assertTrue(failure { extract(zip(json(), "run.sh" to ByteArray(1))) }.contains("isn't allowed"))
        assertTrue(failure { extract(zip(json(), "lib.dex" to ByteArray(1))) }.contains("isn't allowed"))
    }

    @Test fun macLeftoversAndHiddenFilesAreSkipped() {
        val dir = extract(zip(json(), "__MACOSX/._theme.json" to ByteArray(1), ".DS_Store" to ByteArray(1)))
        assertEquals("demo", ThemeZip.validate(dir).id)
    }

    @Test fun tooManyFilesAreRefused() {
        val files = (0..ThemeZip.MAX_ENTRIES).map { "f$it.txt" to ByteArray(1) }.toTypedArray()
        assertTrue(failure { extract(zip(json(), *files)) }.contains("too many"))
    }

    @Test fun anOversizeFileIsRefused() {
        assertTrue(failure { extract(zip(json(), "big.png" to ByteArray((ThemeZip.MAX_FILE + 1).toInt()))) }.contains("too big"))
    }

    @Test fun notAZipAndEmptyZipsAreRefused() {
        assertTrue(failure { extract("hello".toByteArray()) }.isNotEmpty())
        assertTrue(failure { extract(zip()) }.isNotEmpty())
    }

    @Test fun aZipWithoutThemeJsonIsRefused() {
        assertTrue(failure { extract(zip("readme.txt" to ByteArray(1))) }.contains("no theme.json"))
    }

    @Test fun badThemeJsonGivesAClearMessage() {
        assertTrue(failure { ThemeZip.validate(extract(zip("theme.json" to "{not json".toByteArray()))) }.contains("theme.json"))
        assertTrue(failure { ThemeZip.validate(extract(zip(json("""{"id":"Bad Id","name":"X"}""")))) }.contains("id"))
        assertTrue(failure { ThemeZip.validate(extract(zip(json("""{"id":"ok","name":""}""")))) }.contains("name"))
        assertTrue(failure { ThemeZip.validate(extract(zip(json("""{"format":9,"id":"ok","name":"X"}""")))) }.contains("newer version"))
    }

    @Test fun aMissingReferencedFileIsNamed() {
        val dir = extract(zip(json("""{"id":"demo","name":"Demo","logo":{"image":"logo.png"}}""")))
        assertTrue(failure { ThemeZip.validate(dir) }.contains("logo.png"))
    }

    @Test fun aReferenceThatEscapesTheThemeIsRefused() {
        val dir = extract(zip(json("""{"id":"demo","name":"Demo","logo":{"image":"../../etc/passwd"}}""")))
        assertTrue(failure { ThemeZip.validate(dir) }.contains("outside"))
    }

    @Test fun aBrokenFontOrPictureIsReported() {
        val dir = extract(zip(json("""{"id":"demo","name":"Demo","fonts":{"body":"f.ttf"},"logo":{"image":"l.png"}}"""), "f.ttf" to ByteArray(4), "l.png" to ByteArray(4)))
        assertTrue(failure { ThemeZip.validate(dir, checkFont = { false }) }.contains("font"))
        assertTrue(failure { ThemeZip.validate(dir, checkImage = { false }) }.contains("picture"))
    }
}
