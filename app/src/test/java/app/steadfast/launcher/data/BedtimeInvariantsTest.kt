package app.steadfast.launcher.data

import app.steadfast.launcher.guard.GuardMemory
import app.steadfast.launcher.guard.GuardPolicy
import app.steadfast.launcher.guard.GuardWorld
import app.steadfast.launcher.guard.Verdict
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.random.Random

/** The bedtime rules on thousands of random schedules, times and apps. Every failure message starts with the seed. */
class BedtimeInvariantsTest {
    private val runs = 400
    private fun app(pkg: String) = AppRef(pkg, "$pkg.Main", 0, pkg)

    private fun randomSettings(r: Random, enabled: Boolean = r.nextInt(5) != 0) = BedtimeSettings(
        enabled = enabled,
        schedule = ProfileSchedule(days = r.nextInt(0, 128), startMin = r.nextInt(0, 1440), endMin = r.nextInt(0, 1440)),
        extraApps = List(r.nextInt(0, 3)) { app("x${r.nextInt(6)}") }.distinctBy { it.key },
    )

    private fun randomTime(r: Random): LocalDateTime = LocalDateTime.of(2026, 12, 14, 0, 0).plusMinutes(r.nextLong(0, 14L * 24 * 60))

    @Test fun frozenMeansActiveNowOrWithinTheHour() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val b = randomSettings(r)
            val t = randomTime(r)
            val within = b.enabled && (0..60).any { BedtimePolicy.isActive(b, t.plusMinutes(it.toLong())) }
            assertEquals("seed $seed", within, BedtimePolicy.isFrozen(b, t))
        }
    }

    @Test fun isLooseningMatchesAMinuteByMinuteComparison() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val old = randomSettings(r)
            val new = randomSettings(r)
            var expected = false
            if (old.enabled) {
                if (!new.enabled) expected = true
                else if (new.extraApps.any { n -> old.extraApps.none { it.key == n.key } }) expected = true
                else for (d in 0..6) for (m in 0 until 1440) if (ProfileSchedules.isActive(old.schedule, d, m) && !ProfileSchedules.isActive(new.schedule, d, m)) expected = true
            }
            assertEquals("seed $seed old=$old new=$new", expected, BedtimePolicy.isLoosening(old, new))
        }
    }

    @Test fun aChangeThatIsAllowedNeverLoosensWhileFrozenOrActive() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val old = randomSettings(r)
            val new = randomSettings(r)
            val t = randomTime(r)
            val ok = BedtimePolicy.canChange(old, new, t)
            if (old != new && BedtimePolicy.isActive(old, t)) assertFalse("seed $seed: changed during bedtime", ok)
            if (ok && BedtimePolicy.isFrozen(old, t)) assertTrue("seed $seed: loosened while frozen", old == new || !BedtimePolicy.isLoosening(old, new))
            if (!BedtimePolicy.isFrozen(old, t)) assertTrue("seed $seed: refused outside the freeze", ok)
        }
    }

    @Test fun anySequenceOfAllowedChangesNeverFreesAMinuteDuringBedtime() {
        repeat(runs) { seed ->
            val r = Random(seed)
            var b = randomSettings(r, enabled = true)
            var t = randomTime(r)
            repeat(25) {
                t = t.plusMinutes(r.nextLong(0, 90))
                val wasActive = BedtimePolicy.isActive(b, t)
                val next = BedtimePolicy.clean(randomSettings(r))
                if (BedtimePolicy.canChange(b, next, t)) b = next
                if (wasActive) assertTrue("seed $seed: bedtime ended early at $t", BedtimePolicy.isActive(b, t))
            }
        }
    }

    // ---- what the guard does during bedtime ----

    @Test fun duringBedtimeOnlyEssentialsAndExtrasAreAllowedAndSettingsIsClosed() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val pkgs = List(14) { "p$it" }
            val essentials = pkgs.filter { r.nextInt(5) == 0 }.toSet()
            val settingsPkgs = setOf("settings")
            val never = setOf("app.steadfast.launcher", "systemui", "dialerui") + settingsPkgs
            val b = BedtimeSettings(true, extraApps = pkgs.filter { r.nextInt(6) == 0 }.take(2).map(::app))
            val s = Settings(onboarded = true, bedtime = b)
            val world = GuardWorld(pkgs.toSet() + "settings", emptySet(), never, settingsPkgs)
            val rules = GuardPolicy.rules(s, true, essentials, world)
            val allowed = essentials + b.extraApps.map { it.pkg }
            assertEquals("seed $seed", allowed, rules.chosen)
            assertFalse("seed $seed: settings left open at bedtime", "settings" in rules.neverBlock)
            for (pkg in pkgs + "settings") {
                val v = GuardPolicy.decide(pkg, "$pkg.Main", true, 1000, rules.chosen, false, world.copy(neverBlock = rules.neverBlock), GuardMemory())
                if (pkg in allowed) assertEquals("seed $seed $pkg", Verdict.CHOSEN, v)
                else assertEquals("seed $seed $pkg should be closed", Verdict.BLOCK, v)
                assertEquals("seed $seed $pkg", pkg in allowed, GuardPolicy.mayStay(pkg, rules, world))
            }
            for (sys in listOf("app.steadfast.launcher", "systemui", "dialerui")) assertTrue("seed $seed: $sys must stay", GuardPolicy.mayStay(sys, rules, world))
        }
    }

    @Test fun outsideBedtimeTheUsersOwnRulesApply() {
        val s = Settings(onboarded = true, bedtime = BedtimeSettings(true, extraApps = listOf(app("pay"))))
        val world = GuardWorld(setOf("a", "pay", "settings"), emptySet(), setOf("settings", "x"), setOf("settings"))
        val rules = GuardPolicy.rules(s, false, setOf("sms"), world)
        assertEquals(GuardPolicy.chosen(s), rules.chosen)
        assertTrue("settings" in rules.neverBlock)
    }

    @Test fun anAppLeftOpenWhenBedtimeBeginsMayNotStay() {
        val s = Settings(onboarded = true, bedtime = BedtimeSettings(true, extraApps = listOf(app("pay"))))
        val world = GuardWorld(setOf("chrome", "pay", "sms", "settings"), emptySet(), setOf("settings", "systemui"), setOf("settings"))
        val rules = GuardPolicy.rules(s, true, setOf("sms"), world)
        assertFalse(GuardPolicy.mayStay("chrome", rules, world))
        assertFalse(GuardPolicy.mayStay("settings", rules, world))
        assertTrue(GuardPolicy.mayStay("pay", rules, world))
        assertTrue(GuardPolicy.mayStay("sms", rules, world))
        assertTrue(GuardPolicy.mayStay("systemui", rules, world))
        assertTrue("an app with no launcher icon is never judged", GuardPolicy.mayStay("com.google.android.gms", rules, world))
    }
}
