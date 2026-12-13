package app.steadfast.launcher.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/** The guard's rules and the day arithmetic checked on thousands of random cases. The seed is part of every failure message. */
class GuardInvariantsTest {
    private val runs = 500
    private val zones = listOf("UTC", "Asia/Kolkata", "America/New_York", "Europe/London", "Pacific/Auckland", "Asia/Kathmandu", "America/St_Johns").map(ZoneId::of)

    // ---- the day window ----

    @Test fun aDayStartIsAlwaysAtOrBeforeNowAndTheNextIsAfter() {
        repeat(runs * 4) { seed ->
            val r = Random(seed)
            val now = 1_600_000_000_000L + r.nextLong(0, 365L * 6 * 86_400_000)
            val z = zones[r.nextInt(zones.size)]
            val m = r.nextInt(0, 1440)
            val start = DayWindow.startOf(now, z, m)
            val next = DayWindow.nextStart(now, z, m)
            val tag = "seed $seed zone $z min $m now ${Instant.ofEpochMilli(now)}"
            assertTrue("$tag: start after now", start <= now)
            assertTrue("$tag: next not after now", next > now)
            val len = next - start
            assertTrue("$tag: a day is 23 to 25 hours, was ${len / 3_600_000.0}", len in 23L * 3_600_000..25L * 3_600_000)
            assertEquals("$tag: not idempotent", start, DayWindow.startOf(start, z, m))
            assertEquals("$tag: next must be where the next day begins", next, DayWindow.startOf(next, z, m))
            assertTrue("$tag: just before next is still this day", DayWindow.startOf(next - 1, z, m) == start)
        }
    }

    // ---- usage ----

    @Test fun usageNeverExceedsTheTimeThatPassedInTheDay() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val z = zones[r.nextInt(zones.size)]
            val m = r.nextInt(0, 1440)
            var wall = 1_700_000_000_000L + r.nextLong(0, 200L * 86_400_000)
            var u = UsageDay()
            var added = 0L
            repeat(r.nextInt(1, 60)) {
                wall += r.nextLong(0, 4L * 3_600_000) // a gap
                val dur = r.nextLong(1, 2L * 3_600_000)
                u = u.add("app${r.nextInt(4)}", wall, dur, z, m)
                wall += dur
                added += dur
                val start = DayWindow.startOf(wall, z, m)
                val total = u.ms.values.sum()
                val tag = "seed $seed"
                assertTrue("$tag: negative time", u.ms.values.all { it > 0 })
                assertTrue("$tag: counted $total ms but only ${wall - start} ms of the day have passed", total <= wall - start)
                assertTrue("$tag: counted more than was added", total <= added)
                assertEquals("$tag: the stored day is not today's", start, u.dayStart)
            }
        }
    }

    @Test fun anAppNeverGainsTimeFromAStretchThatDidNotInvolveIt() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val z = zones[r.nextInt(zones.size)]
            val m = r.nextInt(0, 1440)
            val wall = 1_700_000_000_000L + r.nextLong(0, 100L * 86_400_000)
            val u = UsageDay().add("a", wall, r.nextLong(1, 3_600_000), z, m)
            val u2 = u.add("b", wall + 4_000_000, r.nextLong(1, 3_600_000), z, m)
            if (u2.dayStart == u.dayStart) assertEquals("seed $seed", u.ms["a"], u2.ms["a"])
        }
    }

    // ---- the rules ----

    @Test fun onlyUnchosenLaunchableActivitiesAreEverClosed() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val pkgs = List(14) { "p$it" }
            val launchable = pkgs.filter { r.nextInt(5) != 0 }.toSet()
            val never = pkgs.filter { r.nextInt(6) == 0 }.toSet() + "home"
            val chosen = pkgs.filter { r.nextInt(3) == 0 }.toSet()
            val handoffs = r.nextBoolean()
            val world = GuardWorld(launchable, launchable.map { "$it/$it.Main" }.toSet(), never)
            var memory = GuardMemory()
            var now = 1_000L
            repeat(80) { step ->
                now += r.nextLong(0, 5_000)
                if (r.nextInt(8) == 0) memory = memory.withPass(now)
                val pkg = if (r.nextInt(10) == 0) "home" else pkgs[r.nextInt(pkgs.size)]
                val isActivity = r.nextInt(6) != 0
                val cls = if (r.nextBoolean()) "$pkg.Main" else "$pkg.Other"
                val v = GuardPolicy.decide(pkg, cls, isActivity, now, chosen, handoffs, world, memory)
                val tag = "seed $seed step $step $pkg $v"
                if (v == Verdict.BLOCK) {
                    assertTrue("$tag: not an activity", isActivity)
                    assertTrue("$tag: not launchable", pkg in launchable)
                    assertFalse("$tag: a never-closed app", pkg in never)
                    assertFalse("$tag: a chosen app", pkg in chosen)
                }
                if (pkg in chosen && pkg in launchable && isActivity && pkg !in never) assertEquals("$tag: chosen must be allowed", Verdict.CHOSEN, v)
                if (!handoffs) assertFalse("$tag: a hand-off while strict", v == Verdict.HANDOFF)
                memory = GuardPolicy.after(memory, pkg, v)
            }
        }
    }

    @Test fun aPassIsUsedAtMostOnce() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val world = GuardWorld(setOf("a", "b", "c"), emptySet(), setOf("home"))
            var memory = GuardMemory().withPass(1_000)
            var passes = 0
            var now = 1_000L
            repeat(10) {
                now += r.nextLong(0, 200)
                val pkg = listOf("a", "b", "c")[r.nextInt(3)]
                val v = GuardPolicy.decide(pkg, "$pkg.X", true, now, emptySet(), false, world, memory)
                if (v == Verdict.PASS) passes++
                memory = GuardPolicy.after(memory, pkg, v)
            }
            assertTrue("seed $seed: used the pass $passes times", passes <= 1)
        }
    }
}
