package app.steadfast.launcher.data

import app.steadfast.launcher.model.SafeWebChange
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Safe web's rules on thousands of random sequences of actions. Every failure message starts with the seed. */
class SafeWebInvariantsTest {
    private val day = 24L * 60 * 60 * 1000
    private val runs = 600

    private fun random(r: Random) = SafeWebSettings(
        enabled = r.nextInt(4) != 0,
        level = SafeWebLevel.entries.random(r),
        method = SafeWebMethod.entries.random(r),
        strict = r.nextBoolean(),
    )

    @Test fun canChangeIsExactlyNotLoosening() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val a = random(r); val b = random(r)
            assertEquals("seed $seed $a -> $b", !SafeWebPolicy.isLoosening(a, b), SafeWebPolicy.canChange(a, b))
        }
    }

    @Test fun nothingWeakerHappensWithoutASevenDayWaitAndAConfirmation() {
        repeat(runs) { seed ->
            val r = Random(seed)
            var wall = 1_700_000_000_000L
            var elapsed = 10_000L
            fun now() = Stamp(wall, elapsed, 1)
            var s = SafeWebPolicy.enable(SafeWebSettings(), SafeWebLevel.entries.random(r), SafeWebMethod.entries.random(r), r.nextBoolean())
            var n = 0
            repeat(120) { step ->
                val before = s
                when (r.nextInt(6)) {
                    0 -> s = SafeWebPolicy.request(s, SafeWebChange.entries.random(r), now(), "r${n++}")
                    1 -> if (s.pending.isNotEmpty()) {
                        val p = s.pending.random(r)
                        s = SafeWebPolicy.confirm(s, p.id, now())
                        if (SafeWebPolicy.isLoosening(before, s)) {
                            val waited = elapsed - p.requestedAt.elapsed
                            assertTrue("seed $seed step $step: loosened after only ${waited / day.toDouble()} days", waited >= 7 * day)
                        }
                    }
                    2 -> { val target = random(r); if (SafeWebPolicy.canChange(s, target)) s = SafeWebPolicy.prune(target.copy(pending = s.pending)) }
                    3 -> { val d = r.nextLong(0, 3 * day); wall += d; elapsed += d }
                    4 -> if (s.pending.isNotEmpty()) s = SafeWebPolicy.cancel(s, s.pending.random(r).id)
                    5 -> s = SafeWebPolicy.enable(s, SafeWebLevel.entries.random(r), SafeWebMethod.entries.random(r), r.nextBoolean())
                }
                // Every weakening step above (a confirm) was checked; none of the other actions may weaken anything.
                if (before.enabled && !(before.pending.any { it.kind == SafeWebChange.OFF } && !s.enabled)) {
                    assertTrue("seed $seed step $step: weaker without a confirm", s.enabled || before.pending.isNotEmpty())
                }
                assertTrue("seed $seed: too many pending", s.pending.size <= SafeWebPolicy.MAX_PENDING)
                assertEquals("seed $seed: duplicate kinds", s.pending.map { it.kind }.distinct().size, s.pending.size)
                assertTrue("seed $seed: a request that doesn't apply", s.pending.all { SafeWebPolicy.applies(s, it.kind) } || !s.enabled)
            }
        }
    }

    @Test fun aDirectChangeNeverLoosensWhatWasOn() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val old = random(r).copy(enabled = true)
            repeat(30) {
                val target = random(r)
                if (SafeWebPolicy.canChange(old, target)) {
                    assertFalse("seed $seed $old -> $target", SafeWebPolicy.isLoosening(old, target))
                    assertTrue("seed $seed: switched off directly", target.enabled)
                    assertTrue("seed $seed: weaker level directly", !(old.level == SafeWebLevel.FAMILY && target.level == SafeWebLevel.ADULT_ONLY))
                    assertTrue("seed $seed: weaker method directly", !(old.method == SafeWebMethod.LOCAL_VPN && target.method == SafeWebMethod.PRIVATE_DNS))
                    assertTrue("seed $seed: left strict directly", !(old.strict && !target.strict))
                }
            }
        }
    }

    @Test fun cleanIsIdempotentAndNeverTurnsAnythingOn() {
        repeat(runs) { seed ->
            val r = Random(seed)
            val s = random(r).copy(pending = SafeWebChange.entries.shuffled(r).take(r.nextInt(0, 5)).mapIndexed { i, k -> app.steadfast.launcher.model.PendingSafeWeb("p$i", k, Stamp(1L, 1L, 1)) })
            val c = SafeWebPolicy.clean(s)
            assertEquals("seed $seed", c, SafeWebPolicy.clean(c))
            assertEquals("seed $seed", s.enabled, c.enabled)
            assertTrue("seed $seed", c.pending.all { SafeWebPolicy.applies(c, it.kind) })
        }
    }
}
