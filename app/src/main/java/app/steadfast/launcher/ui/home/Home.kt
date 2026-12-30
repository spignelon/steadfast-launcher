package app.steadfast.launcher.ui.home

import app.steadfast.launcher.data.HomeSearch
import app.steadfast.launcher.ui.theme.LocalLook
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.GestureAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.steadfast.launcher.model.WeatherSnapshot
import app.steadfast.launcher.model.WeatherSettings
import app.steadfast.launcher.model.AqiScale
import app.steadfast.launcher.data.WeatherParsing
import android.content.Intent
import android.provider.AlarmClock
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.focusRequester
import app.steadfast.launcher.ui.components.ChoiceChips
import app.steadfast.launcher.ui.theme.SIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import app.steadfast.launcher.model.CardType
import app.steadfast.launcher.model.LayoutMode
import app.steadfast.launcher.ui.cards.CardItem
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.HAlign
import app.steadfast.launcher.model.HomeSettings
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.TextCaps
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SheetAction
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun String.applyCaps(caps: TextCaps): String = when (caps) {
    TextCaps.NORMAL -> this
    TextCaps.LOWER -> lowercase()
    TextCaps.UPPER -> uppercase()
}

private fun HAlign.arrangement(): Arrangement.Horizontal = when (this) {
    HAlign.START -> Arrangement.Start
    HAlign.CENTER -> Arrangement.Center
    HAlign.END -> Arrangement.End
}

private fun HAlign.textAlign() = when (this) {
    HAlign.START -> TextAlign.Start
    HAlign.CENTER -> TextAlign.Center
    HAlign.END -> TextAlign.End
}

/** Soft fade at the top and bottom so list rows dissolve instead of being clipped. The top [clear] area is fully hidden. */
private fun Modifier.edgeFade(clear: Dp, top: Dp, bottom: Dp, enabled: Boolean): Modifier =
    if (!enabled) this else this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val c = clear.toPx()
            val t = top.toPx()
            val b = bottom.toPx()
            drawRect(Color.Transparent, size = Size(size.width, c), blendMode = BlendMode.DstIn)
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = c, endY = c + t),
                topLeft = Offset(0f, c), size = Size(size.width, t), blendMode = BlendMode.DstIn,
            )
            drawRect(
                Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - b, endY = size.height),
                topLeft = Offset(0f, size.height - b), size = Size(size.width, b), blendMode = BlendMode.DstIn,
            )
        }

