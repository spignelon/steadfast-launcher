package app.steadfast.launcher.guard

import app.steadfast.launcher.data.HomeSearch
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.Settings

/** What the guard decided about a window that just opened. */
enum class Verdict {
    /** Not judged and not remembered: a dialog, the keyboard, a share sheet, a permission prompt. */
    SKIP,
    /** A system app that is never closed (home, system UI, settings, the phone). It does become the front app. */
    SYSTEM,
    /** One of your apps. */
    CHOSEN,
    /** Steadfast itself had just started it. */
    PASS,
    /** Opened from inside one of your apps (only when hand-offs are allowed). */
    HANDOFF,
    /** Another screen of the app that is already in front and allowed. */
    CONTINUE,
    /** Not yours: close it. */
    BLOCK,
}

/** What the guard knows about the phone. Built by the service; plain data so the rules can be tested. */
data class GuardWorld(
    /** Packages of every app with a launcher icon (these are the only ones that can be closed). */
    val launchable: Set<String>,
    /** "package/activity" of each launcher icon, to tell an app's main screen from a screen opened from inside another app. */
    val launcherClasses: Set<String>,
    /** Packages that are never closed: this app, home screens, the system UI, settings, the phone, file pickers... */
    val neverBlock: Set<String>,
    /** The Settings app(s): never closed by day, closed during bedtime. Always also in [neverBlock]. */
    val settingsPkgs: Set<String> = emptySet(),
)

/** What the guard has seen so far. Replaced, never changed, after each window. */
data class GuardMemory(
    /** The package that was in front before this window, or null. */
    val frontPkg: String? = null,
    /** True when that package is one of the user's own. */
    val frontChosen: Boolean = false,
    /** True when it was let through (yours, system, a pass or a hand-off). False for something that was closed. */
    val frontAllowed: Boolean = true,
    /** Until this uptime (ms) the next app Steadfast started may come to the front, whichever app it is. */
    val passUntil: Long = 0L,
) {
    fun withPass(now: Long) = copy(passUntil = now + GuardPolicy.PASS_MS)
}

/**
 * The rules of the app guard. An app is allowed when you chose it (in one of your groups and not hidden
 * by focus mode, or a clock/calendar/weather/gesture app) or when Steadfast itself has just started it. Everything else
 * that has a launcher icon is closed, except the few system apps in [GuardWorld.neverBlock].
 */
object GuardPolicy {
    /** How long after Steadfast starts something it may appear in front. */
    const val PASS_MS = 3_000L

    /** The packages the user chose, from [s]. */
    fun chosen(s: Settings): Set<String> {
        val out = HashSet<String>()
        for (a in HomeSearch.apps(s)) {
            if (a.isShortcut) continue // a web app runs inside its browser: Steadfast's own launch lets it through
            out += a.pkg
        }
        s.clockApp?.takeIf { !it.isShortcut }?.let { out += it.pkg }
        s.calendarApp?.takeIf { !it.isShortcut }?.let { out += it.pkg }
        s.weatherApp?.takeIf { !it.isShortcut }?.let { out += it.pkg }
        val g = s.gestures
        for (act in listOf(g.swipeUp, g.swipeDown, g.swipeLeft, g.swipeRight, g.doubleTap)) {
            if (act.type == GestureType.APP) act.app?.takeIf { !it.isShortcut }?.let { out += it.pkg }
        }
        return out
    }

    /** The rules in force right now: who is allowed and which system packages are left alone. */
    data class Rules(val chosen: Set<String>, val neverBlock: Set<String>)

    /**
     * While Safe web is down (see SafeWebPolicy.isDown) only the essentials stay open until it is back.
     * During bedtime only the essentials (phone, messages, contacts, clock) and the extra apps are allowed, and Settings is no
     * longer left alone, so the lock can't be undone from there. The morning lock is the same, with its own apps:
     * [morning] holds their packages while it is on, and is null otherwise. Otherwise it is the user's own choice of apps.
     * The phone's own [cameras] stay open in all of these except while Safe web is down.
     */
    fun rules(
        s: Settings, bedtimeActive: Boolean, essentials: Set<String>, world: GuardWorld,
        safeWebDown: Boolean = false, morning: Set<String>? = null, cameras: Set<String> = emptySet(),
    ): Rules =
        if (bedtimeActive) Rules(app.steadfast.launcher.data.BedtimePolicy.allowedPackages(s.bedtime, essentials) + cameras, world.neverBlock - world.settingsPkgs)
        else if (morning != null) Rules((if (safeWebDown) essentials else essentials + morning) + cameras, world.neverBlock - world.settingsPkgs)
        // Safe web is switched on but not working: only the essentials, but Settings stays reachable, so it can be fixed.
        else if (safeWebDown) Rules(essentials, world.neverBlock)
        else Rules(chosen(s) + cameras, world.neverBlock)

    /** True when an app that is already in front may stay there under [rules]. Used to close apps left open when bedtime begins. */
    fun mayStay(pkg: String, rules: Rules, world: GuardWorld): Boolean =
        pkg in rules.neverBlock || pkg !in world.launchable || pkg in rules.chosen

    /**
     * Judges the window of [pkg] ([cls] is its activity) that has just opened. [isActivity] is false for dialogs, pop-ups and
     * the keyboard, which are never judged.
     */
    fun decide(
        pkg: String, cls: String?, isActivity: Boolean, now: Long,
        chosen: Set<String>, allowHandoffs: Boolean, world: GuardWorld, memory: GuardMemory,
    ): Verdict {
        if (!isActivity) return Verdict.SKIP
        if (pkg in world.neverBlock) return Verdict.SYSTEM
        if (pkg !in world.launchable) return Verdict.SKIP
        if (pkg in chosen) return Verdict.CHOSEN
        if (pkg == memory.frontPkg && memory.frontAllowed) return Verdict.CONTINUE
        if (memory.passUntil > now) return Verdict.PASS
        if (allowHandoffs && memory.frontChosen && memory.frontPkg != pkg && cls != null && "$pkg/$cls" !in world.launcherClasses) return Verdict.HANDOFF
        return Verdict.BLOCK
    }

    /**
     * Which app the usage timer should count and show a pill for after [verdict] on [pkg], or null for none.
     * Apps that are never closed (Files, the phone app, Settings) are still apps the person may have picked for the timer,
     * so they are timed when they are on the list. Steadfast itself, the system UI and keyboards never are.
     */
    fun timedApp(verdict: Verdict, pkg: String, closing: Boolean, timerPkgs: Set<String>, world: GuardWorld, self: String): String? = when (verdict) {
        Verdict.SKIP -> null
        Verdict.SYSTEM -> pkg.takeIf { it != self && it in timerPkgs && it in world.launchable }
        Verdict.BLOCK -> if (closing) null else pkg
        else -> pkg
    }

    /** What to remember once [verdict] has been reached for [pkg]. */
    fun after(memory: GuardMemory, pkg: String, verdict: Verdict): GuardMemory = when (verdict) {
        Verdict.SKIP -> memory
        Verdict.SYSTEM -> memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = true)
        // One of yours came to the front, so the pass Steadfast gave is spent: it must not let a second, unchosen app in behind it.
        Verdict.CHOSEN -> memory.copy(frontPkg = pkg, frontChosen = true, frontAllowed = true, passUntil = 0L)
        Verdict.PASS -> memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = true, passUntil = 0L)
        Verdict.HANDOFF -> memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = true)
        Verdict.CONTINUE -> memory.copy(frontPkg = pkg, frontAllowed = true)
        Verdict.BLOCK -> memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = false)
    }
}
