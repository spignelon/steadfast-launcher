package app.steadfast.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.steadfast.launcher.model.AppRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Source of truth for installed, launchable apps across all user profiles (incl. work profile). */
class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)

    private val _apps = MutableStateFlow<List<AppRef>>(emptyList())
    val apps: StateFlow<List<AppRef>> = _apps

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded

    @Volatile private var infos: Map<String, LauncherActivityInfo> = emptyMap()
    @Volatile private var shortcuts: Map<String, ShortcutInfo> = emptyMap()
    private val icons = LruCache<String, ImageBitmap>(160)
    private var refreshJob: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = scheduleRefresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = scheduleRefresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = scheduleRefresh()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = scheduleRefresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = scheduleRefresh()
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) = scheduleRefresh()
    }

    fun start() {
        launcherApps.registerCallback(callback)
        scheduleRefresh(immediate = true)
    }

    fun scheduleRefresh(immediate: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            if (!immediate) delay(250) // debounce bursts of package events
            val snap = withContext(Dispatchers.IO) { query() }
            val list = snap.list
            infos = snap.infos
            shortcuts = snap.shortcuts
            // Refreshing on every resume is cheap only if unchanged lists don't throw the icon cache away.
            if (list != _apps.value) { icons.evictAll(); _apps.value = list }
            _loaded.value = true
        }
    }

    private class Snapshot(val list: List<AppRef>, val infos: Map<String, LauncherActivityInfo>, val shortcuts: Map<String, ShortcutInfo>)

    private fun query(): Snapshot {
        val result = ArrayList<AppRef>(128)
        val map = HashMap<String, LauncherActivityInfo>(128)
        val pins = HashMap<String, ShortcutInfo>()
        // Pinned shortcuts (web apps from a browser) are only handed to the default home app.
        val canShortcuts = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)
        for (user in launcherApps.profiles) {
            val serial = userManager.getSerialNumberForUser(user)
            for (info in launcherApps.getActivityList(null, user)) {
                if (info.componentName.packageName == context.packageName) continue
                val ref = AppRef(
                    pkg = info.componentName.packageName,
                    cls = info.componentName.className,
                    user = serial,
                    label = info.label?.toString().orEmpty().ifBlank { info.componentName.packageName },
                )
                result += ref
                map[ref.key] = info
            }
            if (canShortcuts) {
                val query = LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                val found = runCatching { launcherApps.getShortcuts(query, user) }.getOrNull().orEmpty()
                for (si in found) {
                    if (!si.isEnabled || !si.isPinned || si.`package` == context.packageName) continue
                    val ref = AppRef.shortcut(
                        pkg = si.`package`, id = si.id, user = serial,
                        label = (si.shortLabel ?: si.longLabel)?.toString().orEmpty().ifBlank { si.id },
                    )
                    result += ref
                    pins[ref.key] = si
                }
            }
        }
        result.sortBy { it.label.lowercase() }
        return Snapshot(result, map, pins)
    }

    fun isInstalled(ref: AppRef): Boolean = !_loaded.value || infos.containsKey(ref.key) || shortcuts.containsKey(ref.key)

    private fun userOf(serial: Long): UserHandle? = userManager.getUserForSerialNumber(serial)

    fun launch(ref: AppRef): Boolean {
        val user = userOf(ref.user) ?: return false
        // The accessibility guard must not close what the user just chose to open (a web app runs inside its browser, for one).
        app.steadfast.launcher.guard.GuardAccess.noteLaunch()
        return try {
            if (ref.isShortcut) launcherApps.startShortcut(ref.pkg, ref.shortcutId, null, null, user)
            else launcherApps.startMainActivity(ComponentName(ref.pkg, ref.cls), user, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppInfo(ref: AppRef) {
        val user = userOf(ref.user) ?: return
        if (ref.isShortcut) {
            // A shortcut has no screen of its own: show the app that owns it (the browser).
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ref.pkg}"))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        runCatching { launcherApps.startAppDetailsActivity(ComponentName(ref.pkg, ref.cls), user, null, null) }
    }

    /** Takes a pinned shortcut away from this launcher (the owning app keeps its own copy, if any). Returns false if it failed. */
    fun unpin(ref: AppRef): Boolean {
        if (!ref.isShortcut) return false
        val user = userOf(ref.user) ?: return false
        val keep = shortcuts.values.filter { it.`package` == ref.pkg && it.userHandle == user && it.id != ref.shortcutId }.map { it.id }
        val ok = runCatching { launcherApps.pinShortcuts(ref.pkg, keep, user) }.isSuccess
        scheduleRefresh(immediate = true)
        return ok
    }

    /** Name of the app that owns a shortcut (for example the browser), shown as a hint in lists. */
    fun sourceLabel(ref: AppRef): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(ref.pkg, 0)).toString()
    }.getOrNull()

    @Volatile private var pack: IconPack? = null
    private var requestedPack: String? = null

    /** Applies an icon pack (or none). Cheap to call repeatedly with the same package, even if that pack failed to load. */
    @Synchronized
    fun setIconPack(pkg: String?) {
        if (pkg == requestedPack) return
        requestedPack = pkg
        pack = pkg?.let { IconPacks.load(context, it) }
        icons.evictAll()
    }

    /** Synchronous, cached icon load. Call from a background dispatcher. */
    fun icon(ref: AppRef, sizePx: Int): ImageBitmap? {
        icons.get(ref.key)?.let { return it }
        if (ref.isShortcut) {
            val si = shortcuts[ref.key] ?: return null
            val dpi = context.resources.displayMetrics.densityDpi
            val bmp = runCatching { launcherApps.getShortcutIconDrawable(si, dpi)?.toBitmap(sizePx, sizePx)?.asImageBitmap() }.getOrNull() ?: return null
            icons.put(ref.key, bmp)
            return bmp
        }
        val info = infos[ref.key] ?: return null
        val themed = pack?.drawableFor(info.componentName)
        val bmp = runCatching { (themed ?: info.getIcon(0)).toBitmap(sizePx, sizePx).asImageBitmap() }.getOrNull() ?: return null
        icons.put(ref.key, bmp)
        return bmp
    }
}
