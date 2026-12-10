package app.steadfast.launcher.data

import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings

/** Pure schedule maths, kept free of Android types so it can be unit tested. */
object ProfileSchedules {
    private fun ProfileSchedule.hasDay(day: Int) = days shr day and 1 == 1

    /** [day] is 0 = Monday ... 6 = Sunday. Windows may run past midnight (22:00 to 06:00). */
    fun isActive(s: ProfileSchedule, day: Int, minute: Int): Boolean = when {
        s.startMin == s.endMin -> false
        s.startMin < s.endMin -> s.hasDay(day) && minute >= s.startMin && minute < s.endMin
        else -> (s.hasDay(day) && minute >= s.startMin) || (s.hasDay((day + 6) % 7) && minute < s.endMin)
    }

    /** The first scheduled profile whose window is open now, or null. */
    fun resolve(profiles: List<Profile>, day: Int, minute: Int): String? =
        profiles.firstOrNull { p -> p.schedule?.let { isActive(it, day, minute) } == true }?.id

    /**
     * Applies the schedule. Only acts when the schedule's decision *changes*, so a manual switch
     * sticks until the next window opens or closes. When a window closes we fall back to the first unscheduled profile.
     */
    fun apply(s: Settings, day: Int, minute: Int): Settings {
        val id = resolve(s.profiles, day, minute)
        if (id == s.scheduleApplied) return s
        val target = id ?: s.profiles.firstOrNull { it.schedule == null }?.id ?: s.profiles.first().id
        return s.copy(scheduleApplied = id, activeProfile = target)
    }

    fun describe(s: ProfileSchedule): String {
        val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val days = when (s.days) {
            ProfileSchedule.ALL_DAYS -> "Every day"
            ProfileSchedule.WEEKDAYS -> "Weekdays"
            0 -> "No days"
            else -> names.filterIndexed { i, _ -> s.days shr i and 1 == 1 }.joinToString(", ")
        }
        return "$days, ${clock(s.startMin)} to ${clock(s.endMin)}"
    }

    fun clock(min: Int) = "%02d:%02d".format(min / 60, min % 60)
}
