package app.steadfast.launcher.gestures

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Declares the single "lock the screen" policy. Nothing else is requested, and it can be removed any time. */
class LockAdminReceiver : DeviceAdminReceiver()

/** System-level actions that gestures can trigger. Each one reports failure so the UI can say so. */
object SystemActions {
    private fun admin(context: Context) = ComponentName(context, LockAdminReceiver::class.java)
    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun canLock(context: Context): Boolean = dpm(context).isAdminActive(admin(context))

    /** Intent that asks the user to allow screen locking. Android shows its own confirmation screen. */
    fun lockPermissionIntent(context: Context): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(context))
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Lets Steadfast turn the screen off when you use a lock gesture. It cannot do anything else, and you can remove it at any time.",
            )

    fun removeLockPermission(context: Context) {
        runCatching { dpm(context).removeActiveAdmin(admin(context)) }
    }

    fun lock(context: Context): Boolean {
        if (!canLock(context)) return false
        return runCatching { dpm(context).lockNow(); true }.getOrDefault(false)
    }

    /** Pulls down the notification shade. Uses a platform call that isn't in the public SDK, so it can be unavailable. */
    fun expandNotifications(context: Context): Boolean = runCatching {
        val bar = context.getSystemService("statusbar") ?: return false
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar)
        true
    }.getOrDefault(false)

    /** Checks the method exists without calling it, so settings can hide the option on devices where it doesn't. */
    fun notificationsAvailable(context: Context): Boolean = runCatching {
        context.getSystemService("statusbar") != null &&
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel") != null
    }.getOrDefault(false)
}
