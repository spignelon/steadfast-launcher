package app.steadfast.launcher.data

import app.steadfast.launcher.data.CoolingOffPolicy.Phase
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 7 + 3 day rule is the safeguard people lean on, so besides the example tests this checks the properties that must
 * hold for any timing: random clocks, clock jumps, repeated taps, a full lifecycle.
 */
class CoolingOffInvariantsTest {
    private val day = 24L * 60 * 60 * 1000
    private val runs = 300

    private fun app(n: Int) = AppRef("pkg$n", "pkg$n.Main", 0, "App $n")
    private fun profile(limit: Int = 8, unlimited: Boolean = false) = Profile("personal", "P", limit = limit, unlimited = unlimited)

    @Test fun nothingArrivesBeforeTenDaysWhateverTheTimings() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val start = g.stamp(boot = 1)
            val list = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "r")
            val s = Settings(profiles = listOf(profile()), pending = list)
            // Anything under 7 days, even asking the policy to confirm and apply many times.
            val early = Stamp(start.wall + g.r.nextLong(0, 7 * day), start.elapsed + g.r.nextLong(0, 7 * day - 1), 1)
            assertTrue("seed $seed", CoolingOffPolicy.phase(list.single(), early) == Phase.WAITING || early.wall - start.wall >= 7 * day || early.elapsed - start.elapsed >= 7 * day)
            val confirmed = CoolingOffPolicy.confirm(list, "r", Stamp(start.wall + 6 * day, start.elapsed + 6 * day, 1))
            assertTrue("seed $seed: confirm before day 7", confirmed.single().confirmedAt == null)
            assertTrue("seed $seed", CoolingOffPolicy.apply(s, Stamp(start.wall + 9 * day, start.elapsed + 9 * day, 1)).profiles.single().apps.isEmpty())
        }
    }

    @Test fun movingTheClockForwardInsideOneBootDoesNothing() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val start = g.stamp(boot = 2)
            val p = CoolingOffPolicy.request(emptyList(), Slot.CLOCK, app(1), null, start, "r").single()
            // Wall clock jumps by up to a year, but only an hour really passed.
            val cheat = Stamp(start.wall + g.r.nextLong(8 * day, 365 * day), start.elapsed + g.r.nextLong(0, 3_600_000), 2)
            assertEquals("seed $seed", Phase.WAITING, CoolingOffPolicy.phase(p, cheat))
        }
    }

    @Test fun aBackwardsWallClockNeverShortensAWait() {
        val start = Gen(1).stamp(boot = 1)
        val p = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "r").single()
        val before = Stamp(start.wall - 100 * day, start.elapsed + 8 * day, 2) // after a reboot with the date set back
        assertEquals(Phase.WAITING, CoolingOffPolicy.phase(p, before))
        assertEquals(CoolingOffPolicy.WAIT_MS, CoolingOffPolicy.remainingMs(p, before))
    }

    @Test fun fullLifecycleAddsTheAppExactlyOnceAtTheEnd() {
        val start = Gen(7).stamp(boot = 1)
        fun at(days: Double) = Stamp(start.wall + (days * day).toLong(), start.elapsed + (days * day).toLong(), 1)
        var s = Settings(profiles = listOf(profile()))
        s = s.copy(pending = CoolingOffPolicy.request(s.pending, Slot.HOME, app(1), "personal", start, "r"))
        assertEquals(Phase.WAITING, CoolingOffPolicy.phase(s.pending.single(), at(6.99)))
        assertEquals(Phase.READY, CoolingOffPolicy.phase(s.pending.single(), at(7.0)))
        s = s.copy(pending = CoolingOffPolicy.confirm(s.pending, "r", at(8.0)))
        assertEquals(Phase.SETTLING, CoolingOffPolicy.phase(s.pending.single(), at(10.99)))
        assertTrue(CoolingOffPolicy.apply(s, at(10.99)).profiles.single().apps.isEmpty())
        val done = CoolingOffPolicy.apply(s, at(11.0))
        assertEquals(listOf("pkg1/pkg1.Main#0"), done.profiles.single().apps.map { it.key })
        assertTrue(done.pending.isEmpty())
        // Applying again changes nothing.
        assertEquals(done, CoolingOffPolicy.apply(done, at(12.0)))
    }

    @Test fun tappingTwiceCannotRefreshOrDuplicateARequest() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val t0 = g.stamp(boot = 1)
            val t1 = Stamp(t0.wall + g.r.nextLong(1, 6 * day), t0.elapsed + g.r.nextLong(1, 6 * day), 1)
            val a = g.app()
            val slot = Slot.entries.random(g.r)
            val first = CoolingOffPolicy.request(emptyList(), slot, a, if (slot == Slot.HOME) "personal" else null, t0, "a")
            val second = CoolingOffPolicy.request(first, slot, a, if (slot == Slot.HOME) "personal" else null, t1, "b")
            assertEquals("seed $seed", first, second)
        }
    }

    @Test fun aShortcutSlotHoldsOneRequestAndAskingForAnotherAppStartsOver() {
        val t0 = Gen(3).stamp(boot = 1)
        val t1 = Stamp(t0.wall + 5 * day, t0.elapsed + 5 * day, 1)
        val one = CoolingOffPolicy.request(emptyList(), Slot.CLOCK, app(1), null, t0, "a")
        val two = CoolingOffPolicy.request(one, Slot.CLOCK, app(2), null, t1, "b")
        assertEquals(1, two.size)
        assertEquals("pkg2/pkg2.Main#0", two.single().app.key)
        assertEquals(t1, two.single().requestedAt) // different app: the wait starts again
    }

    @Test fun resetOnlyWorksBeforeConfirmation() {
        val t0 = Gen(4).stamp(boot = 1)
        fun at(d: Double) = Stamp(t0.wall + (d * day).toLong(), t0.elapsed + (d * day).toLong(), 1)
        val list = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", t0, "r")
        assertEquals(at(3.0), CoolingOffPolicy.reset(list, "r", at(3.0)).single().requestedAt)
        val confirmed = CoolingOffPolicy.confirm(list, "r", at(8.0))
        assertEquals(t0, CoolingOffPolicy.reset(confirmed, "r", at(9.0)).single().requestedAt)
    }

    @Test fun theQueueIsCapped() {
        val t0 = Gen(5).stamp()
        var list = emptyList<app.steadfast.launcher.model.PendingApp>()
        repeat(CoolingOffPolicy.MAX_PENDING + 20) { list = CoolingOffPolicy.request(list, Slot.HOME, app(it), "personal", t0, "id$it") }
        assertEquals(CoolingOffPolicy.MAX_PENDING, list.size)
    }

    @Test fun aFullProfileKeepsTheRequestWaitingInsteadOfDroppingItOrOverfilling() {
        val t0 = Gen(6).stamp(boot = 1)
        val done = Stamp(t0.wall + 20 * day, t0.elapsed + 20 * day, 1)
        val full = profile(limit = 3).copy(apps = (1..3).map(::app))
        val p = app.steadfast.launcher.model.PendingApp("r", Slot.HOME, app(9), "personal", requestedAt = t0, confirmedAt = t0)
        val out = CoolingOffPolicy.apply(Settings(profiles = listOf(full), pending = listOf(p)), done)
        assertEquals(3, out.profiles.single().apps.size)
        assertEquals(listOf("r"), out.pending.map { it.id })
    }

    @Test fun anAppAlreadyOnHomeIsNotAddedTwice() {
        val t0 = Gen(8).stamp(boot = 1)
        val done = Stamp(t0.wall + 20 * day, t0.elapsed + 20 * day, 1)
        val p = app.steadfast.launcher.model.PendingApp("r", Slot.HOME, app(1), "personal", requestedAt = t0, confirmedAt = t0)
        val out = CoolingOffPolicy.apply(Settings(profiles = listOf(profile().copy(apps = listOf(app(1)))), pending = listOf(p)), done)
        assertEquals(1, out.profiles.single().apps.size)
        assertFalse(out.pending.any { it.id == "r" })
    }

    @Test fun canRequestHomeCountsWaitingRequestsAgainstTheLimit() {
        val t0 = Gen(9).stamp()
        val p = profile(limit = 3).copy(apps = listOf(app(1), app(2)))
        var s = Settings(profiles = listOf(p))
        assertTrue(CoolingOffPolicy.canRequestHome(s, "personal"))
        s = s.copy(pending = CoolingOffPolicy.request(s.pending, Slot.HOME, app(3), "personal", t0, "r"))
        assertFalse(CoolingOffPolicy.canRequestHome(s, "personal"))
        assertTrue(CoolingOffPolicy.canRequestHome(s.copy(profiles = listOf(p.copy(unlimited = true))), "personal"))
        assertFalse(CoolingOffPolicy.canRequestHome(s, "nope"))
    }
}
