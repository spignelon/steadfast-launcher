package app.steadfast.launcher.data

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
 * The wait before a new app arrives is the safeguard people lean on, so besides the example tests this checks the properties that must
 * hold for any timing: random clocks, clock jumps, repeated taps, a full lifecycle.
 */
class CoolingOffInvariantsTest {
    private val day = 24L * 60 * 60 * 1000
    private val runs = 300

    private fun app(n: Int) = AppRef("pkg$n", "pkg$n.Main", 0, "App $n")
    private fun profile(limit: Int = 8, unlimited: Boolean = false) = Profile("personal", "P", limit = limit, unlimited = unlimited)

    private val hourMs = 60L * 60 * 1000

    @Test fun nothingArrivesBeforeTheWaitWhateverTheTimings() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val hours = g.r.nextInt(2, 31) * 24
            val start = g.stamp(boot = 1)
            val list = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "r", hours)
            val s = Settings(profiles = listOf(profile()), pending = list)
            val under = hours * hourMs - 1
            val early = Stamp(start.wall + g.r.nextLong(0, under), start.elapsed + g.r.nextLong(0, under), 1)
            assertFalse("seed $seed", CoolingOffPolicy.isReady(list.single(), early))
            assertTrue("seed $seed", acceptReady(s, early).profiles.single().apps.isEmpty())
            assertEquals("seed $seed", listOf("r"), acceptReady(s, early).pending.map { it.id })
            assertEquals("seed $seed", CoolingOffPolicy.Outcome.NOT_READY, CoolingOffPolicy.accept(s, "r", early).second)
        }
    }

    @Test fun movingTheClockForwardInsideOneBootDoesNothing() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val start = g.stamp(boot = 2)
            val p = CoolingOffPolicy.request(emptyList(), Slot.CLOCK, app(1), null, start, "r").single()
            // Wall clock jumps by up to a year, but only an hour really passed.
            val cheat = Stamp(start.wall + g.r.nextLong(8 * day, 365 * day), start.elapsed + g.r.nextLong(0, 3_600_000), 2)
            assertFalse("seed $seed", CoolingOffPolicy.isReady(p, cheat))
        }
    }

    @Test fun aBackwardsWallClockNeverShortensAWait() {
        val start = Gen(1).stamp(boot = 1)
        val p = CoolingOffPolicy.request(emptyList(), Slot.HOME, app(1), "personal", start, "r").single()
        val before = Stamp(start.wall - 100 * day, start.elapsed + day, 2) // after a reboot with the date set back
        assertFalse(CoolingOffPolicy.isReady(p, before))
        assertEquals(2 * day, CoolingOffPolicy.remainingMs(p, before))
    }

    @Test fun fullLifecycleAddsTheAppOnlyWhenTheUserAcceptsAfterTheWait() {
        val start = Gen(7).stamp(boot = 1)
        fun at(hours: Double) = Stamp(start.wall + (hours * hourMs).toLong(), start.elapsed + (hours * hourMs).toLong(), 1)
        var s = Settings(profiles = listOf(profile()))
        s = s.copy(pending = CoolingOffPolicy.request(s.pending, Slot.HOME, app(1), "personal", start, "r"))
        assertTrue(acceptReady(s, at(47.99)).profiles.single().apps.isEmpty())
        val done = acceptReady(s, at(48.0))
        assertEquals(listOf("pkg1/pkg1.Main#0"), done.profiles.single().apps.map { it.key })
        assertTrue(done.pending.isEmpty())
        // Accepting again changes nothing.
        assertEquals(done, acceptReady(done, at(60.0)))
        // Without an answer the request just stays: ready, never added on its own.
        assertEquals(listOf("r"), s.pending.map { it.id })
        assertTrue(s.profiles.single().apps.isEmpty())
    }

    @Test fun raisingTheWaitNeverShortensWhatIsAlreadyChosen() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val cur = g.r.nextInt(2, 31) * 24
            val wanted = g.r.nextInt(-10, 800)
            if (CoolingOffPolicy.canSetWait(cur, wanted)) assertTrue("seed $seed", wanted > cur && wanted % 24 == 0 && wanted in 48..720)
        }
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
        val p = app.steadfast.launcher.model.PendingApp("r", Slot.HOME, app(9), "personal", requestedAt = t0)
        val out = acceptReady(Settings(profiles = listOf(full), pending = listOf(p)), done)
        assertEquals(3, out.profiles.single().apps.size)
        assertEquals(listOf("r"), out.pending.map { it.id })
    }

    @Test fun anAppAlreadyOnHomeIsNotAddedTwice() {
        val t0 = Gen(8).stamp(boot = 1)
        val done = Stamp(t0.wall + 20 * day, t0.elapsed + 20 * day, 1)
        val p = app.steadfast.launcher.model.PendingApp("r", Slot.HOME, app(1), "personal", requestedAt = t0)
        val out = acceptReady(Settings(profiles = listOf(profile().copy(apps = listOf(app(1)))), pending = listOf(p)), done)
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
