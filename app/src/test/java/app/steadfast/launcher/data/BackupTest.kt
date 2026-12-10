package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.CardType
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureSettings
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.model.Task
import app.steadfast.launcher.model.ThemeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val now = Stamp(1_000_000L, 5_000L, 3)
    private val old = Stamp(1L, 1L, 3)
    private fun app(n: Int) = AppRef("pkg$n", "pkg$n.Main", 0, "App $n")

    private fun settings(limit: Int = 8, apps: Int = 4, id: String = "personal") = Settings(
        onboarded = true,
        profiles = listOf(Profile(id = id, name = "Personal", apps = (1..apps).map(::app), limit = limit, lock = LimitLock(old))),
        activeProfile = id,
    )

    @Test fun roundTripKeepsEverything() {
        val b = Backup(
            exportedAt = 42L,
            settings = settings().copy(gestures = GestureSettings(doubleTap = GestureAction(GestureType.LOCK))),
            tasks = listOf(Task("t1", "Pay rent", dueDay = 20000L)),
            notes = listOf(Note("n1", "Groceries", "Milk", pinned = true, updated = 7)),
        )
        val back = (BackupCodec.decode(BackupCodec.encode(b)) as BackupResult.Ok).backup
        assertEquals(b, back)
    }

    @Test fun rejectsJunkAndWrongFiles() {
        assertTrue(BackupCodec.decode("not json") is BackupResult.Invalid)
        assertTrue(BackupCodec.decode("{}") is BackupResult.Invalid)
        assertTrue(BackupCodec.decode("""{"format":"something-else","version":1}""") is BackupResult.Invalid)
        assertTrue(BackupCodec.decode("[1,2,3]") is BackupResult.Invalid)
    }

    @Test fun rejectsNewerVersions() {
        val r = BackupCodec.decode("""{"format":"steadfast-backup","version":99}""")
        assertTrue(r is BackupResult.Invalid)
        assertTrue((r as BackupResult.Invalid).reason.contains("newer"))
    }

    @Test fun toleratesUnknownKeysFromFutureMinorVersions() {
        val text = BackupCodec.encode(Backup()).replace("\"version\": 1", "\"version\": 1,\n  \"brandNewField\": true")
        assertTrue(BackupCodec.decode(text) is BackupResult.Ok)
    }

    @Test fun oversizeInputIsRefused() {
        assertTrue(BackupCodec.decode("x".repeat(BackupCodec.MAX_BYTES + 1)) is BackupResult.Invalid)
    }

    @Test fun freshInstallTakesBackupAsIsWithAFreshLock() {
        val backup = settings(limit = 12, apps = 12)
        val merged = BackupCodec.merge(Settings(), backup, now, freshInstall = true)
        assertTrue(merged.onboarded)
        assertEquals(12, merged.profile.limit)
        assertEquals(12, merged.profile.apps.size)
        assertEquals(now, merged.profile.lock!!.changed)
    }

    @Test fun existingInstallCannotRaiseTheLimitByRestoring() {
        val current = settings(limit = 6, apps = 6)
        val merged = BackupCodec.merge(current, settings(limit = 15, apps = 15), now, freshInstall = false)
        assertEquals(6, merged.profile.limit)
        assertEquals(6, merged.profile.apps.size)
        assertEquals(old, merged.profile.lock!!.changed) // the existing lock is kept, not reset
    }

    @Test fun existingInstallMayLowerTheLimit() {
        val merged = BackupCodec.merge(settings(limit = 10, apps = 10), settings(limit = 5, apps = 5), now, freshInstall = false)
        assertEquals(5, merged.profile.limit)
    }

    @Test fun newProfilesFromABackupAreCappedAtTheActiveLimit() {
        val current = settings(limit = 6, apps = 6)
        val backup = current.copy(
            profiles = current.profiles + Profile(id = "trading", name = "Trading", apps = (1..20).map(::app), limit = 20),
        )
        val merged = BackupCodec.merge(current, backup, now, freshInstall = false)
        val trading = merged.profiles.first { it.id == "trading" }
        assertEquals(6, trading.limit)
        assertEquals(6, trading.apps.size)
        assertEquals(now, trading.lock!!.changed)
    }

    @Test fun sanitizeRepairsDamage() {
        val damaged = Settings(
            profiles = listOf(
                Profile("a", "  ", apps = (1..40).map(::app), limit = 99),
                Profile("a", "dup"),
                Profile("b", "B", limit = 0),
            ) + (1..9).map { Profile("x$it", "X$it") },
            activeProfile = "missing",
            cards = emptyList(),
        )
        val s = BackupCodec.sanitize(damaged)
        assertEquals(BackupCodec.MAX_PROFILES, s.profiles.size)
        assertEquals("Profile", s.profiles[0].name)
        assertEquals(BackupCodec.MAX_LIMIT, s.profiles[0].limit)
        assertEquals(BackupCodec.MAX_LIMIT, s.profiles[0].apps.size)
        assertEquals(BackupCodec.MIN_LIMIT, s.profiles[1].limit)
        assertEquals("a", s.activeProfile)
        assertEquals(CardType.entries.toSet(), s.cards.map { it.type }.toSet())
        assertEquals(null, s.scheduleApplied)
    }

    @Test fun emptyProfileListGetsADefault() {
        assertEquals("personal", BackupCodec.sanitize(Settings(profiles = emptyList())).profiles.single().id)
    }

    @Test fun localPictureAndFontChoicesSurviveARestore() {
        val current = settings().copy(theme = ThemeSettings(hasImage = true, font = AppFont.CUSTOM, customFontName = "Mine", background = Background.IMAGE))
        val fromElsewhere = settings().copy(theme = ThemeSettings(hasImage = false, font = AppFont.INTER, customFontName = "", background = Background.SOLID))
        val merged = BackupCodec.merge(current, fromElsewhere, now, freshInstall = false)
        assertTrue(merged.theme.hasImage)
        assertEquals("Mine", merged.theme.customFontName)
        assertEquals(AppFont.INTER, merged.theme.font) // the backup's choice wins where it can be honoured
    }

    @Test fun missingPictureOrFontFallBackInsteadOfBreaking() {
        val b = settings().copy(theme = ThemeSettings(background = Background.IMAGE, font = AppFont.CUSTOM))
        val merged = BackupCodec.merge(Settings(), b, now, freshInstall = true)
        assertFalse(merged.theme.hasImage)
        assertEquals(Background.GRADIENT, merged.theme.background)
        assertEquals(AppFont.SYSTEM, merged.theme.font)
        assertNotNull(merged.theme.assetRev)
    }
}
