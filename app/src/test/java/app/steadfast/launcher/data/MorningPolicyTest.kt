package app.steadfast.launcher.data

import app.steadfast.launcher.guard.GuardPolicy
import app.steadfast.launcher.guard.GuardWorld
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.MorningSettings
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class MorningPolicyTest {
    private fun app(p: String) = AppRef(p, "$p.Main", 0, p)

    // 2026-12-28 is a Monday.
    private fun at(h: Int, m: Int = 0, day: Int = 0) = LocalDateTime.of(2026, 12, 28, h, m).plusDays(day.toLong())

    private val weekdays = ProfileSchedule(ProfileSchedule.WEEKDAYS, 9 * 60, 11 * 60)
    private val weekend = ProfileSchedule(0b1100000, 12 * 60, 14 * 60)
    private val lock = MorningSettings(true, listOf(weekdays, weekend), listOf(app("calm")), "work", 10 * 60)
    private val settings = Settings(
        onboarded = true,
        profiles = listOf(Profile("personal", "Personal", listOf(app("chat"), app("calm"))), Profile("work", "Work", listOf(app("mail")))),
        morning = lock,
    )

    @Test fun eachKindOfDayHasItsOwnTime() {
        assertTrue(MorningPolicy.isActive(lock, at(9)))
        assertFalse(MorningPolicy.isActive(lock, at(8, 59)))
        assertFalse(MorningPolicy.isActive(lock, at(11)))
        assertFalse(MorningPolicy.isActive(lock, at(10, day = 5)))
        assertTrue(MorningPolicy.isActive(lock, at(12, day = 5)))
        assertFalse(MorningPolicy.isActive(lock.copy(enabled = false), at(9)))
    }

    @Test fun workAppsJoinAtTheirTime() {
        assertEquals(listOf("calm"), MorningPolicy.allowedApps(settings, at(9, 59)).map { it.pkg })
        assertEquals(listOf("calm", "mail"), MorningPolicy.allowedApps(settings, at(10)).map { it.pkg })
        assertEquals(10 * 60, MorningPolicy.workLaterAt(settings, at(9)))
        assertNull(MorningPolicy.workLaterAt(settings, at(10)))
        assertEquals(10 * 60, MorningPolicy.opensAt(settings, at(9), "mail"))
        assertEquals(11 * 60, MorningPolicy.opensAt(settings, at(9), "chat"))
    }

    @Test fun aWorkTimeOutsideTheWindowDoesNothingThere() {
        // 10:00 is before the weekend's 12:00 window, so work apps stay closed all through it.
        assertEquals(listOf("calm"), MorningPolicy.allowedApps(settings, at(13, day = 5)).map { it.pkg })
        assertNull(MorningPolicy.workLaterAt(settings, at(12, day = 5)))
    }

    @Test fun frozenFromTwelveHoursBefore() {
        assertFalse(MorningPolicy.isFrozen(lock, at(20, 59, day = -1 + 1)))
        assertTrue(MorningPolicy.isFrozen(lock, at(21)))
        assertTrue(MorningPolicy.isFrozen(lock, at(10)))
        assertFalse(MorningPolicy.isFrozen(lock, at(11)))
    }

    @Test fun whatCountsAsLooser() {
        assertTrue(MorningPolicy.isLoosening(lock, lock.copy(enabled = false)))
        assertTrue(MorningPolicy.isLoosening(lock, lock.copy(windows = listOf(weekdays))))
        assertTrue(MorningPolicy.isLoosening(lock, lock.copy(apps = lock.apps + app("chat"))))
        assertTrue(MorningPolicy.isLoosening(lock, lock.copy(workFromMin = 9 * 60 + 30)))
        assertTrue(MorningPolicy.isLoosening(lock, lock.copy(workProfileId = "personal")))
        assertTrue(MorningPolicy.isLoosening(lock.copy(workProfileId = null), lock))
        assertFalse(MorningPolicy.isLoosening(lock, lock.copy(workProfileId = null)))
        assertFalse(MorningPolicy.isLoosening(lock, lock.copy(workFromMin = 10 * 60 + 30)))
        assertFalse(MorningPolicy.isLoosening(lock, lock.copy(apps = emptyList())))
        assertFalse(MorningPolicy.isLoosening(lock, lock.copy(windows = listOf(weekdays.copy(endMin = 12 * 60), weekend))))
    }

    @Test fun bedtimeAndMorningMayTouchButNotOverlap() {
        fun bed(start: Int, end: Int) = BedtimeSettings(true, ProfileSchedule(ProfileSchedule.ALL_DAYS, start, end))
        assertFalse(MorningPolicy.overlaps(bed(23 * 60, 9 * 60), lock))
        assertTrue(MorningPolicy.overlaps(bed(23 * 60, 9 * 60 + 1), lock))
        assertFalse(MorningPolicy.overlaps(bed(11 * 60, 12 * 60).copy(enabled = false), lock))
        assertTrue(MorningPolicy.overlaps(bed(10 * 60 + 59, 12 * 60), lock))
        assertFalse(MorningPolicy.overlaps(bed(23 * 60, 9 * 60 + 1), lock.copy(enabled = false)))
    }

    @Test fun cleanCapsTheLengthAndKeepsOneTimeADay() {
        val c = MorningPolicy.clean(
            MorningSettings(
                true,
                listOf(ProfileSchedule(ProfileSchedule.WEEKDAYS, 9 * 60, 23 * 60), ProfileSchedule(ProfileSchedule.ALL_DAYS, 12 * 60, 13 * 60), weekend, weekend),
                List(9) { app("a$it") } + AppRef.shortcut("com.browser", "s", 0, "Site"),
            ),
        )
        assertEquals(MorningSettings.MAX_WINDOWS, c.windows.size)
        assertEquals(15 * 60, c.windows[0].endMin)
        assertEquals(0b1100000, c.windows[1].days)
        assertEquals(0, c.windows[2].days)
        assertEquals(MorningSettings.MAX_APPS, c.apps.size)
    }

    @Test fun theGuardAllowsOnlyTheMorningSetAndClosesSettings() {
        val world = GuardWorld(setOf("calm", "chat", "sms", "settings"), emptySet(), setOf("settings", "x"), setOf("settings"))
        val rules = GuardPolicy.rules(settings, false, setOf("sms"), world, morning = setOf("calm"))
        assertEquals(setOf("sms", "calm"), rules.chosen)
        assertFalse("settings" in rules.neverBlock)
        assertEquals(setOf("sms"), GuardPolicy.rules(settings, false, setOf("sms"), world, safeWebDown = true, morning = setOf("calm")).chosen)
    }

    @Test fun aRestoreKeepsAMorningLockThatIsOnAndNeverMakesAnOverlap() {
        val now = Stamp(1_700_000_000_000L, 5_000L, 1)
        val bed = BedtimeSettings(true, ProfileSchedule(ProfileSchedule.ALL_DAYS, 23 * 60, 10 * 60))
        val kept = BackupCodec.merge(settings, Settings(onboarded = true), now, freshInstall = false)
        assertEquals(lock, kept.morning)
        // Morning is on here; a bedtime from the backup that would overlap it is left out.
        val a = BackupCodec.merge(settings, Settings(onboarded = true, bedtime = bed), now, freshInstall = false)
        assertFalse(a.bedtime.enabled)
        assertTrue(a.morning.enabled)
        // Bedtime is on here; the backup's overlapping morning lock is left out.
        val b = BackupCodec.merge(Settings(onboarded = true, bedtime = bed), settings, now, freshInstall = false)
        assertTrue(b.bedtime.enabled)
        assertFalse(b.morning.enabled)
        // A hand-edited file with both, on a fresh install.
        assertFalse(BackupCodec.merge(Settings(), settings.copy(bedtime = bed), now, freshInstall = true).morning.enabled)
    }
}
