package app.steadfast.launcher.guard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings

/** Whether the accessibility service is switched on, how to send the user to its switch, and the hand-off from Steadfast to the guard. */
object GuardAccess {
    private fun component(context: Context) = ComponentName(context, GuardService::class.java)

    /** True when the system's list of enabled accessibility services (the string [setting]) contains [pkg]/[cls]. Pure, so it is tested. */
    fun listed(setting: String?, pkg: String, cls: String): Boolean {
        if (setting.isNullOrBlank()) return false
        return setting.split(':').any { entry ->
            val slash = entry.trim().indexOf('/')
            if (slash <= 0) return@any false
            val p = entry.trim().substring(0, slash)
            var c = entry.trim().substring(slash + 1)
            if (c.startsWith(".")) c = p + c // the short form "pkg/.Class"
            p == pkg && c == cls
        }
    }

    fun isEnabled(context: Context): Boolean {
        val c = component(context)
        val list = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }.getOrNull()
        return listed(list, c.packageName, c.className) &&
            runCatching { Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1 }.getOrDefault(true)
    }

    /**
     * The system screen where the service is switched on. The per-app details page needs a privileged permission that no
     * regular app can hold, so this is the plain accessibility list: the user finds Steadfast there.
     */
    /**
     * Switches the service on by itself. Only possible when the user gave Steadfast the secure-settings grant with adb (Safe web >
     * Self-healing). Returns whether it is on afterwards.
     */
    fun enableWithGrant(context: Context): Boolean {
        if (isEnabled(context)) return true
        if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return runCatching {
            val c = component(context).flattenToString()
            val cur = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            if (!listed(cur, component(context).packageName, component(context).className))
                Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (cur.isEmpty()) c else "$cur:$c")
            Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        }.getOrDefault(false)
    }

    /** The system apps that are never closed, and the Settings app(s) among them. */
    class Protected(val neverBlock: Set<String>, val settingsPkgs: Set<String>)

    /**
     * Apps the guard must leave alone whatever the user chose: Steadfast, the system UI, home screens, the phone and in-call screens,
     * file pickers, the keyboards in use and Settings. Daily limits can't be put on these either.
     */
    fun protectedApps(context: Context): Protected {
        val pm = context.packageManager
        val never = HashSet<String>().apply {
            add(context.packageName); add("com.android.systemui"); add("android")
            // Settings, file pickers, the dialer and in-call screens must always work, whatever the user chose.
            addAll(listOf("com.android.documentsui", "com.google.android.documentsui", "com.android.incallui", "com.android.server.telecom", "com.android.emergency"))
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            runCatching { pm.queryIntentActivities(home, android.content.pm.PackageManager.MATCH_ALL).forEach { add(it.activityInfo.packageName) } }
            runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.let { t -> t.defaultDialerPackage?.let(::add); if (android.os.Build.VERSION.SDK_INT >= 29) t.systemDialerPackage?.let(::add) } }
            runCatching { context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.enabledInputMethodList?.forEach { add(it.packageName) } }
        }
        // Settings always works by day. During bedtime it is closed like any other app, so the lock can't be switched off from there.
        val settingsPkgs = HashSet<String>().apply {
            add("com.android.settings")
            runCatching { Intent(Settings.ACTION_SETTINGS).resolveActivity(pm)?.packageName?.let(::add) }
        }
        never += settingsPkgs
        return Protected(never, settingsPkgs)
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Steadfast's own "App info" page, where Android 13+ keeps "Allow restricted settings" for apps installed from a file. */
    fun appInfoIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // ---- hand-off: Steadfast tells the guard "I just started something, let it through" ----

    @Volatile private var passUntil = 0L

    /** Called right before Steadfast itself starts an app or shortcut, so the guard doesn't close what the user just chose to open. */
    fun noteLaunch() { passUntil = SystemClock.uptimeMillis() + GuardPolicy.PASS_MS }

    internal fun passUntil(): Long = passUntil
    internal fun usePass() { passUntil = 0L }
}
