package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppLimit
import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.PendingLimit
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Daily app limits: stricter is instant, looser waits at least a day, and nothing a person does can shorten the wait. */
class LimitPolicyTest {
    private val day = 24L * 60 * 60 * 1000
    private fun at(days: Double, boot: Int = 1) = Stamp(1_700_000_000_000L + (days * day).toLong(), (days * day).toLong() + 5_000, boot)
    private val t0 = at(0.0)

    private fun g(vararg l: Pair<String, Int>) = GuardSettings(limits = l.map { AppLimit(it.first, it.second) })

    @Test fun anAppWithoutALimitGetsOneAtOnce() {
        val s = LimitPolicy.set(GuardSettings(), "a", 20, t0, "1")
        assertEquals(20, LimitPolicy.limitOf(s, "a"))
        assertTrue(s.pendingLimits.isEmpty())
    }

    @Test fun lowerIsInstant() {
        val s = LimitPolicy.set(g("a" to 40), "a", 20, t0, "1")
        assertEquals(20, LimitPolicy.limitOf(s, "a"))
        assertTrue(s.pendingLimits.isEmpty())
    }

    @Test fun raisingWaitsAndKeepsTheOldLimitMeanwhile() {
        val s = LimitPolicy.set(g("a" to 20), "a", 40, t0, "1")
        assertEquals(20, LimitPolicy.limitOf(s, "a"))
        assertEquals(40, s.pendingLimits.single().minutes)
        assertEquals(20, LimitPolicy.limitOf(LimitPolicy.apply(s, at(0.99)), "a"))
        assertEquals(40, LimitPolicy.limitOf(LimitPolicy.apply(s, at(1.0)), "a"))
    }

    @Test fun removingWaitsThenTheLimitGoesAway() {
        val s = LimitPolicy.remove(g("a" to 20), "a", t0, "1")
        assertEquals(20, LimitPolicy.limitOf(s, "a"))
        val after = LimitPolicy.apply(s, at(1.01))
        assertNull(LimitPolicy.limitOf(after, "a"))
        assertTrue(after.pendingLimits.isEmpty())
    }

    @Test fun aUsedUpLimitCannotBeLiftedOnTheSameDay() {
        // Used up at 09:00, asked to remove at 09:01: it still holds 23 hours later, which is past the end of that day.
        val s = LimitPolicy.remove(g("a" to 20), "a", at(0.0), "1")
        assertEquals(20, LimitPolicy.limitOf(LimitPolicy.effective(s) { at(23.0 / 24) }, "a"))
    }

    @Test fun askingAgainDoesNotRestartTheClock() {
        val first = LimitPolicy.remove(g("a" to 20), "a", at(0.0), "1")
        val again = LimitPolicy.remove(first, "a", at(0.9), "2")
        assertEquals("1", again.pendingLimits.single().id)
        val raiseWhileRemoving = LimitPolicy.set(first, "a", 60, at(0.9), "3")
        assertEquals(first, raiseWhileRemoving)
    }

    @Test fun cancellingDropsTheRequest() {
        val s = LimitPolicy.cancel(LimitPolicy.remove(g("a" to 20), "a", t0, "1"), "1")
        assertTrue(s.pendingLimits.isEmpty())
        assertEquals(20, LimitPolicy.limitOf(s, "a"))
    }

    @Test fun makingItStricterWhileARaiseWaitsDropsTheRaise() {
        val raising = LimitPolicy.set(g("a" to 30), "a", 60, t0, "1")
        val lowered = LimitPolicy.set(raising, "a", 10, at(0.5), "2")
        assertEquals(10, LimitPolicy.limitOf(lowered, "a"))
        assertTrue(lowered.pendingLimits.isEmpty())
    }

    @Test fun theSameLimitChangesNothing() {
        val s = g("a" to 30)
        assertSame(s, LimitPolicy.set(s, "a", 30, t0, "1"))
    }

    @Test fun eachRequestKeepsTheWaitItWasMadeWith() {
        val g1 = LimitPolicy.setWait(GuardSettings(), 48)
        val s = LimitPolicy.remove(g1.copy(limits = listOf(AppLimit("a", 20))), "a", t0, "1")
        assertEquals(48, s.pendingLimits.single().waitHours)
        assertEquals(20, LimitPolicy.limitOf(LimitPolicy.apply(s, at(1.5)), "a"))
        assertNull(LimitPolicy.limitOf(LimitPolicy.apply(s, at(2.0)), "a"))
    }

    @Test fun theWaitIsFreeUntilThereIsALimitAndThenOnlyLonger() {
        val free = LimitPolicy.setWait(GuardSettings(), 72)
        assertEquals(72, free.limitWaitHours)
        assertEquals(24, LimitPolicy.setWait(free, 24).limitWaitHours) // still no limits, so free to change
        val locked = LimitPolicy.set(free, "a", 20, t0, "1")
        assertEquals(72, LimitPolicy.setWait(locked, 24).limitWaitHours)
        assertEquals(96, LimitPolicy.setWait(locked, 96).limitWaitHours)
        assertEquals(LimitPolicy.MAX_WAIT_HOURS, LimitPolicy.setWait(locked, 10_000).limitWaitHours)
    }

