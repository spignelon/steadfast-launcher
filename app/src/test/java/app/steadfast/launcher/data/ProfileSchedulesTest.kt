package app.steadfast.launcher.data

import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileSchedulesTest {
    private val work = Profile("work", "Work", schedule = ProfileSchedule(ProfileSchedule.WEEKDAYS, 9 * 60, 17 * 60))
    private val night = Profile("night", "Night", schedule = ProfileSchedule(ProfileSchedule.ALL_DAYS, 22 * 60, 6 * 60))
    private val personal = Profile("personal", "Personal")
    private fun settings(vararg p: Profile, active: String = "personal", applied: String? = null) =
        Settings(profiles = p.toList(), activeProfile = active, scheduleApplied = applied)

    @Test fun windowIsStartInclusiveEndExclusive() {
        val s = work.schedule!!
        assertFalse(ProfileSchedules.isActive(s, 0, 9 * 60 - 1))
        assertTrue(ProfileSchedules.isActive(s, 0, 9 * 60))
        assertTrue(ProfileSchedules.isActive(s, 0, 17 * 60 - 1))
        assertFalse(ProfileSchedules.isActive(s, 0, 17 * 60))
    }

    @Test fun weekendsAreSkipped() {
        assertFalse(ProfileSchedules.isActive(work.schedule!!, 5, 12 * 60))
        assertFalse(ProfileSchedules.isActive(work.schedule!!, 6, 12 * 60))
        assertTrue(ProfileSchedules.isActive(work.schedule!!, 4, 12 * 60))
    }

    @Test fun overnightWindowSpansMidnight() {
        val s = night.schedule!!
        assertTrue(ProfileSchedules.isActive(s, 2, 23 * 60))
        assertTrue(ProfileSchedules.isActive(s, 3, 2 * 60))
        assertFalse(ProfileSchedules.isActive(s, 3, 12 * 60))
    }

    @Test fun overnightWindowOnlyContinuesFromAnEnabledDay() {
        // Friday-night shift: Friday 22:00 runs into Saturday 06:00, but Saturday 02:00 is not itself a start day.
        val fri = ProfileSchedule(days = 1 shl 4, startMin = 22 * 60, endMin = 6 * 60)
        assertTrue(ProfileSchedules.isActive(fri, 4, 23 * 60))
        assertTrue(ProfileSchedules.isActive(fri, 5, 2 * 60))
        assertFalse(ProfileSchedules.isActive(fri, 4, 2 * 60))
        assertFalse(ProfileSchedules.isActive(fri, 5, 23 * 60))
    }

    @Test fun emptyWindowNeverMatches() {
        assertFalse(ProfileSchedules.isActive(ProfileSchedule(ProfileSchedule.ALL_DAYS, 600, 600), 0, 600))
    }

    @Test fun resolveReturnsFirstMatchOrNull() {
        assertEquals("work", ProfileSchedules.resolve(listOf(personal, work, night), 1, 10 * 60))
        assertNull(ProfileSchedules.resolve(listOf(personal, work, night), 1, 20 * 60))
    }

    @Test fun applySwitchesWhenWindowOpens() {
        val out = ProfileSchedules.apply(settings(personal, work), 1, 10 * 60)
        assertEquals("work", out.activeProfile)
        assertEquals("work", out.scheduleApplied)
    }

    @Test fun manualSwitchSticksUntilTheScheduleChanges() {
        val inWindow = ProfileSchedules.apply(settings(personal, work), 1, 10 * 60)
        val manual = inWindow.copy(activeProfile = "personal") // user overrides
        assertEquals("personal", ProfileSchedules.apply(manual, 1, 10 * 60 + 5).activeProfile)
    }

    @Test fun windowClosingFallsBackToFirstUnscheduledProfile() {
        val inWindow = ProfileSchedules.apply(settings(work, personal), 1, 10 * 60)
        val after = ProfileSchedules.apply(inWindow, 1, 18 * 60)
        assertEquals("personal", after.activeProfile)
        assertNull(after.scheduleApplied)
    }

    @Test fun noSchedulesMeansNoChanges() {
        val s = settings(personal, Profile("trading", "Trading"), active = "trading")
        assertEquals(s, ProfileSchedules.apply(s, 1, 10 * 60))
    }

    @Test fun describesSchedules() {
        assertEquals("Weekdays, 09:00 to 17:00", ProfileSchedules.describe(work.schedule!!))
        assertEquals("Every day, 22:00 to 06:00", ProfileSchedules.describe(night.schedule!!))
        assertEquals("Mon, Wed, 08:30 to 09:45", ProfileSchedules.describe(ProfileSchedule(0b101, 8 * 60 + 30, 9 * 60 + 45)))
    }
}
