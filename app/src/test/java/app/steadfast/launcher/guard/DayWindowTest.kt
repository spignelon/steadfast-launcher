package app.steadfast.launcher.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DayWindowTest {
    private val utc = ZoneId.of("UTC")
    private fun at(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test fun midnightStartIsTheStartOfTheCalendarDay() {
        assertEquals(at(utc, 2026, 3, 10, 0), DayWindow.startOf(at(utc, 2026, 3, 10, 15, 30), utc, 0))
    }

    @Test fun aFourAmStartKeepsTheEarlyHoursInYesterday() {
        // Someone who sleeps at 3: at 02:00 it is still "yesterday"; at 04:00 a new day has started.
        assertEquals(at(utc, 2026, 3, 9, 4), DayWindow.startOf(at(utc, 2026, 3, 10, 2), utc, 4 * 60))
        assertEquals(at(utc, 2026, 3, 10, 4), DayWindow.startOf(at(utc, 2026, 3, 10, 4), utc, 4 * 60))
        assertEquals(at(utc, 2026, 3, 10, 4), DayWindow.startOf(at(utc, 2026, 3, 10, 23, 59), utc, 4 * 60))
    }

    @Test fun theLastMinuteOfTheDayWorks() {
        val start = 23 * 60 + 59
        assertEquals(at(utc, 2026, 3, 9, 23, 59), DayWindow.startOf(at(utc, 2026, 3, 10, 12), utc, start))
    }

    @Test fun nextStartIsStrictlyAfterNow() {
        val now = at(utc, 2026, 3, 10, 4)
        assertEquals(at(utc, 2026, 3, 11, 4), DayWindow.nextStart(now, utc, 4 * 60))
        assertTrue(DayWindow.nextStart(now - 1, utc, 4 * 60) == now)
    }

    @Test fun outOfRangeMinutesAreClamped() {
        val now = at(utc, 2026, 3, 10, 12)
        assertEquals(DayWindow.startOf(now, utc, 0), DayWindow.startOf(now, utc, -50))
        assertEquals(DayWindow.startOf(now, utc, 24 * 60 - 1), DayWindow.startOf(now, utc, 99_999))
    }

    @Test fun aSpringForwardDayIsStillOneDayAndStartsAtARealMoment() {
        val ny = ZoneId.of("America/New_York")
        // 2026-03-08: clocks jump 02:00 -> 03:00. A day that starts at 02:30 starts at 03:30 that day (the time doesn't exist).
        val start = DayWindow.startOf(at(ny, 2026, 3, 8, 12), ny, 2 * 60 + 30)
        val localStart = java.time.Instant.ofEpochMilli(start).atZone(ny)
        assertEquals(8, localStart.dayOfMonth)
        assertTrue(start <= at(ny, 2026, 3, 8, 12))
        assertTrue(DayWindow.nextStart(start, ny, 2 * 60 + 30) > start)
    }

    @Test fun aFallBackDayIsTwentyFiveHoursLong() {
        val lon = ZoneId.of("Europe/London")
        val a = at(lon, 2026, 10, 25, 0) // the day clocks go back
        val b = DayWindow.nextStart(a, lon, 0)
        assertEquals(25L * 3_600_000, b - a)
    }

    @Test fun labels() {
        assertEquals("12:00 am", DayWindow.label(0, false))
        assertEquals("4:30 am", DayWindow.label(4 * 60 + 30, false))
        assertEquals("12:15 pm", DayWindow.label(12 * 60 + 15, false))
        assertEquals("11:59 pm", DayWindow.label(23 * 60 + 59, false))
        assertEquals("04:00", DayWindow.label(4 * 60, true))
    }
}
