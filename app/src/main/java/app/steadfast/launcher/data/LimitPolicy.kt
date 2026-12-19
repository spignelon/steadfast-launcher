package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppLimit
import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.PendingLimit
import app.steadfast.launcher.model.Stamp

/**
 * Daily time limits for single apps, with the same idea as the rest of the app: making a limit stricter is instant, making it
 * looser takes a wait (24 hours at least) before it takes effect. Pure, so it is unit tested.
 *
 *  - Adding a limit, or lowering one, is instant.
 *  - Raising a limit, or removing it, is a request ([PendingLimit]) that takes effect on its own once the wait is over. It can be
 *    cancelled any time, and asking again while one is waiting changes nothing, so the clock can't be dodged or restarted.
 *  - Because the wait is at least a day, a limit that has been used up can't be lifted on the same day.
 *  - The wait itself can be chosen (1 to 7 days) until the first limit exists; after that it can only be made longer.
 *  - Time that is used counts for the day that starts at [GuardSettings.dayStartMin]; once the day rolls over the app can be opened again.
 */
object LimitPolicy {
    private const val HOUR = 60L * 60 * 1000
    const val STEP_HOURS = 24
    const val MIN_WAIT_HOURS = 24
    const val MAX_WAIT_HOURS = 7 * 24
    const val MAX_LIMITS = 30
    const val MAX_PENDING = 30

    /** The limits that can be chosen, in minutes. */
    val CHOICES: List<Int> = listOf(5, 10, 15, 20, 25, 30, 40, 45, 60, 75, 90, 120, 150, 180, 240, 300, 360, 480, 600, 720)
    const val DEFAULT_MINUTES = 30

    fun cleanWaitHours(hours: Int): Int = (hours / STEP_HOURS * STEP_HOURS).coerceIn(MIN_WAIT_HOURS, MAX_WAIT_HOURS)

    /** The nearest allowed limit to [minutes]. */
    fun cleanMinutes(minutes: Int): Int = CHOICES.minByOrNull { kotlin.math.abs(it - minutes) } ?: DEFAULT_MINUTES

    /** The next choice above or below [minutes] ([up] is the direction), staying inside the list. */
    fun step(minutes: Int, up: Boolean): Int {
        val i = CHOICES.indexOf(cleanMinutes(minutes))
        return CHOICES[(if (up) i + 1 else i - 1).coerceIn(0, CHOICES.lastIndex)]
    }

