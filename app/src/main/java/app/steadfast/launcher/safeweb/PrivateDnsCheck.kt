package app.steadfast.launcher.safeweb

import android.content.Context
import android.os.Build
import android.provider.Settings
import app.steadfast.launcher.data.PrivateDnsStatus

/** Reads Android's Private DNS setting (readable by any app; only the system or a device owner can change it). */
object PrivateDnsCheck {
    /** Pure: compares the two settings with the [expectedHost]. [mode] is "off", "opportunistic" or "hostname" (null when unreadable). */
    fun evaluate(mode: String?, specifier: String?, expectedHost: String, supported: Boolean = true): PrivateDnsStatus {
        if (!supported) return PrivateDnsStatus.UNSUPPORTED
        if (mode == null) return PrivateDnsStatus.UNKNOWN
        return when (mode.lowercase()) {
            "hostname" -> if (normalize(specifier) == normalize(expectedHost)) PrivateDnsStatus.OK else PrivateDnsStatus.WRONG
            "off" -> PrivateDnsStatus.OFF
            "opportunistic" -> PrivateDnsStatus.OFF // "Automatic": uses whatever the network's DNS offers, not our family host
            else -> PrivateDnsStatus.UNKNOWN
        }
    }

    private fun normalize(h: String?): String = h?.trim()?.trimEnd('.')?.lowercase().orEmpty()

    /** True when Private DNS is set to a provider hostname (Android calls it "strict"): it makes Android insist on encrypted DNS to the DNS server of the VPN, which the filter does not answer. */
    fun isHostnameMode(context: Context): Boolean =
        supported && runCatching { Settings.Global.getString(context.contentResolver, "private_dns_mode") }.getOrNull()?.lowercase() == "hostname"

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    fun status(context: Context, expectedHost: String): PrivateDnsStatus {
        val cr = context.contentResolver
        val mode = runCatching { Settings.Global.getString(cr, "private_dns_mode") }.getOrNull()
        val spec = runCatching { Settings.Global.getString(cr, "private_dns_specifier") }.getOrNull()
        // A missing "private_dns_mode" on Android 9+ means the default, which is Automatic.
        val m = mode ?: if (supported) "opportunistic" else null
        return evaluate(m, spec, expectedHost, supported)
    }
}
