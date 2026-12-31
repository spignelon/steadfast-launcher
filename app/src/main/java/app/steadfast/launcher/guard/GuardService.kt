package app.steadfast.launcher.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.data.BedtimePolicy
import app.steadfast.launcher.data.Clocks
import app.steadfast.launcher.data.HomeRulePolicy
import app.steadfast.launcher.data.LimitPolicy
import app.steadfast.launcher.data.MorningPolicy
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * The one accessibility service. It only ever learns which app is showing, from "a window opened or changed" events (never reads what is on screen), and uses that for
 * two optional things: closing apps that aren't yours, and timing the apps you picked for the floating clock.
 * Nothing it learns leaves the phone.
 */
class GuardService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: SteadfastApp
    private lateinit var bubble: TimerBubble

    private var settings: Settings? = null
    private var chosen: Set<String> = emptySet()
    private var world = GuardWorld(emptySet(), emptySet(), emptySet())
    /** Phone, messages, contacts and clock: what bedtime always leaves open. */
    private var essentials: Set<String> = emptySet()
    private var cameras: Set<String> = emptySet()
    private var memory = GuardMemory()
    private val activityCache = HashMap<String, Boolean>()

    // usage timing
    private var usage = UsageDay()
    private var usageLoaded = false
    private var timedPkg: String? = null
    private var markElapsed = 0L
    private var lastSave = 0L
    private var lastBlockAt = 0L
    private var homeCheckedAt = 0L
    private var isHome = false
    /** Safe web is switched on but its filter isn't working (after a grace period): only the essentials may open. */
    @Volatile private var safeWebDown = false
    private val debuggable by lazy { applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> { flushUsage(); save(); refreshBubble() }
                // The clock or time zone changed: bedtime may have started or ended without a minute passing.
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> { scheduleBedtimeChecks(); checkFront() }
                else -> { markElapsed = SystemClock.elapsedRealtime(); refreshBubble(); scheduleTick(); scheduleBedtimeChecks(); main.postDelayed({ checkFront() }, 800) }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            flushUsage()
            refreshBubble()
            val now = SystemClock.elapsedRealtime()
            if (now - lastSave > 30_000) save()
            enforceLimitOfFront()
            if (counting()) main.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        app = application as SteadfastApp
        bubble = TimerBubble(this, android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) { x, y ->
            scope.launch { app.settings.update { it.copy(guard = it.guard.copy(timerX = x, timerY = y)) } }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch { usage = app.usage.data.first(); usageLoaded = true }
        scope.launch {
            app.settings.data.collect { s ->
                settings = s
                chosen = GuardPolicy.chosen(s)
                // A request to loosen a limit whose wait is over takes effect (and is saved) here even when Steadfast isn't open.
                if (s.guard.pendingOff.isNotEmpty() && HomeRulePolicy.effective(s, java.time.LocalDateTime.now()) { Clocks.stamp(this@GuardService) } !== s) {
                    scope.launch { app.settings.update { cur -> HomeRulePolicy.effective(cur, java.time.LocalDateTime.now()) { Clocks.stamp(this@GuardService) } } }
                }
                if (s.guard.pendingLimits.isNotEmpty() && LimitPolicy.apply(s.guard, Clocks.stamp(this@GuardService)) !== s.guard) {
                    scope.launch { app.settings.update { cur -> cur.copy(guard = LimitPolicy.apply(cur.guard, Clocks.stamp(this@GuardService))) } }
                }
                refreshBubble()
                scheduleTick()
                scheduleBedtimeChecks()
            }
        }
        scope.launch { app.apps.apps.collect { list -> rebuildWorld(list) } }
        scope.launch {
            app.safeWebMonitor.down.collect { d ->
                safeWebDown = d
                scheduleBedtimeChecks()
                if (d) checkFront()
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        main.removeCallbacksAndMessages(null)
        flushUsage(); save()
        if (::bubble.isInitialized) bubble.hide()
        scope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::bubble.isInitialized) bubble.relayout()
    }

    // ---- what is installed ----

    private fun rebuildWorld(list: List<app.steadfast.launcher.model.AppRef>) {
        activityCache.clear()
        val protectedApps = GuardAccess.protectedApps(this)
        val never = protectedApps.neverBlock
        val settingsPkgs = protectedApps.settingsPkgs
        world = GuardWorld(
            launchable = list.filter { !it.isShortcut }.mapTo(HashSet()) { it.pkg },
            launcherClasses = list.filter { !it.isShortcut }.mapTo(HashSet()) { "${it.pkg}/${it.cls}" },
            neverBlock = never,
            settingsPkgs = settingsPkgs,
        )
        essentials = resolveEssentials()
        cameras = Cameras.packages(this)
    }

    /** The apps bedtime always leaves open: the phone, text messages, contacts and the clock (so an alarm can be stopped). */
    private fun resolveEssentials(): Set<String> {
        val pm = packageManager
        val out = HashSet<String>()
        runCatching { getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(out::add) }
        runCatching { Intent(Intent.ACTION_DIAL).resolveActivity(pm)?.packageName?.let(out::add) }
        runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(this)?.let(out::add) }
        runCatching { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING).resolveActivity(pm)?.packageName?.let(out::add) }
        runCatching { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS).resolveActivity(pm)?.packageName?.let(out::add) }
        runCatching { Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).resolveActivity(pm)?.packageName?.let(out::add) }
        // Never the picker-style "ResolverActivity" of the system when several apps could answer.
        out.remove("android")
        return out
    }

    /** The rules in force now, as bedtime or as the user's own choice of apps. */
    private fun currentRules(s: Settings): GuardPolicy.Rules {
        val bedtime = bedtimeActive(s)
        val now = java.time.LocalDateTime.now()
        val morning = if (MorningPolicy.isActive(s.morning, now)) MorningPolicy.allowedApps(s, now).mapTo(HashSet()) { it.pkg } else null
        val extra = if (bedtime || morning != null || safeWebDown) setOfNotNull(s.clockApp?.takeIf { !it.isShortcut }?.pkg) else emptySet()
        return GuardPolicy.rules(s, bedtime, essentials + extra, world, safeWebDown, morning, cameras)
    }

    private fun morningActive(s: Settings) = MorningPolicy.isActive(s.morning, java.time.LocalDateTime.now())

    /** True while bedtime or the morning lock is on. */
    private fun timeLocked(s: Settings) = bedtimeActive(s) || morningActive(s)

    private fun bedtimeActive(s: Settings) = BedtimePolicy.isActive(s.bedtime, java.time.LocalDateTime.now())

    private fun isActivity(pkg: String, cls: String?): Boolean {
        if (cls == null) return false
        return activityCache.getOrPut("$pkg/$cls") {
            runCatching { packageManager.getActivityInfo(ComponentName(pkg, cls), 0); true }.getOrDefault(false)
        }
    }

    /** The settings in force now. */
    private fun current(): Settings? = settings?.let { HomeRulePolicy.effective(it, java.time.LocalDateTime.now()) { Clocks.stamp(this) } }

    /** Apps are closed with Steadfast as the home app, or with another one unless the user has switched that off. */
    private fun mayEnforce(s: Settings) = s.guard.keepElsewhere || steadfastIsHome()

    /** True when Steadfast is the home app: closing something sends the user home, so only then is it safe to do. */
    private fun steadfastIsHome(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - homeCheckedAt > 5_000) {
            homeCheckedAt = now
            isHome = runCatching {
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
            }.getOrDefault(false)
        }
        return isHome
    }

    // ---- events ----

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) { onContentChanged(event); return }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val s = current() ?: return
        if (!s.onboarded || !(s.guard.any || s.bedtime.enabled || s.morning.enabled || s.safeWeb.enabled)) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString()
        val now = SystemClock.uptimeMillis()

        val bedtime = bedtimeActive(s)
        val lock = timeLocked(s) || safeWebDown
        val rules = currentRules(s)
        val w = if (lock) world.copy(neverBlock = rules.neverBlock) else world
        val withPass = memory.copy(passUntil = maxOf(memory.passUntil, GuardAccess.passUntil()))
        // Bedtime has no hand-offs: a screen of another app inside one of the extra apps is not one of the allowed ones.
        val verdict = GuardPolicy.decide(pkg, cls, isActivity(pkg, cls), now, rules.chosen, s.guard.allowHandoffs && !lock, w, withPass)
        // A pane or pop-up of some app (not an activity) is not judged here, but it can be the only sign that an app came back
        // from the recent apps, so it gets the same second look as a content change.
        if (verdict == Verdict.SKIP) { onContentChanged(event); return }
        if (verdict == Verdict.PASS) GuardAccess.usePass()
        memory = GuardPolicy.after(withPass, pkg, verdict)
        if (debuggable) android.util.Log.d("SteadfastGuard", "$pkg/$cls activity=${isActivity(pkg, cls)} -> $verdict home=${steadfastIsHome()} chosen=${pkg in chosen}")

        val closing = verdict == Verdict.BLOCK && (s.guard.closeOthers || lock) && mayEnforce(s)
        // A daily limit that is used up closes the app whoever let it in (your own app, a hand-off, something Steadfast just started).
        val limitHit = !closing && verdict != Verdict.SKIP && verdict != Verdict.SYSTEM && s.guard.limits.isNotEmpty() && mayEnforce(s) && overLimit(s, pkg)
        if (verdict != Verdict.SKIP) setTimed(if (limitHit) null else GuardPolicy.timedApp(verdict, pkg, closing, s.guard.timerPkgs, world, packageName))
        if (closing) close(pkg, bedtime)
        else if (limitHit) closeForLimit(pkg)
    }

    // ---- apps that come to the front without a "window opened" event ----

    private val closeLog = CloseLog()

    /**
     * Some apps come back from the recent apps without announcing a new window (Google Photos does this). Their drawing still
     * raises "content changed" from their package. Used only as a second way of noticing: when an app that isn't allowed is
     * drawing and the app we last saw in front is another one, it is treated like a window that just opened.
     * Cheap in the common case: events from the app already in front return at once.
     */
    private fun onContentChanged(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == memory.frontPkg && memory.frontAllowed) return
        if (pkg !in world.launchable) return // system UI, keyboards, services: the vast majority of these events
        val s = current() ?: return
        if (!s.onboarded) return
        val now = SystemClock.uptimeMillis()
        // An app whose daily limit is used up that comes back without a window event (from the recent apps) is closed again.
        if (s.guard.limits.isNotEmpty() && pkg !in world.neverBlock && closeLog.mayCloseAgain(pkg, now) && mayEnforce(s) && overLimit(s, pkg)) {
            memory = memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = false)
            setTimed(null)
            closeForLimit(pkg)
            return
        }
        if (!(s.guard.closeOthers || s.bedtime.enabled || s.morning.enabled || safeWebDown)) return
        val bedtime = bedtimeActive(s)
        val lock = timeLocked(s) || safeWebDown
        if (!lock && !s.guard.closeOthers) return
        if (memory.passUntil > now || GuardAccess.passUntil() > now) return
        val rules = currentRules(s)
        val w = if (lock) world.copy(neverBlock = rules.neverBlock) else world
        if (GuardPolicy.mayStay(pkg, rules, w)) return
        // An app we closed a moment ago is still tearing its window down; and one that keeps coming back (a picture-in-picture
        // video, an overlay) is left alone for a while instead of throwing the user home every few seconds.
        if (!closeLog.mayCloseAgain(pkg, now)) return
        if (!mayEnforce(s)) return
        if (debuggable) android.util.Log.d("SteadfastGuard", "$pkg content-changed without a window event -> BLOCK")
        memory = memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = false)
        setTimed(null)
        close(pkg, bedtime)
    }

    /**
     * Bedtime can begin while an app is already open, or the screen can come on with one still in front. Looks at the app in
     * front and closes it if it isn't allowed. Called when the window opens, on the clock and when the screen comes on.
     */
    private fun checkFront() {
        val s = current() ?: return
        val bedtime = bedtimeActive(s)
        if (!s.onboarded || !(timeLocked(s) || safeWebDown) || !mayEnforce(s)) return
        val pkg = memory.frontPkg ?: return
        val rules = currentRules(s)
        val w = world.copy(neverBlock = rules.neverBlock)
        if (GuardPolicy.mayStay(pkg, rules, w)) return
        if (memory.passUntil > SystemClock.uptimeMillis() || GuardAccess.passUntil() > SystemClock.uptimeMillis()) return
        memory = memory.copy(frontAllowed = false)
        setTimed(null)
        close(pkg, bedtime)
    }

    private val bedtimeCheck = object : Runnable {
        override fun run() {
            checkFront()
            scheduleBedtimeChecks()
        }
    }

    /**
     * While bedtime is switched on, looks again every 15 seconds when the screen is on, and at the exact minute the window
     * opens, so an app left open at 11:59 is closed at 12:00.
     */
    private fun scheduleBedtimeChecks() {
        main.removeCallbacks(bedtimeCheck)
        val s = current() ?: return
        if (!s.onboarded || !(s.bedtime.enabled || s.morning.enabled || safeWebDown)) return
        val active = timeLocked(s) || safeWebDown
        val interactive = getSystemService(PowerManager::class.java)?.isInteractive == true
        val wait = if (active) { if (interactive) 15_000L else return } else minOf(msToNextMinute() + 500, 60_000L)
        main.postDelayed(bedtimeCheck, wait)
    }

    private fun msToNextMinute(): Long {
        val now = java.time.LocalDateTime.now()
        return (60 - now.second) * 1000L - now.nano / 1_000_000
    }

    private fun closeForLimit(pkg: String) {
        memory = memory.copy(frontPkg = pkg, frontChosen = false, frontAllowed = false)
        close(pkg, limit = true)
    }

    /** True when [pkg] has a daily limit and today's time in it has reached that limit. */
    private fun overLimit(s: Settings, pkg: String): Boolean {
        if (!usageLoaded || pkg in world.neverBlock) return false
        val g = LimitPolicy.effective(s.guard) { Clocks.stamp(this) }
        val minutes = LimitPolicy.limitOf(g, pkg) ?: return false
        if (timedPkg == pkg) flushUsage()
        return LimitPolicy.used(minutes, usage.usedMs(pkg, System.currentTimeMillis(), zone(), s.guard.dayStartMin))
    }

    private fun close(pkg: String, bedtime: Boolean = false, limit: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        closeLog.record(pkg, now)
        if (now - lastBlockAt > 600) {
            lastBlockAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            val until = settings?.bedtime?.schedule?.endMin
            val text = when {
                limit -> "$label: today's time is used up. It opens again tomorrow"
                bedtime && until != null -> "Bedtime. $label opens again at ${ProfileSchedules.clock(until)}"
                settings?.let(::morningActive) == true -> "Morning lock. $label opens again at ${ProfileSchedules.clock(MorningPolicy.opensAt(settings!!, java.time.LocalDateTime.now(), pkg))}"
                safeWebDown -> "Safe web is off. $label opens again once it is back on."
                else -> "$label isn't one of your apps"
            }
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        }
        // Some apps start another screen as they close, or were slow to leave: look again twice as things settle.
        for (wait in longArrayOf(1200, 2800)) main.postDelayed({
            if (memory.frontPkg == pkg && !memory.frontAllowed) performGlobalAction(GLOBAL_ACTION_HOME)
        }, wait)
    }

    // ---- usage timing and the floating clock ----

    private fun zone(): ZoneId = ZoneId.systemDefault()

    private fun interactive(): Boolean =
        getSystemService(PowerManager::class.java)?.isInteractive == true &&
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true

    private fun counting() = usageLoaded && timedPkg != null && interactive()

    private fun setTimed(pkg: String?) {
        if (pkg == timedPkg) return
        flushUsage()
        timedPkg = pkg
        markElapsed = SystemClock.elapsedRealtime()
        refreshBubble()
        scheduleTick()
        if (pkg == null) save()
    }

    /** The app in front has used up its daily limit while it was open: close it. */
    private fun enforceLimitOfFront() {
        val s = current() ?: return
        val pkg = timedPkg ?: return
        if (s.guard.limits.isEmpty() || !mayEnforce(s) || !overLimit(s, pkg)) return
        setTimed(null)
        closeForLimit(pkg)
    }

    /** True when the app being timed has a daily limit, so it has to be looked at every second as well as counted. */
    private fun frontHasLimit(): Boolean {
        val s = current() ?: return false
        val pkg = timedPkg ?: return false
        return s.guard.limits.any { it.pkg == pkg }
    }

    private fun scheduleTick() {
        main.removeCallbacks(tick)
        if (counting() && (settings?.guard?.timer == true || frontHasLimit())) main.postDelayed(tick, 1000)
    }

    /** Adds the time since the last mark to the app that was in front. */
    private fun flushUsage() {
        val now = SystemClock.elapsedRealtime()
        val pkg = timedPkg
        val dur = now - markElapsed
        markElapsed = now
        if (pkg == null || !usageLoaded || dur <= 0 || dur > 120_000 || !interactive()) return
        val startMin = settings?.guard?.dayStartMin ?: 0
        usage = usage.add(pkg, System.currentTimeMillis() - dur, dur, zone(), startMin)
    }

    private fun save() {
        lastSave = SystemClock.elapsedRealtime()
        val snapshot = usage
        if (!usageLoaded) return
        scope.launch(Dispatchers.IO) { runCatching { app.usage.update { snapshot } } }
    }

    private fun refreshBubble() {
        if (!::bubble.isInitialized) return
        val g = settings?.guard
        val pkg = timedPkg
        if (g == null || !g.timer || pkg == null || pkg !in g.timerPkgs || !interactive()) { bubble.hide(); return }
        bubble.setColor(g.timerColor)
        bubble.setText(UsageDay.clock(usage.usedMs(pkg, System.currentTimeMillis(), zone(), g.dayStartMin)))
        bubble.setPosition(g.timerX, g.timerY)
        bubble.show()
    }
}
