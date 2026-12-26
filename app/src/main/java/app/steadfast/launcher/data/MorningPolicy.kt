package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.MorningSettings
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import java.time.LocalDateTime

/** The rules of the morning lock, free of Android types so they can be unit tested. Days are 0 = Monday, times minutes of the day. */
object MorningPolicy {
    /** From this long before a window opens, nothing can be loosened: it is meant to be out of reach the night before. */
    const val FREEZE_MIN = 12L * 60

    private const val DAY = 24 * 60

    private fun day(t: LocalDateTime) = t.dayOfWeek.value - 1
    private fun minute(t: LocalDateTime) = t.hour * 60 + t.minute

    /** How long [w] stays open, in minutes. Start == end means never. */
    fun length(w: ProfileSchedule): Int = (w.endMin - w.startMin + DAY) % DAY

    /** The window open at this minute, or null. */
    private fun window(m: MorningSettings, day: Int, minute: Int): ProfileSchedule? =
        m.windows.firstOrNull { ProfileSchedules.isActive(it, day, minute) }

    /** True when the work profile's apps are open too: the window has reached [MorningSettings.workFromMin]. */
    private fun workOpen(m: MorningSettings, day: Int, minute: Int): Boolean {
        if (m.workProfileId == null) return false
        val w = window(m, day, minute) ?: return false
        val from = (m.workFromMin - w.startMin + DAY) % DAY
        val since = (minute - w.startMin + DAY) % DAY
        // A work time outside this window does nothing in it (a 10:00 office time and a weekend window from 12:00).
        return from < length(w) && since >= from
    }

    /** The window open at [t] when the lock is switched on, or null. */
    fun current(m: MorningSettings, t: LocalDateTime): ProfileSchedule? = if (m.enabled) window(m, day(t), minute(t)) else null

    fun isActive(m: MorningSettings, t: LocalDateTime): Boolean = current(m, t) != null

    /** True from [FREEZE_MIN] minutes before a window opens until it closes. */
    fun isFrozen(m: MorningSettings, t: LocalDateTime): Boolean {
        if (!m.enabled) return false
        for (ahead in 0..FREEZE_MIN) if (isActive(m, t.plusMinutes(ahead))) return true
        return false
    }

    /**
     * True when [new] is looser than [old]: it switches the lock off, frees a minute that [old] covered, allows an app that
     * [old] did not, or opens work apps at a time when [old] kept them closed (earlier, newly, or from another profile).
     */
    fun isLoosening(old: MorningSettings, new: MorningSettings): Boolean {
        if (!old.enabled) return false
        if (!new.enabled) return true
        val oldApps = old.apps.mapTo(HashSet()) { it.key }
        if (new.apps.any { it.key !in oldApps }) return true
        val otherProfile = old.workProfileId != new.workProfileId
        for (d in 0..6) for (min in 0 until DAY) {
            if (window(old, d, min) == null) continue
            if (window(new, d, min) == null) return true
            if (workOpen(new, d, min) && (otherProfile || !workOpen(old, d, min))) return true
        }
        return false
    }

    /** Whether [new] may replace [old] at [t]: nothing during the lock, only stricter changes while frozen, anything else. */
    fun canChange(old: MorningSettings, new: MorningSettings, t: LocalDateTime): Boolean = when {
        old == new -> true
        isActive(old, t) -> false
        isFrozen(old, t) -> !isLoosening(old, new)
        else -> true
    }

    /** True when bedtime and the morning lock are both on and share at least one minute of the week. Back to back is fine. */
    fun overlaps(b: BedtimeSettings, m: MorningSettings): Boolean {
        if (!b.enabled || !m.enabled) return false
        for (d in 0..6) for (min in 0 until DAY) {
            if (ProfileSchedules.isActive(b.schedule, d, min) && window(m, d, min) != null) return true
        }
        return false
    }

    fun overlapMessage(b: BedtimeSettings): String =
        "That overlaps bedtime (${ProfileSchedules.clock(b.schedule.startMin)} to ${ProfileSchedules.clock(b.schedule.endMin)}). Pick a later time."

    /** The apps (beyond the essentials) that may open at [t]: the chosen ones, and the work profile's home apps once it is time. */
    fun allowedApps(s: Settings, t: LocalDateTime): List<AppRef> {
        val m = s.morning
        val work = if (workOpen(m, day(t), minute(t))) workApps(s) else emptyList()
        return (m.apps + work).filter { !it.isShortcut }.distinctBy { it.key }
    }

    private fun workApps(s: Settings): List<AppRef> = s.profiles.firstOrNull { it.id == s.morning.workProfileId }?.apps.orEmpty()

    /** When the work apps will open in the window that is on at [t], or null when they are open already or won't be. */
    fun workLaterAt(s: Settings, t: LocalDateTime): Int? {
        val m = s.morning
        val w = current(m, t) ?: return null
        if (m.workProfileId == null || workApps(s).none { !it.isShortcut }) return null
        val from = (m.workFromMin - w.startMin + DAY) % DAY
        val since = (minute(t) - w.startMin + DAY) % DAY
        return if (from < length(w) && since < from) m.workFromMin else null
    }

    /** When [pkg], closed now, will open again. */
    fun opensAt(s: Settings, t: LocalDateTime, pkg: String): Int {
        workLaterAt(s, t)?.let { at -> if (workApps(s).any { it.pkg == pkg && !it.isShortcut }) return at }
        return current(s.morning, t)?.endMin ?: 0
    }

    /** Why a change is refused at [t], in words for a toast. */
    fun refusal(m: MorningSettings, t: LocalDateTime): String {
        current(m, t)?.let { return "The morning lock is on. You can change it when it ends at ${ProfileSchedules.clock(it.endMin)}." }
        return "Morning lock is near. Until it ends, only stricter changes."
    }

    /**
     * A tidy copy: at most [MorningSettings.MAX_WINDOWS] windows of at most [MorningSettings.MAX_LENGTH_MIN], each day in one
     * window only, at most [MorningSettings.MAX_APPS] real apps without repeats.
     */
    fun clean(m: MorningSettings): MorningSettings {
        var taken = 0
        val windows = m.windows.take(MorningSettings.MAX_WINDOWS).map { w ->
            val days = w.days and ProfileSchedule.ALL_DAYS and taken.inv()
            taken = taken or days
            val start = w.startMin.coerceIn(0, DAY - 1)
            var end = w.endMin.coerceIn(0, DAY - 1)
            if ((end - start + DAY) % DAY > MorningSettings.MAX_LENGTH_MIN) end = (start + MorningSettings.MAX_LENGTH_MIN) % DAY
            ProfileSchedule(days, start, end)
        }
        return m.copy(
            windows = windows,
            apps = m.apps.filter { !it.isShortcut }.distinctBy { it.key }.take(MorningSettings.MAX_APPS),
            workFromMin = m.workFromMin.coerceIn(0, DAY - 1),
        )
    }
}