    @Test fun theWaitIsNeverUnderADay() {
        assertEquals(24, LimitPolicy.cleanWaitHours(1))
        assertEquals(24, LimitPolicy.cleanWaitHours(47))
        assertEquals(48, LimitPolicy.cleanWaitHours(50))
        assertEquals(24, LimitPolicy.setWait(GuardSettings(), 0).limitWaitHours)
    }

    @Test fun theLimitIsUsedUpAtExactlyItsMinutes() {
        assertFalse(LimitPolicy.used(20, 20 * 60_000L - 1))
        assertTrue(LimitPolicy.used(20, 20 * 60_000L))
    }

    @Test fun choicesAreSnappedAndStepped() {
        assertEquals(20, LimitPolicy.cleanMinutes(21))
        assertEquals(5, LimitPolicy.cleanMinutes(0))
        assertEquals(720, LimitPolicy.cleanMinutes(100_000))
        assertEquals(25, LimitPolicy.step(20, up = true))
        assertEquals(15, LimitPolicy.step(20, up = false))
        assertEquals(5, LimitPolicy.step(5, up = false))
        assertEquals(720, LimitPolicy.step(720, up = true))
        assertEquals("45 min", LimitPolicy.label(45)); assertEquals("2 h", LimitPolicy.label(120)); assertEquals("1 h 15 min", LimitPolicy.label(75))
    }

    @Test fun aRebootDoesNotShortenTheWait() {
        val s = LimitPolicy.remove(g("a" to 20), "a", t0, "1")
        // After a reboot the wall clock decides; an hour later by the wall is not a day.
        val rebooted = Stamp(t0.wall + 60 * 60 * 1000, 1_000, 2)
        assertEquals(20, LimitPolicy.limitOf(LimitPolicy.apply(s, rebooted), "a"))
    }

    @Test fun effectiveReadsTheClockOnlyWhenSomethingWaits() {
        val s = g("a" to 20)
        assertSame(s, LimitPolicy.effective(s) { error("clock read") })
    }

    // ---- backups ----

    private val now = at(0.0)
    private fun merge(cur: GuardSettings, back: GuardSettings, fresh: Boolean = false) =
        BackupCodec.merge(Settings(onboarded = true, guard = cur), Settings(onboarded = true, guard = back), now, fresh).guard

    @Test fun aRestoreCanAddAndLowerLimitsButNeverRaiseOrRemoveThem() {
        val g = merge(g("a" to 30, "b" to 60), g("a" to 60, "b" to 10, "c" to 20))
        assertEquals(30, LimitPolicy.limitOf(g, "a")) // the backup's higher limit is ignored
        assertEquals(10, LimitPolicy.limitOf(g, "b")) // a lower one tightens
        assertEquals(20, LimitPolicy.limitOf(g, "c")) // a new one is added
        val none = merge(g("a" to 30), GuardSettings())
        assertEquals(30, LimitPolicy.limitOf(none, "a")) // an empty backup removes nothing
    }

    @Test fun aRestoreKeepsWaitingRequestsAndCanOnlyLengthenTheWait() {
        val here = LimitPolicy.remove(g("a" to 30).copy(limitWaitHours = 48), "a", t0, "1")
        val merged = merge(here, GuardSettings(limitWaitHours = 24, pendingLimits = emptyList()))
        assertEquals("1", merged.pendingLimits.single().id)
        assertEquals(48, merged.limitWaitHours)
        assertEquals(96, merge(here, GuardSettings(limitWaitHours = 96)).limitWaitHours)
    }

    @Test fun aFreshInstallTakesTheLimitsButRestartsTheirWaits() {
        val old = at(-5.0)
        val back = GuardSettings(limits = listOf(AppLimit("a", 30)), pendingLimits = listOf(PendingLimit("1", "a", 0, old, 24)))
        val g = merge(GuardSettings(), back, fresh = true)
        assertEquals(30, LimitPolicy.limitOf(g, "a"))
        assertEquals(now, g.pendingLimits.single().requestedAt)
    }

    @Test fun badValuesInAFileAreCleaned() {
        val dirty = GuardSettings(
            limits = listOf(AppLimit("a", 21), AppLimit("a", 99), AppLimit("", 30), AppLimit("b", -4)),
            pendingLimits = listOf(PendingLimit("1", "zzz", 0, t0, 1), PendingLimit("2", "a", 5, t0, 24), PendingLimit("3", "b", 90_000, t0, 5)),
            limitWaitHours = 3,
        )
        val c = LimitPolicy.clean(dirty)
        assertEquals(listOf("a" to 20, "b" to 5), c.limits.map { it.pkg to it.minutes })
        assertEquals(24, c.limitWaitHours)
        // A request for an app without a limit, or one that wouldn't loosen anything, is dropped; the rest are brought into range.
        assertEquals(listOf("3"), c.pendingLimits.map { it.id })
        assertEquals(720, c.pendingLimits.single().minutes)
        assertEquals(24, c.pendingLimits.single().waitHours)
    }
}