/** Adds up the vertical drag that the scrolling lists did not use (what's left once they hit an edge). */
private class OverscrollTracker {
    var y = 0f
        private set
    fun reset() { y = 0f }
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput) y += available.y
            return Offset.Zero
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, settings: Settings) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val installed by vm.installed.collectAsStateWithLifecycle()
    val installedLoaded by vm.installedLoaded.collectAsStateWithLifecycle()
    val home = settings.home
    val profile = settings.profile

    val homeApps = remember(profile.apps, profile.distractingKeys, settings.focusMode, installed, installedLoaded) {
        val keys = if (installedLoaded) installed.mapTo(HashSet()) { it.key } else null
        profile.apps.filter { (keys == null || it.key in keys) && !(settings.focusMode && it.key in profile.distractingKeys) }
    }

    // Search covers every group, not only the one on screen.
    val searchApps = remember(settings.profiles, settings.activeProfile, settings.focusMode, installed, installedLoaded) {
        val keys = if (installedLoaded) installed.mapTo(HashSet()) { it.key } else null
        HomeSearch.apps(settings).filter { keys == null || it.key in keys }
    }

    val tabs = settings.layout == LayoutMode.TABS
    val enabledCards = settings.cards.filter { it.enabled }
    val notesGroup = enabledCards.filter { it.type != CardType.TIMER }
    val timerGroup = enabledCards.filter { it.type == CardType.TIMER }
    val pageCount = if (tabs) 1 + (if (notesGroup.isNotEmpty()) 1 else 0) + (if (timerGroup.isNotEmpty()) 1 else 0) else 1

    val listState = rememberLazyListState()
    val pagerState = rememberPagerState { pageCount }
    val scope = rememberCoroutineScope()
    var searchOpen by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<AppRef?>(null) }
    var renaming by remember { mutableStateOf<AppRef?>(null) }
    var quickOpen by remember { mutableStateOf(false) }

    // A launcher is never "left open" for typing: drop focus and the keyboard when Home is pressed or we stop.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    LaunchedEffect(Unit) {
        vm.homePressed.collect {
            searchOpen = false
            quickOpen = false
            actionsFor = null
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            listState.animateScrollToItem(0)
            if (pagerState.currentPage != 0) pagerState.animateScrollToPage(0)
        }
    }

    val overscroll = remember { OverscrollTracker() }
    fun runGesture(action: GestureAction) {
        if (action.type == GestureType.NONE) return
        if (settings.home.haptics) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        when (action.type) {
            GestureType.SEARCH -> searchOpen = true
            GestureType.QUICK_PANEL -> quickOpen = true
            else -> vm.runSystemGesture(action)
        }
    }
    fun openCalendar() {
        val app = settings.calendarApp
        if (app != null && vm.launch(app)) return
        vm.launchHomeIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR), "No calendar app found")
    }
    fun openWeather() {
        // Chosen app first, then anything that calls itself a weather app (Nothing Weather, Google Weather…), else just refresh.
        val chosen = settings.weatherApp
        if (chosen != null && vm.launch(chosen)) return
        val guess = installed.firstOrNull { it.label.contains("weather", ignoreCase = true) }
        if (guess != null && vm.launch(guess)) return
        vm.refreshWeather(force = true)
    }
    fun openClock() {
        val app = settings.clockApp
        if (app != null && vm.launch(app)) return
        vm.launchHomeIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS), "No clock app found")
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barHeight = 52.dp + 28.dp
    val padding = androidx.compose.foundation.layout.PaddingValues(top = statusTop + 40.dp, bottom = navBottom + barHeight + 48.dp)
    val fadeModifier = Modifier.edgeFade(clear = statusTop, top = 28.dp, bottom = navBottom + barHeight + 28.dp, enabled = home.focusFade)

    @Composable
    fun PageTitle(text: String) {
        Text(text, color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(horizontal = 32.dp).padding(bottom = 12.dp))
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(settings.gestures.doubleTap) {
                detectTapGestures(
                    // Taps on an open page (notes, settings…) must not reach the home screen underneath.
                    onLongPress = {
                        if (vm.stack.isEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.push(Route.SETTINGS)
                        }
                    },
                    onDoubleTap = if (settings.gestures.doubleTap.type != GestureType.NONE) { _ -> if (vm.stack.isEmpty()) runGesture(settings.gestures.doubleTap) } else null,
                )
            }
            .nestedScroll(overscroll.connection)
            .pointerInput(settings.gestures, tabs) {
                val threshold = 72.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    overscroll.reset()
                    var last = down.position
                    var multi = false
                    val sideways = !tabs && (settings.gestures.swipeLeft.type != GestureType.NONE || settings.gestures.swipeRight.type != GestureType.NONE)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size > 1) multi = true
                        event.changes.firstOrNull { it.id == down.id }?.let { last = it.position }
                        // Once it is clearly a sideways swipe, keep the rows underneath from also seeing it as a tap.
                        val ddx = last.x - down.position.x
                        val ddy = last.y - down.position.y
                        if (sideways && !multi && kotlin.math.abs(ddx) > viewConfiguration.touchSlop * 3 && kotlin.math.abs(ddx) > kotlin.math.abs(ddy) * 1.6f) {
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    val blocked = multi || searchOpen || quickOpen || actionsFor != null || renaming != null || vm.stack.isNotEmpty() || vm.pendingPause != null
                    if (blocked) return@awaitEachGesture
                    val dx = last.x - down.position.x
                    val dy = last.y - down.position.y
                    val g = settings.gestures
                    when {
                        // Vertical: only the drag the list could not use counts, so ordinary scrolling never fires a gesture.
                        kotlin.math.abs(dy) > threshold && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.6f -> {
                            if (tabs && pagerState.currentPage != 0) return@awaitEachGesture
                            val left = overscroll.y
                            if (left > threshold * 0.6f) runGesture(g.swipeDown) else if (left < -threshold * 0.6f) runGesture(g.swipeUp)
                        }
                        !tabs && kotlin.math.abs(dx) > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f ->
                            runGesture(if (dx > 0) g.swipeRight else g.swipeLeft)
                    }
                }
            },
    ) {
        if (!tabs) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().then(fadeModifier), contentPadding = padding) {
                homeItems(vm, settings, homeApps, ::openClock, ::openCalendar, ::openWeather) { actionsFor = it }
                items(enabledCards, key = { "card-${it.type}" }) { prefs -> CardItem(vm, prefs, collapsible = true) }
            }
        } else {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                // Page 0 = home, then the notes group, then the timer group (when enabled).
                val group = when (page) {
                    0 -> null
                    1 -> if (notesGroup.isNotEmpty()) notesGroup else timerGroup
                    else -> timerGroup
                }
                if (group == null) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().then(fadeModifier), contentPadding = padding) {
                        homeItems(vm, settings, homeApps, ::openClock, ::openCalendar, ::openWeather) { actionsFor = it }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize().then(fadeModifier), contentPadding = padding) {
                        item(key = "title") { PageTitle(if (group.any { it.type == CardType.TIMER }) "Timer" else "Tasks & notes") }
                        items(group, key = { "card-${it.type}" }) { prefs -> CardItem(vm, prefs, collapsible = false) }
                    }
                }
            }
            if (pageCount > 1) Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp + 52.dp + 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(pageCount) { i ->
                    val on = pagerState.currentPage == i
                    Box(
                        Modifier.size(width = if (on) 18.dp else 7.dp, height = 7.dp).clip(LocalLook.current.bar(4.dp))
                            .background(if (on) p.accent else p.text.copy(alpha = 0.25f))
                            .pressable(pressedScale = 0.9f) { scope.launch { pagerState.animateScrollToPage(i) } },
                    )
                }
            }
        }

        // Bottom bar: Phone · Focus · Search · Camera
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(SIcons.Phone, onClick = { vm.launchHomeIntent(Intent(Intent.ACTION_DIAL), "No phone app found") })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleIconButton(SIcons.Moon, onClick = { vm.toggleFocus() }, active = settings.focusMode, description = if (settings.focusMode) "Focus mode, on" else "Focus mode, off")
                CircleIconButton(SIcons.Search, onClick = { searchOpen = true })
            }
            CircleIconButton(SIcons.Camera, onClick = { vm.launchHomeIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "No camera app found") })
        }

        AnimatedVisibility(
            searchOpen,
            enter = fadeIn() + scaleIn(initialScale = 0.96f),
            exit = fadeOut() + scaleOut(targetScale = 0.96f),
        ) {
            SearchOverlay(vm, settings, searchApps, onClose = { searchOpen = false })
        }

        SheetHost(visible = quickOpen, onDismiss = { quickOpen = false }) {
            Text("Quick open", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            SheetAction("Steadfast settings", SIcons.Sliders) { quickOpen = false; vm.push(Route.SETTINGS) }
            SheetAction("Contacts", SIcons.Contacts) {
                quickOpen = false
                vm.launchOrToast(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS), "No contacts app found")
            }
            SheetAction("Phone", SIcons.Phone) { quickOpen = false; vm.launchOrToast(Intent(Intent.ACTION_DIAL), "No phone app found") }
            SheetAction("Messages", SIcons.Message) {
                quickOpen = false
                vm.launchOrToast(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING), "No messages app found")
            }
        }

        val renameTarget = renaming
        SheetHost(visible = renameTarget != null, onDismiss = { renaming = null }) {
            if (renameTarget != null) RenameSheet(
                original = renameTarget.label,
                current = settings.appPrefs[renameTarget.key]?.label ?: renameTarget.label,
                onSave = { vm.renameApp(renameTarget, it); renaming = null },
            )
        }

        val target = actionsFor
        SheetHost(visible = target != null, onDismiss = { actionsFor = null }) {
            if (target != null) {
                val isDistracting = target.key in profile.distractingKeys
                Text(
                    settings.appPrefs[target.key]?.label ?: target.label,
                    color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
                SheetAction("Rename", SIcons.Edit) { renaming = target; actionsFor = null }
                Text("Mindful pause", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp))
                ChoiceChips(
                    listOf(0 to "Off", 5 to "5 s", 10 to "10 s", 30 to "30 s"),
                    settings.appPrefs[target.key]?.pauseSeconds ?: 0, { vm.setPause(target, it) }, horizontalPadding = 8.dp,
                )
                SheetAction(if (isDistracting) "Don't hide in focus mode" else "Hide in focus mode", SIcons.Moon) {
                    vm.setDistracting(target, !isDistracting); actionsFor = null
                }
                if (!target.isShortcut) {
                    val timerOn = target.pkg in settings.guard.timerPkgs
                    SheetAction(if (timerOn) "Hide the floating timer" else "Show a floating timer", SIcons.Clock) {
                        vm.setTimerApp(target.pkg, !timerOn)
                        if (!timerOn) {
                            vm.updateGuard { it.copy(timer = true) }
                            // The clock needs the accessibility switch: if it is off, open the page that explains and fixes that.
                            if (!app.steadfast.launcher.guard.GuardAccess.isEnabled(vm.getApplication())) vm.push(app.steadfast.launcher.Route.TIMER)
                        }
                        actionsFor = null
                    }
                }
                SheetAction("Remove from home", SIcons.Close) {
                    vm.removeHomeApp(target); actionsFor = null
                }
                SheetAction(if (target.isShortcut) "Browser info" else "App info", SIcons.Info) {
                    vm.openAppInfo(target); actionsFor = null
                }
                if (target.isShortcut) SheetAction("Delete shortcut", SIcons.Close, danger = true) {
                    vm.deleteShortcut(target); actionsFor = null
                }
            }
        }
    }
}

