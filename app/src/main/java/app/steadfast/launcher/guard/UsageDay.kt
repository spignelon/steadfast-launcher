package app.steadfast.launcher.guard

import kotlinx.serialization.Serializable
import java.time.ZoneId

/**
 * How long each app has been in front since [dayStart]. Pure, so the day rollover and the splitting of a stretch that
 * crosses the day boundary are unit tested. Times are in milliseconds.
 */
@Serializable
data class UsageDay(val dayStart: Long = 0L, val ms: Map<String, Long> = emptyMap()) {

    /**
     * Adds [durationMs] spent in [pkg], starting at wall-clock [startWall]. If the stretch reaches into a new day, the
     * old day's totals are dropped and only the part after the new day's start is counted.
     */
    fun add(pkg: String, startWall: Long, durationMs: Long, zone: ZoneId, startMin: Int): UsageDay {
        if (durationMs <= 0) return this
        val end = startWall + durationMs
        val dayOfEnd = DayWindow.startOf(end, zone, startMin)
        return if (dayOfEnd != dayStart) {
            // A new day began, this is the first sample, or the clock or time zone moved to an earlier day (a flight west):
            // start clean and keep only what falls inside the day we are in now.
            val inside = (end - maxOf(startWall, dayOfEnd)).coerceAtLeast(0)
            UsageDay(dayOfEnd, if (inside > 0) mapOf(pkg to inside) else emptyMap())
        } else {
            // Still the same day. Only count what lies inside it.
            val inside = (end - maxOf(startWall, dayStart)).coerceAtMost(durationMs).coerceAtLeast(0)
            if (inside == 0L) this else copy(ms = ms + (pkg to (ms[pkg] ?: 0L) + inside))
        }
    }

    /** What [pkg] has used today as of [nowWall]; zero when what was counted belongs to another day. */
    fun usedMs(pkg: String, nowWall: Long, zone: ZoneId, startMin: Int): Long =
        if (DayWindow.startOf(nowWall, zone, startMin) != dayStart) 0L else ms[pkg] ?: 0L

    companion object {
        /** Formats [ms] as H:MM:SS for the floating timer, with the hours growing past 9 (no day roll-over: a day is at most 24 h). */
        fun clock(ms: Long): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
        }
    }
}
