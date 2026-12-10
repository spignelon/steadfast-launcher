package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.data.CoolingOffPolicy.Phase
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

    @Test fun waitsSevenDaysThenReadyAndNeverCommitsOnItsOwn() {
        val p = home()
        assertEquals(Phase.WAITING, CoolingOffPolicy.phase(p, at(6.9)))
        assertEquals(Phase.READY, CoolingOffPolicy.phase(p, at(7.0)))
        assertEquals(Phase.READY, CoolingOffPolicy.phase(p, at(60.0))) // never auto-commits
        val s = Settings(profiles = listOf(Profile("personal", "P")), pending = listOf(p))
        assertTrue(CoolingOffPolicy.apply(s, at(60.0)).profiles.single().apps.isEmpty())
    }

    @Test fun confirmIsRefusedBeforeSevenDays() {
        val list = CoolingOffPolicy.confirm(listOf(home()), "r1", at(6.0))
        assertNull(list.single().confirmedAt)
    }

    @Test fun confirmThenThreeMoreDays() {
        val confirmed = CoolingOffPolicy.confirm(listOf(home()), "r1", at(8.0))
        val p = confirmed.single()
        assertEquals(at(8.0), p.confirmedAt)
        assertEquals(Phase.SETTLING, CoolingOffPolicy.phase(p, at(10.9)))
        assertEquals(Phase.DUE, CoolingOffPolicy.phase(p, at(11.0)))
        assertEquals(3 * day, CoolingOffPolicy.remainingMs(p, at(8.0)))
    }

    @Test fun tenDaysInTotalWhenConfirmedTheMomentItIsReady() {
        val p = CoolingOffPolicy.confirm(listOf(home()), "r1", at(7.0)).single()
        assertEquals(Phase.SETTLING, CoolingOffPolicy.phase(p, at(9.99)))
        assertEquals(Phase.DUE, CoolingOffPolicy.phase(p, at(10.0)))
    }

    @Test fun resetRestartsTheSevenDaysButNotAfterConfirm() {
        val reset = CoolingOffPolicy.reset(listOf(home()), "r1", at(4.0)).single()
        assertEquals(at(4.0), reset.requestedAt)
        assertEquals(3 * day + 4 * day, CoolingOffPolicy.remainingMs(reset, at(4.0)) )
        assertEquals(Phase.WAITING, CoolingOffPolicy.phase(reset, at(10.9)))
        val confirmed = CoolingOffPolicy.confirm(listOf(home()), "r1", at(8.0))
        assertEquals(confirmed, CoolingOffPolicy.reset(confirmed, "r1", at(9.0)))
        // Resetting after the first 7 days (while ready) also restarts the wait.
        assertEquals(Phase.WAITING, CoolingOffPolicy.phase(CoolingOffPolicy.reset(listOf(home()), "r1", at(8.0)).single(), at(8.1)))
    }

    @Test fun cancelWorksInEveryPhase() {
        val l = listOf(home())
        assertTrue(CoolingOffPolicy.cancel(l, "r1").isEmpty())
        assertTrue(CoolingOffPolicy.cancel(CoolingOffPolicy.confirm(l, "r1", at(8.0)), "r1").isEmpty())
    }

    @Test fun movingTheClockForwardWithinTheSameBootDoesNotSkipTheWait() {
        // Wall clock jumps 30 days but the monotonic clock only moved one day.
        val cheat = Stamp(start.wall + 30 * day, start.elapsed + day, 3)
        assertEquals(Phase.WAITING, CoolingOffPolicy.phase(home(), cheat))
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
        val p = CoolingOffPolicy.confirm(listOf(home()), "r1", at(7.0)).single()
        val s = Settings(profiles = listOf(Profile("personal", "P", limit = 3)), pending = listOf(p))
        val out = CoolingOffPolicy.apply(s, at(10.0))
        assertEquals(listOf("pkg1"), out.profiles.single().apps.map { it.pkg })
        assertTrue(out.pending.isEmpty())
    }

    @Test fun aFullProfileKeepsTheDueRequestUntilThereIsRoom() {
        val full = Profile("personal", "P", apps = listOf(app(8), app(9)), limit = 2)
        val p = CoolingOffPolicy.confirm(listOf(home()), "r1", at(7.0)).single()
        val s = Settings(profiles = listOf(full), pending = listOf(p))
        val out = CoolingOffPolicy.apply(s, at(11.0))
        assertEquals(2, out.profiles.single().apps.size)
        assertEquals(1, out.pending.size)
        val room = s.copy(profiles = listOf(full.copy(apps = listOf(app(8)))))
        assertEquals(2, CoolingOffPolicy.apply(room, at(11.0)).profiles.single().apps.size)
    }

    @Test fun unlimitedProfilesIgnoreTheCount() {
        val prof = Profile("personal", "P", apps = (1..30).map(::app).map { it.copy(pkg = "x${it.pkg}") }, limit = 8, unlimited = true)
        val p = CoolingOffPolicy.confirm(listOf(home(a = app(99))), "r1", at(7.0)).single()
        val out = CoolingOffPolicy.apply(Settings(profiles = listOf(prof), pending = listOf(p)), at(10.0))
        assertEquals(31, out.profiles.single().apps.size)
    }

    @Test fun requestsForDeletedProfilesVanish() {
        val p = CoolingOffPolicy.confirm(listOf(home(profile = "gone")), "r1", at(7.0)).single()
        val out = CoolingOffPolicy.apply(Settings(pending = listOf(p)), at(10.0))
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
            PendingApp("1", Slot.CLOCK, app(1), null, start, at(7.0)),
            PendingApp("2", Slot.CALENDAR, app(2), null, start, at(7.0)),
            PendingApp("3", Slot.WEATHER, app(3), null, start, at(7.0)),
            PendingApp("4", Slot.SWIPE_UP, app(4), null, start, at(7.0)),
            PendingApp("5", Slot.DOUBLE_TAP, app(5), null, start, at(7.0)),
        )
        val out = CoolingOffPolicy.apply(Settings(pending = reqs), at(10.0))
        assertEquals("pkg1", out.clockApp?.pkg)
        assertEquals("pkg2", out.calendarApp?.pkg)
        assertEquals("pkg3", out.weatherApp?.pkg)
        assertEquals(GestureType.APP, out.gestures.swipeUp.type)
        assertEquals("pkg5", out.gestures.doubleTap.app?.pkg)
        assertTrue(out.pending.isEmpty())
        // Not yet: still settling.
        assertTrue(CoolingOffPolicy.apply(Settings(pending = reqs), at(9.0)).clockApp == null)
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
