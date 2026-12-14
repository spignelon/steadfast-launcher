package app.steadfast.launcher.safeweb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import app.steadfast.launcher.MainActivity
import app.steadfast.launcher.R
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.safeweb.dns.DnsFilter
import app.steadfast.launcher.safeweb.dns.DnsResponder
import app.steadfast.launcher.safeweb.dns.DohGuard
import app.steadfast.launcher.safeweb.dns.DomainFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * The filter VPN. It is not a real VPN: the tunnel carries only DNS. The system is told that its DNS server is a made-up
 * address (and, to stop apps from going around it, the addresses of the big public resolvers are routed into the tunnel too);
 * nothing else is routed, so every other packet leaves the phone as usual. Each DNS question is answered by [DnsResponder].
 *
 * Starting: from Steadfast (after the user allowed the VPN) with [ACTION_START], at boot, or by Android itself for an always-on
 * VPN. Stopping: [ACTION_STOP], Safe web being switched off, or [onRevoke] (another VPN took over: the filter stops and says so
 * rather than fighting for the connection).
 */
class SafeWebVpnService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val debug by lazy { applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    private var job: Job? = null
    private var tunnel: DnsTunnel? = null
    private var pfd: ParcelFileDescriptor? = null
    private var network: NetworkTracker? = null
    @Volatile private var filter: DnsFilter = DnsFilter(DomainFilter(LongArray(0)), family = false)
    private var filterLevel: SafeWebLevel? = null
    private var filterList: DomainFilter? = null
    @Volatile private var list: DomainFilter? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel(); stopForegroundCompat(); stopSelf()
            return START_NOT_STICKY
        }
        goForeground()
        if (job?.isActive == true) return START_STICKY
        val setup = intent?.getBooleanExtra(EXTRA_SETUP, false) == true
        val level = intent?.getStringExtra(EXTRA_LEVEL)?.let { runCatching { SafeWebLevel.valueOf(it) }.getOrNull() }
        job = scope.launch { serve(setup, level) }
        return START_STICKY
    }

    override fun onRevoke() {
        stopTunnel(revoked = true)
        alert("Safe web is paused", "Another VPN took over. Safe web stays closed until its filter is back on.")
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel()
        scope.cancel()
        super.onDestroy()
    }

    // ---- running ----

    private suspend fun serve(setup: Boolean, setupLevel: SafeWebLevel?) {
        val app = application as SteadfastApp
        val s0 = app.settings.data.first().safeWeb
        if (!setup && !(s0.enabled && s0.method == SafeWebMethod.LOCAL_VPN)) { stopForegroundCompat(); stopSelf(); return }

        // The list is downloaded when the filter is set up; if it is missing (or damaged) try once more now.
        val first = withContext(Dispatchers.IO) { if (Blocklist.ensure(this@SafeWebVpnService)) Blocklist.load(this@SafeWebVpnService) else null }
        if (first == null) {
            // Without its list the filter would only pretend to work: say so and stay down. The monitor tries again later.
            Log.w(TAG, "no blocklist yet")
            alert("Safe web is waiting for its list", "Connect to the internet and open Steadfast. It downloads the list and starts the filter.")
            SafeWebState.down(); stopForegroundCompat(); stopSelf(); return
        }
        list = first
        setFilter(if (s0.enabled && s0.method == SafeWebMethod.LOCAL_VPN) s0.level else (setupLevel ?: s0.level))

        val tracker = NetworkTracker(this) { best -> runCatching { setUnderlyingNetworks(best?.let { arrayOf(it) }) } }
        network = tracker
        tracker.start()

        val client = UpstreamClient(
            servers = { tracker.servers() },
            newUdp = { DatagramSocket().also { protect(it); tracker.bind(it) } },
            newTcp = { Socket().also { protect(it); tracker.bind(it) } },
        )
        val io = Dispatchers.IO.limitedParallelismCompat(16)
        // The lookups the filter lets through go to the provider chosen in Safe web over encrypted DNS, or to the network's DNS.
        // If the provider can't be reached they use the network's DNS, and the provider isn't tried again for a few seconds.
        val upstream = ChosenUpstream(
            network = { q -> client.exchange(q) },
            newSocket = { Socket().also { protect(it); tracker.bind(it) } },
            debug = debug,
        )
        upstream.use(s0)
        val responder = DnsResponder({ filter }, { q -> withContext(io) { upstream.exchange(q) } })

        var failures = 0
        val setupDeadline = System.currentTimeMillis() + SETUP_MS
        // Follows the settings: the level can change, and switching Safe web off stops the filter.
        val watch = scope.launch {
            app.settings.data.collect { s ->
                val sw = s.safeWeb
                val settingUp = setup && System.currentTimeMillis() <= setupDeadline
                upstream.use(sw)
                if (sw.enabled && sw.method == SafeWebMethod.LOCAL_VPN) setFilter(sw.level)
                else if (!settingUp) { stopTunnel(); stopForegroundCompat(); stopSelf() }
            }
        }
        // A refreshed list takes effect at once.
        val follow = scope.launch {
            Blocklist.current.collect { l -> if (l != null && l !== list) { list = l; filterLevel?.let { setFilter(it) } } }
        }
        val setupGuard = if (setup) scope.launch {
            delay(SETUP_MS + 1_000)
            val now = app.settings.data.first().safeWeb
            if (!(now.enabled && now.method == SafeWebMethod.LOCAL_VPN)) { stopTunnel(); stopForegroundCompat(); stopSelf() }
        } else null

        try {
            while (true) {
                val fd = establish() ?: run {
                    Log.w(TAG, "the system didn't allow the VPN (not prepared?)")
                    SafeWebState.down(); stopForegroundCompat(); stopSelf(); return
                }
                pfd = fd
                val t = DnsTunnel(fd.fileDescriptor, responder, scope, debug)
                tunnel = t
                SafeWebState.up()
                if (Build.VERSION.SDK_INT >= 29) SafeWebState.always(isAlwaysOn, isLockdownEnabled)
                val startedAt = System.currentTimeMillis()
                val toldToStop = withContext(Dispatchers.IO) { t.run() }
                runCatching { fd.close() }
                pfd = null; tunnel = null
                SafeWebState.down()
                if (toldToStop) return
                // The tunnel closed under us (the network stack restarted, or the VPN was replaced without a callback): try again
                // with a growing pause, and start counting from scratch after a stable minute.
                failures = if (System.currentTimeMillis() - startedAt > 60_000) 1 else failures + 1
                if (debug) Log.w(TAG, "tunnel ended, retry #$failures")
                delay((1_000L shl minOf(failures, 5)).coerceAtMost(30_000L))
            }
        } finally {
            watch.cancel(); follow.cancel(); setupGuard?.cancel(); upstream.close()
            tracker.stop(); network = null
        }
    }

    private fun setFilter(level: SafeWebLevel) {
        val l = list ?: return
        if (level == filterLevel && l === filterList) return
        filterLevel = level; filterList = l
        filter = DnsFilter(l, family = level == SafeWebLevel.FAMILY)
    }

    private fun establish(): ParcelFileDescriptor? {
        // The system only lets the app that is "prepared" build the tunnel. This is null when the user has allowed it before.
        if (prepare(this) != null) return null
        val v4 = pickPrefix()
        val intent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Builder()
            .setSession("Steadfast Safe web")
            .setMtu(MTU)
            .setBlocking(false)
            .setConfigureIntent(intent)
            .addAddress("$v4.1", 24).addDnsServer("$v4.2").addRoute("$v4.2", 32)
            .addAddress(V6_ADDRESS, 64).addDnsServer(V6_DNS).addRoute(V6_DNS, 128)
            // No default route is added, so the system would drop the families the tunnel doesn't "cover": allow both.
            .allowFamily(OsConstants.AF_INET).allowFamily(OsConstants.AF_INET6)
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
        for (ip in DohGuard.resolversV4) runCatching { b.addRoute(ip, 32) }
        for (ip in DohGuard.resolversV6) runCatching { b.addRoute(ip, 128) }
        return try { b.establish() } catch (e: Exception) { Log.e(TAG, "establish failed", e); null }
    }

    /** The first of three never-routed test networks that the phone's own networks don't use. */
    private fun pickPrefix(): String {
        val used = network?.let { n -> n.usedPrefixes() } ?: emptySet()
        return PREFIXES.firstOrNull { it !in used } ?: PREFIXES.first()
    }

    private fun stopTunnel(revoked: Boolean = false) {
        job?.cancel(); job = null
        tunnel?.stop(); tunnel = null
        runCatching { pfd?.close() }; pfd = null
        network?.stop(); network = null
        SafeWebState.down(revoked)
        filterLevel = null; filterList = null
    }

    // ---- notification ----

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_STATUS, "Safe web", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Shown while Safe web is filtering."
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERT, "Safe web alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "When Safe web stops and what to do."
        })
    }

    private fun contentIntent() = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun goForeground() {
        val n = Notification.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_safeweb)
            .setContentTitle("Safe web is on")
            .setContentText("Adult sites are blocked on this phone.")
            .setContentIntent(contentIntent())
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            else startForeground(NOTE_ID, n)
        } catch (e: Exception) {
            // The VPN keeps running without it (the system holds on to a VPN service); just no notification.
            Log.w(TAG, "can't run in the foreground: ${e.javaClass.simpleName}")
        }
    }

    private fun stopForegroundCompat() = runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }

    private fun alert(title: String, text: String) {
        val n = Notification.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_safeweb).setContentTitle(title).setContentText(text)
            .setContentIntent(contentIntent()).setAutoCancel(true).build()
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTE_ALERT_ID, n) }
    }

    companion object {
        const val TAG = "SteadfastSafeWeb"
        const val ACTION_START = "app.steadfast.launcher.safeweb.START"
        const val ACTION_STOP = "app.steadfast.launcher.safeweb.STOP"
        const val EXTRA_SETUP = "setup"
        const val EXTRA_LEVEL = "level"
        private const val MTU = 1500
        private const val SETUP_MS = 120_000L
        private const val NOTE_ID = 4101
        private const val NOTE_ALERT_ID = 4102
        private const val CHANNEL_STATUS = "safeweb_status"
        private const val CHANNEL_ALERT = "safeweb_alert"
        private val PREFIXES = listOf("192.0.2", "198.51.100", "203.0.113")
        private const val V6_ADDRESS = "fd53:7374:6561:6466::1"
        private const val V6_DNS = "fd53:7374:6561:6466::2"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun kotlinx.coroutines.CoroutineDispatcher.limitedParallelismCompat(n: Int) = limitedParallelism(n)
