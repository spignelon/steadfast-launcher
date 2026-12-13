package app.steadfast.launcher.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class UsageDayTest {
    private val z = ZoneId.of("UTC")
    private fun at(d: Int, h: Int, mi: Int = 0, s: Int = 0) = LocalDateTime.of(2026, 3, d, h, mi, s).atZone(z).toInstant().toEpochMilli()
    private val min = 60_000L

    @Test fun addsUpTimeForAnApp() {
        var u = UsageDay()
        u = u.add("a", at(10, 9), 5 * min, z, 0)
        u = u.add("a", at(10, 10), 7 * min, z, 0)
        u = u.add("b", at(10, 11), 1 * min, z, 0)
        assertEquals(12 * min, u.usedMs("a", at(10, 12), z, 0))
        assertEquals(1 * min, u.usedMs("b", at(10, 12), z, 0))
        assertEquals(0L, u.usedMs("c", at(10, 12), z, 0))
    }

    @Test fun theNextDayStartsFromZero() {
        var u = UsageDay().add("a", at(10, 9), 30 * min, z, 0)
        assertEquals(0L, u.usedMs("a", at(11, 0, 1), z, 0))
        u = u.add("a", at(11, 9), 2 * min, z, 0)
        assertEquals(2 * min, u.usedMs("a", at(11, 10), z, 0))
    }

    @Test fun aStretchAcrossMidnightCountsOnlyTheNewDaysPart() {
        val u = UsageDay().add("a", at(10, 8), 10 * min, z, 0) // yesterday: 10 min
            .add("a", at(10, 23, 50), 30 * min, z, 0)          // 23:50 -> 00:20
        assertEquals(20 * min, u.usedMs("a", at(11, 1), z, 0))
    }

    @Test fun aLateDayStartKeepsTheSmallHoursInTheOldDay() {
        val startMin = 4 * 60
        var u = UsageDay().add("a", at(10, 20), 60 * min, z, startMin)
        u = u.add("a", at(11, 2), 60 * min, z, startMin) // 02:00 is still the day that began on the 10th at 04:00
        assertEquals(120 * min, u.usedMs("a", at(11, 3), z, startMin))
        assertEquals(0L, u.usedMs("a", at(11, 4), z, startMin))
    }

    @Test fun aStretchThatCrossesTheDayStartSplits() {
        val startMin = 4 * 60
        var u = UsageDay().add("a", at(10, 20), 60 * min, z, startMin)
        u = u.add("a", at(11, 3, 30), 60 * min, z, startMin) // 03:30 -> 04:30: only 30 min belong to the new day
        assertEquals(30 * min, u.usedMs("a", at(11, 5), z, startMin))
    }

    @Test fun noTimeAndNegativeTimeAreIgnored() {
        val u = UsageDay().add("a", at(10, 9), 5 * min, z, 0)
        assertSame(u, u.add("a", at(10, 10), 0, z, 0))
        assertSame(u, u.add("a", at(10, 10), -5, z, 0))
    }

    @Test fun movingTheDayStartResetsOnlyWhenADayStartPasses() {
        var u = UsageDay().add("a", at(10, 9), 10 * min, z, 0)
        // The day start is moved to 10:00 and then someone uses the app after that moment: a new day has begun.
        u = u.add("a", at(10, 10, 30), 5 * min, z, 10 * 60)
        assertEquals(5 * min, u.usedMs("a", at(10, 11), z, 10 * 60))
    }

    @Test fun aClockMovedBackToAnEarlierDayStartsThatDayFresh() {
        // Flying west: the local day is now earlier than the one that was being counted.
        var u = UsageDay().add("a", at(10, 9), 10 * min, z, 0)
        u = u.add("a", at(9, 12), 5 * min, z, 0)
        assertEquals(5 * min, u.usedMs("a", at(9, 13), z, 0))
        assertEquals(0L, u.usedMs("a", at(10, 12), z, 0)) // the 10th is not the day we hold any more
    }

    @Test fun aSmallClockAdjustmentWithinTheDayKeepsTheCount() {
        var u = UsageDay().add("a", at(10, 9), 10 * min, z, 0)
        u = u.add("a", at(10, 8, 59), 1 * min, z, 0) // the clock stepped back a minute, same day
        assertEquals(11 * min, u.usedMs("a", at(10, 12), z, 0))
    }

    @Test fun theClockFormat() {
        assertEquals("0:00:00", UsageDay.clock(0))
        assertEquals("0:00:59", UsageDay.clock(59_999))
        assertEquals("1:02:03", UsageDay.clock(3_723_000))
        assertEquals("12:00:00", UsageDay.clock(12 * 3_600_000L))
        assertEquals("0:00:00", UsageDay.clock(-5))
    }
}
