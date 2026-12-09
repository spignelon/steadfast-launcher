package app.steadfast.launcher.data

import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitLockPolicyTest {
    private val day = 24L * 60 * 60 * 1000
    private val start = Stamp(wall = 1_000_000_000_000, elapsed = 5_000, boot = 7)
    private val lock = LimitLock(changed = start)

    private fun later(wallMs: Long, elapsedMs: Long = wallMs, boot: Int = 7) =
        Stamp(start.wall + wallMs, start.elapsed + elapsedMs, boot)

    @Test fun noLock_allowsRaising() {
        assertTrue(LimitLockPolicy.canRaise(null, start))
        assertEquals(0L, LimitLockPolicy.remainingMs(null, start))
    }

    @Test fun freshLock_blocksRaising() {
        assertFalse(LimitLockPolicy.canRaise(lock, later(day)))
        assertEquals(6 * day, LimitLockPolicy.remainingMs(lock, later(day)))
    }

    @Test fun afterSevenDays_allowsRaising() {
        assertTrue(LimitLockPolicy.canRaise(lock, later(7 * day)))
    }

    @Test fun clockMovedForwardInSameBoot_doesNotUnlock() {
        // user sets the system date 30 days ahead, but only 1 minute of real time passed
        val now = later(wallMs = 30 * day, elapsedMs = 60_000)
        assertFalse(LimitLockPolicy.canRaise(lock, now))
    }

    @Test fun clockMovedBackwards_doesNotShortenLock() {
        val now = later(wallMs = -3 * day, elapsedMs = 2 * day)
        assertEquals(7 * day, LimitLockPolicy.remainingMs(lock, now))
    }

    @Test fun afterReboot_usesWallClock() {
        assertTrue(LimitLockPolicy.canRaise(lock, later(8 * day, elapsedMs = 100, boot = 8)))
        assertFalse(LimitLockPolicy.canRaise(lock, later(2 * day, elapsedMs = 100, boot = 8)))
    }

    @Test fun emergencyUnlock_needsTenMinutes() {
        val started = LimitLock(changed = start, emergency = later(day))
        assertNull(LimitLockPolicy.emergencyRemainingMs(lock, later(day)))
        assertEquals(10 * 60_000L, LimitLockPolicy.emergencyRemainingMs(started, later(day)))
        assertFalse(LimitLockPolicy.canRaiseNow(started, later(day + 5 * 60_000)))
        assertTrue(LimitLockPolicy.canRaiseNow(started, later(day + 10 * 60_000)))
    }
}
