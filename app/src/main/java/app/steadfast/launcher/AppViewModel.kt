package app.steadfast.launcher

import androidx.compose.ui.graphics.ImageBitmap
import app.steadfast.launcher.data.IconPacks
import app.steadfast.launcher.data.IconPackInfo
import app.steadfast.launcher.gestures.SystemActions
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.ui.theme.Fonts
import app.steadfast.launcher.data.ThemePacks
import app.steadfast.launcher.data.themes.ThemeException
import app.steadfast.launcher.data.themes.ThemePicture
import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.data.themes.ThemeStore
import app.steadfast.launcher.ui.theme.BackgroundImages
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.AppFont
import android.app.Application
import app.steadfast.launcher.data.Backup
import app.steadfast.launcher.data.CoolingOffPolicy
import app.steadfast.launcher.data.SettingsMigration
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.data.BackupCodec
import app.steadfast.launcher.data.BackupResult
import android.content.Intent
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.data.BedtimePolicy
import app.steadfast.launcher.data.MorningPolicy
import app.steadfast.launcher.model.MorningSettings
import app.steadfast.launcher.data.HomeRulePolicy
import app.steadfast.launcher.model.GuardRule
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.data.SafeWebPolicy
import app.steadfast.launcher.model.SafeWebChange
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import app.steadfast.launcher.model.AppPrefs
import app.steadfast.launcher.model.GeoPlace
import app.steadfast.launcher.model.WeatherSettings
import app.steadfast.launcher.model.WeatherSnapshot
import app.steadfast.launcher.model.WeatherSource
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.CardType
import app.steadfast.launcher.model.LayoutMode
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.model.Task
import app.steadfast.launcher.model.TimerState
import java.util.UUID
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.steadfast.launcher.data.BackupArchive
import app.steadfast.launcher.data.RestoredFiles
import app.steadfast.launcher.data.themes.FontCheck
import app.steadfast.launcher.guard.DayWindow
import app.steadfast.launcher.safeweb.SafeWebController

enum class Route { SETTINGS, PICKER, APPEARANCE, CARDS, ABOUT, NOTES_LIST, NOTE_EDIT, ONBOARDING, PROFILES, PROFILE_EDIT, PAUSE, FOCUS, WEATHER, CHOOSE_APP, GESTURES, BACKUP, ARRANGE, GUARD, TIMER, BEDTIME, MORNING, ADD_WAIT, SAFE_WEB, LIMITS, SETUP_CHECK }

enum class ChooserTarget { CLOCK, CALENDAR, WEATHER, SWIPE_UP, SWIPE_DOWN, SWIPE_LEFT, SWIPE_RIGHT, DOUBLE_TAP }

fun ChooserTarget.slot(): Slot = when (this) {
    ChooserTarget.CLOCK -> Slot.CLOCK
    ChooserTarget.CALENDAR -> Slot.CALENDAR
    ChooserTarget.WEATHER -> Slot.WEATHER
    ChooserTarget.SWIPE_UP -> Slot.SWIPE_UP
    ChooserTarget.SWIPE_DOWN -> Slot.SWIPE_DOWN
    ChooserTarget.SWIPE_LEFT -> Slot.SWIPE_LEFT
    ChooserTarget.SWIPE_RIGHT -> Slot.SWIPE_RIGHT
    ChooserTarget.DOUBLE_TAP -> Slot.DOUBLE_TAP
}

