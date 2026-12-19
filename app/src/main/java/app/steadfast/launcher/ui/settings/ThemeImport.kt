package app.steadfast.launcher.ui.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.themes.ThemePicture
import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.data.themes.ThemeStore
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.Palettes
import app.steadfast.launcher.ui.theme.paletteOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the system file picker should offer when someone imports a theme. */
val THEME_ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "application/x-zip")

const val THEME_GUIDE_URL = "https://github.com/spignelon/steadfast-launcher/wiki/Theme-guide"

/** The built-in theme tiles, the themes the person imported, and the import button. */
@Composable
fun ThemeSection(vm: AppViewModel, s: Settings, onPickCustom: (ThemeSpec) -> Unit, onLeaveCustom: () -> Unit) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val ctx = LocalContext.current
    val t = s.theme
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importTheme(uri) { spec -> onPickCustom(spec) }
    }
    SectionLabel("Theme")
    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemePreset.entries.forEach { preset ->
            val pal = if (preset == ThemePreset.MATERIAL_YOU) Palettes.MonoBlack else Palettes.of(preset)
            val swatch = androidx.compose.ui.graphics.lerp(pal.bg, pal.bgEnd, 0.7f)
            val on = t.customTheme == null && t.preset == preset
            ThemeTile(Palettes.names[preset] ?: "", on, swatch.takeIf { !pal.glass } ?: Color(0xFF3A4A66), pal.accent, pal.text, null) {
                vm.update { app.steadfast.launcher.data.ThemePacks.switchToBuiltIn(it, preset) }
                if (t.packRestore != null && t.customTheme != null) onLeaveCustom()
            }
        }
    }
    val themes = remember(vm.themeRev, t.assetRev) { ThemeStore.list(ctx) }
    SectionLabel("Your themes")
    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        themes.forEach { spec ->
            val pal = remember(spec) { paletteOf(spec) }
            val thumb by produceState<ImageBitmap?>(null, spec.id, t.assetRev) { value = thumbnail(ctx, spec) }
            ThemeTile(spec.name, t.customTheme == spec.id, pal.bg, pal.accent, pal.text, thumb) { onPickCustom(spec) }
        }
        Column(
            Modifier.width(96.dp).clip(look.shape(18.dp)).pressable(pressedScale = 0.95f) {
                pickZip.launch(THEME_ZIP_TYPES)
            }.border(1.dp, p.line, look.shape(18.dp)).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(width = 76.dp, height = 52.dp).clip(look.shape(12.dp)).background(p.text.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                Text("+", color = p.accent, fontSize = 26.sp, fontWeight = FontWeight.Light)
            }
            Text("Import .zip", color = p.text, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp), maxLines = 1)
        }
    }
    if (vm.themeBusy) Text("Importing…", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    vm.themeMessage?.let { Text(it, color = look.danger, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Text(
        "Themes are .zip files that restyle every screen. Make your own: see the theme guide on GitHub.",
        color = p.textDim, fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp).pressable(pressedScale = 0.99f) { runCatching { uri.openUri(THEME_GUIDE_URL) } },
    )
}

@Composable
private fun ThemeTile(name: String, on: Boolean, bg: Color, accent: Color, text: Color, thumb: ImageBitmap?, onClick: () -> Unit) {
    val p = LocalPalette.current
    val look = LocalLook.current
    Column(
        Modifier.width(96.dp).clip(look.shape(18.dp)).pressable(pressedScale = 0.95f, onClick = onClick)
            .border(if (on) 2.dp else 1.dp, if (on) p.accent else p.line, look.shape(18.dp)).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(width = 76.dp, height = 52.dp).clip(look.shape(12.dp)).background(bg)) {
            if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.align(Alignment.BottomStart).padding(8.dp).size(14.dp).clip(look.round).background(accent))
            Box(Modifier.align(Alignment.TopStart).padding(8.dp).size(width = 30.dp, height = 5.dp).clip(look.bar(3.dp)).background(text.copy(alpha = 0.8f)))
        }
        Text(name, color = p.text, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

private suspend fun thumbnail(ctx: android.content.Context, spec: ThemeSpec): ImageBitmap? = withContext(Dispatchers.IO) {
    val rel = spec.background.image ?: return@withContext null
    val f = java.io.File(ThemeStore.dir(ctx, spec.id), rel).takeIf { it.isFile } ?: return@withContext null
    runCatching { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap() }.getOrNull()
}

/** About the theme in use, with its pictures and a way to remove it. Shown only while an imported theme is active. */
@Composable
fun ThemeManageCard(vm: AppViewModel, spec: ThemeSpec, onRemove: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var slot by remember { androidx.compose.runtime.mutableStateOf<ThemePicture?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val sl = slot
        if (uri != null && sl != null) vm.setThemePicture(spec.id, sl, uri)
    }
    SectionLabel("This theme")
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text(spec.name + if (spec.version.isNotBlank()) "  ·  v${spec.version}" else "", color = p.text, fontSize = 17.sp)
        if (spec.author.isNotBlank()) Text("by ${spec.author}", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        if (spec.description.isNotBlank()) Text(spec.description, color = p.textDim, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
    }
    Text("Pictures: swap any of the theme's pictures for one from your gallery.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ThemePicture.entries.forEach { sl ->
            PillButton(sl.label, { slot = sl; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, filled = false, small = true)
        }
        if (remember(vm.themeRev, ctx) { true } && ThemeStore.hasUserPicture(ctx, spec.id)) PillButton("Reset pictures", { vm.resetThemePictures(spec.id) }, filled = false, small = true)
    }
    Box(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) { PillButton("Remove this theme", onRemove, filled = false, small = true) }
}
