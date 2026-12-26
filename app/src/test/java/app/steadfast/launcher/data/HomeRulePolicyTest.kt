package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppLimit
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.GuardRule
import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.PendingOff
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.random.Random

/** Keeping the rules in other launchers: on by default, stricter at once, looser only after the wait, never around bedtime. */
class HomeRulePolicyTest {
    private val day = 24L * 60 * 60 * 1000
    private fun at(days: Double, boot: Int = 1) = Stamp(1_700_000_000_000L + (days * day).toLong(), (days * day).toLong() + 5_000, boot)
    private val t0 = at(0.0)
    private val keep = GuardRule.KEEP_ELSEWHERE
    private val close = GuardRule.CLOSE_OTHERS
    private val noon = LocalDateTime.of(2026, 12, 23, 12, 0)
    private val guarded = GuardSettings(closeOthers = true)

    @Test fun onByDefault() = assertTrue(GuardSettings().keepElsewhere)

    @Test fun withNothingEnforcedItSwitchesOffAtOnce() {
        val g = HomeRulePolicy.turnOff(guarded, keep, enforced = false, now = t0)
        assertFalse(g.keepElsewhere)
        assertTrue(g.pendingOff.isEmpty())
    }

    @Test fun whileEnforcedBothSwitchesWaitADay() {
        for (rule in listOf(keep, close)) {
            val g = HomeRulePolicy.turnOff(guarded, rule, enforced = true, now = t0)
            assertTrue(HomeRulePolicy.isOn(g, rule))
            assertTrue(HomeRulePolicy.isOn(HomeRulePolicy.apply(g, at(0.99), frozen = false), rule))
            assertFalse(HomeRulePolicy.isOn(HomeRulePolicy.apply(g, at(1.0), frozen = false), rule))
        }
    }

    @Test fun theWaitIsTheDailyLimitWait() {
        val g = HomeRulePolicy.turnOff(guarded.copy(limitWaitHours = 72), keep, true, t0)
        assertTrue(HomeRulePolicy.apply(g, at(2.9), false).keepElsewhere)
        assertFalse(HomeRulePolicy.apply(g, at(3.0), false).keepElsewhere)
    }

    @Test fun askingAgainDoesNotRestartTheWait() {
        val g = HomeRulePolicy.turnOff(guarded, keep, true, t0)
        assertSame(g, HomeRulePolicy.turnOff(g, keep, true, at(0.5)))
    }

    @Test fun cancelAndTurnOnDropTheRequest() {
        val g = HomeRulePolicy.turnOff(guarded, keep, true, t0)
        assertTrue(HomeRulePolicy.cancel(g, keep).pendingOff.isEmpty())
        assertTrue(HomeRulePolicy.turnOn(g, keep).pendingOff.isEmpty())
    }

    @Test fun movingTheClockDoesNotHurryIt() {
        val g = HomeRulePolicy.turnOff(guarded, keep, true, t0)
        val jumped = Stamp(t0.wall + 30 * day, t0.elapsed + 1000, t0.boot)
        assertSame(g, HomeRulePolicy.apply(g, jumped, false))
    }

    private val night = BedtimeSettings(enabled = true, schedule = ProfileSchedule(ProfileSchedule.ALL_DAYS, 22 * 60, 7 * 60))

    @Test fun aDueRequestWaitsUntilBedtimeIsOver() {
        val s = Settings(bedtime = night, guard = HomeRulePolicy.turnOff(guarded, keep, true, t0))
        val hourBefore = LocalDateTime.of(2026, 12, 23, 21, 30)
        assertTrue(HomeRulePolicy.effective(s, hourBefore) { at(2.0) }.guard.keepElsewhere)
        assertTrue(HomeRulePolicy.effective(s, LocalDateTime.of(2026, 12, 23, 23, 0)) { at(2.0) }.guard.keepElsewhere)
        assertFalse(HomeRulePolicy.effective(s, noon) { at(2.0) }.guard.keepElsewhere)
    }

