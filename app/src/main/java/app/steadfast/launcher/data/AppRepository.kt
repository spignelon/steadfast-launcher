package app.steadfast.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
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
    private val icons = LruCache<String, ImageBitmap>(160)
    private var refreshJob: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = scheduleRefresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = scheduleRefresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = scheduleRefresh()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = scheduleRefresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = scheduleRefresh()
    }

    fun start() {
        launcherApps.registerCallback(callback)
        scheduleRefresh(immediate = true)
    }

    fun scheduleRefresh(immediate: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            if (!immediate) delay(250) // debounce bursts of package events
            val (list, map) = withContext(Dispatchers.IO) { query() }
            infos = map
            icons.evictAll()
            _apps.value = list
            _loaded.value = true
        }
    }

    private fun query(): Pair<List<AppRef>, Map<String, LauncherActivityInfo>> {
        val result = ArrayList<AppRef>(128)
        val map = HashMap<String, LauncherActivityInfo>(128)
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
        }
        result.sortBy { it.label.lowercase() }
        return result to map
    }

    fun isInstalled(ref: AppRef): Boolean = !_loaded.value || infos.containsKey(ref.key)

    private fun userOf(serial: Long): UserHandle? = userManager.getUserForSerialNumber(serial)

    fun launch(ref: AppRef): Boolean {
        val user = userOf(ref.user) ?: return false
        return try {
            launcherApps.startMainActivity(ComponentName(ref.pkg, ref.cls), user, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppInfo(ref: AppRef) {
        val user = userOf(ref.user) ?: return
        runCatching { launcherApps.startAppDetailsActivity(ComponentName(ref.pkg, ref.cls), user, null, null) }
    }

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
        val info = infos[ref.key] ?: return null
        val themed = pack?.drawableFor(info.componentName)
        val bmp = runCatching { (themed ?: info.getIcon(0)).toBitmap(sizePx, sizePx).asImageBitmap() }.getOrNull() ?: return null
        icons.put(ref.key, bmp)
        return bmp
    }
}
