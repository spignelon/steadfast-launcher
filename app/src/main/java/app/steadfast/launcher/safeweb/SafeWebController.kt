package app.steadfast.launcher.safeweb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Starting and checking the filter VPN. */
object SafeWebController {
    /** The system's "allow this VPN?" screen to show, or null when Steadfast is already allowed. */
    fun consentIntent(context: Context): Intent? = VpnService.prepare(context)

    /** Starts the filter. [setup] runs it before Safe web is switched on (the first run of the setup screen). */
    fun start(context: Context, setup: Boolean = false, level: SafeWebLevel? = null) {
        val i = Intent(context, SafeWebVpnService::class.java).setAction(SafeWebVpnService.ACTION_START).putExtra(SafeWebVpnService.EXTRA_SETUP, setup)
        level?.let { i.putExtra(SafeWebVpnService.EXTRA_LEVEL, it.name) }
        runCatching { ContextCompat.startForegroundService(context, i) }
    }

    fun stop(context: Context) {
        runCatching { context.startService(Intent(context, SafeWebVpnService::class.java).setAction(SafeWebVpnService.ACTION_STOP)) }
    }

    /** True when Safe web is on with the local filter, it isn't running, and Android has already allowed the VPN: start it again. */
    fun shouldRestart(s: SafeWebSettings, running: Boolean, allowed: Boolean): Boolean =
        s.enabled && s.method == SafeWebMethod.LOCAL_VPN && !running && allowed

    /** Brings the filter back after it stopped, when that is possible without asking the user. */
    fun ensure(context: Context, s: SafeWebSettings) {
        if (shouldRestart(s, SafeWebState.running.value, allowed = consentIntent(context) == null) && !SafeWebState.revoked.value) start(context)
    }
}

/** After a restart of the phone (or an update of the app), brings the filter back. */
class SafeWebBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as? SteadfastApp ?: return
        val pending = goAsync()
        app.appScope.launch {
            try {
                val s = app.settings.data.first().safeWeb
                if (s.enabled && s.method == SafeWebMethod.LOCAL_VPN && SafeWebController.consentIntent(context) == null) SafeWebController.start(context)
            } finally { pending.finish() }
        }
    }
}
