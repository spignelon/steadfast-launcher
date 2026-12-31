package app.steadfast.launcher

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.steadfast.launcher.ui.components.blockTouchesBelow
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.ui.home.HomeScreen
import app.steadfast.launcher.ui.onboarding.Onboarding
import app.steadfast.launcher.ui.settings.AboutPage
import app.steadfast.launcher.ui.notes.NoteEditor
import app.steadfast.launcher.ui.notes.NotesListPage
import app.steadfast.launcher.ui.settings.AppearancePage
import app.steadfast.launcher.ui.settings.CardsPage
import app.steadfast.launcher.ui.settings.HomeAppsPage
import app.steadfast.launcher.ui.settings.SettingsHome
import app.steadfast.launcher.ui.settings.ProfilesPage
import app.steadfast.launcher.ui.settings.ProfileEditPage
import app.steadfast.launcher.ui.settings.PauseSettingsPage
import app.steadfast.launcher.ui.settings.FocusSettingsPage
import app.steadfast.launcher.ui.settings.WeatherPage
import app.steadfast.launcher.ui.settings.AppChooserPage
import app.steadfast.launcher.ui.settings.GesturesPage
import app.steadfast.launcher.ui.settings.BackupPage
import app.steadfast.launcher.ui.settings.RestoreSheet
import app.steadfast.launcher.ui.pause.MindfulPause
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SteadfastTheme
import app.steadfast.launcher.ui.theme.SteadfastBackground

private fun Route?.depth(): Int = when (this) {
    null -> 0
    Route.SETTINGS, Route.ONBOARDING -> 1
    else -> 2
}

