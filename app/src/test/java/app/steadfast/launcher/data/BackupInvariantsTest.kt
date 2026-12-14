package app.steadfast.launcher.data

import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "A restore is never a way around the delay" checked on thousands of random settings pairs, plus the codec's robustness
 * (round trips of awkward text, garbage input, repeated clean-up).
 */
class BackupInvariantsTest {
    private val runs = 400

    @Test fun restoringOverAnExistingInstallNeverAddsAccess() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val now = g.stamp()
            val current = g.settings(now)
            val backup = g.settings(now)
            val out = BackupCodec.merge(current, backup, now, freshInstall = false)
            val tag = "seed $seed"

            // Home apps: a profile can only keep apps it already had; limits never rise; no-count can't switch on.
            for (p in out.profiles) {
                val local = current.profiles.firstOrNull { it.id == p.id }
                if (local == null) {
                    assertTrue("$tag: new profile must come back empty", p.apps.isEmpty())
                    assertTrue("$tag: new profile limit", p.limit <= current.profile.limit)
                    if (p.unlimited) assertTrue("$tag: no-count needs both sides", current.profile.unlimited)
                } else {
                    val had = local.apps.map { it.key }.toSet()
                    assertTrue("$tag: ${p.id} gained an app", p.apps.all { it.key in had })
                    if (p.unlimited) assertTrue("$tag: no-count switched on", local.unlimited)
                    if (!local.unlimited) assertTrue("$tag: ${p.id} limit rose", p.limit <= local.limit)
                    if (!p.unlimited) assertTrue("$tag: over the limit", p.apps.size <= p.limit)
                }
            }

            // Clock, calendar, weather: unchanged or removed, never swapped for a new app.
            for ((name, now_, then) in listOf(
                Triple("clock", out.clockApp, current.clockApp),
                Triple("calendar", out.calendarApp, current.calendarApp),
                Triple("weather", out.weatherApp, current.weatherApp),
            )) assertTrue("$tag: $name changed", now_ == null || now_.key == then?.key)

            // Gestures that open an app: only the one that was already set.
            fun check(slot: String, r: GestureAction, c: GestureAction) {
                if (r.type == GestureType.APP) assertTrue("$tag: $slot gained an app", c.type == GestureType.APP && c.app?.key == r.app?.key)
            }
            check("up", out.gestures.swipeUp, current.gestures.swipeUp)
            check("down", out.gestures.swipeDown, current.gestures.swipeDown)
            check("left", out.gestures.swipeLeft, current.gestures.swipeLeft)
            check("right", out.gestures.swipeRight, current.gestures.swipeRight)
            check("double", out.gestures.doubleTap, current.gestures.doubleTap)

