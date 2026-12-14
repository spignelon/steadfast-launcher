package app.steadfast.launcher.safeweb

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import app.steadfast.launcher.data.DownGate
import app.steadfast.launcher.data.PrivateDnsStatus
import app.steadfast.launcher.data.SafeWebPolicy
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Watches whether Safe web is doing its job and publishes [down]: switched on, but the filter isn't running (local method) or the
 * Private DNS host isn't set (Private DNS method), for longer than a grace period. The guard closes everything but the essentials
 * while it is down, and the home screen says why.
 *
 * It also brings the filter back when it can: if the VPN stopped but Android already allows it, it is started again (but not after
 * another VPN took over: that is for the user to sort out).
 */
class SafeWebMonitor(private val context: Context, private val scope: CoroutineScope, private val settings: Flow<SafeWebSettings>) {
    private val _down = MutableStateFlow(false)
    val down: StateFlow<Boolean> = _down

    private val _privateDns = MutableStateFlow(PrivateDnsStatus.UNKNOWN)
    /** Android's Private DNS compared with the host for the current level, as last read. */
    val privateDns: StateFlow<PrivateDnsStatus> = _privateDns

    private val _strictPrivateDns = MutableStateFlow(false)
    /** Android's Private DNS is set to a provider hostname, which the local filter can't work with (every lookup would fail). */
    val strictPrivateDns: StateFlow<Boolean> = _strictPrivateDns

    @Volatile private var current = SafeWebSettings()
    private val gate = DownGate(GRACE_MS)
    private var lastEnsure = 0L
    private var lastHeal = 0L
    private val listing = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastListTry = -Blocklist.STALE_MS
    private val healing = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastStrict = -STRICT_MS

    fun start() {
        val h = Handler(Looper.getMainLooper())
        val obs = object : ContentObserver(h) { override fun onChange(selfChange: Boolean) { refreshPrivateDns() } }
        for (key in listOf("private_dns_mode", "private_dns_specifier"))
            runCatching { context.contentResolver.registerContentObserver(Settings.Global.getUriFor(key), false, obs) }

        scope.launch { settings.collect { current = it; lastStrict = -STRICT_MS; lastHeal = 0L; refreshPrivateDns(); evaluate() } }
        scope.launch { SafeWebState.running.collect { evaluate() } }
        scope.launch { _privateDns.collect { evaluate() } }
        // The grace period ends by itself, so look again every few seconds while Safe web is on.
        scope.launch {
            settings.map { it.enabled }.distinctUntilChanged().collect { on ->
                while (on) { delay(TICK_MS); refreshPrivateDns(); evaluate() }
            }
        }
    }

    fun refreshPrivateDns() {
        _privateDns.value = PrivateDnsCheck.status(context, SafeWebPolicy.privateDnsHost(current.level))
        _strictPrivateDns.value = PrivateDnsCheck.isHostnameMode(context)
    }

    /**
     * Things done only when the user gave Steadfast more power with adb: putting back what was switched off, and Strict. Runs off the
     * main thread (setting Private DNS as device owner checks the host over the network) and never twice at once.
     */
    private fun heal(s: SafeWebSettings) {
        if (!s.enabled) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastHeal < HEAL_MS) return
        if (!healing.compareAndSet(false, true)) return
        lastHeal = now
        val strictDue = s.strict && now - lastStrict > STRICT_MS
        if (strictDue) lastStrict = now
        val dns = _privateDns.value
        scope.launch(Dispatchers.IO) {
            try {
                if (strictDue) {
                    val debuggable = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
                    SafeWebStrict.enforce(context, s, debuggable)
                }
                if (SafeWebStrict.canWriteSecureSettings(context)) {
                    if (s.method == SafeWebMethod.PRIVATE_DNS && (dns == PrivateDnsStatus.WRONG || dns == PrivateDnsStatus.OFF))
                        SafeWebStrict.setPrivateDns(context, SafeWebPolicy.privateDnsHost(s.level))
                    app.steadfast.launcher.guard.GuardAccess.enableWithGrant(context)
                }
            } finally { healing.set(false) }
        }
    }

    /** Keeps the downloaded list fresh (about weekly) and fetches it when it is missing. Quiet in the background, never twice at once. */
    private fun refreshList(s: SafeWebSettings) {
        if (!s.enabled || s.method != SafeWebMethod.LOCAL_VPN) return
        if (!Blocklist.needsRefresh(context)) return
        if (!Blocklist.mayTry(hasList = Blocklist.current.value != null || Blocklist.file(context).isFile, sinceLastAttemptMs = SystemClock.elapsedRealtime() - lastListTry)) return
        if (!listing.compareAndSet(false, true)) return
        lastListTry = SystemClock.elapsedRealtime()
        scope.launch(Dispatchers.IO) { try { Blocklist.ensure(context, force = true) } finally { listing.set(false) } }
    }

    private fun evaluate() {
        val s = current
        heal(s)
        val raw = SafeWebPolicy.isDown(s, SafeWebState.running.value, _privateDns.value)
        val now = SystemClock.elapsedRealtime()
        _down.value = gate.update(raw, now)
        refreshList(s)
        if (raw && s.method == SafeWebMethod.LOCAL_VPN && now - lastEnsure > ENSURE_MS) {
            lastEnsure = now
            SafeWebController.ensure(context, s)
        }
    }

    companion object {
        const val GRACE_MS = 20_000L
        private const val TICK_MS = 4_000L
        private const val ENSURE_MS = 15_000L
        private const val HEAL_MS = 3_000L
        private const val STRICT_MS = 60_000L
    }
}
