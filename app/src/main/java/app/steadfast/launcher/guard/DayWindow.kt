package app.steadfast.launcher.guard

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** When "today" begins for the usage timer. The day starts at a time you choose (for example 4:00 if you sleep at 3). */
object DayWindow {
    const val MINUTES_PER_DAY = 24 * 60

    /** The latest moment at or before [nowMs] when a day started at [startMin] minutes after local midnight. */
    fun startOf(nowMs: Long, zone: ZoneId, startMin: Int): Long {
        val m = startMin.coerceIn(0, MINUTES_PER_DAY - 1)
        val time = LocalTime.of(m / 60, m % 60)
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        // atZone moves a time that doesn't exist (a clock change) forward, so a day start is always a real moment.
        var candidate = now.toLocalDate().atTime(time).atZone(zone)
        if (candidate.toInstant().toEpochMilli() > nowMs) candidate = now.toLocalDate().minusDays(1).atTime(time).atZone(zone)
        return candidate.toInstant().toEpochMilli()
    }

    /** The first day start strictly after [nowMs]. */
    fun nextStart(nowMs: Long, zone: ZoneId, startMin: Int): Long {
        val m = startMin.coerceIn(0, MINUTES_PER_DAY - 1)
        val time = LocalTime.of(m / 60, m % 60)
        val d = Instant.ofEpochMilli(startOf(nowMs, zone, m)).atZone(zone).toLocalDate()
        return d.plusDays(1).atTime(time).atZone(zone).toInstant().toEpochMilli()
    }

    /** "4:00 am" / "16:00" for the settings page. */
    fun label(startMin: Int, use24h: Boolean): String {
        val m = startMin.coerceIn(0, MINUTES_PER_DAY - 1)
        val h = m / 60
        val mm = (m % 60).toString().padStart(2, '0')
        return if (use24h) "${h.toString().padStart(2, '0')}:$mm"
        else "${if (h % 12 == 0) 12 else h % 12}:$mm ${if (h < 12) "am" else "pm"}"
    }
}
