package app.steadfast.launcher.ui.onboarding

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.ThemePacks
import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.data.themes.ThemeStore
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.ToggleRow
import app.steadfast.launcher.ui.settings.RoundAppIcon
import app.steadfast.launcher.ui.settings.THEME_ZIP_TYPES
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.Palette
import app.steadfast.launcher.ui.theme.Palettes
import app.steadfast.launcher.ui.theme.paletteOf

/** One page of the look picker: a built-in theme or one the person imported. */
private sealed interface LookPage {
    val name: String
    class Preset(val preset: ThemePreset) : LookPage { override val name get() = Palettes.names[preset] ?: "" }
    class Custom(val spec: ThemeSpec) : LookPage { override val name get() = spec.name }
}

/**
 * Setup step "Choose a look". Swiping a preview applies that theme at once, so the rest of setup is already in it.
 * Imported themes join the pages. [onAskUseEverything] is called after an import so the caller can ask whether to take
 * the theme's background, font and clock too.
 */
@Composable
fun LookStep(vm: AppViewModel, s: Settings, installed: List<AppRef>, onAskUseEverything: (ThemeSpec) -> Unit, onContinue: () -> Unit) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val ctx = LocalContext.current
    val custom = remember(vm.themeRev, s.theme.assetRev) { ThemeStore.list(ctx) }
    val pages = remember(custom) { ThemePreset.entries.map { LookPage.Preset(it) } + custom.map { LookPage.Custom(it) } }
    val current by rememberUpdatedState(s)

    fun indexOfCurrent(): Int {
        val id = s.theme.customTheme
        return if (id != null) pages.indexOfFirst { it is LookPage.Custom && it.spec.id == id }.coerceAtLeast(0)
        else pages.indexOfFirst { it is LookPage.Preset && it.preset == s.theme.preset }.coerceAtLeast(0)
    }
    val pager = rememberPagerState(initialPage = indexOfCurrent()) { pages.size }

    // Swiping to a page applies it. Going back to a built-in look undoes everything an imported theme changed.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { i ->
            val t = current.theme
            when (val page = pages.getOrNull(i)) {
                is LookPage.Preset -> if (t.customTheme != null || t.preset != page.preset)
                    vm.update { ThemePacks.restorePrevious(ThemePacks.switchToBuiltIn(it, page.preset)) }
                is LookPage.Custom -> if (t.customTheme != page.spec.id) vm.update { ThemePacks.applyColours(it, page.spec) }
                null -> {}
            }
        }
    }

    // After an import the new theme is the last page: show it.
    var jumpTo by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(jumpTo, pages) {
        val id = jumpTo ?: return@LaunchedEffect
        val i = pages.indexOfFirst { it is LookPage.Custom && it.spec.id == id }
        if (i >= 0) { pager.animateScrollToPage(i); jumpTo = null }
    }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importTheme(uri) { spec ->
            vm.update { ThemePacks.applyColours(it, spec) }
            jumpTo = spec.id
            onAskUseEverything(spec)
        }
    }

    val sample = remember(installed) { sampleApps(installed) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Choose a look", color = p.text, fontSize = 36.sp, fontWeight = FontWeight.ExtraLight, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "Swipe to try each one. You can change it any time in Settings, and add your own themes from a .zip.",
            color = p.textDim, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 36.dp),
        )
        Spacer(Modifier.height(22.dp))
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 64.dp), pageSpacing = 14.dp, modifier = Modifier.fillMaxWidth()) { i ->
            val page = pages[i]
            val pal = when (page) {
                is LookPage.Preset -> previewPalette(page.preset)
                is LookPage.Custom -> remember(page.spec) { paletteOf(page.spec) }
            }
            LookPreview(pal, glass = page is LookPage.Preset && page.preset == ThemePreset.GLASS, sample, s.home.showIcons, vm)
        }
        Spacer(Modifier.height(14.dp))
        val shown = pages.getOrNull(pager.currentPage)
        Text(shown?.name ?: "", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Text("${pager.currentPage + 1} of ${pages.size}", color = p.textDim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        ToggleRow("Show app icons", "Round icons next to the names on your home screen", s.home.showIcons) { v ->
            vm.update { it.copy(home = it.home.copy(showIcons = v)) }
        }
        Spacer(Modifier.height(10.dp))
        PillButton("Continue", onClick = onContinue)
        Spacer(Modifier.height(10.dp))
        PillButton(if (vm.themeBusy) "Importing…" else "Import a theme (.zip)", onClick = { pickZip.launch(THEME_ZIP_TYPES) }, filled = false, enabled = !vm.themeBusy)
        vm.themeMessage?.let {
            Text(it, color = look.danger, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 36.dp, vertical = 8.dp))
        }
    }
}

/** A few real apps for the preview, favouring the everyday ones; falls back to whatever is installed. */
private fun sampleApps(installed: List<AppRef>): List<AppRef> {
    val favourites = listOf("Calendar", "Chrome", "Clock", "Camera", "Messages", "Maps", "Contacts")
    val byLabel = installed.groupBy { it.label }
    val picks = favourites.mapNotNull { byLabel[it]?.firstOrNull() }.take(3)
    return if (picks.size == 3) picks else (picks + installed.filter { it !in picks }.sortedBy { it.label }).take(3)
}

/** The colours a built-in preset will have; Material You needs the phone's own colours. */
@Composable
private fun previewPalette(preset: ThemePreset): Palette {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    return when {
        preset == ThemePreset.MATERIAL_YOU && Build.VERSION.SDK_INT >= 31 -> {
            val c = if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            Palette(c.surface, c.surfaceContainerLowest, c.surfaceContainerHigh, c.onSurface, c.onSurfaceVariant, c.primary, c.onPrimary, systemDark)
        }
        else -> Palettes.of(preset)
    }
}

@Composable
private fun LookPreview(pal: Palette, glass: Boolean, sample: List<AppRef>, icons: Boolean, vm: AppViewModel) {
    val shape = RoundedCornerShape(22.dp)
    val top = if (glass) Color(0xFF2F3E5C) else pal.bg
    val bottom = if (glass) Color(0xFF16202F) else pal.bgEnd
    Box(
        Modifier.fillMaxWidth().height(250.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(1.dp, pal.text.copy(alpha = 0.16f), shape).padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text("9:41", color = pal.text, fontSize = 44.sp, fontWeight = FontWeight.ExtraLight, lineHeight = 46.sp)
            Text("SATURDAY, 19 DECEMBER", color = pal.accent, fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            sample.forEach { ref ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (icons) { RoundAppIcon(ref, 24.dp, vm::icon); Spacer(Modifier.size(10.dp)) }
                    Text(ref.label, color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Light, maxLines = 1)
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(50)).background(pal.accent).padding(horizontal = 14.dp, vertical = 6.dp),
        ) { Text("Done", color = pal.onAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
    }
}
