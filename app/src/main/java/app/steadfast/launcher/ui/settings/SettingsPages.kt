package app.steadfast.launcher.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import app.steadfast.launcher.data.ThemePacks
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.components.SheetAction
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.Fonts
import app.steadfast.launcher.model.AppFont
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.data.CoolingOffPolicy
import app.steadfast.launcher.data.LimitLockPolicy
import app.steadfast.launcher.ui.cards.title
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ClockStyle
import app.steadfast.launcher.model.HAlign
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.TextCaps
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.ui.components.ChoiceChips
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.Hairline
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.SliderRow
import app.steadfast.launcher.ui.components.ToggleRow
import app.steadfast.launcher.ui.components.ValueText
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.components.rememberDefaultLauncher
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.Palettes
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** "5 of 8 apps", or "5 apps" when the profile has no count. */
fun Profile.countLabel(): String = if (unlimited) "${apps.size} apps" else "${apps.size} of $limit apps"

private fun Slot.title(): String = when (this) {
    Slot.HOME -> "Home app"
    Slot.CLOCK -> "Clock app"
    Slot.CALENDAR -> "Calendar app"
    Slot.WEATHER -> "Weather app"
    Slot.SWIPE_UP -> "Swipe up"
    Slot.SWIPE_DOWN -> "Swipe down"
    Slot.SWIPE_LEFT -> "Swipe left"
    Slot.SWIPE_RIGHT -> "Swipe right"
    Slot.DOUBLE_TAP -> "Double tap"
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    val d = s / 86400
    val h = s % 86400 / 3600
    val m = s % 3600 / 60
    val sec = s % 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m ${sec.toString().padStart(2, '0')}s"
    }
}

