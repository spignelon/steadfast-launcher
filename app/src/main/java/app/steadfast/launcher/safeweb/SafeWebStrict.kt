package app.steadfast.launcher.safeweb

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import app.steadfast.launcher.MainActivity
import app.steadfast.launcher.data.SafeWebPolicy
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings

/** Receiver for the device-owner role. It only exists so a power user can give Steadfast that role with adb. */
class SafeWebAdminReceiver : DeviceAdminReceiver()

/**
 * The two optional power-user levels of Safe web, both given with one adb command from a computer:
 *  - Self-healing: `pm grant <app> android.permission.WRITE_SECURE_SETTINGS`. Steadfast can then set Private DNS itself and put
 *    back its own accessibility service the moment either is switched off.
 *  - Strict: `dpm set-device-owner`. Android itself then refuses what would undo Safe web (changing Private DNS or VPN, uninstalling
 *    Steadfast, safe mode, adding users, factory reset, the clock, adb) and Steadfast sets Chrome's SafeSearch policies.
 * Nothing here runs unless the user did that command, and leaving Strict is a 7-day request like the other loosenings.
 */
object SafeWebStrict {
    private const val TAG = "SteadfastSafeWeb"

    fun admin(context: Context) = ComponentName(context, SafeWebAdminReceiver::class.java)
    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isDeviceOwner(context: Context): Boolean = runCatching { dpm(context).isDeviceOwnerApp(context.packageName) }.getOrDefault(false)

    fun canWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** The command to make Steadfast the device owner. Needs a phone with no accounts on it (Android's rule). */
    fun ownerCommand(context: Context): String = "adb shell dpm set-device-owner ${admin(context).flattenToShortString()}"

    fun grantCommand(context: Context): String = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    /** What Android refuses to the user while Strict is on. */
    internal val RESTRICTIONS: List<String> = buildList {
        add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
        add(UserManager.DISALLOW_CONFIG_VPN)
        add(UserManager.DISALLOW_SAFE_BOOT)
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_FACTORY_RESET)
        add(UserManager.DISALLOW_CONFIG_DATE_TIME) // the 7-day waits follow the clock after a restart
        add(UserManager.DISALLOW_MODIFY_ACCOUNTS)
    }

    /** Chrome's own policies: SafeSearch and Restricted YouTube forced, no secure DNS of its own, no incognito. */
    private val CHROME = listOf("com.android.chrome")

    /** Puts Strict into force (when Steadfast is the device owner). Safe to call again and again. */
    fun enforce(context: Context, s: SafeWebSettings, debuggable: Boolean) {
        if (!s.enabled || !s.strict || !isDeviceOwner(context)) return
        val d = dpm(context); val a = admin(context)
        step("restrictions") { RESTRICTIONS.forEach { d.addUserRestriction(a, it) } }
        // Debug builds keep adb: a developer must be able to take Strict off an emulator.
        if (!debuggable) step("debugging") { d.addUserRestriction(a, UserManager.DISALLOW_DEBUGGING_FEATURES) }
        step("uninstall") { d.setUninstallBlocked(a, context.packageName, true) }
        step("private dns") {
            if (Build.VERSION.SDK_INT >= 29) {
                if (s.method == SafeWebMethod.PRIVATE_DNS) d.setGlobalPrivateDnsModeSpecifiedHost(a, SafeWebPolicy.privateDnsHost(s.level))
                // With the local filter any other Private DNS host would go around it: leave only the automatic mode.
                else d.setGlobalPrivateDnsModeOpportunistic(a)
            }
        }
        step("always-on vpn") {
            if (Build.VERSION.SDK_INT >= 24) {
                if (s.method == SafeWebMethod.LOCAL_VPN) d.setAlwaysOnVpnPackage(a, context.packageName, false)
                else d.setAlwaysOnVpnPackage(a, null, false)
            }
        }
        step("home") {
            val f = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT) }
            d.addPersistentPreferredActivity(a, f, ComponentName(context, MainActivity::class.java))
        }
        step("chrome") {
            for (pkg in CHROME) d.setApplicationRestrictions(a, pkg, Bundle().apply {
                putBoolean("ForceGoogleSafeSearch", true)
                putInt("ForceYouTubeRestrict", if (s.level == app.steadfast.launcher.model.SafeWebLevel.FAMILY) 2 else 0)
                putString("DnsOverHttpsMode", "off")
                putInt("IncognitoModeAvailability", 1)
            })
        }
    }

    /** Takes Strict away: restrictions lifted, then the device-owner role given up. Does nothing when Steadfast isn't the device owner. */
    fun release(context: Context, keepVpn: Boolean = false) {
        if (!isDeviceOwner(context)) return
        val d = dpm(context); val a = admin(context)
        step("lift restrictions") {
            (RESTRICTIONS + UserManager.DISALLOW_DEBUGGING_FEATURES).forEach { runCatching { d.clearUserRestriction(a, it) } }
        }
        step("uninstall") { d.setUninstallBlocked(a, context.packageName, false) }
        // The filter keeps running (and Android keeps starting it) when it is still the way Safe web works.
        step("always-on vpn") { if (Build.VERSION.SDK_INT >= 24 && !keepVpn) d.setAlwaysOnVpnPackage(a, null, false) }
        step("home") { d.clearPackagePersistentPreferredActivities(a, context.packageName) }
        step("chrome") { for (pkg in CHROME) d.setApplicationRestrictions(a, pkg, Bundle()) }
        step("private dns") { if (Build.VERSION.SDK_INT >= 29) d.setGlobalPrivateDnsModeOpportunistic(a) }
        step("owner") { d.clearDeviceOwnerApp(context.packageName) }
    }

    // ---- Self-healing (WRITE_SECURE_SETTINGS) ----

    /** Sets Private DNS to the right host. Needs the secure-settings grant (or Strict). Returns whether it was written. */
    fun setPrivateDns(context: Context, host: String): Boolean {
        if (!canWriteSecureSettings(context)) return false
        return runCatching {
            Settings.Global.putString(context.contentResolver, "private_dns_specifier", host)
            Settings.Global.putString(context.contentResolver, "private_dns_mode", "hostname")
            true
        }.getOrDefault(false)
    }

    private inline fun step(name: String, f: () -> Unit) {
        try { f() } catch (e: Exception) { Log.w(TAG, "strict: $name failed: ${e.javaClass.simpleName}: ${e.message}") }
    }
}
