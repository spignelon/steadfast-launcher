package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.MorningSettings
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.random.Random

/** Seeded property tests: whatever the settings and the order of changes, a morning lock can't be got out of. */
class MorningInvariantsTest {
    private fun app(n: Int) = AppRef("p$n", "p$n.Main", 0, "App $n")
    private val profiles = listOf(Profile("personal", "Personal", listOf(app(0), app(1))), Profile("work", "Work", listOf(app(6), app(7))))

    private fun random(r: Random, enabled: Boolean = r.nextInt(5) != 0) = MorningPolicy.clean(
        MorningSettings(
            enabled,
            List(r.nextInt(1, 3)) {
                val start = r.nextInt(0, 96) * 15
                ProfileSchedule(r.nextInt(0, 128), start, (start + r.nextInt(0, 24) * 15) % 1440)
            },
            List(r.nextInt(0, 3)) { app(r.nextInt(2, 6)) },
            listOf(null, "work", "personal")[r.nextInt(3)],
            r.nextInt(0, 96) * 15,
        ),
    )

    private fun time(r: Random) = LocalDateTime.of(2026, 12, 28, 0, 0).plusMinutes(r.nextLong(0, 7 * 24 * 60))

    @Test fun noSequenceOfAllowedChangesLoosensALockThatIsOn() {
        repeat(60) { seed ->
            val r = Random(seed)
            var m = random(r, enabled = true)
            var t = time(r)
            repeat(20) {
                t = t.plusMinutes(r.nextLong(0, 300))
                val on = MorningPolicy.current(m, t)
                val allowed = MorningPolicy.allowedApps(Settings(profiles = profiles, morning = m), t).map { a -> a.key }.toSet()
                val next = random(r)
                if (MorningPolicy.canChange(m, next, t)) m = next
                if (on != null) {
                    assertTrue("seed $seed: ended early at $t", MorningPolicy.isActive(m, t))
                    val after = MorningPolicy.allowedApps(Settings(profiles = profiles, morning = m), t).map { a -> a.key }.toSet()
                    assertTrue("seed $seed: more apps at $t", allowed.containsAll(after))
                }
            }
        }
    }

    @Test fun aChangeAllowedWhileFrozenNeverFreesTheNextWindow() {
        repeat(120) { seed ->
            val r = Random(seed)
            val old = random(r, enabled = true)
            val new = random(r)
            val t = time(r)
            if (old == new || !MorningPolicy.isFrozen(old, t) || !MorningPolicy.canChange(old, new, t)) return@repeat
            for (ahead in 0L..MorningPolicy.FREEZE_MIN) {
                val later = t.plusMinutes(ahead)
                if (MorningPolicy.isActive(old, later)) assertTrue("seed $seed: freed $later", MorningPolicy.isActive(new, later))
            }
            assertFalse("seed $seed", MorningPolicy.isLoosening(old, new))
        }
    }
}
