package app.steadfast.launcher.data

import app.steadfast.launcher.model.GuardRule
import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.PendingOff
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import java.time.LocalDateTime

/**
 * Whether the rules (app guard, daily limits, bedtime) keep working when another launcher is the home app, and how that,
 * or the app guard itself, may be switched off. Same idea as everywhere else: stricter is instant, looser waits
 * ([GuardSettings.limitWaitHours], a day at least). Pure, so it is unit tested.
 *
 *  - [GuardSettings.keepElsewhere] is on by default and switched back on whenever a rule is switched on.
 *  - Switching it, or the app guard, off while something is being enforced is a request that takes effect once the wait is
 *    over. It can be cancelled; asking again changes nothing, so the wait can't be restarted or shortened.
 *  - Nothing gets looser from an hour before bedtime until it ends, or from 12 hours before the morning lock until it ends.
 */
object HomeRulePolicy {
    private const val HOUR = 60L * 60 * 1000

    fun isOn(g: GuardSettings, rule: GuardRule): Boolean = if (rule == GuardRule.KEEP_ELSEWHERE) g.keepElsewhere else g.closeOthers

    private fun switched(g: GuardSettings, rule: GuardRule, on: Boolean): GuardSettings =
        if (rule == GuardRule.KEEP_ELSEWHERE) g.copy(keepElsewhere = on) else g.copy(closeOthers = on)

    /** True when there is a rule that could be keeping apps closed. */
    fun hasRules(s: Settings): Boolean = s.guard.closeOthers || s.guard.limits.isNotEmpty() || s.bedtime.enabled || s.morning.enabled || s.safeWeb.enabled

    fun pendingFor(g: GuardSettings, rule: GuardRule): PendingOff? = g.pendingOff.firstOrNull { it.rule == rule }

    private fun waitMs(p: PendingOff): Long = LimitPolicy.cleanWaitHours(p.waitHours) * HOUR

    fun isDue(p: PendingOff, now: Stamp): Boolean = CoolingOffPolicy.elapsedSince(p.requestedAt, now) >= waitMs(p)

    fun remainingMs(p: PendingOff, now: Stamp): Long = (waitMs(p) - CoolingOffPolicy.elapsedSince(p.requestedAt, now)).coerceAtLeast(0L)

    /** Switches [rule] on at once and forgets any request to switch it off. */
    fun turnOn(g: GuardSettings, rule: GuardRule): GuardSettings =
        switched(g, rule, true).copy(pendingOff = g.pendingOff.filterNot { it.rule == rule })

    /** Asks to switch [rule] off. With nothing [enforced] (setup, no rule, no permission) it is off at once. */
    fun turnOff(g: GuardSettings, rule: GuardRule, enforced: Boolean, now: Stamp): GuardSettings = when {
        !isOn(g, rule) -> g
        !enforced -> switched(g, rule, false).copy(pendingOff = g.pendingOff.filterNot { it.rule == rule })
        pendingFor(g, rule) != null -> g
        else -> g.copy(pendingOff = g.pendingOff + PendingOff(rule, now, LimitPolicy.cleanWaitHours(g.limitWaitHours)))
    }

    fun cancel(g: GuardSettings, rule: GuardRule): GuardSettings = g.copy(pendingOff = g.pendingOff.filterNot { it.rule == rule })

    /** The settings with every request whose wait is over put into effect; nothing while bedtime or the morning lock is [frozen]. Returns [g] itself when nothing is due. */
    fun apply(g: GuardSettings, now: Stamp, frozen: Boolean): GuardSettings {
        if (frozen) return g
        val due = g.pendingOff.filter { isDue(it, now) }
        if (due.isEmpty()) return g
        return due.fold(g) { acc, p -> switched(acc, p.rule, false) }.copy(pendingOff = g.pendingOff - due.toSet())
    }

    /** [s] as it is in force at [now] and local time [t]. The stamp is only read when a request is waiting. */
    fun effective(s: Settings, t: LocalDateTime, now: () -> Stamp): Settings {
        if (s.guard.pendingOff.isEmpty()) return s
        val g = apply(s.guard, now(), BedtimePolicy.isFrozen(s.bedtime, t) || MorningPolicy.isFrozen(s.morning, t))
        return if (g === s.guard) s else s.copy(guard = g)
    }

    /**
     * After a change from [old] to [new]: switching on the app guard, a first daily limit, bedtime or the morning lock switches "keep the rules in
     * other launchers" back on.
     */
    fun rearm(old: Settings, new: Settings): Settings {
        val switchedOn = (!old.guard.closeOthers && new.guard.closeOthers) ||
            (old.guard.limits.isEmpty() && new.guard.limits.isNotEmpty()) ||
            (!old.bedtime.enabled && new.bedtime.enabled) ||
            (!old.morning.enabled && new.morning.enabled)
        return if (switchedOn) new.copy(guard = turnOn(new.guard, GuardRule.KEEP_ELSEWHERE)) else new
    }

    // ---- backups ----

    fun clean(g: GuardSettings): GuardSettings = g.copy(
        pendingOff = g.pendingOff.filter { isOn(g, it.rule) }.distinctBy { it.rule }.map { it.copy(waitHours = LimitPolicy.cleanWaitHours(it.waitHours)) },
    )

    /** A fresh install takes the switches as saved, but every waiting request starts its wait again from [now]. */
    fun restart(g: GuardSettings, now: Stamp): GuardSettings = g.copy(pendingOff = g.pendingOff.map { it.copy(requestedAt = now) })

    /** A restore over an existing setup can only switch things on; requests already waiting here keep their clocks. */
    fun merge(current: GuardSettings, backup: GuardSettings, merged: GuardSettings): GuardSettings = merged.copy(
        keepElsewhere = current.keepElsewhere || backup.keepElsewhere,
        closeOthers = current.closeOthers || backup.closeOthers,
        pendingOff = current.pendingOff,
    )
}
