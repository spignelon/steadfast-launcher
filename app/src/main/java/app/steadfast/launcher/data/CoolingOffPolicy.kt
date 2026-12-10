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
 * (home list, clock/calendar/weather shortcut, gesture) waits 7 days, then the user confirms, then it waits 3 more.
 * Anything that only takes access away is immediate. Pure, so it is unit tested.
 */
object CoolingOffPolicy {
    private const val DAY = 24L * 60 * 60 * 1000
    const val WAIT_MS = 7 * DAY
    const val SETTLE_MS = 3 * DAY
    const val MAX_PENDING = 40

    enum class Phase { WAITING, READY, SETTLING, DUE }

    fun phase(p: PendingApp, now: Stamp): Phase {
        val c = p.confirmedAt
        return when {
            c != null -> if (LimitLockPolicy.elapsedSince(c, now) >= SETTLE_MS) Phase.DUE else Phase.SETTLING
            LimitLockPolicy.elapsedSince(p.requestedAt, now) >= WAIT_MS -> Phase.READY
            else -> Phase.WAITING
        }
    }

    /** Time left in the current phase (0 when ready to confirm or due). */
    fun remainingMs(p: PendingApp, now: Stamp): Long = when (phase(p, now)) {
        Phase.WAITING -> WAIT_MS - LimitLockPolicy.elapsedSince(p.requestedAt, now)
        Phase.SETTLING -> SETTLE_MS - LimitLockPolicy.elapsedSince(p.confirmedAt!!, now)
        else -> 0L
    }.coerceAtLeast(0L)

    /** Whether the requested change needs no wait because it only removes access. */
    fun isImmediate(app: AppRef?): Boolean = app == null

    fun find(list: List<PendingApp>, slot: Slot, profileId: String? = null, appKey: String? = null): PendingApp? =
        list.firstOrNull { it.slot == slot && (slot != Slot.HOME || (it.profileId == profileId && it.app.key == appKey)) }

    /**
     * Adds a request. A shortcut slot holds one request at a time: asking for a different app replaces it and the wait
     * starts again. Asking for the app already waiting changes nothing, so tapping twice can't be used to "refresh" it.
     */
    fun request(list: List<PendingApp>, slot: Slot, app: AppRef, profileId: String?, now: Stamp, id: String): List<PendingApp> {
        val existing = find(list, slot, profileId, app.key)
        if (slot == Slot.HOME) {
            if (existing != null || list.size >= MAX_PENDING) return list
            return list + PendingApp(id, slot, app, profileId, requestedAt = now)
        }
        if (existing != null && existing.app.key == app.key) return list
        return list.filterNot { it.slot == slot } + PendingApp(id, slot, app, null, requestedAt = now)
    }

    /** Starts the 3 day wait. Only possible once the first 7 days are over. */
    fun confirm(list: List<PendingApp>, id: String, now: Stamp): List<PendingApp> =
        list.map { if (it.id == id && phase(it, now) == Phase.READY) it.copy(confirmedAt = now) else it }

    /** Restarts the 7 day wait. Possible before it ends or while ready to confirm, not once confirmed. */
    fun reset(list: List<PendingApp>, id: String, now: Stamp): List<PendingApp> =
        list.map { if (it.id == id && it.confirmedAt == null) it.copy(requestedAt = now) else it }

    fun cancel(list: List<PendingApp>, id: String): List<PendingApp> = list.filterNot { it.id == id }

    /** Requests that would still fit: in count mode, apps plus waiting home requests must stay under the limit. */
    fun canRequestHome(s: Settings, profileId: String): Boolean {
        val p = s.profiles.firstOrNull { it.id == profileId } ?: return false
        if (p.unlimited) return true
        return p.apps.size + s.pending.count { it.slot == Slot.HOME && it.profileId == profileId } < p.limit
    }

    /** Puts every request whose wait is over into effect. Requests that can't be placed yet (profile full) stay, others vanish. */
    fun apply(s: Settings, now: Stamp): Settings {
        if (s.pending.none { phase(it, now) == Phase.DUE }) return s
        var out = s
        val keep = mutableListOf<PendingApp>()
        for (p in s.pending) {
            if (phase(p, now) != Phase.DUE) { keep += p; continue }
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
