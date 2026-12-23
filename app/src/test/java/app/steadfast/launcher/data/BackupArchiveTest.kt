package app.steadfast.launcher.data

import app.steadfast.launcher.guard.UsageDay
import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.model.TimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(dir: File, path: String, text: String) = File(dir, path).apply { parentFile!!.mkdirs(); writeText(text) }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray) = BackupArchive.read(ByteArrayInputStream(bytes), tmp.newFolder())

    @Test fun roundTripKeepsPicturesFontsAndThemes() {
        val src = tmp.newFolder("src")
        val image = file(src, "background.jpg", "picture")
        val font = file(src, "font.ttf", "letters")
        val theme = File(src, "my-theme")
        file(theme, "theme.json", "{}")
        file(theme, "art/wall.jpg", "wall")
        file(theme, "user/wallpaper.jpg", "mine")
        file(theme, ".new/leftover.png", "x")
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, """{"a":1}""", image, font, listOf(theme))
        assertTrue(BackupArchive.isZip(out.toByteArray()))

        val c = read(out.toByteArray())
        assertEquals("""{"a":1}""", c.json)
        assertEquals("picture", c.image!!.readText())
        assertEquals("letters", c.font!!.readText())
        val back = c.themes.single()
        assertEquals("my-theme", back.name)
        assertEquals("wall", File(back, "art/wall.jpg").readText())
        assertEquals("mine", File(back, "user/wallpaper.jpg").readText())
        assertFalse(File(back, ".new").exists())
    }

    @Test fun aPlainBackupHasNoFiles() {
        val c = read(zip("backup.json" to "{}"))
        assertNull(c.image)
        assertNull(c.font)
        assertTrue(c.themes.isEmpty())
    }

    @Test fun oldJsonBackupsAreNotTakenForZips() = assertFalse(BackupArchive.isZip("{\n  \"format\"".toByteArray()))

    @Test fun unsafeOrForeignZipsAreRefused() {
        for (bad in listOf(
            zip("backup.json" to "{}", "../evil.txt" to "x"),
            zip("backup.json" to "{}", "themes/a/../../evil.json" to "x"),
            zip("backup.json" to "{}", "/etc/passwd" to "x"),
            zip("readme.txt" to "not a backup"),
        )) {
            assertTrue(runCatching { read(bad) }.exceptionOrNull() is BackupArchive.Invalid)
        }
    }

    @Test fun entriesThatDontBelongAreNotUnpacked() {
        val dest = tmp.newFolder("d")
        BackupArchive.read(ByteArrayInputStream(zip("backup.json" to "{}", "themes/a/run.sh" to "x", "other/b.png" to "x", "themes/Bad Id/c.png" to "x")), dest)
        assertEquals(listOf("backup.json"), dest.walkTopDown().filter { it.isFile }.map { it.name }.toList())
    }

    @Test fun anOversizedJsonIsRefused() {
        val big = "x".repeat(BackupCodec.MAX_BYTES + 1)
        assertTrue(runCatching { read(zip("backup.json" to big)) }.exceptionOrNull() is BackupArchive.Invalid)
    }

    // ---- what a restore does with the new parts ----

    private val now = Stamp(1_000_000L, 5_000L, 3)

    @Test fun restoredFilesBringTheirSettingsBack() {
        val saved = Settings(onboarded = true, theme = ThemeSettings(background = Background.IMAGE, hasImage = true, font = AppFont.CUSTOM, customFontName = "Mine.ttf"))
        val with = BackupCodec.merge(Settings(), saved, now, freshInstall = true, restored = RestoredFiles(image = true, font = true)).theme
        assertEquals(Background.IMAGE, with.background)
        assertEquals(AppFont.CUSTOM, with.font)
        assertEquals("Mine.ttf", with.customFontName)

        val without = BackupCodec.merge(Settings(), saved, now, freshInstall = true).theme
        assertEquals(Background.GRADIENT, without.background)
        assertEquals(AppFont.SYSTEM, without.font)
    }

    @Test fun backupCarriesTimerAndUsage() {
        val b = Backup(timer = TimerState(swAccumMs = 90_000), usage = UsageDay(10L, mapOf("a" to 5L)))
        assertEquals(b, (BackupCodec.decode(BackupCodec.encode(b)) as BackupResult.Ok).backup)
    }

    @Test fun aRestoreNeverGivesAppTimeBack() {
        val today = 1_000L
        val mine = UsageDay(today, mapOf("a" to 500L, "b" to 100L))
        val merged = BackupCodec.mergeUsage(mine, UsageDay(today, mapOf("a" to 200L, "b" to 900L, "c" to 7L)), today)
        assertEquals(mapOf("a" to 500L, "b" to 900L, "c" to 7L), merged.ms)
        // After a reinstall nothing has been counted yet: today's counts come back.
        assertEquals(mapOf("a" to 200L), BackupCodec.mergeUsage(UsageDay(), UsageDay(today, mapOf("a" to 200L)), today).ms)
        // Another day's counts, or none, change nothing; negative numbers are ignored.
        assertEquals(mine, BackupCodec.mergeUsage(mine, UsageDay(today + 1, emptyMap()), today))
        assertEquals(mine, BackupCodec.mergeUsage(mine, UsageDay(today - 1, mapOf("a" to 1L)), today))
        assertEquals(mine, BackupCodec.mergeUsage(mine, UsageDay(today, mapOf("a" to -5L)), today))
        assertEquals(mine, BackupCodec.mergeUsage(mine, null, today))
    }
}