@Composable
fun SteadfastRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()

    // The notification that says a wait is over needs the notification permission on Android 13+. Asked once, when the first request exists.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    var askedNotifications by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val anyWaiting = settings?.pending?.isNotEmpty() == true
    LaunchedEffect(anyWaiting) {
        if (anyWaiting && !askedNotifications && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) { askedNotifications = true; askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val s = settings?.let { raw ->
        // A theme that was removed (or never restored with a backup) must not leave "theme" choices behind.
        val name = raw.theme.customTheme
        if (name == null || app.steadfast.launcher.data.themes.ThemeStore.spec(context, name) != null) raw
        else app.steadfast.launcher.data.ThemePacks.withoutThemeParts(raw.copy(theme = raw.theme.copy(customTheme = null)))
    } ?: return Box(Modifier.fillMaxSize()) // wallpaper shows for the few ms of first read

    // Profile schedules: check when we come to the front and every 30 seconds while visible.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { vm.tickSchedule(); vm.tickPending(); vm.tickLimits(); vm.refreshWeather(); delay(30_000) } }
    }

    // Bedtime: looked at again at every minute change (the system's own minute tick, which is exact), when the time or time zone
    // changes, when we come back to the front, and at once when its settings change.
    var minuteTick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(java.time.LocalDateTime.now()) }
    androidx.compose.runtime.DisposableEffect(context) {
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) { minuteTick = java.time.LocalDateTime.now() }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, r,
            android.content.IntentFilter(android.content.Intent.ACTION_TIME_TICK).apply {
                addAction(android.content.Intent.ACTION_TIME_CHANGED); addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(r) }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { minuteTick = java.time.LocalDateTime.now() }
    val bedtime = androidx.compose.runtime.remember(s.bedtime, minuteTick) {
        s.onboarded && app.steadfast.launcher.data.BedtimePolicy.isActive(s.bedtime, java.time.LocalDateTime.now())
    }
    LaunchedEffect(bedtime) { if (bedtime) { vm.popToHome(); vm.cancelPause() } }
    // The morning lock replaces the home screen the same way, but the note pages and the mindful pause still work over it.
    val morning = androidx.compose.runtime.remember(s.morning, minuteTick) {
        s.onboarded && app.steadfast.launcher.data.MorningPolicy.isActive(s.morning, java.time.LocalDateTime.now())
    }
    LaunchedEffect(morning) { if (morning) { vm.popToHome(); vm.cancelPause() } }

    // Safe web switched on but not working: the home screen is replaced by one with the essentials and a Fix button.
    val safeWebDown by (context.applicationContext as app.steadfast.launcher.SteadfastApp).safeWebMonitor.down.collectAsStateWithLifecycle()
    LaunchedEffect(safeWebDown) { if (safeWebDown) vm.cancelPause() }
    // Brings the filter back whenever Steadfast comes to the front (after a reboot, or when something stopped it).
    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        app.steadfast.launcher.safeweb.SafeWebController.ensure(context, s.safeWeb)
    }

    SteadfastTheme(s.theme) {
        val p = LocalPalette.current
        val bgStyle = if (p.glass && s.theme.background != Background.IMAGE) Background.WALLPAPER else s.theme.background
        val view = LocalView.current
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            val lightIcons = p.dark || bgStyle == Background.WALLPAPER || bgStyle == Background.IMAGE
            controller.isAppearanceLightStatusBars = !lightIcons
            controller.isAppearanceLightNavigationBars = !lightIcons
        }

        Box(Modifier.fillMaxSize()) {
            SteadfastBackground(s.theme, p, bgStyle)
            val look = app.steadfast.launcher.ui.theme.LocalLook.current
            val logo = look.spec?.logo
            if (look.scene && logo != null && logo.placement == app.steadfast.launcher.data.themes.LogoPlace.WATERMARK && look.images["logo"] != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.BiasAlignment(0f, logo.y.coerceIn(0f, 1f) * 2f - 1f)) {
                    app.steadfast.launcher.ui.components.ThemeLogoImage(logo.size, logo.opacity)
                }
            }
            // Drifting particles belong to the home screen only: nothing runs while a page or the pause is open.
            if (look.scene && s.onboarded && !bedtime && !morning && vm.stack.isEmpty() && vm.pendingPause == null) app.steadfast.launcher.ui.components.ParticleLayer()
            if (!s.onboarded) {
                Onboarding(vm)
            } else {
                // Bedtime only ever has the note pages above it.
                val top = vm.stack.lastOrNull()?.takeIf { !bedtime || it == Route.NOTES_LIST || it == Route.NOTE_EDIT }
                val pause = vm.pendingPause.takeUnless { bedtime }
                // While a page or the pause screen covers home, screen readers must not reach the rows underneath either.
                val covered = top != null || pause != null
                Box(Modifier.fillMaxSize().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)) {
                    if (bedtime) app.steadfast.launcher.ui.home.BedtimeScreen(vm, s)
                    else if (safeWebDown) app.steadfast.launcher.ui.home.SafeWebDownScreen(vm, s, onFix = { vm.push(Route.SAFE_WEB) })
                    else if (morning) app.steadfast.launcher.ui.home.MorningScreen(vm, s, minuteTick)
                    else HomeScreen(vm, s)
                }
                AnimatedContent(
                    targetState = top,
                    transitionSpec = {
                        val forward = targetState.depth() > initialState.depth()
                        if (forward) (slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(260))) togetherWith fadeOut(tween(160))
                        else fadeIn(tween(200)) togetherWith (slideOutHorizontally(tween(280)) { it / 5 } + fadeOut(tween(220)))
                    },
                    label = "pages",
                ) { route ->
                    if (route == null) Box(Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize().blockTouchesBelow()) {
                    when (route) {
                        Route.SETTINGS -> SettingsHome(vm, s)
                        Route.PICKER -> HomeAppsPage(vm, s)
                        Route.ARRANGE -> HomeAppsPage(vm, s, startArranging = true)
                        Route.ADD_WAIT -> app.steadfast.launcher.ui.settings.AddWaitPage(vm, s)
                        Route.APPEARANCE -> AppearancePage(vm, s)
                        Route.CARDS -> CardsPage(vm, s)
                        Route.NOTES_LIST -> NotesListPage(vm)
                        Route.NOTE_EDIT -> NoteEditor(vm)
                        Route.ABOUT -> AboutPage(vm)
                        Route.PROFILES -> ProfilesPage(vm, s)
                        Route.PROFILE_EDIT -> ProfileEditPage(vm, s)
                        Route.PAUSE -> PauseSettingsPage(vm, s)
                        Route.FOCUS -> FocusSettingsPage(vm, s)
                        Route.WEATHER -> WeatherPage(vm, s)
                        Route.CHOOSE_APP -> AppChooserPage(vm, s)
                        Route.GESTURES -> GesturesPage(vm, s)
                        Route.BACKUP -> BackupPage(vm, s)
                        Route.SETUP_CHECK -> app.steadfast.launcher.ui.settings.SetupCheckPage(vm, s)
                        Route.GUARD -> app.steadfast.launcher.ui.settings.GuardPage(vm, s)
                        Route.TIMER -> app.steadfast.launcher.ui.settings.TimerPage(vm, s)
                        Route.BEDTIME -> app.steadfast.launcher.ui.settings.BedtimePage(vm, s)
                        Route.MORNING -> app.steadfast.launcher.ui.settings.MorningPage(vm, s)
                        Route.SAFE_WEB -> app.steadfast.launcher.ui.settings.SafeWebPage(vm, s)
                        Route.LIMITS -> app.steadfast.launcher.ui.settings.LimitsPage(vm, s)
                        else -> Box(Modifier.fillMaxSize())
                    }
                    }
                }
                AnimatedContent(targetState = pause, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) }, label = "pause") { ref ->
                    if (ref != null) {
                        val seconds = s.appPrefs[ref.key]?.pauseSeconds ?: 0
                        Box(Modifier.fillMaxSize().blockTouchesBelow()) {
                            MindfulPause(s.appPrefs[ref.key]?.label ?: ref.label, seconds, onOpen = vm::confirmPause, onCancel = vm::cancelPause)
                        }
                    } else Box(Modifier.fillMaxSize())
                }
            }
            RestoreSheet(vm)
        }
    }
}
