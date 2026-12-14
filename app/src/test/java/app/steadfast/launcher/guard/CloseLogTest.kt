package app.steadfast.launcher.guard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloseLogTest {
    @Test fun anAppNeverClosedMayBeClosed() = assertTrue(CloseLog().mayCloseAgain("a", 1000))

    @Test fun notAgainWhileItsWindowIsStillGoingAway() {
        val l = CloseLog(); l.record("a", 1000)
        assertFalse(l.mayCloseAgain("a", 1000 + CloseLog.SETTLE_MS - 1))
        assertTrue(l.mayCloseAgain("a", 1000 + CloseLog.SETTLE_MS))
    }

    @Test fun anotherAppIsNotAffected() {
        val l = CloseLog(); l.record("a", 1000)
        assertTrue(l.mayCloseAgain("b", 1001))
    }

    @Test fun threeClosesInARowSilenceItForHalfAMinute() {
        val l = CloseLog(); var t = 1000L
        repeat(CloseLog.RUN) { l.record("a", t); t += CloseLog.SETTLE_MS + 500 }
        val last = t - (CloseLog.SETTLE_MS + 500)
        assertFalse(l.mayCloseAgain("a", last + 10_000))
        assertFalse(l.mayCloseAgain("a", last + CloseLog.QUIET_MS - 1))
        assertTrue(l.mayCloseAgain("a", last + CloseLog.QUIET_MS))
    }

    @Test fun twoClosesDoNotSilenceIt() {
        val l = CloseLog(); l.record("a", 1000); l.record("a", 1000 + CloseLog.SETTLE_MS + 1)
        assertTrue(l.mayCloseAgain("a", 1000 + 2 * CloseLog.SETTLE_MS + 2))
    }

    @Test fun quickRechecksOfTheSameCloseCountOnce() {
        val l = CloseLog(); l.record("a", 1000); l.record("a", 1200); l.record("a", 1300); l.record("a", 1400)
        assertTrue(l.mayCloseAgain("a", 1400 + CloseLog.SETTLE_MS))
    }

    @Test fun aLongQuietStretchStartsTheCountAgain() {
        val l = CloseLog(); var t = 1000L
        repeat(CloseLog.RUN) { l.record("a", t); t += CloseLog.SETTLE_MS + 500 }
        t += 2 * CloseLog.QUIET_MS
        l.record("a", t)
        assertTrue(l.mayCloseAgain("a", t + CloseLog.SETTLE_MS))
    }
}
