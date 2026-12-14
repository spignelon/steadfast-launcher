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
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.model.Task
import app.steadfast.launcher.model.ThemeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        val text = BackupCodec.encode(Backup()).replace("\"version\": ${Backup.VERSION}", "\"version\": ${Backup.VERSION},\n  \"brandNewField\": true")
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

    @Test fun newProfilesFromABackupComeBackEmptyAndTheirAppsWait() {
        val current = settings(limit = 6, apps = 6)
        val backup = current.copy(
            profiles = current.profiles + Profile(id = "trading", name = "Trading", apps = (1..20).map(::app), limit = 20),
        )
        val merged = BackupCodec.merge(current, backup, now, freshInstall = false)
        val trading = merged.profiles.first { it.id == "trading" }
        assertEquals(6, trading.limit)
        assertTrue(trading.apps.isEmpty())
        assertEquals(now, trading.lock!!.changed)
        val waiting = merged.pending.filter { it.profileId == "trading" }
        assertEquals(6, waiting.size)
        assertTrue(waiting.all { it.slot == Slot.HOME && it.requestedAt == now })
    }

    @Test fun restoreNeverPutsNewAppsOnHomeButQueuesThem() {
        val current = settings(limit = 8, apps = 3)
        val merged = BackupCodec.merge(current, settings(limit = 8, apps = 6), now, freshInstall = false)
        assertEquals(listOf("pkg1", "pkg2", "pkg3"), merged.profile.apps.map { it.pkg })
        assertEquals(listOf("pkg4", "pkg5", "pkg6"), merged.pending.map { it.app.pkg })
    }

    @Test fun restoreCanStillRemoveAndReorderHomeApps() {
        val current = settings(limit = 8, apps = 4)
        val backup = current.copy(profiles = listOf(current.profile.copy(apps = listOf(app(3), app(1)))))
        val merged = BackupCodec.merge(current, backup, now, freshInstall = false)
        assertEquals(listOf("pkg3", "pkg1"), merged.profile.apps.map { it.pkg })
        assertTrue(merged.pending.isEmpty())
    }

    @Test fun queuedAppsRespectTheLimit() {
        val current = settings(limit = 4, apps = 3)
        val merged = BackupCodec.merge(current, settings(limit = 4, apps = 4), now, freshInstall = false)
        assertEquals(1, merged.pending.size)
        // A full home gets no extra requests: the backup's fourth app doesn't fit.
        val full = BackupCodec.merge(settings(limit = 3, apps = 3), settings(limit = 3, apps = 4), now, freshInstall = false)
        assertTrue(full.pending.isEmpty())
        assertEquals(3, full.profile.apps.size)
    }

    @Test fun restoreCannotTurnOnNoCountOrRaiseACount() {
        val counted = settings(limit = 6, apps = 4)
        val unlimitedBackup = counted.copy(profiles = listOf(counted.profile.copy(unlimited = true, limit = 30)))
        val merged = BackupCodec.merge(counted, unlimitedBackup, now, freshInstall = false)
        assertFalse(merged.profile.unlimited)
        assertEquals(6, merged.profile.limit)
    }

    @Test fun noCountSurvivesARestoreOnANoCountInstall() {
        val unl = settings(limit = 8, apps = 4).let { it.copy(profiles = listOf(it.profile.copy(unlimited = true))) }
        val merged = BackupCodec.merge(unl, unl, now, freshInstall = false)
        assertTrue(merged.profile.unlimited)
        assertEquals(4, merged.profile.apps.size)
    }

    @Test fun shortcutsCannotBeSwappedByRestoring() {
        val current = settings().copy(calendarApp = app(1), clockApp = app(2))
        val backup = settings().copy(calendarApp = app(9), clockApp = app(2), weatherApp = app(8))
        val merged = BackupCodec.merge(current, backup, now, freshInstall = false)
        assertEquals("pkg1", merged.calendarApp?.pkg)
        assertEquals("pkg2", merged.clockApp?.pkg)
        assertNull(merged.weatherApp)
        assertEquals(setOf(Slot.CALENDAR to "pkg9", Slot.WEATHER to "pkg8"), merged.pending.map { it.slot to it.app.pkg }.toSet())
    }

    @Test fun shortcutsCanBeClearedByRestoring() {
        val current = settings().copy(calendarApp = app(1))
        val merged = BackupCodec.merge(current, settings(), now, freshInstall = false)
        assertNull(merged.calendarApp)
    }

    @Test fun gestureAppsCannotBeSwappedByRestoring() {
        val current = settings().copy(gestures = GestureSettings(swipeUp = GestureAction(GestureType.APP, app(1))))
        val backup = settings().copy(gestures = GestureSettings(
            swipeUp = GestureAction(GestureType.APP, app(7)),
            doubleTap = GestureAction(GestureType.APP, app(6)),
            swipeDown = GestureAction(GestureType.LOCK),
        ))
        val merged = BackupCodec.merge(current, backup, now, freshInstall = false)
        assertEquals("pkg1", merged.gestures.swipeUp.app?.pkg)
        assertEquals(GestureType.NONE, merged.gestures.doubleTap.type)
        assertEquals(GestureType.LOCK, merged.gestures.swipeDown.type) // built-in actions take no extra access
        assertEquals(setOf(Slot.SWIPE_UP, Slot.DOUBLE_TAP), merged.pending.map { it.slot }.toSet())
    }

    @Test fun waitingRequestsOnThisDeviceAreNotTouchedByARestore() {
        val mine = PendingApp("keep", Slot.HOME, app(5), "personal", requestedAt = old)
        val current = settings(limit = 8, apps = 2).copy(pending = listOf(mine))
        val merged = BackupCodec.merge(current, settings(limit = 8, apps = 2), now, freshInstall = false)
        assertEquals(listOf(mine), merged.pending)
    }

    @Test fun freshInstallRestartsEveryWait() {
        val waiting = PendingApp("a", Slot.CLOCK, app(5), null, requestedAt = old, notified = true)
        val merged = BackupCodec.merge(Settings(), settings().copy(pending = listOf(waiting)), now, freshInstall = true)
        assertEquals(now, merged.pending.single().requestedAt)
        assertEquals(false, merged.pending.single().notified) // the person is told again when it is ready on this phone
    }

    @Test fun aRestoreCanMakeTheWaitLongerButNeverShorter() {
        val current = settings().copy(addWaitHours = 72)
        assertEquals(168, BackupCodec.merge(current, settings().copy(addWaitHours = 168), now, freshInstall = false).addWaitHours)
        assertEquals(72, BackupCodec.merge(current, settings().copy(addWaitHours = 48), now, freshInstall = false).addWaitHours)
        // a fresh install takes the backup's choice
        assertEquals(168, BackupCodec.merge(Settings(), settings().copy(addWaitHours = 168), now, freshInstall = true).addWaitHours)
    }

    @Test fun aDamagedWaitInABackupIsPulledIntoRange() {
        assertEquals(48, BackupCodec.sanitize(settings().copy(addWaitHours = 0)).addWaitHours)
        assertEquals(720, BackupCodec.sanitize(settings().copy(addWaitHours = 100000)).addWaitHours)
        assertEquals(72, BackupCodec.sanitize(settings().copy(addWaitHours = 90)).addWaitHours)
        val bad = settings().copy(pending = listOf(PendingApp("a", Slot.CLOCK, app(5), null, requestedAt = old, waitHours = 1)))
        assertEquals(48, BackupCodec.sanitize(bad).pending.single().waitHours)
    }

    @Test fun oldBackupsGetTheNewGestureDefaults() {
        val old1 = settings().copy(version = 1, gestures = GestureSettings(swipeLeft = GestureAction(), swipeRight = GestureAction()))
        val merged = BackupCodec.merge(Settings(), old1, now, freshInstall = true)
        assertEquals(GestureType.CAMERA, merged.gestures.swipeLeft.type)
        assertEquals(GestureType.QUICK_PANEL, merged.gestures.swipeRight.type)
    }

    @Test fun sanitizeDropsBrokenAndDuplicateRequests() {
        val a = PendingApp("1", Slot.HOME, app(1), "personal", requestedAt = old)
        val dup = a.copy(id = "2")
        val orphan = PendingApp("3", Slot.HOME, app(2), "ghost", requestedAt = old)
        val c1 = PendingApp("4", Slot.CLOCK, app(3), null, requestedAt = old)
        val c2 = PendingApp("5", Slot.CLOCK, app(4), null, requestedAt = old)
        val clean = BackupCodec.sanitize(settings().copy(pending = listOf(a, dup, orphan, c1, c2)))
        assertEquals(listOf("1", "4"), clean.pending.map { it.id })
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

    @Test fun anImportedThemeChoiceSurvivesABackup() {
        val spec = app.steadfast.launcher.data.themes.ThemeSpec(id = "demo", name = "Demo", fonts = app.steadfast.launcher.data.themes.ThemeFonts(body = "f.ttf"))
        val b = Backup(settings = ThemePacks.applyEverything(settings(), spec))
        val back = (BackupCodec.decode(BackupCodec.encode(b)) as BackupResult.Ok).backup
        assertEquals(b, back)
    }

    @Test fun aThemeFromTheFutureFallsBackInsteadOfBreakingTheBackup() {
        val text = BackupCodec.encode(Backup()).replace("\"preset\": \"MIDNIGHT\"", "\"preset\": \"FROM_THE_FUTURE\"")
        val r = BackupCodec.decode(text)
        assertTrue(r is BackupResult.Ok)
        assertEquals(app.steadfast.launcher.model.ThemePreset.MIDNIGHT, (r as BackupResult.Ok).backup.settings.theme.preset)
    }
}
