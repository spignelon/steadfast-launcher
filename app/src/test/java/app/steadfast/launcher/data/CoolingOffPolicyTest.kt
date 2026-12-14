package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoolingOffPolicyTest {
    private val day = 24L * 60 * 60 * 1000
    private val start = Stamp(wall = 1_000_000_000_000L, elapsed = 5_000L, boot = 3)
    private fun at(days: Double, boot: Int = 3) = Stamp(start.wall + (days * day).toLong(), start.elapsed + (days * day).toLong(), boot)
    private fun app(n: Int) = AppRef("pkg$n", "pkg$n.Main", 0, "App $n")

    private fun home(id: String = "r1", a: AppRef = app(1), profile: String = "personal") =
        PendingApp(id, Slot.HOME, a, profile, requestedAt = start)

    @Test fun waits48HoursByDefaultThenArrivesOnItsOwn() {
        val p = home()
        assertEquals(false, CoolingOffPolicy.isDue(p, at(1.99)))
        assertEquals(true, CoolingOffPolicy.isDue(p, at(2.0)))
        assertEquals(2 * day, CoolingOffPolicy.remainingMs(p, at(0.0)))
        assertEquals(0L, CoolingOffPolicy.remainingMs(p, at(30.0)))
        val s = Settings(profiles = listOf(Profile("personal", "P")), pending = listOf(p))
        assertTrue(CoolingOffPolicy.apply(s, at(1.9)).profiles.single().apps.isEmpty())
        assertEquals(listOf("pkg1"), CoolingOffPolicy.apply(s, at(2.0)).profiles.single().apps.map { it.pkg })
    }

    @Test fun aLongerWaitIsKeptPerRequest() {
        val l = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "r", waitHours = 72)
        assertEquals(72, l.single().waitHours)
        assertEquals(false, CoolingOffPolicy.isDue(l.single(), at(2.9)))
        assertEquals(true, CoolingOffPolicy.isDue(l.single(), at(3.0)))
        val week = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "r", waitHours = 168)
        assertEquals(false, CoolingOffPolicy.isDue(week.single(), at(6.9)))
        assertEquals(true, CoolingOffPolicy.isDue(week.single(), at(7.0)))
    }

    @Test fun aWaitBelow48HoursOrAbove7DaysIsPulledIntoRange() {
        assertEquals(48, CoolingOffPolicy.request(emptyList(), Slot.CLOCK, app(1), null, start, "r", waitHours = 0).single().waitHours)
        assertEquals(48, CoolingOffPolicy.request(emptyList(), Slot.CLOCK, app(1), null, start, "r", waitHours = -5).single().waitHours)
        assertEquals(168, CoolingOffPolicy.request(emptyList(), Slot.CLOCK, app(1), null, start, "r", waitHours = 9999).single().waitHours)
        // a damaged saved request can't be shorter than the minimum either
        assertEquals(2 * day, CoolingOffPolicy.waitMs(home().copy(waitHours = 1)))
    }

    @Test fun theWaitCanOnlyBeMadeLonger() {
        assertTrue(CoolingOffPolicy.canSetWait(48, 72))
        assertTrue(CoolingOffPolicy.canSetWait(48, 168))
        assertTrue(CoolingOffPolicy.canSetWait(72, 168))
        assertEquals(false, CoolingOffPolicy.canSetWait(72, 48))
        assertEquals(false, CoolingOffPolicy.canSetWait(72, 72))
        assertEquals(false, CoolingOffPolicy.canSetWait(168, 72))
        assertEquals(false, CoolingOffPolicy.canSetWait(48, 60)) // only the offered choices
        assertEquals(false, CoolingOffPolicy.canSetWait(48, 100000))
    }

    @Test fun labelsAreReadable() {
        assertEquals("48 hours", CoolingOffPolicy.waitLabel(48))
        assertEquals("72 hours", CoolingOffPolicy.waitLabel(72))
        assertEquals("7 days", CoolingOffPolicy.waitLabel(168))
        assertEquals("48 hours", CoolingOffPolicy.waitLabel(3))
    }

    @Test fun cancelWorksAnyTime() {
        val l = listOf(home())
        assertTrue(CoolingOffPolicy.cancel(l, "r1").isEmpty())
        assertEquals(l, CoolingOffPolicy.cancel(l, "nope"))
    }

    @Test fun movingTheClockForwardWithinTheSameBootDoesNotSkipTheWait() {
        // Wall clock jumps 30 days but the monotonic clock only moved one day.
        val cheat = Stamp(start.wall + 30 * day, start.elapsed + day, 3)
        assertEquals(false, CoolingOffPolicy.isDue(home(), cheat))
    }

    @Test fun requestingTheSameAppAgainDoesNotRestartItsTimer() {
        val l1 = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "a")
        val l2 = CoolingOffPolicy.request(l1, Slot.HOME, app(1), "personal", at(3.0), "b")
        assertEquals(l1, l2)
        val c1 = CoolingOffPolicy.request(emptyList(), Slot.CALENDAR, app(2), null, start, "c")
        assertEquals(c1, CoolingOffPolicy.request(c1, Slot.CALENDAR, app(2), null, at(3.0), "d"))
    }

    @Test fun aNewAppForTheSameShortcutReplacesTheOldRequestAndRestartsTheWait() {
        val c1 = CoolingOffPolicy.request(emptyList(), Slot.CALENDAR, app(2), null, start, "c")
        val c2 = CoolingOffPolicy.request(c1, Slot.CALENDAR, app(3), null, at(5.0), "d")
        assertEquals(1, c2.size)
        assertEquals("pkg3", c2.single().app.pkg)
        assertEquals(at(5.0), c2.single().requestedAt)
    }

    @Test fun homeRequestsForDifferentAppsOrProfilesCoexist() {
        var l = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "a")
        l = CoolingOffPolicy.request(l, Slot.HOME, app(2), "personal", start, "b")
        l = CoolingOffPolicy.request(l, Slot.HOME, app(1), "work", start, "c")
        assertEquals(3, l.size)
    }

    @Test fun commitPutsTheAppOnHomeAndClearsTheRequest() {
        val p = home()
        val s = Settings(profiles = listOf(Profile("personal", "P", limit = 3)), pending = listOf(p))
        val out = CoolingOffPolicy.apply(s, at(3.0))
        assertEquals(listOf("pkg1"), out.profiles.single().apps.map { it.pkg })
        assertTrue(out.pending.isEmpty())
    }

    @Test fun aFullProfileKeepsTheDueRequestUntilThereIsRoom() {
        val full = Profile("personal", "P", apps = listOf(app(8), app(9)), limit = 2)
        val p = home()
        val s = Settings(profiles = listOf(full), pending = listOf(p))
        val out = CoolingOffPolicy.apply(s, at(3.0))
        assertEquals(2, out.profiles.single().apps.size)
        assertEquals(1, out.pending.size)
        val room = s.copy(profiles = listOf(full.copy(apps = listOf(app(8)))))
        assertEquals(2, CoolingOffPolicy.apply(room, at(3.0)).profiles.single().apps.size)
    }

    @Test fun unlimitedProfilesIgnoreTheCount() {
        val prof = Profile("personal", "P", apps = (1..30).map(::app).map { it.copy(pkg = "x${it.pkg}") }, limit = 8, unlimited = true)
        val p = home(a = app(99))
        val out = CoolingOffPolicy.apply(Settings(profiles = listOf(prof), pending = listOf(p)), at(3.0))
        assertEquals(31, out.profiles.single().apps.size)
    }

    @Test fun requestsForDeletedProfilesVanish() {
        val p = home(profile = "gone")
        val out = CoolingOffPolicy.apply(Settings(pending = listOf(p)), at(3.0))
        assertTrue(out.pending.isEmpty())
    }

    @Test fun canRequestHomeCountsWaitingRequestsAgainstTheLimit() {
        val prof = Profile("personal", "P", apps = listOf(app(1), app(2)), limit = 4)
        var s = Settings(profiles = listOf(prof))
        assertTrue(CoolingOffPolicy.canRequestHome(s, "personal"))
        s = s.copy(pending = listOf(home(a = app(3))))
        assertTrue(CoolingOffPolicy.canRequestHome(s, "personal"))
        s = s.copy(pending = listOf(home("a", app(3)), home("b", app(4))))
        assertEquals(false, CoolingOffPolicy.canRequestHome(s, "personal"))
        assertTrue(CoolingOffPolicy.canRequestHome(s.copy(profiles = listOf(prof.copy(unlimited = true))), "personal"))
    }

    @Test fun shortcutsAndGesturesAreAppliedAfterTheirWait() {
        val reqs = listOf(
            PendingApp("1", Slot.CLOCK, app(1), null, start),
            PendingApp("2", Slot.CALENDAR, app(2), null, start),
            PendingApp("3", Slot.WEATHER, app(3), null, start),
            PendingApp("4", Slot.SWIPE_UP, app(4), null, start),
            PendingApp("5", Slot.DOUBLE_TAP, app(5), null, start),
        )
        val out = CoolingOffPolicy.apply(Settings(pending = reqs), at(3.0))
        assertEquals("pkg1", out.clockApp?.pkg)
        assertEquals("pkg2", out.calendarApp?.pkg)
        assertEquals("pkg3", out.weatherApp?.pkg)
        assertEquals(GestureType.APP, out.gestures.swipeUp.type)
        assertEquals("pkg5", out.gestures.doubleTap.app?.pkg)
        assertTrue(out.pending.isEmpty())
        // Not yet: still waiting.
        assertTrue(CoolingOffPolicy.apply(Settings(pending = reqs), at(1.9)).clockApp == null)
    }

    @Test fun removingAccessIsImmediate() {
        assertTrue(CoolingOffPolicy.isImmediate(null))
        assertEquals(false, CoolingOffPolicy.isImmediate(app(1)))
    }

    @Test fun migrationGivesOldInstallsTheNewSwipeDefaultsOnlyWhereOff() {
        val old = Settings(version = 1, gestures = app.steadfast.launcher.model.GestureSettings(
            swipeLeft = app.steadfast.launcher.model.GestureAction(),
            swipeRight = app.steadfast.launcher.model.GestureAction(GestureType.SETTINGS),
        ))
        val m = SettingsMigration.migrate(old)
        assertEquals(Settings.CURRENT_VERSION, m.version)
        assertEquals(GestureType.CAMERA, m.gestures.swipeLeft.type)
        assertEquals(GestureType.SETTINGS, m.gestures.swipeRight.type) // the user's own choice is kept
        assertEquals(m, SettingsMigration.migrate(m))
    }

    @Test fun freshSettingsHaveTheNewDefaults() {
        val s = Settings()
        assertEquals(GestureType.QUICK_PANEL, s.gestures.swipeRight.type)
        assertEquals(GestureType.CAMERA, s.gestures.swipeLeft.type)
    }
}
