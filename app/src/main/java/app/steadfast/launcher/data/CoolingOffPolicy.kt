package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Stamp

/**
 * The delay that stops quick changes from defeating the launcher: an app that would gain a way onto the screen
 * (home list, clock/calendar/weather shortcut, gesture) waits one fixed time, 48 hours unless the person chose longer,
 * and then arrives by itself. Anything that only takes access away is immediate. Pure, so it is unit tested.
 */
object CoolingOffPolicy {
    private const val HOUR = 60L * 60 * 1000
    const val MIN_WAIT_HOURS = 48
    const val DEFAULT_WAIT_HOURS = MIN_WAIT_HOURS
    const val MAX_WAIT_HOURS = 7 * 24

    /** What the person can pick at setup, and raise to later: 48 hours, 72 hours or 7 days. */
    val WAIT_CHOICES = listOf(48, 72, 7 * 24)
    const val MAX_PENDING = 40

    /** [hours] pulled into the allowed range, so a damaged file or backup can't shorten the wait. */
    fun cleanWaitHours(hours: Int): Int = hours.coerceIn(MIN_WAIT_HOURS, MAX_WAIT_HOURS)

    fun waitMs(p: PendingApp): Long = cleanWaitHours(p.waitHours) * HOUR

    fun isDue(p: PendingApp, now: Stamp): Boolean = LimitLockPolicy.elapsedSince(p.requestedAt, now) >= waitMs(p)

    /** Time left before the request arrives (0 once it is due). */
    fun remainingMs(p: PendingApp, now: Stamp): Long = (waitMs(p) - LimitLockPolicy.elapsedSince(p.requestedAt, now)).coerceAtLeast(0L)

    /** The wait can be made longer at any time but never shorter, like the app limit and "no count". */
    fun canSetWait(current: Int, wanted: Int): Boolean = wanted in WAIT_CHOICES && wanted > cleanWaitHours(current)

    fun waitLabel(hours: Int): String = cleanWaitHours(hours).let { if (it % 24 == 0 && it >= 7 * 24) "${it / 24} days" else "$it hours" }

    /** Whether the requested change needs no wait because it only removes access. */
    fun isImmediate(app: AppRef?): Boolean = app == null

    fun find(list: List<PendingApp>, slot: Slot, profileId: String? = null, appKey: String? = null): PendingApp? =
        list.firstOrNull { it.slot == slot && (slot != Slot.HOME || (it.profileId == profileId && it.app.key == appKey)) }

    /**
     * Adds a request that waits [waitHours]. A shortcut slot holds one request at a time: asking for a different app replaces it
     * and the wait starts again. Asking for the app already waiting changes nothing, so tapping twice can't be used to "refresh" it.
     */
    fun request(list: List<PendingApp>, slot: Slot, app: AppRef, profileId: String?, now: Stamp, id: String, waitHours: Int = DEFAULT_WAIT_HOURS): List<PendingApp> {
        val hours = cleanWaitHours(waitHours)
        val existing = find(list, slot, profileId, app.key)
        if (slot == Slot.HOME) {
            if (existing != null || list.size >= MAX_PENDING) return list
            return list + PendingApp(id, slot, app, profileId, requestedAt = now, waitHours = hours)
        }
        if (existing != null && existing.app.key == app.key) return list
        return list.filterNot { it.slot == slot } + PendingApp(id, slot, app, null, requestedAt = now, waitHours = hours)
    }

    fun cancel(list: List<PendingApp>, id: String): List<PendingApp> = list.filterNot { it.id == id }

    /** Requests that would still fit: in count mode, apps plus waiting home requests must stay under the limit. */
    fun canRequestHome(s: Settings, profileId: String): Boolean {
        val p = s.profiles.firstOrNull { it.id == profileId } ?: return false
        if (p.unlimited) return true
        return p.apps.size + s.pending.count { it.slot == Slot.HOME && it.profileId == profileId } < p.limit
    }

    /** Puts every request whose wait is over into effect. Requests that can't be placed yet (profile full) stay, others vanish. */
    fun apply(s: Settings, now: Stamp): Settings {
        if (s.pending.none { isDue(it, now) }) return s
        var out = s
        val keep = mutableListOf<PendingApp>()
        for (p in s.pending) {
            if (!isDue(p, now)) { keep += p; continue }
            when (p.slot) {
                Slot.HOME -> {
                    val prof = out.profiles.firstOrNull { it.id == p.profileId } ?: continue // profile deleted: drop
                    when {
                        prof.apps.any { it.key == p.app.key } -> Unit
                        !prof.unlimited && prof.apps.size >= prof.limit -> keep += p // wait for a free slot
                        else -> out = out.copy(profiles = out.profiles.map { if (it.id == prof.id) it.copy(apps = it.apps + p.app) else it })
                    }
                }
                Slot.CLOCK -> out = out.copy(clockApp = p.app)
                Slot.CALENDAR -> out = out.copy(calendarApp = p.app)
                Slot.WEATHER -> out = out.copy(weatherApp = p.app)
                Slot.SWIPE_UP -> out = out.copy(gestures = out.gestures.copy(swipeUp = GestureAction(GestureType.APP, p.app)))
                Slot.SWIPE_DOWN -> out = out.copy(gestures = out.gestures.copy(swipeDown = GestureAction(GestureType.APP, p.app)))
                Slot.SWIPE_LEFT -> out = out.copy(gestures = out.gestures.copy(swipeLeft = GestureAction(GestureType.APP, p.app)))
                Slot.SWIPE_RIGHT -> out = out.copy(gestures = out.gestures.copy(swipeRight = GestureAction(GestureType.APP, p.app)))
                Slot.DOUBLE_TAP -> out = out.copy(gestures = out.gestures.copy(doubleTap = GestureAction(GestureType.APP, p.app)))
            }
        }
        return out.copy(pending = keep)
    }
}

/** Brings settings saved by older versions up to date. Runs once at start. */
object SettingsMigration {
    fun migrate(s: Settings): Settings {
        if (s.version >= Settings.CURRENT_VERSION) return s
        var g = s.gestures
        // Left and right used to be off by default; give people who never set them the new defaults.
        if (g.swipeLeft.type == GestureType.NONE) g = g.copy(swipeLeft = GestureAction(GestureType.CAMERA))
        if (g.swipeRight.type == GestureType.NONE) g = g.copy(swipeRight = GestureAction(GestureType.QUICK_PANEL))
        return s.copy(version = Settings.CURRENT_VERSION, gestures = g)
    }
}
