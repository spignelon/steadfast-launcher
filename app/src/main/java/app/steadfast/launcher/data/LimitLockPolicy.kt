package app.steadfast.launcher.data

import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Stamp
import kotlin.math.max
import kotlin.math.min

/**
 * Rules for the "raise the app limit only after 7 days" feature. Pure functions so they are unit-testable.
 *
 * Time cheating is mitigated, not eliminated: inside one boot we trust the smaller of wall-clock delta and
 * monotonic delta (so moving the clock forward does nothing); across reboots we fall back to the wall clock,
 * and a backwards wall clock never shortens the lock.
 */
object LimitLockPolicy {
    const val LOCK_MS = 7L * 24 * 60 * 60 * 1000
    const val EMERGENCY_MS = 10L * 60 * 1000

    fun elapsedSince(then: Stamp, now: Stamp): Long {
        val wall = now.wall - then.wall
        val sameBoot = then.boot == now.boot && now.elapsed >= then.elapsed
        val delta = if (sameBoot) min(wall, now.elapsed - then.elapsed) else wall
        return max(0L, delta)
    }

    /** Remaining lock time; 0 when raising is allowed (also when there has never been a lock). */
    fun remainingMs(lock: LimitLock?, now: Stamp): Long =
        if (lock == null) 0L else max(0L, LOCK_MS - elapsedSince(lock.changed, now))

    fun canRaise(lock: LimitLock?, now: Stamp): Boolean = remainingMs(lock, now) == 0L

    /** Null when no emergency unlock was started, else time left before it can be confirmed. */
    fun emergencyRemainingMs(lock: LimitLock?, now: Stamp): Long? =
        lock?.emergency?.let { max(0L, EMERGENCY_MS - elapsedSince(it, now)) }

    fun canRaiseNow(lock: LimitLock?, now: Stamp): Boolean =
        canRaise(lock, now) || emergencyRemainingMs(lock, now) == 0L
}