    @Test fun switchingARuleOnSwitchesKeepElsewhereBackOn() {
        val off = Settings(guard = GuardSettings(keepElsewhere = false))
        val changes = listOf(
            off.copy(guard = off.guard.copy(closeOthers = true)),
            off.copy(guard = off.guard.copy(limits = listOf(AppLimit("a", 20)))),
            off.copy(bedtime = night),
        )
        for (new in changes) assertTrue(HomeRulePolicy.rearm(off, new).guard.keepElsewhere)
        val unrelated = off.copy(guard = off.guard.copy(timer = true))
        assertFalse(HomeRulePolicy.rearm(off, unrelated).guard.keepElsewhere)
    }

    @Test fun aRestoreNeverSwitchesOffAndKeepsWaitingRequests() {
        val cur = Settings(onboarded = true, guard = HomeRulePolicy.turnOff(guarded, keep, true, t0))
        val back = Settings(onboarded = true, guard = GuardSettings(keepElsewhere = false))
        val merged = BackupCodec.merge(cur, back, at(0.5), freshInstall = false).guard
        assertTrue(merged.keepElsewhere)
        assertTrue(merged.closeOthers)
        assertEquals(cur.guard.pendingOff, merged.pendingOff)
    }

    @Test fun aFreshInstallRestartsTheWait() {
        val back = Settings(onboarded = true, guard = HomeRulePolicy.turnOff(guarded, keep, true, t0))
        val merged = BackupCodec.merge(Settings(), back, at(5.0), freshInstall = true).guard
        assertEquals(at(5.0), merged.pendingOff.single().requestedAt)
    }

    @Test fun aHandEditedFileIsCleaned() {
        val g = HomeRulePolicy.clean(GuardSettings(keepElsewhere = false, closeOthers = true, pendingOff = listOf(PendingOff(keep, t0), PendingOff(close, t0, 1), PendingOff(close, t0))))
        assertEquals(listOf(PendingOff(close, t0, 24)), g.pendingOff)
    }

    /** Whatever is tapped, a switch never goes off while enforced before a full day has passed since it was asked. */
    @Test fun randomTapsNeverLoosenEarly() {
        for (seed in 0 until 500) {
            val r = Random(seed)
            var g = guarded
            var days = 0.0
            val asked = HashMap<GuardRule, Double>()
            repeat(60) {
                days += r.nextDouble() * 0.4
                val rule = if (r.nextBoolean()) keep else close
                val before = g
                g = when (r.nextInt(4)) {
                    0 -> HomeRulePolicy.turnOff(g, rule, true, at(days))
                    1 -> HomeRulePolicy.cancel(g, rule)
                    2 -> HomeRulePolicy.turnOn(g, rule)
                    else -> HomeRulePolicy.apply(g, at(days), false)
                }
                for (x in GuardRule.entries) {
                    if (HomeRulePolicy.pendingFor(g, x) != null) asked.getOrPut(x) { days }
                    if (HomeRulePolicy.isOn(before, x) && !HomeRulePolicy.isOn(g, x)) assertTrue("seed $seed", days - asked.getValue(x) >= 0.999)
                    if (HomeRulePolicy.pendingFor(g, x) == null) asked.remove(x)
                }
            }
        }
    }

    @Test fun theMorningLockCountsAsARuleAndFreezesSwitchingThingsOff() {
        val on = app.steadfast.launcher.model.Settings(morning = app.steadfast.launcher.model.MorningSettings(enabled = true))
        assertTrue(HomeRulePolicy.hasRules(on))
        val off = app.steadfast.launcher.model.Settings(guard = app.steadfast.launcher.model.GuardSettings(keepElsewhere = false))
        assertTrue(HomeRulePolicy.rearm(off, off.copy(morning = on.morning)).guard.keepElsewhere)
    }
}
