package app.steadfast.launcher.data

import app.steadfast.launcher.model.PendingSafeWeb
import app.steadfast.launcher.model.SafeWebChange
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import app.steadfast.launcher.model.Stamp

/**
 * The rules for Safe web, the same idea as the rest of the app: making it stronger is instant, making it weaker takes 7 days
 * and then a confirmation. Pure, so it is unit tested.
 *
 * Weaker means: switching it off, the Adult-sites-only level in place of Family-friendly, the Private DNS method in place of the
 * local filter, and leaving Strict mode. Each is a [PendingSafeWeb] request that can be cancelled any time and that nobody can
 * refresh by asking again.
 */
object SafeWebPolicy {
    const val WAIT_MS = 7L * 24 * 60 * 60 * 1000
    const val MAX_PENDING = 4

    enum class Phase { WAITING, READY }

    /** The family-friendly DNS hosts for the Private DNS method (DNS-over-TLS names, from the providers' own pages). */
    const val HOST_FAMILY = "family.adguard-dns.com"      // adult sites blocked, SafeSearch on
    const val HOST_ADULT_ONLY = "family.cloudflare-dns.com" // malware and adult sites blocked

    fun privateDnsHost(level: SafeWebLevel): String = if (level == SafeWebLevel.FAMILY) HOST_FAMILY else HOST_ADULT_ONLY

    fun phase(p: PendingSafeWeb, now: Stamp): Phase =
        if (CoolingOffPolicy.elapsedSince(p.requestedAt, now) >= WAIT_MS) Phase.READY else Phase.WAITING

    fun remainingMs(p: PendingSafeWeb, now: Stamp): Long = (WAIT_MS - CoolingOffPolicy.elapsedSince(p.requestedAt, now)).coerceAtLeast(0L)

    /** True when going from [old] to [new] weakens the protection. Nothing counts as weaker while it is off. */
    fun isLoosening(old: SafeWebSettings, new: SafeWebSettings): Boolean {
        if (!old.enabled) return false
        return !new.enabled ||
            (old.level == SafeWebLevel.FAMILY && new.level == SafeWebLevel.ADULT_ONLY) ||
            (old.method == SafeWebMethod.LOCAL_VPN && new.method == SafeWebMethod.PRIVATE_DNS) ||
            (old.strict && !new.strict)
    }

    /** Whether the change may be applied now. Stronger changes and anything while off are fine; weaker ones must go through a request. */
    fun canChange(old: SafeWebSettings, new: SafeWebSettings): Boolean = !isLoosening(old, new)

    /** Whether asking for [kind] makes sense right now. */
    fun applies(s: SafeWebSettings, kind: SafeWebChange): Boolean = s.enabled && when (kind) {
        SafeWebChange.OFF -> true
        SafeWebChange.LEVEL_ADULT_ONLY -> s.level == SafeWebLevel.FAMILY
        SafeWebChange.METHOD_PRIVATE_DNS -> s.method == SafeWebMethod.LOCAL_VPN
        SafeWebChange.LEAVE_STRICT -> s.strict
    }

    /** What the settings look like once [kind] has gone through. */
    fun result(s: SafeWebSettings, kind: SafeWebChange): SafeWebSettings = when (kind) {
        SafeWebChange.OFF -> s.copy(enabled = false, strict = false, pending = emptyList())
        SafeWebChange.LEVEL_ADULT_ONLY -> s.copy(level = SafeWebLevel.ADULT_ONLY)
        SafeWebChange.METHOD_PRIVATE_DNS -> s.copy(method = SafeWebMethod.PRIVATE_DNS)
        SafeWebChange.LEAVE_STRICT -> s.copy(strict = false)
    }

    fun find(s: SafeWebSettings, kind: SafeWebChange): PendingSafeWeb? = s.pending.firstOrNull { it.kind == kind }

    /** Starts the wait for [kind]. Asking again while one is waiting changes nothing, so it can't be used to restart or dodge the clock. */
    fun request(s: SafeWebSettings, kind: SafeWebChange, now: Stamp, id: String): SafeWebSettings {
        if (!applies(s, kind) || find(s, kind) != null || s.pending.size >= MAX_PENDING) return s
        return s.copy(pending = s.pending + PendingSafeWeb(id, kind, now))
    }

    fun cancel(s: SafeWebSettings, id: String): SafeWebSettings = s.copy(pending = s.pending.filterNot { it.id == id })

    /** Puts a request into effect. Only possible once its 7 days are over; otherwise the settings come back unchanged. */
    fun confirm(s: SafeWebSettings, id: String, now: Stamp): SafeWebSettings {
        val p = s.pending.firstOrNull { it.id == id } ?: return s
        if (phase(p, now) != Phase.READY || !applies(s, p.kind)) return s
        return prune(result(s, p.kind).let { it.copy(pending = it.pending.filterNot { q -> q.id == id }) })
    }

    /** Turns Safe web on with the chosen level and method (it is working). Stronger by definition, so it is instant. */
    fun enable(s: SafeWebSettings, level: SafeWebLevel, method: SafeWebMethod, strict: Boolean = s.strict): SafeWebSettings =
        if (s.enabled) s else SafeWebSettings(enabled = true, level = level, method = method, strict = strict)

    /** Drops requests that no longer make sense (the level or method already changed, it was switched off). */
    fun prune(s: SafeWebSettings): SafeWebSettings {
        val keep = s.pending.filter { applies(s, it.kind) }.distinctBy { it.kind }.take(MAX_PENDING)
        return if (keep == s.pending) s else s.copy(pending = keep)
    }

    /** For a restored backup or a damaged file: no weak pending requests when it is off, none duplicated. */
    fun clean(s: SafeWebSettings): SafeWebSettings =
        app.steadfast.launcher.safeweb.dns.DotProviders.clean(prune(if (s.enabled) s else s.copy(strict = false, pending = emptyList())))

    /** How strongly Safe web is held. */
    enum class Strength { OFF, STANDARD, SELF_HEALING, ENFORCED }

    fun strength(s: SafeWebSettings, canWriteSecureSettings: Boolean, deviceOwner: Boolean): Strength = when {
        !s.enabled -> Strength.OFF
        deviceOwner -> Strength.ENFORCED
        canWriteSecureSettings -> Strength.SELF_HEALING
        else -> Strength.STANDARD
    }

    /**
     * Whether Safe web is switched on but not doing its job right now, so the guard has to close everything but the essentials.
     * Not knowing (no network, an old Android that can't tell) is never "down".
     */
    fun isDown(s: SafeWebSettings, vpnRunning: Boolean, privateDns: PrivateDnsStatus): Boolean = s.enabled && when (s.method) {
        SafeWebMethod.LOCAL_VPN -> !vpnRunning
        SafeWebMethod.PRIVATE_DNS -> privateDns == PrivateDnsStatus.OFF || privateDns == PrivateDnsStatus.WRONG || privateDns == PrivateDnsStatus.UNSUPPORTED
    }
}

/** What Android's Private DNS setting looks like compared with the host Safe web needs. */
enum class PrivateDnsStatus { OK, WRONG, OFF, UNKNOWN, UNSUPPORTED }

/** Waits before saying "down" so a restart of the VPN, a boot or a network change doesn't flash the closed screen. Up is reported at once. */
class DownGate(private val graceMs: Long) {
    private var since = -1L

    fun update(rawDown: Boolean, nowMs: Long): Boolean {
        if (!rawDown) { since = -1L; return false }
        if (since < 0) since = nowMs
        return nowMs - since >= graceMs
    }

    fun reset() { since = -1L }
}