            assertTrue("$tag: the wait for new apps got shorter", out.addWaitHours >= current.addWaitHours)
            // Requests already waiting are untouched; every new one starts its full wait now.
            val ids = out.profiles.map { it.id }.toSet()
            val keptBefore = current.pending.filter { it.slot != Slot.HOME || it.profileId in ids }
            val beforeById = keptBefore.associateBy { it.id }
            for (p in out.pending) {
                val before = beforeById[p.id]
                if (before != null) assertEquals("$tag: ${p.id} was altered", before, p)
                else {
                    assertEquals("$tag: new request wait", now, p.requestedAt)
                    assertEquals("$tag: new request uses the longer wait", out.addWaitHours, p.waitHours)
                }
            }
            assertTrue("$tag: lost a waiting request", keptBefore.all { b -> out.pending.any { it.id == b.id } } || out.pending.size >= CoolingOffPolicy.MAX_PENDING)
            assertTrue("$tag: queue cap", out.pending.size <= CoolingOffPolicy.MAX_PENDING)
            assertTrue("$tag: request for a missing profile", out.pending.all { it.slot != Slot.HOME || it.profileId in ids })
        }
    }

    @Test fun aFreshInstallTakesTheBackupButRestartsEveryWait() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val now = g.stamp()
            val out = BackupCodec.merge(Settings(), g.settings(now), now, freshInstall = true)
            assertTrue("seed $seed", out.onboarded)
            assertTrue("seed $seed", out.pending.all { it.requestedAt == now })
            assertTrue("seed $seed", out.profiles.all { it.lock?.changed == now })
        }
    }

    @Test fun cleanUpIsIdempotentAndRespectsTheBounds() {
        repeat(runs) { seed ->
            val s = Gen(seed).settings(Gen(seed).stamp())
            val once = BackupCodec.sanitize(s)
            assertEquals("seed $seed", once, BackupCodec.sanitize(once))
            assertTrue(once.profiles.size in 1..BackupCodec.MAX_PROFILES)
            assertTrue(once.profiles.all { it.limit in BackupCodec.MIN_LIMIT..BackupCodec.MAX_LIMIT && it.name.length <= 24 && it.name.isNotBlank() })
            assertTrue(once.profiles.any { it.id == once.activeProfile })
        }
    }

    @Test fun aBackupWithAwkwardTextRoundTrips() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val b = Backup(exportedAt = g.r.nextLong(0, 1L shl 40), settings = g.settings(g.stamp()), notes = List(g.r.nextInt(0, 6)) { g.note() })
            val back = (BackupCodec.decode(BackupCodec.encode(b)) as? BackupResult.Ok)?.backup
            assertEquals("seed $seed", b, back)
        }
    }

    @Test fun garbageNeverThrows() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val good = BackupCodec.encode(Backup(settings = g.settings(g.stamp())))
            val cut = good.take(g.r.nextInt(0, good.length))
            val mangled = StringBuilder(good).also { if (it.isNotEmpty()) it[g.r.nextInt(it.length)] = g.text(2).firstOrNull() ?: '#' }.toString()
            for (text in listOf(g.text(300), cut, mangled)) BackupCodec.decode(text) // must return a result, not throw
        }
    }

    @Test fun tasksAndNotesMergeWithoutLosingAnythingAndWithoutDuplicates() {
        repeat(runs) { seed ->
            val g = Gen(seed)
            val mine = List(g.r.nextInt(0, 8)) { g.note() }.distinctBy { it.id }
            val theirs = List(g.r.nextInt(0, 8)) { g.note() }.distinctBy { it.id } // a real backup never repeats an id
            val out = BackupCodec.mergeNotes(mine, theirs)
            assertEquals("seed $seed: duplicates", out.size, out.map { it.id }.toSet().size)
            assertTrue("seed $seed: lost mine", mine.all { m -> out.any { it.id == m.id } })
            assertTrue("seed $seed: lost theirs", theirs.all { t -> out.any { it.id == t.id } })
            for (o in out) {
                val newest = (mine + theirs).filter { it.id == o.id }.maxOf { it.updated }
                assertEquals("seed $seed: ${o.id} kept an older copy", newest, o.updated)
            }
            // Re-applying the same backup changes nothing.
            assertEquals("seed $seed", out, BackupCodec.mergeNotes(out, theirs))
        }
    }

    @Test fun theOldSettingsAreNotTouchedWhenTheBackupIsEmpty() {
        val g = Gen(11)
        val now = g.stamp()
        val current = g.settings(now)
        val out = BackupCodec.merge(current, Settings(), now, freshInstall = false)
        assertNotEquals(null, out)
        assertFalse(out.profiles.any { p -> p.apps.any { a -> current.profiles.none { it.apps.contains(a) } } })
    }

    @Test fun aRestoreDoesNotReplaceARequestAlreadyWaitingForTheSameSlot() {
        val now = Gen(1).stamp()
        val started = app.steadfast.launcher.model.Stamp(now.wall - 2 * 86_400_000L, now.elapsed - 2 * 86_400_000L, now.boot)
        val mine = app.steadfast.launcher.model.PendingApp("mine", Slot.CLOCK, app.steadfast.launcher.model.AppRef("a", "a.M", 0, "A"), null, requestedAt = started)
        val current = Settings(onboarded = true, pending = listOf(mine))
        val backup = Settings(onboarded = true, clockApp = app.steadfast.launcher.model.AppRef("b", "b.M", 0, "B"))
        val out = BackupCodec.merge(current, backup, now, freshInstall = false)
        assertEquals(listOf(mine), out.pending) // same app, same request id, same start time
        assertEquals(null, out.clockApp)
    }
}
