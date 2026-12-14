package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.ProfileSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BedtimePolicyTest {
    private fun app(pkg: String) = AppRef(pkg, "$pkg.Main", 0, pkg)
    private fun at(day: Int, h: Int, m: Int = 0): LocalDateTime = LocalDateTime.of(2026, 12, 14 + day, h, m) // 2026-12-14 is a Monday
    private val midnightTo7 = BedtimeSettings(enabled = true, schedule = ProfileSchedule(ProfileSchedule.ALL_DAYS, 0, 7 * 60))
    private val elevenTo7 = BedtimeSettings(enabled = true, schedule = ProfileSchedule(ProfileSchedule.ALL_DAYS, 23 * 60, 7 * 60))

    // ---- active ----

    @Test fun offIsNeverActive() = assertFalse(BedtimePolicy.isActive(midnightTo7.copy(enabled = false), at(0, 3)))

    @Test fun activeInsideTheWindowOnly() {
        assertTrue(BedtimePolicy.isActive(midnightTo7, at(0, 0, 0)))
        assertTrue(BedtimePolicy.isActive(midnightTo7, at(0, 6, 59)))
        assertFalse(BedtimePolicy.isActive(midnightTo7, at(0, 7, 0)))
        assertFalse(BedtimePolicy.isActive(midnightTo7, at(0, 23, 59)))
    }

    @Test fun aWindowPastMidnightCoversBothSides() {
        assertTrue(BedtimePolicy.isActive(elevenTo7, at(0, 23, 30)))
        assertTrue(BedtimePolicy.isActive(elevenTo7, at(1, 2)))
        assertFalse(BedtimePolicy.isActive(elevenTo7, at(1, 12)))
    }

    @Test fun onlyTheChosenDaysStartBedtime() {
        // Friday and Saturday nights only (bit 4 = Friday, bit 5 = Saturday): Friday 23:00 to Saturday 07:00
        val b = elevenTo7.copy(schedule = ProfileSchedule((1 shl 4) or (1 shl 5), 23 * 60, 7 * 60))
        assertFalse(BedtimePolicy.isActive(b, at(3, 23, 30))) // Thursday night
        assertTrue(BedtimePolicy.isActive(b, at(4, 23, 30))) // Friday night
        assertTrue(BedtimePolicy.isActive(b, at(5, 3))) // Saturday small hours belong to Friday's night
        assertTrue(BedtimePolicy.isActive(b, at(6, 3))) // Sunday small hours belong to Saturday's night
        assertFalse(BedtimePolicy.isActive(b, at(0, 3))) // Monday small hours belong to Sunday's night, which is off
    }

    // ---- frozen ----

    @Test fun frozenFromAnHourBefore() {
        assertFalse(BedtimePolicy.isFrozen(elevenTo7, at(0, 21, 59)))
        assertTrue(BedtimePolicy.isFrozen(elevenTo7, at(0, 22, 0)))
        assertTrue(BedtimePolicy.isFrozen(elevenTo7, at(0, 22, 30)))
        assertTrue(BedtimePolicy.isFrozen(elevenTo7, at(1, 3))) // while on
        assertFalse(BedtimePolicy.isFrozen(elevenTo7, at(1, 7, 0))) // ends
    }

    @Test fun theHourBeforeRollsOverMidnight() {
        assertTrue(BedtimePolicy.isFrozen(midnightTo7, at(0, 23, 0)))
        assertFalse(BedtimePolicy.isFrozen(midnightTo7, at(0, 22, 59)))
    }

    @Test fun offIsNeverFrozen() = assertFalse(BedtimePolicy.isFrozen(midnightTo7.copy(enabled = false), at(0, 3)))

    // ---- loosening ----

    @Test fun switchingOffIsLoosening() = assertTrue(BedtimePolicy.isLoosening(midnightTo7, midnightTo7.copy(enabled = false)))

    @Test fun switchingOnIsNeverLoosening() = assertFalse(BedtimePolicy.isLoosening(midnightTo7.copy(enabled = false), midnightTo7))

    @Test fun laterStartOrEarlierEndOrFewerDaysAreLoosening() {
        fun sched(f: (ProfileSchedule) -> ProfileSchedule) = midnightTo7.copy(schedule = f(midnightTo7.schedule))
        assertTrue(BedtimePolicy.isLoosening(midnightTo7, sched { it.copy(startMin = 60) }))
        assertTrue(BedtimePolicy.isLoosening(midnightTo7, sched { it.copy(endMin = 6 * 60) }))
        assertTrue(BedtimePolicy.isLoosening(midnightTo7, sched { it.copy(days = it.days xor 1) }))
    }

    @Test fun earlierStartOrLaterEndOrMoreDaysAreStricter() {
        val weekdays = midnightTo7.copy(schedule = ProfileSchedule(ProfileSchedule.WEEKDAYS, 0, 7 * 60))
        fun sched(f: (ProfileSchedule) -> ProfileSchedule) = midnightTo7.copy(schedule = f(midnightTo7.schedule))
        assertFalse(BedtimePolicy.isLoosening(midnightTo7, sched { it.copy(startMin = 23 * 60) }))
        assertFalse(BedtimePolicy.isLoosening(midnightTo7, sched { it.copy(endMin = 8 * 60) }))
        assertFalse(BedtimePolicy.isLoosening(weekdays, midnightTo7))
    }

    @Test fun addingAnExtraAppIsLooseningRemovingIsNot() {
        val one = midnightTo7.copy(extraApps = listOf(app("pay")))
        assertTrue(BedtimePolicy.isLoosening(midnightTo7, one))
        assertFalse(BedtimePolicy.isLoosening(one, midnightTo7))
        assertTrue(BedtimePolicy.isLoosening(one, one.copy(extraApps = listOf(app("cab")))))
    }

    // ---- what may change when ----

    @Test fun duringBedtimeNothingChanges() {
        assertFalse(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(enabled = false), at(0, 3)))
        assertFalse(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(schedule = midnightTo7.schedule.copy(endMin = 9 * 60)), at(0, 3)))
        assertTrue(BedtimePolicy.canChange(midnightTo7, midnightTo7, at(0, 3)))
    }

    @Test fun inTheHourBeforeOnlyStricterChangesGo() {
        val t = at(0, 23, 30)
        assertFalse(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(enabled = false), t))
        assertFalse(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(extraApps = listOf(app("pay"))), t))
        assertTrue(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(schedule = midnightTo7.schedule.copy(endMin = 8 * 60)), t))
    }

    @Test fun inTheDayEverythingGoes() {
        val t = at(0, 14)
        assertTrue(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(enabled = false), t))
        assertTrue(BedtimePolicy.canChange(midnightTo7, midnightTo7.copy(extraApps = listOf(app("pay"), app("cab"))), t))
    }

    @Test fun refusalSaysWhy() {
        assertEquals("Bedtime is on. You can change it when it ends at 07:00.", BedtimePolicy.refusal(midnightTo7, at(0, 3)))
        assertEquals("Bedtime starts at 23:00. Until it ends you can only make it stricter.", BedtimePolicy.refusal(elevenTo7, at(0, 22, 30)))
    }

    // ---- allowed apps and tidying ----

    @Test fun allowedAreTheEssentialsAndTheExtraApps() {
        val b = midnightTo7.copy(extraApps = listOf(app("pay"), app("cab")))
        assertEquals(setOf("dialer", "sms", "contacts", "clock", "pay", "cab"), BedtimePolicy.allowedPackages(b, setOf("dialer", "sms", "contacts", "clock")))
    }

    @Test fun cleanKeepsTwoRealAppsAndValidTimes() {
        val b = BedtimeSettings(
            true, ProfileSchedule(days = 0xFFFF, startMin = -5, endMin = 99_999),
            listOf(app("a"), AppRef.shortcut("b", "id", 0, "web"), app("a"), app("c"), app("d")),
        )
        val c = BedtimePolicy.clean(b)
        assertEquals(ProfileSchedule.ALL_DAYS, c.schedule.days)
        assertEquals(0, c.schedule.startMin)
        assertEquals(24 * 60 - 1, c.schedule.endMin)
        assertEquals(listOf("a", "c"), c.extraApps.map { it.pkg })
    }
}