@Composable
private fun RenameSheet(original: String, current: String, onSave: (String) -> Unit) {
    val p = LocalPalette.current
    // Pre-select the current name so typing replaces it.
    var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(current, androidx.compose.ui.text.TextRange(0, current.length))) }
    val text = field.text
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Text("Rename", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
    androidx.compose.foundation.text.BasicTextField(
        field, { field = it.copy(text = it.text.replace("\n", "")) }, singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 20.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onSave(text) }),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(LocalLook.current.shape(16.dp)).background(p.text.copy(alpha = 0.07f))
            .padding(horizontal = 16.dp, vertical = 14.dp).focusRequester(focus),
    )
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton("Reset to $original", { onSave("") }, filled = false, modifier = Modifier.weight(1f))
        PillButton("Save", { onSave(text) }, modifier = Modifier.weight(1f))
    }
}

/** Clock, date, the app list and the discreet settings link. Shared by scroll and tabs layouts. */
private fun androidx.compose.foundation.lazy.LazyListScope.homeItems(
    vm: AppViewModel,
    settings: Settings,
    homeApps: List<AppRef>,
    openClock: () -> Unit,
    openCalendar: () -> Unit,
    openWeather: () -> Unit,
    onLongClick: (AppRef) -> Unit,
) {
    val home = settings.home
    item(key = "clock") {
        val look = LocalLook.current
        val logo = look.spec?.logo
        if (look.scene && logo != null && logo.placement == app.steadfast.launcher.data.themes.LogoPlace.TOP && look.images["logo"] != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(bottom = 10.dp), horizontalArrangement = when (logo.align) { "center" -> Arrangement.Center; "end" -> Arrangement.End; else -> Arrangement.Start }) {
                app.steadfast.launcher.ui.components.ThemeLogoImage(logo.size, logo.opacity)
            }
        }
        ClockHeader(home, onClockClick = openClock, onDateClick = openCalendar, modifier = Modifier.fillMaxWidth())
        if (settings.weather.enabled && settings.weather.hasPlace) {
            val snap by vm.weather.collectAsStateWithLifecycle()
            WeatherLine(snap, settings.weather, home.align.arrangement(), onClick = openWeather, onLongClick = { vm.refreshWeather(force = true) })
        }
        Spacer(Modifier.height(if (settings.profiles.size > 1 || settings.focusMode) 22.dp else 36.dp))
    }
    if (settings.profiles.size > 1) item(key = "profiles") {
        ProfileChips(settings, home.align.arrangement(), onSelect = vm::switchProfile)
    }
    if (settings.focusMode) item(key = "focus-note") {
        val hidden = settings.profile.apps.count { it.key in settings.profile.distractingKeys }
        FocusNote(hidden, home.align.arrangement(), onClick = vm::toggleFocus)
    }
    if (settings.profiles.size > 1 || settings.focusMode) item(key = "after-chips") { Spacer(Modifier.height(16.dp)) }
    if (homeApps.isEmpty()) {
        item(key = "empty") {
            Box(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp)) {
                PillButton("Choose your apps", onClick = { vm.openApps(Route.PICKER) })
            }
        }
    }
    items(homeApps, key = { it.key }) { ref ->
        AppRow(
            ref = ref,
            label = (settings.appPrefs[ref.key]?.label ?: ref.label).applyCaps(home.caps),
            home = home,
            icon = { size -> vm.icon(ref, size) },
            onClick = { if (!vm.open(ref)) vm.refreshApps() },
            onLongClick = { onLongClick(ref) },
        )
    }
    item(key = "settings-link") {
        val p = LocalPalette.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp), horizontalArrangement = home.align.arrangement()) {
            val look = LocalLook.current
            Text(
                look.spec?.texts?.settingsLink ?: "settings",
                color = if (look.custom) (look.labelColor ?: p.accent).copy(alpha = 0.85f) else p.textDim.copy(alpha = 0.7f),
                fontSize = 14.sp, letterSpacing = if (look.custom) 2.sp else 1.sp, fontFamily = look.displayFont,
                modifier = Modifier.pressable(onClick = { vm.push(Route.SETTINGS) }).padding(vertical = 14.dp),
            )
        }
    }
}

