package app.steadfast.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WordClockTest {
    @Test fun onTheHour() {
        assertEquals("six o'clock", WordClock.text(6, 0))
        assertEquals("six o'clock", WordClock.text(18, 1))
        assertEquals("one o'clock", WordClock.text(13, 0))
    }

    @Test fun noonAndMidnight() {
        assertEquals("noon", WordClock.text(12, 0))
        assertEquals("midnight", WordClock.text(0, 0))
        assertEquals("midnight", WordClock.text(23, 58)) // rounds up across the day boundary
    }

    @Test fun pastTheHour() {
        assertEquals("five past six", WordClock.text(6, 5))
        assertEquals("ten past six", WordClock.text(6, 11))
        assertEquals("quarter past six", WordClock.text(6, 15))
        assertEquals("twenty past six", WordClock.text(6, 20))
        assertEquals("twenty five past six", WordClock.text(6, 27))
        assertEquals("half past six", WordClock.text(6, 30))
    }

    @Test fun toTheNextHour() {
        assertEquals("twenty five to seven", WordClock.text(6, 33))
        assertEquals("twenty to seven", WordClock.text(6, 40))
        assertEquals("quarter to seven", WordClock.text(6, 45))
        assertEquals("ten to seven", WordClock.text(6, 50))
        assertEquals("five to seven", WordClock.text(6, 55))
    }

    @Test fun roundsToNearestFive() {
        assertEquals("five past six", WordClock.text(6, 3))
        assertEquals("six o'clock", WordClock.text(6, 2))
        assertEquals("seven o'clock", WordClock.text(6, 58))
    }

    @Test fun wrapsTwelveAndEleven() {
        assertEquals("five to twelve", WordClock.text(11, 55))
        assertEquals("quarter to one", WordClock.text(12, 45))
        assertEquals("quarter to twelve", WordClock.text(23, 45).replace("midnight", "twelve"))
    }

    @Test fun linesForLayout() {
        assertEquals(listOf("quarter", "past", "six"), WordClock.lines(6, 15))
        assertEquals(listOf("six", "o'clock"), WordClock.lines(6, 0))
        assertEquals(listOf("midnight"), WordClock.lines(0, 0))
    }
}
