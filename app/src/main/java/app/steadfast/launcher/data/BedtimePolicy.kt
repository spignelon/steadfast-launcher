package app.steadfast.launcher.data

import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.ProfileSchedule
import java.time.LocalDateTime

/** The rules of the bedtime lock, free of Android types so they can be unit tested. */
object BedtimePolicy {
    /** From this long before bedtime starts, nothing can be loosened. */
    const val FREEZE_MIN = 60L

    private fun day(t: LocalDateTime) = t.dayOfWeek.value - 1
    private fun minute(t: LocalDateTime) = t.hour * 60 + t.minute

    /** True while the lock is on: switched on and the window is open at [t]. */
    fun isActive(b: BedtimeSettings, t: LocalDateTime): Boolean =
        b.enabled && ProfileSchedules.isActive(b.schedule, day(t), minute(t))

    /** True from [FREEZE_MIN] minutes before the window opens until it closes. */
    fun isFrozen(b: BedtimeSettings, t: LocalDateTime): Boolean {
        if (!b.enabled) return false
        if (isActive(b, t)) return true
        // Looks ahead minute by minute; the window must open within the hour.
        for (m in 1..FREEZE_MIN) if (isActive(b, t.plusMinutes(m))) return true
        return false
    }

    /** True when bedtime covers (day 0 = Monday, minute of the day). */
    private fun covers(b: BedtimeSettings, day: Int, minute: Int) = ProfileSchedules.isActive(b.schedule, day, minute)

    /**
     * True when [new] is looser than [old]: it switches the lock off, frees a minute that [old] covered, or allows
     * an extra app that [old] did not. Making it stricter (more days, a longer window, fewer apps) never counts.
     */
    fun isLoosening(old: BedtimeSettings, new: BedtimeSettings): Boolean {
        if (!old.enabled) return false // nothing to loosen
        if (!new.enabled) return true
        val oldApps = old.extraApps.mapTo(HashSet()) { it.key }
        if (new.extraApps.any { it.key !in oldApps }) return true
        for (d in 0..6) for (m in 0 until 24 * 60) if (covers(old, d, m) && !covers(new, d, m)) return true
        return false
    }

    /** Whether [new] may replace [old] at [t]: nothing during bedtime, only stricter changes from an hour before, anything else. */
    fun canChange(old: BedtimeSettings, new: BedtimeSettings, t: LocalDateTime): Boolean = when {
        old == new -> true
        isActive(old, t) -> false
        isFrozen(old, t) -> !isLoosening(old, new)
        else -> true
    }

    /** Packages that may open during bedtime: the [essentials] (phone, messages, contacts, clock) and the extra apps. */
    fun allowedPackages(b: BedtimeSettings, essentials: Set<String>): Set<String> =
        essentials + b.extraApps.filter { !it.isShortcut }.map { it.pkg }

    /** Why a change is refused at [t], in words for a toast. */
    fun refusal(b: BedtimeSettings, t: LocalDateTime): String =
        if (isActive(b, t)) "Bedtime is on. You can change it when it ends at ${ProfileSchedules.clock(b.schedule.endMin)}."
        else "Bedtime starts at ${ProfileSchedules.clock(b.schedule.startMin)}. Until it ends you can only make it stricter."

    /** A tidy copy: minutes inside the day, only the seven days, at most [BedtimeSettings.MAX_EXTRA] real apps, no repeats. */
    fun clean(b: BedtimeSettings): BedtimeSettings = b.copy(
        schedule = b.schedule.copy(
            days = b.schedule.days and ProfileSchedule.ALL_DAYS,
            startMin = b.schedule.startMin.coerceIn(0, 24 * 60 - 1),
            endMin = b.schedule.endMin.coerceIn(0, 24 * 60 - 1),
        ),
        extraApps = b.extraApps.filter { !it.isShortcut }.distinctBy { it.key }.take(BedtimeSettings.MAX_EXTRA),
    )
}
