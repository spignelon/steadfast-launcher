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
 * The one accessibility service. It only ever listens for "a window opened" (never reads what is on screen), and uses that for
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
    private val debuggable by lazy { applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> { flushUsage(); save(); refreshBubble() }
                else -> { markElapsed = SystemClock.elapsedRealtime(); refreshBubble() ; scheduleTick() }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            flushUsage()
            refreshBubble()
            val now = SystemClock.elapsedRealtime()
            if (now - lastSave > 30_000) save()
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
            IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch { usage = app.usage.data.first(); usageLoaded = true }
        scope.launch {
            app.settings.data.collect { s ->
                settings = s
                chosen = GuardPolicy.chosen(s)
                refreshBubble()
                scheduleTick()
            }
        }
        scope.launch { app.apps.apps.collect { list -> rebuildWorld(list) } }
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
        val pm = packageManager
        val never = HashSet<String>().apply {
            add(packageName); add("com.android.systemui"); add("android")
            // Settings, file pickers, the dialer and in-call screens must always work, whatever the user chose.
            addAll(listOf("com.android.settings", "com.android.documentsui", "com.google.android.documentsui", "com.android.incallui", "com.android.server.telecom", "com.android.emergency"))
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            runCatching { pm.queryIntentActivities(home, PackageManager.MATCH_ALL).forEach { add(it.activityInfo.packageName) } }
            runCatching { getSystemService(TelecomManager::class.java)?.let { t -> t.defaultDialerPackage?.let(::add); if (Build.VERSION.SDK_INT >= 29) t.systemDialerPackage?.let(::add) } }
            runCatching { Intent(android.provider.Settings.ACTION_SETTINGS).resolveActivity(pm)?.packageName?.let(::add) }
            runCatching { getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { add(it.packageName) } }
        }
        world = GuardWorld(
            launchable = list.filter { !it.isShortcut }.mapTo(HashSet()) { it.pkg },
            launcherClasses = list.filter { !it.isShortcut }.mapTo(HashSet()) { "${it.pkg}/${it.cls}" },
            neverBlock = never,
        )
    }

    private fun isActivity(pkg: String, cls: String?): Boolean {
        if (cls == null) return false
        return activityCache.getOrPut("$pkg/$cls") {
            runCatching { packageManager.getActivityInfo(ComponentName(pkg, cls), 0); true }.getOrDefault(false)
        }
    }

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
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val s = settings ?: return
        if (!s.onboarded || !s.guard.any) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString()
        val now = SystemClock.uptimeMillis()

        val withPass = memory.copy(passUntil = maxOf(memory.passUntil, GuardAccess.passUntil()))
        val verdict = GuardPolicy.decide(pkg, cls, isActivity(pkg, cls), now, chosen, s.guard.allowHandoffs, world, withPass)
        if (verdict == Verdict.PASS) GuardAccess.usePass()
        memory = GuardPolicy.after(withPass, pkg, verdict)
        if (debuggable) android.util.Log.d("SteadfastGuard", "$pkg/$cls activity=${isActivity(pkg, cls)} -> $verdict home=${steadfastIsHome()} chosen=${pkg in chosen}")

        val closing = verdict == Verdict.BLOCK && s.guard.closeOthers && steadfastIsHome()
        when (verdict) {
            Verdict.SKIP -> {}
            Verdict.SYSTEM -> setTimed(null)
            Verdict.BLOCK -> setTimed(if (closing) null else pkg)
            else -> setTimed(pkg)
        }
        if (closing) close(pkg)
    }

    private fun close(pkg: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastBlockAt > 600) {
            lastBlockAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            Toast.makeText(this, "$label isn't one of your apps", Toast.LENGTH_SHORT).show()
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

    private fun scheduleTick() {
        main.removeCallbacks(tick)
        if (counting() && settings?.guard?.timer == true) main.postDelayed(tick, 1000)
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
