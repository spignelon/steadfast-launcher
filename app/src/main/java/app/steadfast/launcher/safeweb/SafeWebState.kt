package app.steadfast.launcher.safeweb

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the filter VPN is doing right now, in memory only (when the app's process dies, so does the tunnel). */
object SafeWebState {
    private val _running = MutableStateFlow(false)
    private val _revoked = MutableStateFlow(false)
    private val _alwaysOn = MutableStateFlow(false)
    private val _lockdown = MutableStateFlow(false)
    private val _dnsFallback = MutableStateFlow(false)

    /** The tunnel is up and answering questions. */
    val running: StateFlow<Boolean> = _running
    /** Another VPN took the place of ours (or the user switched ours off in Android's VPN settings). Cleared on the next start. */
    val revoked: StateFlow<Boolean> = _revoked
    /** Android's "Always-on VPN" switch for Steadfast, as last seen by the running service (Android 10+). */
    val alwaysOn: StateFlow<Boolean> = _alwaysOn
    /** "Block connections without VPN" for Steadfast, as last seen by the running service (Android 10+). */
    val lockdown: StateFlow<Boolean> = _lockdown

    /** The provider chosen for name lookups could not be reached, so the network's own DNS is answering (the blocking is unaffected). */
    val dnsFallback: StateFlow<Boolean> = _dnsFallback

    internal fun dnsFallback(on: Boolean) { _dnsFallback.value = on }
    internal fun up() { _running.value = true; _revoked.value = false }
    internal fun down(revoked: Boolean = false) { _running.value = false; _dnsFallback.value = false; if (revoked) _revoked.value = true }
    internal fun always(alwaysOn: Boolean, lockdown: Boolean) { _alwaysOn.value = alwaysOn; _lockdown.value = lockdown }
}