    fun label(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    fun waitLabel(hours: Int): String { val d = cleanWaitHours(hours) / STEP_HOURS; return if (d == 1) "1 day" else "$d days" }

    // ---- reading ----

    fun limitOf(g: GuardSettings, pkg: String): Int? = g.limits.firstOrNull { it.pkg == pkg }?.minutes

    fun pendingFor(g: GuardSettings, pkg: String): PendingLimit? = g.pendingLimits.firstOrNull { it.pkg == pkg }

    private fun waitMs(p: PendingLimit): Long = cleanWaitHours(p.waitHours) * HOUR

    fun isDue(p: PendingLimit, now: Stamp): Boolean = CoolingOffPolicy.elapsedSince(p.requestedAt, now) >= waitMs(p)

    fun remainingMs(p: PendingLimit, now: Stamp): Long = (waitMs(p) - CoolingOffPolicy.elapsedSince(p.requestedAt, now)).coerceAtLeast(0L)

    /** True once [usedMs] has reached [minutes]. */
    fun used(minutes: Int, usedMs: Long): Boolean = usedMs >= minutes * 60_000L

    // ---- changing ----

    /** The settings with every request whose wait is over put into effect. Returns [g] itself when nothing is due. */
    fun apply(g: GuardSettings, now: Stamp): GuardSettings {
        val due = g.pendingLimits.filter { isDue(it, now) }
        if (due.isEmpty()) return g
        var limits = g.limits
        for (p in due) {
            limits = if (p.minutes <= 0) limits.filterNot { it.pkg == p.pkg }
            else limits.map { if (it.pkg == p.pkg) it.copy(minutes = p.minutes) else it }
        }
        return g.copy(limits = limits, pendingLimits = g.pendingLimits.filterNot { it in due })
    }

    /**
     * The limits in force at [now]: the saved ones with every request that is already due applied, whether or not Steadfast
     * has got round to saving that. The stamp is only read when a request is waiting.
     */
    fun effective(g: GuardSettings, now: () -> Stamp): GuardSettings = if (g.pendingLimits.isEmpty()) g else apply(g, now())

    /** Whether the limit of [pkg] may be set to [minutes] at once (a new or lower limit) or has to wait. */
    fun isInstant(g: GuardSettings, pkg: String, minutes: Int): Boolean {
        val cur = limitOf(g, pkg) ?: return true
        return minutes < cur
    }

    /**
     * Sets the limit of [pkg] to [minutes]. A new or lower limit applies now. A higher one becomes a request that waits.
     * Equal to the present limit, or a request already waiting for this app, changes nothing.
     */
    fun set(g: GuardSettings, pkg: String, minutes: Int, now: Stamp, id: String): GuardSettings {
        val m = cleanMinutes(minutes)
        val cur = limitOf(g, pkg)
        return when {
            cur == null -> {
                if (g.limits.size >= MAX_LIMITS) g
                else g.copy(limits = g.limits + AppLimit(pkg, m), pendingLimits = g.pendingLimits.filterNot { it.pkg == pkg })
            }
            m < cur -> g.copy(limits = g.limits.map { if (it.pkg == pkg) it.copy(minutes = m) else it }, pendingLimits = g.pendingLimits.filterNot { it.pkg == pkg })
            m == cur -> g
            else -> request(g, pkg, m, now, id)
        }
    }

    /** Asks for the limit of [pkg] to go away. It does so on its own once the wait is over. */
    fun remove(g: GuardSettings, pkg: String, now: Stamp, id: String): GuardSettings =
        if (limitOf(g, pkg) == null) g else request(g, pkg, 0, now, id)

    private fun request(g: GuardSettings, pkg: String, minutes: Int, now: Stamp, id: String): GuardSettings {
        if (pendingFor(g, pkg) != null || g.pendingLimits.size >= MAX_PENDING) return g
        return g.copy(pendingLimits = g.pendingLimits + PendingLimit(id, pkg, minutes, now, cleanWaitHours(g.limitWaitHours)))
    }

    fun cancel(g: GuardSettings, id: String): GuardSettings = g.copy(pendingLimits = g.pendingLimits.filterNot { it.id == id })

    /** Whether the wait may be set to [hours] now: freely while there are no limits, afterwards only longer. */
    fun canSetWait(g: GuardSettings, hours: Int): Boolean {
        val h = cleanWaitHours(hours)
        return (g.limits.isEmpty() && g.pendingLimits.isEmpty()) || h >= cleanWaitHours(g.limitWaitHours)
    }

    fun setWait(g: GuardSettings, hours: Int): GuardSettings = if (canSetWait(g, hours)) g.copy(limitWaitHours = cleanWaitHours(hours)) else g

    // ---- backups ----

    /** Brings values read from a file back into range. */
    fun clean(g: GuardSettings): GuardSettings {
        val limits = g.limits.filter { it.pkg.isNotBlank() }.distinctBy { it.pkg }.take(MAX_LIMITS).map { it.copy(minutes = cleanMinutes(it.minutes)) }
        val pkgs = limits.mapTo(HashSet()) { it.pkg }
        val pending = g.pendingLimits.filter { it.pkg in pkgs && (it.minutes == 0 || it.minutes > (limits.first { l -> l.pkg == it.pkg }.minutes)) }
            .distinctBy { it.pkg }.take(MAX_PENDING).map { it.copy(minutes = if (it.minutes <= 0) 0 else cleanMinutes(it.minutes), waitHours = cleanWaitHours(it.waitHours)) }
        return g.copy(limits = limits, pendingLimits = pending, limitWaitHours = cleanWaitHours(g.limitWaitHours))
    }

    /** A fresh install takes the limits as saved, but every waiting request starts its wait again from [now]. */
    fun restart(g: GuardSettings, now: Stamp): GuardSettings = g.copy(pendingLimits = g.pendingLimits.map { it.copy(requestedAt = now) })

    /**
     * Merges the limits of a backup into the ones already on this phone. A restore can only make things stricter: limits that are
     * not here yet are added, an app in both gets the smaller limit, a limit here is never removed or raised, waiting requests
     * stay as they are, and the wait can only get longer.
     */
    fun merge(current: GuardSettings, backup: GuardSettings): GuardSettings {
        val byPkg = LinkedHashMap<String, Int>()
        current.limits.forEach { byPkg[it.pkg] = it.minutes }
        for (b in backup.limits) {
            val here = byPkg[b.pkg]
            if (here == null) { if (byPkg.size < MAX_LIMITS) byPkg[b.pkg] = b.minutes } else if (b.minutes < here) byPkg[b.pkg] = b.minutes
        }
        val limits = byPkg.map { AppLimit(it.key, it.value) }
        // A request here that a lower limit from the backup has made pointless is dropped; the others keep their clocks.
        val pending = current.pendingLimits.filter { p -> val l = byPkg[p.pkg]; l != null && (p.minutes == 0 || p.minutes > l) }
        return current.copy(limits = limits, pendingLimits = pending, limitWaitHours = maxOf(cleanWaitHours(current.limitWaitHours), cleanWaitHours(backup.limitWaitHours)))
    }
}