@Composable
fun SettingsHome(vm: AppViewModel, s: Settings) {
    val default = rememberDefaultLauncher()
    PageScaffold("Settings", onBack = { vm.pop() }) {
        SectionLabel("Home")
        SettingRow("Home apps", s.profile.countLabel(), onClick = { vm.push(Route.PICKER) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Arrange home apps", "Drag to change the order", onClick = { vm.push(Route.ARRANGE) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Wait for new apps", "${CoolingOffPolicy.waitLabel(s.addWaitHours)} · can only be made longer", onClick = { vm.push(Route.ADD_WAIT) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("App limit", if (s.profile.unlimited) "No limit set" else "Raise only after 7 days", onClick = { vm.push(Route.LIMIT) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Profiles", if (s.profiles.size > 1) "${s.profiles.size} profiles · ${s.profile.name} active" else "Work, personal, trading and more", onClick = { vm.push(Route.PROFILES) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Gestures", "Swipes, double tap, lock screen", onClick = { vm.push(Route.GESTURES) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Weather", if (s.weather.enabled && s.weather.hasPlace) "On · ${s.weather.place}" else "Temperature and air quality", onClick = { vm.push(Route.WEATHER) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Weather app", s.weatherApp?.label ?: "Auto-detect", onClick = { vm.chooseApp(app.steadfast.launcher.ChooserTarget.WEATHER) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Clock app", s.clockApp?.label ?: "System default", onClick = { vm.chooseApp(app.steadfast.launcher.ChooserTarget.CLOCK) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Calendar app", s.calendarApp?.label ?: "System default", onClick = { vm.chooseApp(app.steadfast.launcher.ChooserTarget.CALENDAR) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Appearance", "Theme, clock, app list", onClick = { vm.push(Route.APPEARANCE) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Cards & layout", "Tasks, notes, timer", onClick = { vm.push(Route.CARDS) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("All notes", onClick = { vm.push(Route.NOTES_LIST) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        if (s.pending.isNotEmpty()) {
            SectionLabel("Waiting to be added")
            val now by rememberStampNow(vm, 1000)
            s.pending.forEach { w ->
                val where = if (w.slot == Slot.HOME) (s.profiles.firstOrNull { it.id == w.profileId }?.name ?: "Home") else w.slot.title()
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
                    Text("${w.app.label} · $where", color = LocalPalette.current.text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    PendingControls(vm, w, now, Modifier.padding(top = 2.dp))
                }
            }
        }
        SectionLabel("Mindfulness")
        SettingRow("Mindful pause", "A breath before distracting apps", onClick = { vm.push(Route.PAUSE) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Focus mode", if (s.focusMode) "On · ${s.profile.distractingKeys.size} hidden" else "Off · hides apps you choose", onClick = { vm.push(Route.FOCUS) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SectionLabel("Stay on track")
        SettingRow("App guard", if (s.guard.closeOthers) "On · closes apps you didn't choose" else "Off · closes apps you didn't choose", onClick = { vm.push(Route.GUARD) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Floating timer", if (s.guard.timer) "On · ${s.guard.timerPkgs.size} apps" else "Off · today's time on the apps you pick", onClick = { vm.push(Route.TIMER) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SettingRow("Bedtime", if (s.bedtime.enabled) "On · ${app.steadfast.launcher.data.ProfileSchedules.clock(s.bedtime.schedule.startMin)} to ${app.steadfast.launcher.data.ProfileSchedules.clock(s.bedtime.schedule.endMin)}" else "Off · only essentials open at night", onClick = { vm.push(Route.BEDTIME) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SectionLabel("System")
        SettingRow(
            "Default launcher", if (default.isDefault) "Steadfast is your home app" else "Not set. Tap to choose Steadfast",
            onClick = if (default.isDefault) null else default.request,
        )
        SectionLabel("Your data")
        SettingRow("Backup and restore", "Save or load settings, tasks and notes", onClick = { vm.push(Route.BACKUP) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
        SectionLabel("About")
        SettingRow("About Steadfast", onClick = { vm.push(Route.ABOUT) }) { SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp) }
    }
}

@Composable
fun HomeAppsPage(vm: AppViewModel, s: Settings, startArranging: Boolean = false) {
    val p = LocalPalette.current
    val installed by vm.installed.collectAsStateWithLifecycle()
    var arrange by remember { mutableStateOf(startArranging) }
    PageScaffold("Home apps", onBack = { vm.pop() }, scroll = false) {
        ChoiceChips(listOf(false to "Choose", true to "Arrange"), arrange, { arrange = it })
        if (!arrange) {
            val waiting = s.pending.filter { it.slot == Slot.HOME && it.profileId == s.profile.id }
            val onHomeKeys = s.profile.apps.mapTo(HashSet()) { it.key }
            Text(
                "A new app can be added after ${CoolingOffPolicy.waitLabel(s.addWaitHours)}. Then you decide: add it or decline it. Removing one is instant.",
                color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
            AppPicker(
                installed, s.profile.apps, if (s.profile.unlimited) null else s.profile.limit,
                onToggle = { ref -> if (ref.key in onHomeKeys) vm.removeHomeApp(ref) else vm.requestHomeApp(ref) },
                modifier = Modifier.weight(1f), vm = vm, pending = waiting, pendingCount = waiting.size,
            )
        } else {
            Text(
                "Press the handle on the right and drag an app to where you want it. This is the order on your home screen.",
                color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
            ArrangeList(s.profile.apps, onMove = { from, to -> vm.moveHomeApp(from, to - from) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun LimitPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val profile = s.profile
    // Re-evaluate every second so countdowns tick.
    val now by produceState(vm.now()) { while (true) { value = vm.now(); delay(1000) } }
    val remaining = LimitLockPolicy.remainingMs(profile.lock, now)
    val emergency = LimitLockPolicy.emergencyRemainingMs(profile.lock, now)
    val canRaise = LimitLockPolicy.canRaiseNow(profile.lock, now)

    PageScaffold("App limit", onBack = { vm.pop() }) {
        if (profile.unlimited) {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No limit", color = p.text, fontSize = 48.sp, fontWeight = FontWeight.ExtraLight)
                Text("Using ${profile.apps.size} apps", color = p.textDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Text(
                "You chose your own apps without a count. New apps still wait ${CoolingOffPolicy.waitLabel(s.addWaitHours)}. You can set a limit if you want one; it can't be switched back to none.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
            Box(Modifier.padding(horizontal = 24.dp)) { PillButton("Set a limit of ${maxOf(profile.apps.size, 1)}", onClick = { vm.setLimit(maxOf(profile.apps.size, 1)) }) }
            return@PageScaffold
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                CircleIconButton("M5 12h14", onClick = { vm.setLimit(profile.limit - 1) }, size = 60.dp, active = false, description = "Lower the limit")
                Text("${profile.limit}", color = p.text, fontSize = 80.sp, fontWeight = FontWeight.ExtraLight, modifier = Modifier.width(120.dp), textAlign = TextAlign.Center)
                CircleIconButton(SIcons.Plus, onClick = { vm.setLimit(profile.limit + 1) }, size = 60.dp, description = "Raise the limit")
            }
            Text("Using ${profile.apps.size} of ${profile.limit}", color = p.textDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        }
        SectionLabel("Lock")
        if (!canRaise) {
            val total = 7L * 24 * 3600 * 1000
            val fraction = (1f - remaining.toFloat() / total).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).height(6.dp).clip(LocalLook.current.bar(3.dp)).background(p.text.copy(alpha = 0.1f))) {
                Box(Modifier.fillMaxWidth(fraction).height(6.dp).clip(LocalLook.current.bar(3.dp)).background(p.accent))
            }
        }
        SettingRow(
            if (canRaise) "You can raise the limit" else "Raising is locked",
            if (canRaise) "Raising once will lock it again for 7 days." else "${formatDuration(remaining)} until you can add more apps. Lowering is always allowed.",
        )
        if (!canRaise || emergency != null) {
            SectionLabel("Emergency unlock")
            when {
                emergency == null -> {
                    SettingRow("Need more apps right now?", "Starts a 10-minute wait. Use it for real needs, not impulse.")
                    Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) { PillButton("Start emergency unlock", onClick = vm::startEmergencyUnlock, filled = false) }
                }
                emergency > 0 -> {
                    SettingRow("Unlocking in ${formatDuration(emergency)}", "Take a breath. Do you really need another app?")
                    Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) { PillButton("Cancel", onClick = vm::cancelEmergencyUnlock, filled = false) }
                }
                else -> SettingRow("Unlocked", "Use the + button above to raise your limit once.")
            }
        }
    }
}

@Composable
fun AppearancePage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val h = s.home
    val t = s.theme
    fun home(f: (app.steadfast.launcher.model.HomeSettings) -> app.steadfast.launcher.model.HomeSettings) = vm.update { it.copy(home = f(it.home)) }
    fun theme(f: (app.steadfast.launcher.model.ThemeSettings) -> app.steadfast.launcher.model.ThemeSettings) = vm.update { it.copy(theme = f(it.theme)) }

    val ctx = LocalContext.current
    val pickPicture = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importBackground(uri)
    }
    val pickFont = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFont(uri)
    }
    // An imported theme is a bundle: picking it offers to switch background, font, clock and app list too.
    var askFullFor by remember { mutableStateOf<app.steadfast.launcher.data.themes.ThemeSpec?>(null) }
    var askPreviousLook by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf(false) }
    val activeSpec = remember(t.customTheme, vm.themeRev, t.assetRev) { t.customTheme?.let { app.steadfast.launcher.data.themes.ThemeStore.spec(ctx, it) } }
    Box(Modifier.fillMaxSize()) {
    PageScaffold("Appearance", onBack = { vm.pop() }) {
        ThemeSection(
            vm, s,
            onPickCustom = { spec -> vm.update { ThemePacks.applyColours(it, spec) }; askFullFor = spec },
            onLeaveCustom = { askPreviousLook = true },
        )
        if (activeSpec != null) ThemeManageCard(vm, activeSpec, onRemove = { askRemove = true })
        SectionLabel("Background")
        ChoiceChips(
            listOf(
                Background.SOLID to "Solid", Background.GRADIENT to "Gradient", Background.ANIMATED to "Drifting",
                Background.WALLPAPER to "Wallpaper", Background.IMAGE to "Picture",
            ) + (if (activeSpec != null) listOf(Background.THEME to "Theme") else emptyList()),
            t.background, { b ->
                if (b == Background.IMAGE && !t.hasImage) pickPicture.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                else theme { it.copy(background = b) }
            },
        )
        if (t.background == Background.IMAGE) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (t.hasImage) "Change picture" else "Choose picture", { pickPicture.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }, filled = false)
                if (t.hasImage) PillButton("Remove", vm::clearBackgroundImage, filled = false)
            }
            if (android.os.Build.VERSION.SDK_INT >= 31 && t.hasImage) {
                SliderRow("Blur", t.imageBlur, 0f..1f, "${(t.imageBlur * 100).roundToInt()}%") { v -> theme { it.copy(imageBlur = v) } }
            }
        }
        if (t.background == Background.WALLPAPER || t.background == Background.IMAGE || t.preset == ThemePreset.GLASS) {
            SliderRow("Dim", t.wallpaperDim, 0f..0.8f, "${(t.wallpaperDim * 100).roundToInt()}%") { v -> theme { it.copy(wallpaperDim = v) } }
        }
        vm.assetMessage?.let { Text(it, color = LocalLook.current.danger, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) }

        SectionLabel("Font")
        FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppFont.entries.filter { (it != AppFont.CUSTOM || t.customFontName.isNotEmpty()) && (it != AppFont.THEME || activeSpec?.fonts?.body != null) }.forEach { f ->
                val on = t.font == f
                val family = remember(f, t.assetRev) { Fonts.family(f, ctx) }
                Box(
                    Modifier.clip(LocalLook.current.shape(16.dp)).pressable(pressedScale = 0.95f) { theme { it.copy(font = f) } }
                        .border(if (on) 2.dp else 1.dp, if (on) p.accent else p.line, LocalLook.current.shape(16.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        if (f == AppFont.CUSTOM) t.customFontName else Fonts.names[f] ?: "", color = p.text, fontSize = 17.sp,
                        fontFamily = family, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            PillButton("Import a font file", { pickFont.launch(arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream")) }, filled = false)
        }
        SectionLabel("Accent colour")
        val accents = listOf<Long?>(null, 0xFFFFB454, 0xFFFF6B6B, 0xFFE879F9, 0xFFA78BFA, 0xFF60A5FA, 0xFF34D399, 0xFFA3E635)
        FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            accents.forEach { c ->
                val on = t.accentOverride == c
                Box(
                    Modifier.size(40.dp).clip(LocalLook.current.round)
                        .background(c?.let { Color(it.toInt()) } ?: p.text.copy(alpha = 0.12f))
                        .border(if (on) 3.dp else 1.dp, if (on) p.text else p.line, LocalLook.current.round)
                        .pressable(pressedScale = 0.9f) { theme { it.copy(accentOverride = c) } },
                    contentAlignment = Alignment.Center,
                ) { if (c == null) Text("A", color = p.textDim, fontSize = 14.sp) }
            }
        }

        SectionLabel("Clock")
        ChoiceChips(
            listOf(
                ClockStyle.THIN to "Thin", ClockStyle.BOLD_STACK to "Bold stack", ClockStyle.MONO to "Mono",
                ClockStyle.ANALOG to "Analog", ClockStyle.WORDS to "Words", ClockStyle.HUD to "HUD",
            ) + (if (activeSpec != null) listOf(ClockStyle.THEME to "Theme") else emptyList()),
            h.clockStyle, { v -> home { it.copy(clockStyle = v) } },
        )
        ChoiceChips(listOf<Pair<Boolean?, String>>(null to "System", false to "12 hour", true to "24 hour"), h.use24h, { v -> home { it.copy(use24h = v) } })
        ToggleRow("Show seconds", checked = h.showSeconds) { v -> home { it.copy(showSeconds = v) } }
        ToggleRow("Show date", checked = h.showDate) { v -> home { it.copy(showDate = v) } }

        SectionLabel("App list")
        ChoiceChips(listOf(HAlign.START to "Left", HAlign.CENTER to "Centre", HAlign.END to "Right"), h.align, { v -> home { it.copy(align = v) } })
        SliderRow("Text size", h.listSizeSp.toFloat(), 18f..44f, "${h.listSizeSp} sp") { v -> home { it.copy(listSizeSp = v.roundToInt()) } }
        SliderRow("Row spacing", h.listSpacingDp.toFloat(), 2f..24f, "${h.listSpacingDp} dp") { v -> home { it.copy(listSpacingDp = v.roundToInt()) } }
        ChoiceChips(
            listOf(200 to "Thin", 300 to "Light", 400 to "Regular", 500 to "Medium", 700 to "Bold"),
            h.listWeight, { v -> home { it.copy(listWeight = v) } },
        )
        ChoiceChips(listOf(TextCaps.NORMAL to "Aa", TextCaps.LOWER to "aa", TextCaps.UPPER to "AA"), h.caps, { v -> home { it.copy(caps = v) } })
        ToggleRow("Show app icons", checked = h.showIcons) { v -> home { it.copy(showIcons = v) } }
        SectionLabel("Icon pack")
        androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshIconPacks() }
        if (vm.iconPacks.isEmpty()) {
            Text(
                "No icon packs found. Install one that works with ADW or Nova launchers and it will show up here.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        } else {
            ChoiceChips(
                listOf<Pair<String?, String>>(null to "App icons") + vm.iconPacks.map { it.pkg to it.label },
                h.iconPack, { v -> vm.chooseIconPack(v) },
            )
            if (!h.showIcons) Text("Turn on “Show app icons” to see it.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        }
        ToggleRow("Fade list edges", "Rows dissolve softly at the top and bottom", h.focusFade) { v -> home { it.copy(focusFade = v) } }
        ToggleRow("Haptic feedback", checked = h.haptics) { v -> home { it.copy(haptics = v) } }
    }
    SheetHost(askFullFor != null, { askFullFor = null }) {
        val spec = askFullFor
        Text("Use everything from ${spec?.name ?: "this theme"}?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
        Text(
            "Also switch the background, font, clock, logo, effects and app list to the theme's. You can switch back any time, and your current look is kept.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        SheetAction("Yes, use everything", SIcons.Check) { val sp = askFullFor; askFullFor = null; if (sp != null) vm.update { ThemePacks.applyEverything(it, sp) } }
        SheetAction("Cancel, just the colours", SIcons.Back) { askFullFor = null }
    }
    SheetHost(askPreviousLook, { askPreviousLook = false }) {
        Text("Bring back your previous look?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
        Text(
            "The theme changed your background, font, accent colour, clock and app list. Put them back as they were?",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        SheetAction("Yes, bring them back", SIcons.Check) { askPreviousLook = false; vm.update { ThemePacks.restorePrevious(it) } }
        SheetAction("Cancel, keep what I have", SIcons.Back) { askPreviousLook = false; vm.update { ThemePacks.forgetPrevious(it) } }
    }
    SheetHost(askRemove, { askRemove = false }) {
        Text("Remove ${activeSpec?.name ?: "this theme"}?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
        Text(
            "The theme's files are deleted from this phone. You can import the .zip again any time. Your previous look comes back.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        SheetAction("Remove theme", SIcons.Trash, danger = true) { askRemove = false; activeSpec?.let { vm.removeTheme(it.id) } }
        SheetAction("Cancel", SIcons.Back) { askRemove = false }
    }
    }
}

@Composable
fun AboutPage(vm: AppViewModel) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val version = remember { @Suppress("DEPRECATION") runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    PageScaffold("About", onBack = { vm.pop() }) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
            Text("Steadfast Launcher", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.Light)
            Text("Version $version", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(18.dp))
            Text("A minimalist, distraction-free launcher. No ads, no trackers, no accounts.", color = p.text, fontSize = 16.sp, lineHeight = 23.sp)
            Spacer(Modifier.height(18.dp))
            Text("Licensed under the PolyForm Shield License 1.0.0.", color = p.textDim, fontSize = 14.sp)
            Spacer(Modifier.height(22.dp))
            Text("PRIVACY", color = p.accent, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Your apps, tasks and notes stay on this device. The only network use is the optional weather line, which sends the place you chose (or your approximate location) to Open-Meteo.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp,
            )
            Spacer(Modifier.height(22.dp))
            Text("CREDITS", color = p.accent, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Weather and air quality data by Open-Meteo.com, licensed CC BY 4.0.\n\nFonts, each under the SIL Open Font License 1.1: Inter, Space Grotesk, JetBrains Mono, Fraunces and Caveat. Their licence texts ship inside the app.\n\nThemes you import are yours: they live only on this phone, and their art belongs to whoever made it.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp,
            )
        }
    }
}

@Composable
fun CardsPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    PageScaffold("Cards & layout", onBack = { vm.pop() }) {
        SectionLabel("Layout")
        ChoiceChips(
            listOf(app.steadfast.launcher.model.LayoutMode.SCROLL to "Single scroll", app.steadfast.launcher.model.LayoutMode.TABS to "Swipe tabs"),
            s.layout, vm::setLayout,
        )
        Text(
            if (s.layout == app.steadfast.launcher.model.LayoutMode.SCROLL) "Everything lives on one screen. Cards sit below your apps and can be collapsed."
            else "Swipe sideways: Home, then Tasks and Notes, then Timer.",
            color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        s.cards.forEachIndexed { index, card ->
            SectionLabel(card.type.title())
            ToggleRow("Show", checked = card.enabled) { v -> vm.setCard(card.type) { it.copy(enabled = v) } }
            if (s.layout == app.steadfast.launcher.model.LayoutMode.SCROLL) {
                ToggleRow("Start expanded", checked = card.expanded) { v -> vm.setCard(card.type) { it.copy(expanded = v) } }
            }
            SettingRow("Order", "Position ${index + 1} of ${s.cards.size}") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircleIconButton(SIcons.ChevronDown, onClick = { vm.moveCard(index, -1) }, size = 40.dp, description = "Move card up", modifier = Modifier.graphicsLayer { rotationZ = 180f })
                    CircleIconButton(SIcons.ChevronDown, onClick = { vm.moveCard(index, 1) }, size = 40.dp, description = "Move card down")
                }
            }
        }
    }
}

/** How long a new app waits before it can be added. It can be made longer here, a day or a week at a time, never shorter. */
@Composable
fun AddWaitPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val cur = CoolingOffPolicy.cleanWaitHours(s.addWaitHours)
    PageScaffold("Wait for new apps", onBack = { vm.pop() }) {
        Text(
            "When you add an app, or pick one for the clock, calendar, weather or a gesture, you wait this long. Then you get a notification " +
                "and can add it or decline it. Nothing is added by itself. Removing an app is instant. A request already waiting keeps the wait it was made with.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        SectionLabel("Now")
        Text(CoolingOffPolicy.waitLabel(cur), color = p.text, fontSize = 34.sp, fontWeight = FontWeight.ExtraLight, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Text("The shortest is 2 days, the longest 30.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp))
        if (cur < CoolingOffPolicy.MAX_WAIT_HOURS) {
            SectionLabel("Make it longer")
            val day = CoolingOffPolicy.STEP_HOURS
            ChoiceChips(
                listOf(
                    (cur + day) to "One more day",
                    minOf(cur + 7 * day, CoolingOffPolicy.MAX_WAIT_HOURS) to "A week more",
                ).distinctBy { it.first },
                -1, { vm.raiseAddWait(it) },
            )
            Text("This takes effect at once and can't be shortened again.", color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        } else {
            Text("This is the longest wait.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        }
    }
}