/** One quiet line under the date: "18° Partly cloudy · AQI 42 Good". Tap opens the weather app, long-press refreshes. */
@Composable
private fun WeatherLine(snap: WeatherSnapshot, w: WeatherSettings, arrangement: Arrangement.Horizontal, onClick: () -> Unit, onLongClick: () -> Unit) {
    val p = LocalPalette.current
    val text = WeatherParsing.summary(snap, w.fahrenheit, w.aqiScale)
    if (text.isEmpty()) return
    val aqi = WeatherParsing.aqiValue(snap, w.aqiScale)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 4.dp).pressable(pressedScale = 0.97f, onLongClick = onLongClick, onClick = onClick),
        horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, color = p.textDim, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.semantics { contentDescription = "Weather: $text. Double tap to open the weather app. Touch and hold to refresh." },
        )
        if (aqi != null && w.aqiScale == AqiScale.US && aqi > 100) Text("  !", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ProfileChips(settings: Settings, arrangement: Arrangement.Horizontal, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 32.dp),
        horizontalArrangement = if (arrangement == Arrangement.Start) Arrangement.spacedBy(8.dp) else Arrangement.spacedBy(8.dp, if (arrangement == Arrangement.End) Alignment.End else Alignment.CenterHorizontally),
    ) {
        settings.profiles.forEach { prof ->
            val on = prof.id == settings.activeProfile
            Text(
                prof.name, color = if (on) p.onAccent else p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier
                    .clip(LocalLook.current.pill)
                    .background(if (on) p.accent else p.text.copy(alpha = 0.08f))
                    .pressable(pressedScale = 0.95f) { onSelect(prof.id) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun FocusNote(hidden: Int, arrangement: Arrangement.Horizontal, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 6.dp), horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(LocalLook.current.pill).pressable(pressedScale = 0.96f, onClick = onClick).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SIcon(SIcons.Moon, p.accent, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                if (hidden == 0) "Focus mode on. Tap to turn off" else "Focus mode on · $hidden hidden. Tap to turn off",
                color = p.textDim, fontSize = 13.sp,
            )
        }
    }
}

@Composable
internal fun AppRow(
    ref: AppRef,
    label: String,
    home: HomeSettings,
    icon: (Int) -> ImageBitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .pressable(haptics = home.haptics, pressedScale = 0.97f, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = home.listSpacingDp.dp),
        horizontalArrangement = home.align.arrangement(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (home.showIcons) {
            val density = LocalDensity.current
            val px = with(density) { (home.listSizeSp * 1.1f).dp.roundToPx() }
            val bmp by produceState<ImageBitmap?>(null, ref.key, px, home.iconPack) { value = withContext(Dispatchers.Default) { icon(px) } }
            bmp?.let { Image(it, null, Modifier.size((home.listSizeSp * 1.1f).dp).clip(CircleShape)) } ?: Spacer(Modifier.size((home.listSizeSp * 1.1f).dp))
            Spacer(Modifier.width(14.dp))
        }
        Text(
            label, color = p.text, fontSize = home.listSizeSp.sp, fontWeight = FontWeight(home.listWeight.coerceIn(100, 900)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = home.align.textAlign(),
        )
    }
}
