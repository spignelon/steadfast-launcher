package app.steadfast.launcher.ui.home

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
import androidx.compose.foundation.shape.RoundedCornerShape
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

    LaunchedEffect(Unit) {
        vm.homePressed.collect {
            searchOpen = false
            actionsFor = null
            listState.animateScrollToItem(0)
            if (pagerState.currentPage != 0) pagerState.animateScrollToPage(0)
        }
    }

    fun start(intent: Intent) = vm.launchHomeIntent(intent)
    fun openCalendar() {
        val app = settings.calendarApp
        if (app != null && vm.launch(app)) return
        start(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
    }
    fun openClock() {
        val app = settings.clockApp
        if (app != null && vm.launch(app)) return
        start(Intent(AlarmClock.ACTION_SHOW_ALARMS))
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
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    vm.push(Route.SETTINGS)
                })
            },
    ) {
        if (!tabs) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().then(fadeModifier), contentPadding = padding) {
                homeItems(vm, settings, homeApps, ::openClock, ::openCalendar) { actionsFor = it }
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
                        homeItems(vm, settings, homeApps, ::openClock, ::openCalendar) { actionsFor = it }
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
                        Modifier.size(width = if (on) 18.dp else 7.dp, height = 7.dp).clip(RoundedCornerShape(4.dp))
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
            CircleIconButton(SIcons.Phone, onClick = { start(Intent(Intent.ACTION_DIAL)) })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleIconButton(SIcons.Moon, onClick = { vm.toggleFocus() }, active = settings.focusMode)
                CircleIconButton(SIcons.Search, onClick = { searchOpen = true })
            }
            CircleIconButton(SIcons.Camera, onClick = { start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) })
        }

        AnimatedVisibility(
            searchOpen,
            enter = fadeIn() + scaleIn(initialScale = 0.96f),
            exit = fadeOut() + scaleOut(targetScale = 0.96f),
        ) {
            SearchOverlay(vm, settings, installed, onClose = { searchOpen = false })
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
                SheetAction("Remove from home", SIcons.Close) {
                    vm.toggleHomeApp(target); actionsFor = null
                }
                SheetAction("App info", SIcons.Info) {
                    vm.openAppInfo(target); actionsFor = null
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
        textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 20.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onSave(text) }),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.text.copy(alpha = 0.07f))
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
    onLongClick: (AppRef) -> Unit,
) {
    val home = settings.home
    item(key = "clock") {
        ClockHeader(home, onClockClick = openClock, onDateClick = openCalendar, modifier = Modifier.fillMaxWidth())
        if (settings.weather.enabled && settings.weather.hasPlace) {
            val snap by vm.weather.collectAsStateWithLifecycle()
            WeatherLine(snap, settings.weather, home.align.arrangement(), onClick = { vm.refreshWeather(force = true) })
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
                PillButton("Choose your apps", onClick = { vm.push(Route.PICKER) })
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
            Text(
                "settings", color = p.textDim.copy(alpha = 0.7f), fontSize = 14.sp, letterSpacing = 1.sp,
                modifier = Modifier.pressable(onClick = { vm.push(Route.SETTINGS) }).padding(vertical = 14.dp),
            )
        }
    }
}

/** One quiet line under the date: "18° Partly cloudy · AQI 42 Good". Tap to refresh. */
@Composable
private fun WeatherLine(snap: WeatherSnapshot, w: WeatherSettings, arrangement: Arrangement.Horizontal, onClick: () -> Unit) {
    val p = LocalPalette.current
    val text = WeatherParsing.summary(snap, w.fahrenheit, w.aqiScale)
    if (text.isEmpty()) return
    val aqi = WeatherParsing.aqiValue(snap, w.aqiScale)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 4.dp).pressable(pressedScale = 0.97f, onClick = onClick),
        horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, color = p.textDim, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.semantics { contentDescription = "Weather: $text. Double tap to refresh." },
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
                    .clip(RoundedCornerShape(50))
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
            Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.96f, onClick = onClick).padding(vertical = 6.dp),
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
private fun AppRow(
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
            val bmp by produceState<ImageBitmap?>(null, ref.key, px) { value = withContext(Dispatchers.Default) { icon(px) } }
            bmp?.let { Image(it, null, Modifier.size((home.listSizeSp * 1.1f).dp)) } ?: Spacer(Modifier.size((home.listSizeSp * 1.1f).dp))
            Spacer(Modifier.width(14.dp))
        }
        Text(
            label, color = p.text, fontSize = home.listSizeSp.sp, fontWeight = FontWeight(home.listWeight.coerceIn(100, 900)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = home.align.textAlign(),
        )
    }
}
