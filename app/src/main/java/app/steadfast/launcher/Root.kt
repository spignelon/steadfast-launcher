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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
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
import app.steadfast.launcher.ui.settings.LimitPage
import app.steadfast.launcher.ui.settings.SettingsHome
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SteadfastTheme

private fun Route?.depth(): Int = when (this) {
    null -> 0
    Route.SETTINGS, Route.ONBOARDING -> 1
    else -> 2
}

@Composable
fun SteadfastRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return Box(Modifier.fillMaxSize()) // wallpaper shows for the few ms of first read

    SteadfastTheme(s.theme) {
        val p = LocalPalette.current
        val bgStyle = if (p.glass) Background.WALLPAPER else s.theme.background
        val view = LocalView.current
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            val lightIcons = p.dark || bgStyle == Background.WALLPAPER
            controller.isAppearanceLightStatusBars = !lightIcons
            controller.isAppearanceLightNavigationBars = !lightIcons
        }

        Box(
            Modifier.fillMaxSize().then(
                when (bgStyle) {
                    Background.SOLID -> Modifier.background(p.bg)
                    Background.GRADIENT -> Modifier.background(Brush.verticalGradient(listOf(p.bg, p.bgEnd)))
                    Background.WALLPAPER -> Modifier.background(Color.Black.copy(alpha = s.theme.wallpaperDim))
                },
            ),
        ) {
            if (!s.onboarded) {
                Onboarding(vm)
            } else {
                HomeScreen(vm, s)
                val top = vm.stack.lastOrNull()
                AnimatedContent(
                    targetState = top,
                    transitionSpec = {
                        val forward = targetState.depth() > initialState.depth()
                        if (forward) (slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(260))) togetherWith fadeOut(tween(160))
                        else fadeIn(tween(200)) togetherWith (slideOutHorizontally(tween(280)) { it / 5 } + fadeOut(tween(220)))
                    },
                    label = "pages",
                ) { route ->
                    when (route) {
                        Route.SETTINGS -> SettingsHome(vm, s)
                        Route.PICKER -> HomeAppsPage(vm, s)
                        Route.LIMIT -> LimitPage(vm, s)
                        Route.APPEARANCE -> AppearancePage(vm, s)
                        Route.CARDS -> CardsPage(vm, s)
                        Route.NOTES_LIST -> NotesListPage(vm)
                        Route.NOTE_EDIT -> NoteEditor(vm)
                        Route.ABOUT -> AboutPage(vm)
                        else -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
