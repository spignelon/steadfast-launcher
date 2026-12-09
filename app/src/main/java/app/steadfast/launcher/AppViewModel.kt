package app.steadfast.launcher

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings as SysSettings
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.steadfast.launcher.data.LimitLockPolicy
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Route { SETTINGS, PICKER, LIMIT, APPEARANCE, ABOUT, ONBOARDING }

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = application as SteadfastApp
    private val repo = container.apps

    /** null until the first read from disk completes (a few ms). */
    val settings: StateFlow<Settings?> =
        container.settings.data.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val installed: StateFlow<List<AppRef>> = repo.apps
    val installedLoaded: StateFlow<Boolean> = repo.loaded

    private val _homePressed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val homePressed: SharedFlow<Unit> = _homePressed

    /** Overlay pages stacked above the home screen. Empty = just home. */
    val stack = mutableStateListOf<Route>()

    fun push(route: Route) { if (stack.lastOrNull() != route) stack.add(route) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun popToHome() = stack.clear()

    fun onHomePressed() {
        if (stack.firstOrNull() != Route.ONBOARDING) popToHome()
        _homePressed.tryEmit(Unit)
    }

    fun update(transform: (Settings) -> Settings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun updateProfile(transform: (Profile) -> Profile) = update { s ->
        s.copy(profiles = s.profiles.map { if (it.id == s.activeProfile) transform(it) else it })
    }

    fun launch(ref: AppRef): Boolean = repo.launch(ref)
    fun openAppInfo(ref: AppRef) = repo.openAppInfo(ref)
    fun icon(ref: AppRef, sizePx: Int) = repo.icon(ref, sizePx)
    fun refreshApps() = repo.scheduleRefresh(immediate = true)

    fun now(): Stamp {
        val boot = SysSettings.Global.getInt(getApplication<Application>().contentResolver, SysSettings.Global.BOOT_COUNT, -1)
        return Stamp(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
    }

    // ---- home apps & limit ----

    fun toggleHomeApp(ref: AppRef) = updateProfile { p ->
        val has = p.apps.any { it.key == ref.key }
        when {
            has -> p.copy(apps = p.apps.filterNot { it.key == ref.key })
            p.apps.size >= p.limit -> p
            else -> p.copy(apps = p.apps + ref)
        }
    }

    fun moveHomeApp(index: Int, delta: Int) = updateProfile { p ->
        val to = index + delta
        if (index !in p.apps.indices || to !in p.apps.indices) p
        else p.copy(apps = p.apps.toMutableList().also { val a = it.removeAt(index); it.add(to, a) })
    }

    /** Lowering the limit is always allowed; raising needs the lock to have expired (or emergency unlock). */
    fun setLimit(newLimit: Int): Boolean {
        val s = settings.value ?: return false
        val p = s.profile
        if (newLimit == p.limit || newLimit < p.apps.size) return false
        val now = now()
        if (newLimit > p.limit && !LimitLockPolicy.canRaiseNow(p.lock, now)) return false
        updateProfile { it.copy(limit = newLimit, lock = LimitLock(changed = now)) }
        return true
    }

    fun startEmergencyUnlock() = updateProfile { p ->
        p.copy(lock = (p.lock ?: LimitLock(changed = now())).copy(emergency = now()))
    }

    fun cancelEmergencyUnlock() = updateProfile { p -> p.copy(lock = p.lock?.copy(emergency = null)) }

    fun finishOnboarding(limit: Int, apps: List<AppRef>) = update { s ->
        s.copy(
            onboarded = true,
            profiles = s.profiles.map {
                if (it.id == s.activeProfile) it.copy(limit = limit, apps = apps, lock = LimitLock(changed = now())) else it
            },
        )
    }

    fun toggleFocus() = update { it.copy(focusMode = !it.focusMode) }

    fun setDistracting(ref: AppRef, value: Boolean) = updateProfile { p ->
        p.copy(distractingKeys = if (value) p.distractingKeys + ref.key else p.distractingKeys - ref.key)
    }

    fun launchHomeIntent(intent: Intent) {
        runCatching { getApplication<Application>().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