private const val MAX_PROFILES = 6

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

    /** True while the bedtime lock is on: no page of Steadfast opens then, only the short list of allowed apps. */
    fun bedtimeNow(): Boolean = settings.value?.let { BedtimePolicy.isActive(it.bedtime, java.time.LocalDateTime.now()) } == true

    /** True while the morning lock is on: then only the note pages open (and Safe web, to fix it when it is down). */
    fun morningNow(): Boolean = settings.value?.let { MorningPolicy.isActive(it.morning, java.time.LocalDateTime.now()) } == true

    private fun mayOpen(route: Route): Boolean = when {
        route == Route.ONBOARDING -> true
        !bedtimeNow() && !morningNow() -> true
        route == Route.NOTES_LIST || route == Route.NOTE_EDIT -> true
        else -> route == Route.SAFE_WEB && getApplication<SteadfastApp>().safeWebMonitor.down.value
    }

    fun push(route: Route) { if (mayOpen(route) && stack.lastOrNull() != route) stack.add(route) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun popToHome() = stack.clear()

    fun onHomePressed() {
        pendingPause = null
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

    // ---- mindful pause ----

    /** The app waiting behind the pause screen, if any. */
    var pendingPause by mutableStateOf<AppRef?>(null)
        private set

    /** Launches [ref], or shows the pause screen first when that app has a pause configured. Returns true if the tap was handled. */
    fun open(ref: AppRef): Boolean {
        val seconds = settings.value?.appPrefs?.get(ref.key)?.pauseSeconds ?: 0
        if (seconds > 0) { pendingPause = ref; return true }
        return launchOrExplain(ref)
    }

    /** Opens [ref]; when it can't be opened (removed, disabled, work profile paused) say so and refresh the list. */
    private fun launchOrExplain(ref: AppRef): Boolean {
        if (launch(ref)) return true
        toast("Couldn't open ${settings.value?.appPrefs?.get(ref.key)?.label ?: ref.label}. It may have been removed.")
        return false
    }

    fun confirmPause() {
        val ref = pendingPause ?: return
        pendingPause = null
        if (!launchOrExplain(ref)) refreshApps()
    }

    fun cancelPause() { pendingPause = null }

    private fun updatePrefs(ref: AppRef, f: (AppPrefs) -> AppPrefs) = update { s ->
        val next = f(s.appPrefs[ref.key] ?: AppPrefs())
        // Drop empty entries so the settings file doesn't fill up with defaults.
        s.copy(appPrefs = if (next == AppPrefs()) s.appPrefs - ref.key else s.appPrefs + (ref.key to next))
    }

    fun setPause(ref: AppRef, seconds: Int) = updatePrefs(ref) { it.copy(pauseSeconds = seconds) }
    fun renameApp(ref: AppRef, label: String) = updatePrefs(ref) { it.copy(label = label.trim().ifEmpty { null }) }

    // ---- picture background and custom font ----

    var assetMessage by mutableStateOf<String?>(null)

    fun importBackground(uri: android.net.Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { BackgroundImages.save(app, uri) }
            if (ok) {
                assetMessage = null
                update { it.copy(theme = it.theme.copy(background = Background.IMAGE, hasImage = true, assetRev = it.theme.assetRev + 1)) }
            } else assetMessage = "That picture couldn't be used. Try a different one."
        }
    }

    fun clearBackgroundImage() {
        BackgroundImages.delete(getApplication())
        update { it.copy(theme = it.theme.copy(hasImage = false, background = if (it.theme.background == Background.IMAGE) Background.GRADIENT else it.theme.background, assetRev = it.theme.assetRev + 1)) }
    }

    fun importFont(uri: android.net.Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val target = Fonts.customFile(app)
                val tmp = java.io.File(app.cacheDir, "font-import.tmp")
                try {
                    app.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { out -> input.copyTo(out, 8 * 1024) } }
                    if (!Fonts.isUsable(tmp)) return@withContext null
                    tmp.copyTo(target, overwrite = true)
                    app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }?.substringBeforeLast('.') ?: "Custom font"
                } catch (_: Exception) { null } finally { tmp.delete() }
            }
            if (name != null) {
                assetMessage = null
                update { it.copy(theme = it.theme.copy(font = AppFont.CUSTOM, customFontName = name, assetRev = it.theme.assetRev + 1)) }
            } else assetMessage = "That file isn't a font Android can read. Use a .ttf or .otf file."
        }
    }

    // ---- imported themes ----

    var themeMessage by mutableStateOf<String?>(null)
    var themeBusy by mutableStateOf(false)
        private set
    /** Bumped whenever the installed themes change, so lists refresh. */
    var themeRev by mutableIntStateOf(0)
        private set

    /** Reads and installs the theme .zip at [uri]. [onDone] gets the theme on success (on the main thread). */
    fun importTheme(uri: android.net.Uri, onDone: (ThemeSpec) -> Unit) {
        val ctx = getApplication<Application>()
        themeMessage = null
        themeBusy = true
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try { Result.success(ThemeStore.import(ctx, uri)) }
                catch (e: ThemeException) { Result.failure(e) }
                catch (e: Exception) { Result.failure(ThemeException("That theme couldn't be imported.")) }
            }
            themeBusy = false
            result.onSuccess { spec ->
                themeRev++
                update { it.copy(theme = it.theme.copy(assetRev = it.theme.assetRev + 1)) }
                onDone(spec)
            }.onFailure { themeMessage = it.message }
        }
    }

    fun removeTheme(id: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ThemeStore.remove(ctx, id) }
            themeRev++
            update { s ->
                val next = if (s.theme.customTheme == id) ThemePacks.themeRemoved(s) else s
                next.copy(theme = next.theme.copy(assetRev = next.theme.assetRev + 1))
            }
        }
    }

    fun setThemePicture(id: String, slot: ThemePicture, uri: android.net.Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ThemeStore.setUserPicture(ctx, id, slot, uri) }
            if (ok) { themeMessage = null; update { it.copy(theme = it.theme.copy(assetRev = it.theme.assetRev + 1)) } }
            else themeMessage = "That picture couldn't be used. Try a different one."
        }
    }

    fun resetThemePictures(id: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ThemeStore.clearUserPictures(ctx, id) }
            update { it.copy(theme = it.theme.copy(assetRev = it.theme.assetRev + 1)) }
        }
    }

    // ---- weather ----

    val weather: StateFlow<WeatherSnapshot> = container.weatherStore.data
        .stateIn(viewModelScope, SharingStarted.Eagerly, WeatherSnapshot())
    var weatherBusy by mutableStateOf(false)
        private set
    var weatherError by mutableStateOf<String?>(null)
    private var lastWeatherAttempt = 0L

    private fun coarse(v: Double) = Math.round(v * 100) / 100.0 // ~1 km: plenty for weather, and kinder to privacy

    /** Refreshes when the reading is older than 30 minutes or the place changed. [force] skips those checks. */
    fun refreshWeather(force: Boolean = false) {
        refreshWeather(settings.value?.weather ?: return, force)
    }

    /** Takes the settings explicitly so a change can refresh before its own save has propagated. */
    private fun refreshWeather(w: WeatherSettings, force: Boolean) {
        if (!w.enabled || !w.hasPlace || weatherBusy) return
        val now = System.currentTimeMillis()
        val snap = weather.value
        if (!force) {
            val stale = snap.fetchedAt == 0L || now - snap.fetchedAt > 30 * 60_000L || snap.lat != w.lat || snap.lon != w.lon
            if (!stale || now - lastWeatherAttempt < 5 * 60_000L) return
        }
        lastWeatherAttempt = now
        weatherBusy = true
        viewModelScope.launch {
            try {
                var lat = w.lat
                var lon = w.lon
                if (w.source == WeatherSource.GPS) {
                    container.location.current()?.let {
                        lat = coarse(it.latitude); lon = coarse(it.longitude)
                        if (lat != w.lat || lon != w.lon) update { s -> s.copy(weather = s.weather.copy(lat = lat, lon = lon)) }
                    }
                }
                val fresh = container.weather.fetch(lat, lon, w.place, System.currentTimeMillis())
                container.weatherStore.update { fresh }
                weatherError = null
            } catch (_: Exception) {
                weatherError = "Couldn't reach the weather service. Check your connection."
            } finally {
                weatherBusy = false
            }
        }
    }

    fun updateWeather(f: (WeatherSettings) -> WeatherSettings) = update { it.copy(weather = f(it.weather)) }

    suspend fun searchPlaces(query: String): List<GeoPlace>? =
        try { container.weather.search(query) } catch (_: Exception) { null }

    fun choosePlace(p: GeoPlace) {
        val next = (settings.value?.weather ?: WeatherSettings()).copy(enabled = true, source = WeatherSource.CITY, hasPlace = true, place = p.name, lat = p.lat, lon = p.lon)
        updateWeather { next }
        weatherError = null
        refreshWeather(next, force = true)
    }

    fun hasLocationPermission() = container.location.hasPermission()

    /** Call once ACCESS_COARSE_LOCATION is granted. */
    fun useMyLocation() {
        viewModelScope.launch {
            weatherBusy = true
            val loc = container.location.current()
            weatherBusy = false
            if (loc == null) { weatherError = "Couldn't get your location. Is location turned on?"; return@launch }
            val next = (settings.value?.weather ?: WeatherSettings()).copy(enabled = true, source = WeatherSource.GPS, hasPlace = true, place = "My location", lat = coarse(loc.latitude), lon = coarse(loc.longitude))
            updateWeather { next }
            weatherError = null
            refreshWeather(next, force = true)
        }
    }

    // ---- clock & calendar app choosers ----

    var chooserTarget by mutableStateOf(ChooserTarget.CLOCK)
        private set

    fun chooseApp(target: ChooserTarget) { chooserTarget = target; push(Route.CHOOSE_APP) }

    /** The app currently assigned to [target], or null for "system default" / not an app. */
    fun currentApp(s: Settings, target: ChooserTarget): AppRef? = when (target) {
        ChooserTarget.CLOCK -> s.clockApp
        ChooserTarget.CALENDAR -> s.calendarApp
        ChooserTarget.WEATHER -> s.weatherApp
        ChooserTarget.SWIPE_UP -> s.gestures.swipeUp.app
        ChooserTarget.SWIPE_DOWN -> s.gestures.swipeDown.app
        ChooserTarget.SWIPE_LEFT -> s.gestures.swipeLeft.app
        ChooserTarget.SWIPE_RIGHT -> s.gestures.swipeRight.app
        ChooserTarget.DOUBLE_TAP -> s.gestures.doubleTap.app
    }

    /**
     * Choosing the system default (null) takes effect at once because it only removes access. Choosing an app queues a
     * request that can be added (or declined) once the wait is over, 2 days or more (see CoolingOffPolicy).
     */
    fun setChosenApp(target: ChooserTarget, ref: AppRef?) {
        if (ref == null) {
            update { s ->
                when (target) {
                    ChooserTarget.CLOCK -> s.copy(clockApp = null)
                    ChooserTarget.CALENDAR -> s.copy(calendarApp = null)
                    ChooserTarget.WEATHER -> s.copy(weatherApp = null)
                    else -> s
                }.copy(pending = s.pending.filterNot { it.slot == target.slot() })
            }
            return
        }
        val cur = settings.value ?: return
        if (currentApp(cur, target)?.key == ref.key) return
        val stamp = now(); val id = UUID.randomUUID().toString()
        update { s -> s.copy(pending = CoolingOffPolicy.request(s.pending, target.slot(), ref, null, stamp, id, s.addWaitHours)) }
        toast("Requested. You can add it in ${CoolingOffPolicy.waitLabel(cur.addWaitHours)}.")
    }

    /** Sets a built-in gesture action. App actions go through [setChosenApp] and the delay instead. */
    fun setGesture(target: ChooserTarget, action: GestureAction) = update { s ->
        if (action.type == GestureType.APP) return@update s
        val gs = s.gestures
        s.copy(
            pending = s.pending.filterNot { it.slot == target.slot() },
            gestures = when (target) {
                ChooserTarget.SWIPE_UP -> gs.copy(swipeUp = action)
                ChooserTarget.SWIPE_DOWN -> gs.copy(swipeDown = action)
                ChooserTarget.SWIPE_LEFT -> gs.copy(swipeLeft = action)
                ChooserTarget.SWIPE_RIGHT -> gs.copy(swipeRight = action)
                ChooserTarget.DOUBLE_TAP -> gs.copy(doubleTap = action)
                else -> gs
            },
        )
    }

    /** Runs the parts of a gesture that don't need screen state. Returns false for ones the caller must handle (search). */
    fun runSystemGesture(action: GestureAction): Boolean {
        val app = getApplication<Application>()
        when (action.type) {
            GestureType.NOTIFICATIONS -> if (!SystemActions.expandNotifications(app)) toast("Couldn't open notifications on this device")
            GestureType.LOCK -> if (!SystemActions.lock(app)) toast("Allow locking in Settings > Gestures first")
            GestureType.SETTINGS -> push(Route.SETTINGS)
            GestureType.APP -> action.app?.let { open(it) }
            GestureType.CAMERA -> launchOrToast(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "No camera app found")
            else -> return false
        }
        return true
    }

    /** The phone's own camera, from a swipe on a lock screen. */
    fun openCamera() {
        val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        app.steadfast.launcher.guard.Cameras.packages(getApplication()).firstOrNull()?.let(intent::setPackage)
        launchOrToast(intent, "No camera app found")
    }

    /** Starts a system intent, telling the user when nothing can handle it. */
    fun launchOrToast(intent: Intent, failure: String) {
        app.steadfast.launcher.guard.GuardAccess.noteLaunch()
        val ok = runCatching { getApplication<Application>().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!ok) toast(failure)
    }

    fun toast(text: String) {
        android.widget.Toast.makeText(getApplication(), text, android.widget.Toast.LENGTH_SHORT).show()
    }

    // ---- profiles ----

    var editingProfileId by mutableStateOf<String?>(null)

    fun switchProfile(id: String) = update { s -> if (s.profiles.any { it.id == id }) s.copy(activeProfile = id) else s }

    fun addProfile(name: String): String? {
        val n = name.trim().take(24)
        val s = settings.value ?: return null
        if (n.isEmpty() || s.profiles.size >= MAX_PROFILES) return null
        val id = UUID.randomUUID().toString()
        update { it.copy(profiles = it.profiles + Profile(id = id, name = n)) }
        return id
    }

    fun editProfile(id: String, f: (Profile) -> Profile) = update { s ->
        s.copy(profiles = s.profiles.map { if (it.id == id) f(it).let { p -> p.copy(name = p.name.take(24)) } else it })
    }

    fun deleteProfile(id: String) = update { s ->
        if (s.profiles.size <= 1) s else {
            val left = s.profiles.filterNot { it.id == id }
            s.copy(
                profiles = left,
                pending = s.pending.filterNot { it.slot == Slot.HOME && it.profileId == id },
                activeProfile = if (s.activeProfile == id) (left.firstOrNull { it.schedule == null } ?: left.first()).id else s.activeProfile,
                scheduleApplied = if (s.scheduleApplied == id) null else s.scheduleApplied,
            )
        }
    }

    /** Applies profile schedules. Cheap, so it runs on resume and once a minute. */
    fun tickSchedule() {
        val t = java.time.LocalDateTime.now()
        update { ProfileSchedules.apply(it, t.dayOfWeek.value - 1, t.hour * 60 + t.minute) }
    }
    fun openAppInfo(ref: AppRef) = repo.openAppInfo(ref)

    /** Removes a pinned shortcut from this launcher and from everywhere it was used (home, waiting requests, pause, rename). */
    fun deleteShortcut(ref: AppRef) {
        if (!ref.isShortcut) return
        if (!repo.unpin(ref)) { toast("Couldn't remove it. Steadfast has to be your home app."); return }
        update { s ->
            s.copy(
                profiles = s.profiles.map { p -> p.copy(apps = p.apps.filterNot { it.key == ref.key }, distractingKeys = p.distractingKeys - ref.key) },
                pending = s.pending.filterNot { it.app.key == ref.key },
                appPrefs = s.appPrefs - ref.key,
            )
        }
    }
    fun icon(ref: AppRef, sizePx: Int): ImageBitmap? {
        repo.setIconPack(settings.value?.home?.iconPack) // no-op unless the choice changed (or this is the first icon after launch)
        return repo.icon(ref, sizePx)
    }

    // ---- icon packs ----

    val iconPacks = mutableStateListOf<IconPackInfo>()

    fun refreshIconPacks() {
        viewModelScope.launch {
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { IconPacks.installed(getApplication()) }
            iconPacks.clear(); iconPacks.addAll(found)
        }
    }

    /** Loads the pack first, then saves the choice, so the first icons drawn already use it. */
    fun chooseIconPack(pkg: String?) {
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.setIconPack(pkg) }
            update { it.copy(home = it.home.copy(iconPack = pkg, showIcons = it.home.showIcons || pkg != null)) }
        }
    }
    fun refreshApps() = repo.scheduleRefresh(immediate = true)

    fun now(): Stamp = app.steadfast.launcher.data.Clocks.stamp(getApplication())

    // ---- home apps ----

    /** The group the Apps page is editing, or null for the one showing on the home screen. */
    var editingGroup by mutableStateOf<String?>(null)

    /** Opens the Apps page ([route]) on [groupId], without switching the group on the home screen. */
    fun openApps(route: Route, groupId: String? = null) { editingGroup = groupId; push(route) }

    private fun updateGroup(id: String?, transform: (Profile) -> Profile) = update { s ->
        val target = id ?: s.activeProfile
        s.copy(profiles = s.profiles.map { if (it.id == target) transform(it) else it })
    }

    /** Taking an app out of a group is immediate. */
    fun removeHomeApp(ref: AppRef, groupId: String? = null) = updateGroup(groupId) { p -> p.copy(apps = p.apps.filterNot { it.key == ref.key }) }

    /**
     * Asks for an app to be added to a group (the one showing, unless [groupId] is given). When the wait is over the person
     * adds it or declines it.
     */
    fun requestHomeApp(ref: AppRef, groupId: String? = null): Boolean {
        val s = settings.value ?: return false
        val p = s.profiles.firstOrNull { it.id == groupId } ?: s.profile
        if (p.apps.any { it.key == ref.key } || s.pending.any { it.slot == Slot.HOME && it.profileId == p.id && it.app.key == ref.key }) return false
        val stamp = now(); val id = UUID.randomUUID().toString()
        update { cur -> cur.copy(pending = CoolingOffPolicy.request(cur.pending, Slot.HOME, ref, p.id, stamp, id, cur.addWaitHours)) }
        toast("Requested. You can add it in ${CoolingOffPolicy.waitLabel(s.addWaitHours)}.")
        return true
    }

    /** Makes the wait before new apps can be added longer (whole days). Never shorter. Requests already waiting keep the wait they were made with. */
    fun raiseAddWait(hours: Int) = update { s -> if (CoolingOffPolicy.canSetWait(s.addWaitHours, hours)) s.copy(addWaitHours = hours) else s }
    fun cancelPending(id: String) { viewModelScope.launch(Dispatchers.IO) { container.requests.decline(id) } }

    /** The person accepted a request whose wait is over. */
    fun acceptPending(id: String) {
        viewModelScope.launch {
            when (withContext(Dispatchers.IO) { container.requests.accept(id) }) {
                CoolingOffPolicy.Outcome.ADDED -> toast("Added")
                CoolingOffPolicy.Outcome.NOT_READY -> toast("Not ready yet")
                CoolingOffPolicy.Outcome.GONE -> Unit
            }
        }
    }

    /** Tells the person about requests whose wait is over (nothing is added by itself). Runs with the schedule tick. */
    fun tickPending() { viewModelScope.launch(Dispatchers.IO) { container.requests.handleDue() } }

    init {
        viewModelScope.launch { container.settings.update(SettingsMigration::migrate) }
    }

    fun moveHomeApp(index: Int, delta: Int, groupId: String? = null) = updateGroup(groupId) { p ->
        val to = index + delta
        if (index !in p.apps.indices || to !in p.apps.indices) p
        else p.copy(apps = p.apps.toMutableList().also { val a = it.removeAt(index); it.add(to, a) })
    }

    // ---- app guard and floating timer ----

    /** How long each app has been used today (kept by the accessibility service). */
    val usage: StateFlow<app.steadfast.launcher.guard.UsageDay> =
        container.usage.data.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), app.steadfast.launcher.guard.UsageDay())

    fun updateGuard(f: (app.steadfast.launcher.model.GuardSettings) -> app.steadfast.launcher.model.GuardSettings) =
        update { HomeRulePolicy.rearm(it, it.copy(guard = f(it.guard))) }

    /** Switching on is instant. Switching off waits while something is being enforced (see HomeRulePolicy). */
    fun setGuardRule(rule: GuardRule, on: Boolean) {
        val cur = settings.value ?: return
        if (on) { update { HomeRulePolicy.rearm(it, it.copy(guard = HomeRulePolicy.turnOn(it.guard, rule))) }; return }
        val t = java.time.LocalDateTime.now()
        val enforced = app.steadfast.launcher.guard.GuardAccess.isEnabled(getApplication()) && HomeRulePolicy.hasRules(cur)
        if (enforced && BedtimePolicy.isFrozen(cur.bedtime, t)) { toast(BedtimePolicy.refusal(cur.bedtime, t)); return }
        if (enforced && MorningPolicy.isFrozen(cur.morning, t)) { toast(MorningPolicy.refusal(cur.morning, t)); return }
        val stamp = now()
        update { s -> s.copy(guard = HomeRulePolicy.turnOff(s.guard, rule, enforced, stamp)) }
    }

    fun cancelGuardOff(rule: GuardRule) = update { s -> s.copy(guard = HomeRulePolicy.cancel(s.guard, rule)) }

    /**
     * Changes the bedtime lock if the rules allow it right now (nothing while it is on, only stricter changes from an hour
     * before it starts). Returns false, with a short explanation, when it is refused.
     */
    fun updateBedtime(f: (BedtimeSettings) -> BedtimeSettings): Boolean {
        val cur = settings.value ?: return false
        val new = BedtimePolicy.clean(f(cur.bedtime))
        val t = java.time.LocalDateTime.now()
        if (!BedtimePolicy.canChange(cur.bedtime, new, t)) { toast(BedtimePolicy.refusal(cur.bedtime, t)); return false }
        if (MorningPolicy.overlaps(new, cur.morning)) { toast("That overlaps the morning lock. Change the morning lock first."); return false }
        update { s ->
            val n = BedtimePolicy.clean(f(s.bedtime))
            if (BedtimePolicy.canChange(s.bedtime, n, java.time.LocalDateTime.now()) && !MorningPolicy.overlaps(n, s.morning))
                HomeRulePolicy.rearm(s, s.copy(bedtime = n)) else s
        }
        return true
    }

    /**
     * Changes the morning lock if the rules allow it right now (nothing while it is on, only stricter changes from 12 hours
     * before it starts, and never overlapping bedtime). Returns false, with a short explanation, when it is refused.
     */
    fun updateMorning(f: (MorningSettings) -> MorningSettings): Boolean {
        val cur = settings.value ?: return false
        val new = MorningPolicy.clean(f(cur.morning))
        val t = java.time.LocalDateTime.now()
        if (!MorningPolicy.canChange(cur.morning, new, t)) { toast(MorningPolicy.refusal(cur.morning, t)); return false }
        if (MorningPolicy.overlaps(cur.bedtime, new)) { toast(MorningPolicy.overlapMessage(cur.bedtime)); return false }
        update { s ->
            val n = MorningPolicy.clean(f(s.morning))
            if (MorningPolicy.canChange(s.morning, n, java.time.LocalDateTime.now()) && !MorningPolicy.overlaps(s.bedtime, n))
                HomeRulePolicy.rearm(s, s.copy(morning = n)) else s
        }
        return true
    }

    // ---- Safe web ----

    /** Switches Safe web on once its method works (the filter is running, or Private DNS shows the right host). No-op when it is already on. */
    fun enableSafeWeb(level: SafeWebLevel, method: SafeWebMethod, strict: Boolean = false) =
        update { s -> s.copy(safeWeb = SafeWebPolicy.enable(s.safeWeb, level, method, strict)) }

    /** A stronger setting (family-friendly level, local filter) takes effect at once; a weaker one is refused here and must be requested. */
    fun tightenSafeWeb(f: (SafeWebSettings) -> SafeWebSettings): Boolean {
        val cur = settings.value?.safeWeb ?: return false
        if (!SafeWebPolicy.canChange(cur, f(cur))) return false
        update { s -> if (SafeWebPolicy.canChange(s.safeWeb, f(s.safeWeb))) s.copy(safeWeb = SafeWebPolicy.prune(f(s.safeWeb))) else s }
        return true
    }

    /** Starts the 7-day wait for a weaker setting. Asking again while it waits changes nothing. */
    fun requestSafeWeb(kind: SafeWebChange) {
        val t = now(); val id = UUID.randomUUID().toString()
        update { s -> s.copy(safeWeb = SafeWebPolicy.request(s.safeWeb, kind, t, id)) }
    }

    fun cancelSafeWeb(id: String) = update { s -> s.copy(safeWeb = SafeWebPolicy.cancel(s.safeWeb, id)) }

    /** Puts a request into effect once its wait is over. Returns false if it isn't ready. */
    fun confirmSafeWeb(id: String): Boolean {
        val t = now()
        val cur = settings.value?.safeWeb ?: return false
        val after = SafeWebPolicy.confirm(cur, id, t)
        if (after == cur) return false
        update { s -> s.copy(safeWeb = SafeWebPolicy.confirm(s.safeWeb, id, t)) }
        val ctx = getApplication<Application>()
        if (!after.enabled || after.method != SafeWebMethod.LOCAL_VPN) app.steadfast.launcher.safeweb.SafeWebController.stop(ctx)
        val keepFilter = after.enabled && after.method == SafeWebMethod.LOCAL_VPN
        if (!after.strict) {
            app.steadfast.launcher.safeweb.SafeWebStrict.release(ctx, keepVpn = keepFilter)
            // Giving up the device-owner role can take Android's always-on VPN with it: make sure the filter is back.
            if (keepFilter) viewModelScope.launch {
                delay(1500)
                if (!app.steadfast.launcher.safeweb.SafeWebState.running.value) app.steadfast.launcher.safeweb.SafeWebController.start(ctx)
            }
        }
        return true
    }

    // ---- daily limits ----

    /** A new or lower limit applies now; a higher one waits (see LimitPolicy). */
    fun setLimit(pkg: String, minutes: Int) {
        val t = now(); val id = UUID.randomUUID().toString()
        update { s -> HomeRulePolicy.rearm(s, s.copy(guard = app.steadfast.launcher.data.LimitPolicy.set(s.guard, pkg, minutes, t, id))) }
    }

    /** Asks for the limit to go away after the wait. */
    fun removeLimit(pkg: String) {
        val t = now(); val id = UUID.randomUUID().toString()
        update { s -> s.copy(guard = app.steadfast.launcher.data.LimitPolicy.remove(s.guard, pkg, t, id)) }
    }

    fun cancelLimitRequest(id: String) = update { s -> s.copy(guard = app.steadfast.launcher.data.LimitPolicy.cancel(s.guard, id)) }

    fun setLimitWait(hours: Int) = update { s -> s.copy(guard = app.steadfast.launcher.data.LimitPolicy.setWait(s.guard, hours)) }

    /** Puts requests whose wait is over into effect. Writes only when something was due. */
    fun tickLimits() {
        val all = settings.value ?: return
        if (all.guard.pendingOff.isNotEmpty() && HomeRulePolicy.effective(all, java.time.LocalDateTime.now()) { now() } !== all)
            update { HomeRulePolicy.effective(it, java.time.LocalDateTime.now()) { now() } }
        val cur = all.guard
        if (cur.pendingLimits.isEmpty()) return
        val t = now()
        if (app.steadfast.launcher.data.LimitPolicy.apply(cur, t) === cur) return
        update { s -> s.copy(guard = app.steadfast.launcher.data.LimitPolicy.apply(s.guard, t)) }
    }

    fun setTimerApp(pkg: String, on: Boolean) = updateGuard { it.copy(timerPkgs = if (on) it.timerPkgs + pkg else it.timerPkgs - pkg) }

    fun finishOnboarding(apps: List<AppRef>, guard: app.steadfast.launcher.model.GuardSettings? = null, bedtime: Boolean = false, addWaitHours: Int = CoolingOffPolicy.DEFAULT_WAIT_HOURS) = update { s ->
        s.copy(
            onboarded = true,
            addWaitHours = CoolingOffPolicy.cleanWaitHours(addWaitHours),
            bedtime = if (bedtime) s.bedtime.copy(enabled = true) else s.bedtime,
            guard = guard?.let { g -> if (g.timer && g.timerPkgs.isEmpty()) g.copy(timerPkgs = apps.filter { !it.isShortcut }.mapTo(HashSet()) { it.pkg }) else g } ?: s.guard,
            profiles = s.profiles.map {
                if (it.id == s.activeProfile) it.copy(apps = apps) else it
            },
        )
    }

    fun toggleFocus() = update { it.copy(focusMode = !it.focusMode) }

    fun setDistracting(ref: AppRef, value: Boolean) = updateProfile { p ->
        p.copy(distractingKeys = if (value) p.distractingKeys + ref.key else p.distractingKeys - ref.key)
    }

    fun launchHomeIntent(intent: Intent, failure: String = "Couldn't open that app") = launchOrToast(intent, failure)


    // ---- backup & restore ----

    var backupMessage by mutableStateOf<String?>(null)
    var pendingRestore by mutableStateOf<Backup?>(null)
        private set

    /** What the backup being looked at carries besides its data; null for an old JSON backup. */
    var restoreFiles by mutableStateOf<BackupArchive.Contents?>(null)
        private set

    /** True when the backup that was just restored had Safe web's Strict on: a file can't switch that back on. */
    var restoredHadStrict by mutableStateOf(false)
        private set

    var backupBusy by mutableStateOf(false)
        private set

    private fun restoreDir(app: Application) = java.io.File(app.cacheDir, "restore")

    fun exportBackup(uri: android.net.Uri) {
        val app = getApplication<Application>()
        if (backupBusy) return
        backupBusy = true
        backupMessage = "Saving\u2026"
        viewModelScope.launch {
            val settings = container.settings.data.first()
            val json = BackupCodec.encode(
                Backup(
                    exportedAt = System.currentTimeMillis(),
                    settings = settings,
                    tasks = container.tasks.data.first().tasks,
                    notes = container.notes.data.first().notes,
                    timer = container.timer.data.first(),
                    usage = container.usage.data.first(),
                ),
            )
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                        BackupArchive.write(
                            out, json,
                            image = BackgroundImages.file(app).takeIf { settings.theme.hasImage },
                            font = Fonts.customFile(app).takeIf { settings.theme.customFontName.isNotEmpty() },
                            themes = ThemeStore.folders(app),
                        )
                    }
                }.isSuccess
            }
            backupBusy = false
            backupMessage = if (ok) "Backup saved." else "Couldn't save the backup. Try a different location."
        }
    }

    fun readBackup(uri: android.net.Uri) {
        val app = getApplication<Application>()
        if (backupBusy) return
        backupBusy = true
        backupMessage = "Reading\u2026"
        viewModelScope.launch {
            var files: BackupArchive.Contents? = null
            var problem = "Couldn't read that file."
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                restoreDir(app).deleteRecursively()
                try {
                    app.contentResolver.openInputStream(uri)!!.buffered().use { input ->
                        input.mark(4)
                        val head = ByteArray(4)
                        var got = 0
                        while (got < 4) { val n = input.read(head, got, 4 - got); if (n < 0) break; got += n }
                        input.reset()
                        if (BackupArchive.isZip(head.copyOf(got))) {
                            BackupArchive.read(input, restoreDir(app)).also { files = it }.json
                        } else {
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                if (out.size() > BackupCodec.MAX_BYTES) return@use null
                            }
                            out.toString(Charsets.UTF_8.name())
                        }
                    }
                } catch (e: BackupArchive.Invalid) {
                    problem = e.message ?: problem
                    null
                } catch (_: Exception) {
                    null
                }
            }
            backupBusy = false
            if (text == null) { backupMessage = problem; discardRestore(); return@launch }
            when (val r = BackupCodec.decode(text)) {
                is BackupResult.Ok -> { backupMessage = null; restoreFiles = files; pendingRestore = r.backup }
                is BackupResult.Invalid -> { backupMessage = r.reason; discardRestore() }
            }
        }
    }

    fun cancelRestore() {
        pendingRestore = null
        discardRestore()
    }

    private fun discardRestore() {
        restoreFiles = null
        val app = getApplication<Application>()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { restoreDir(app).deleteRecursively() }
    }

    fun confirmRestore() {
        val backup = pendingRestore ?: return
        val files = restoreFiles
        val app = getApplication<Application>()
        pendingRestore = null
        backupBusy = true
        backupMessage = "Restoring\u2026"
        viewModelScope.launch {
            // Files first: settings must never name a theme, picture or font that isn't there yet.
            var badThemes = 0
            var restored = RestoredFiles()
            if (files != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                badThemes = files.themes.count { !ThemeStore.restore(app, it) }
                val image = files.image?.takeIf { ThemeStore.imageOk(it) }
                    ?.let { runCatching { it.copyTo(BackgroundImages.file(app), overwrite = true) }.isSuccess } == true
                val font = files.font?.takeIf { FontCheck.usable(it) }
                    ?.let { runCatching { it.copyTo(Fonts.customFile(app), overwrite = true) }.isSuccess } == true
                restored = RestoredFiles(image, font)
            }
            val stamp = now()
            var fresh = false
            val settings = container.settings.update { cur ->
                fresh = !cur.onboarded
                BackupCodec.merge(cur, backup.settings, stamp, freshInstall = fresh, restored = restored)
            }
            container.tasks.update { it.copy(tasks = BackupCodec.mergeTasks(it.tasks, backup.tasks)) }
            container.notes.update { it.copy(notes = BackupCodec.mergeNotes(it.notes, backup.notes)) }
            val todayStart = DayWindow.startOf(System.currentTimeMillis(), java.time.ZoneId.systemDefault(), settings.guard.dayStartMin)
            container.usage.update { BackupCodec.mergeUsage(it, backup.usage, todayStart) }
            val timer = backup.timer
            if (fresh && timer != null) {
                container.timer.update { timer }
                runCatching { container.timerScheduler.reschedule(timer) }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { container.timerScheduler.handleDue() } }
            }
            SafeWebController.ensure(app, settings.safeWeb)
            restoredHadStrict = backup.settings.safeWeb.strict && !settings.safeWeb.strict
            discardRestore()
            backupBusy = false
            backupMessage = if (badThemes == 0) "Backup restored." else
                "Backup restored, but $badThemes ${if (badThemes == 1) "theme" else "themes"} couldn't be read."
            push(Route.SETUP_CHECK)
        }
    }

    // ---- cards & layout ----

    val tasks: StateFlow<List<Task>> = container.tasks.data.map { it.tasks }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val notes: StateFlow<List<Note>> = container.notes.data.map { it.notes }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val timer: StateFlow<TimerState> = container.timer.data
        .stateIn(viewModelScope, SharingStarted.Eagerly, TimerState())

    fun setLayout(mode: LayoutMode) = update { it.copy(layout = mode) }

    fun setCard(type: CardType, f: (app.steadfast.launcher.model.CardPrefs) -> app.steadfast.launcher.model.CardPrefs) =
        update { s -> s.copy(cards = s.cards.map { if (it.type == type) f(it) else it }) }

    fun moveCard(index: Int, delta: Int) = update { s ->
        val to = index + delta
        if (index !in s.cards.indices || to !in s.cards.indices) s
        else s.copy(cards = s.cards.toMutableList().also { val c = it.removeAt(index); it.add(to, c) })
    }

    // ---- tasks ----

    private fun editTasks(f: (List<Task>) -> List<Task>) {
        viewModelScope.launch { container.tasks.update { it.copy(tasks = f(it.tasks)) } }
    }

    fun addTask(text: String, dueDay: Long?) {
        val t = text.trim()
        if (t.isEmpty()) return
        editTasks { it + Task(UUID.randomUUID().toString(), t, dueDay = dueDay, created = System.currentTimeMillis()) }
    }

    fun toggleTask(id: String) = editTasks { list -> list.map { if (it.id == id) it.copy(done = !it.done) else it } }
    fun editTask(id: String, text: String) {
        val t = text.trim()
        if (t.isEmpty()) deleteTask(id) else editTasks { list -> list.map { if (it.id == id) it.copy(text = t) else it } }
    }
    fun setTaskDue(id: String, dueDay: Long?) = editTasks { list -> list.map { if (it.id == id) it.copy(dueDay = dueDay) else it } }
    fun deleteTask(id: String) = editTasks { list -> list.filterNot { it.id == id } }
    fun restoreTask(task: Task, index: Int) = editTasks { list ->
        if (list.any { it.id == task.id }) list else list.toMutableList().also { it.add(index.coerceIn(0, it.size), task) }
    }
    fun clearDoneTasks() = editTasks { list -> list.filterNot { it.done } }

    // ---- notes ----

    var editingNoteId by mutableStateOf<String?>(null)

    fun openNote(id: String) { editingNoteId = id; push(Route.NOTE_EDIT) }

    /** The note just created, shown by the editor until the store has caught up (the write is asynchronous). */
    var draftNote by mutableStateOf<Note?>(null)

    fun newNote() {
        val note = Note(UUID.randomUUID().toString(), updated = System.currentTimeMillis())
        draftNote = note
        viewModelScope.launch { container.notes.update { it.copy(notes = it.notes + note) } }
        openNote(note.id)
    }

    fun saveNote(id: String, title: String, body: String) {
        viewModelScope.launch {
            container.notes.update { list ->
                // Opening a note (nothing typed) must not count as an edit, or it would jump to the top of the list.
                list.copy(notes = list.notes.map { if (it.id == id && (it.title != title || it.body != body)) it.copy(title = title, body = body, updated = System.currentTimeMillis()) else it })
            }
        }
    }

    fun togglePin(id: String) {
        viewModelScope.launch { container.notes.update { list -> list.copy(notes = list.notes.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }) } }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { container.notes.update { list -> list.copy(notes = list.notes.filterNot { it.id == id }) } }
    }

    // ---- timers ----

    /** Applies [f] to the timer state, persists it, and re-arms the system alarm. */
    fun timerEdit(f: (TimerState, Long) -> TimerState) {
        viewModelScope.launch {
            val next = container.timer.update { f(it, System.currentTimeMillis()) }
            container.timerScheduler.reschedule(next)
        }
    }

    fun canRingExactly(): Boolean = container.timerScheduler.canRingExactly()

    fun timerCheckDue() {
        viewModelScope.launch { container.timerScheduler.handleDue() }
    }
}
