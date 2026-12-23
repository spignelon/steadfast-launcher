package app.steadfast.launcher.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.data.themes.ThemeStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import app.steadfast.launcher.model.ThemeSettings

@Immutable
class Palette(
    val bg: Color,
    val bgEnd: Color,
    val surface: Color,
    val text: Color,
    val textDim: Color,
    val accent: Color,
    val onAccent: Color,
    val dark: Boolean,
    val glass: Boolean = false,
) {
    /** A hairline colour for dividers / outlines. */
    val line: Color get() = text.copy(alpha = 0.10f)
    fun withAccent(c: Color) = Palette(bg, bgEnd, surface, text, textDim, c, if (c.luminance() > 0.5f) Color.Black else Color.White, dark, glass)
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private fun c(hex: Long) = Color(0xFF000000 or hex)

object Palettes {
    // The livelier dark family: a deep coloured background that fades to a richer shade, plus one bright accent.
    val Ocean = Palette(c(0x041224), c(0x0A2D5C), c(0x0F2A4D), c(0xF1F7FF), c(0x9DB8DC), c(0x4DA8FF), c(0x04101F), true)
    val Indigo = Palette(c(0x0A0A1F), c(0x1B1553), c(0x1C1B45), c(0xF4F3FF), c(0xA6A3D6), c(0x8F7CFF), c(0x0A0A1F), true)
    val CyanNight = Palette(c(0x06121C), c(0x0E3A4A), c(0x12303F), c(0xEFFAFF), c(0x9CC0CE), c(0x2FD3F0), c(0x031317), true)
    val Aurora = Palette(c(0x04131A), c(0x0B3A40), c(0x10303A), c(0xEFFBFA), c(0x95C2C4), c(0x2EE6C2), c(0x031614), true)
    val Ember = Palette(c(0x150708), c(0x3A0E18), c(0x2B1218), c(0xFFF3F1), c(0xD0A3A1), c(0xFF6A55), c(0x1A0505), true)
    val NeonRose = Palette(c(0x12061A), c(0x3A0F3F), c(0x2C1238), c(0xFFF2FA), c(0xCDA3C6), c(0xFF55A8), c(0x1A0511), true)
    // The minimal family: no accent colour but the text colour itself (Ink & Sage adds one muted green).
    val MonoBlack = Palette(c(0x000000), c(0x0B0B0B), c(0x141414), c(0xF4F4F4), c(0x8C8C8C), c(0xF4F4F4), Color.Black, true)
    val Graphite = Palette(c(0x17181A), c(0x101113), c(0x222427), c(0xECEDEE), c(0x8E9298), c(0xECEDEE), c(0x17181A), true)
    val InkSage = Palette(c(0x0B0D0C), c(0x070908), c(0x161A18), c(0xEEF1EE), c(0x8A938C), c(0xA9BFA8), c(0x0B0D0C), true)
    val PaperWhite = Palette(c(0xFAFAFA), c(0xEFEFEF), c(0xFFFFFF), c(0x111111), c(0x686868), c(0x111111), Color.White, false)
    val Fog = Palette(c(0xECEEF0), c(0xE0E3E6), c(0xFFFFFF), c(0x14181C), c(0x5B636B), c(0x2B3640), Color.White, false)
    val Bone = Palette(c(0xF2F0EB), c(0xE8E5DE), c(0xFBFAF7), c(0x1B1A18), c(0x66625B), c(0x1B1A18), c(0xF2F0EB), false)
    val Midnight = Palette(c(0x000000), c(0x0C0C14), c(0x15151D), c(0xF2F2F5), c(0x8D8D9C), c(0xFFB454), Color.Black, true)
    val Nord = Palette(c(0x2E3440), c(0x232832), c(0x3B4252), c(0xECEFF4), c(0xA3ABBA), c(0x88C0D0), Color.Black, true)
    val Dracula = Palette(c(0x282A36), c(0x1D1E27), c(0x343746), c(0xF8F8F2), c(0x9DA2C2), c(0xBD93F9), Color.Black, true)
    val Gruvbox = Palette(c(0x282828), c(0x1B1D1E), c(0x3C3836), c(0xEBDBB2), c(0xA89984), c(0xFABD2F), Color.Black, true)
    val Catppuccin = Palette(c(0x1E1E2E), c(0x11111B), c(0x313244), c(0xCDD6F4), c(0xA6ADC8), c(0xCBA6F7), Color.Black, true)
    val RosePine = Palette(c(0x191724), c(0x0F0D1A), c(0x26233A), c(0xE0DEF4), c(0x908CAA), c(0xEBBCBA), Color.Black, true)
    val Paper = Palette(c(0xF6F3EE), c(0xEAE4DA), c(0xFFFFFF), c(0x1C1B1A), c(0x75716B), c(0xC2410C), Color.White, false)
    val Sand = Palette(c(0xEFE6D6), c(0xE0D3B8), c(0xF8F1E4), c(0x2B2418), c(0x7A6C55), c(0x0F766E), Color.White, false)
    val Glass = Palette(Color.Transparent, Color.Transparent, Color(0x24FFFFFF), Color.White, Color(0xB3FFFFFF), c(0x9CC9FF), Color.Black, true, glass = true)


    fun of(preset: ThemePreset): Palette = when (preset) {
        ThemePreset.OCEAN -> Ocean
        ThemePreset.INDIGO -> Indigo
        ThemePreset.CYAN_NIGHT -> CyanNight
        ThemePreset.AURORA -> Aurora
        ThemePreset.EMBER -> Ember
        ThemePreset.NEON_ROSE -> NeonRose
        ThemePreset.MONO_BLACK -> MonoBlack
        ThemePreset.GRAPHITE -> Graphite
        ThemePreset.INK_SAGE -> InkSage
        ThemePreset.PAPER_WHITE -> PaperWhite
        ThemePreset.FOG -> Fog
        ThemePreset.BONE -> Bone
        ThemePreset.MIDNIGHT -> Midnight
        ThemePreset.NORD -> Nord
        ThemePreset.DRACULA -> Dracula
        ThemePreset.GRUVBOX -> Gruvbox
        ThemePreset.CATPPUCCIN -> Catppuccin
        ThemePreset.ROSEPINE -> RosePine
        ThemePreset.PAPER -> Paper
        ThemePreset.SAND -> Sand
        ThemePreset.GLASS -> Glass
        ThemePreset.MATERIAL_YOU -> Ocean // resolved with a Context in SteadfastTheme
    }

    val names = mapOf(
        ThemePreset.OCEAN to "Ocean",
        ThemePreset.INDIGO to "Indigo",
        ThemePreset.CYAN_NIGHT to "Cyan Night",
        ThemePreset.AURORA to "Aurora",
        ThemePreset.EMBER to "Ember",
        ThemePreset.NEON_ROSE to "Neon Rose",
        ThemePreset.MONO_BLACK to "Mono Black",
        ThemePreset.GRAPHITE to "Graphite",
        ThemePreset.INK_SAGE to "Ink & Sage",
        ThemePreset.PAPER_WHITE to "Paper White",
        ThemePreset.FOG to "Fog",
        ThemePreset.BONE to "Bone",
        ThemePreset.MIDNIGHT to "Midnight",
        ThemePreset.NORD to "Nord",
        ThemePreset.DRACULA to "Dracula",
        ThemePreset.GRUVBOX to "Gruvbox",
        ThemePreset.CATPPUCCIN to "Catppuccin",
        ThemePreset.ROSEPINE to "Rosé Pine",
        ThemePreset.PAPER to "Paper",
        ThemePreset.SAND to "Sand",
        ThemePreset.GLASS to "Glass",
        ThemePreset.MATERIAL_YOU to "Material You",
    )
}

val LocalPalette = staticCompositionLocalOf { Palettes.Ocean }

/** The colours a built-in preset has on this phone: Material You takes them from the phone's wallpaper (Android 12+). */
@Composable
fun previewPalette(preset: ThemePreset): Palette {
    if (preset != ThemePreset.MATERIAL_YOU || Build.VERSION.SDK_INT < 31) return Palettes.of(preset)
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val s = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return Palette(s.surface, s.surfaceContainerLowest, s.surfaceContainerHigh, s.onSurface, s.onSurfaceVariant, s.primary, s.onPrimary, dark)
}

@Composable
fun resolvePalette(theme: ThemeSettings, custom: ThemeSpec? = null): Palette {
    var p = if (custom != null) paletteOf(custom)
    else previewPalette(theme.preset)
    theme.accentOverride?.let { p = p.withAccent(Color(it.toInt())) }
    // A light theme over a photo or wallpaper would put dark text on a dimmed picture, so read as light-on-dark there.
    if (custom == null && !p.dark && (theme.background == app.steadfast.launcher.model.Background.WALLPAPER || theme.background == app.steadfast.launcher.model.Background.IMAGE)) {
        p = Palette(Color.Transparent, Color.Transparent, Color(0x24FFFFFF), Color.White, Color(0xB3FFFFFF), p.accent, p.onAccent, dark = true, glass = true)
    }
    return p
}

/** The pictures of one imported theme, tagged with which theme and revision they belong to so stale ones are never shown. */
private class LoadedImages(val id: String, val rev: Int, val map: Map<String, ImageBitmap>)

@Composable
fun SteadfastTheme(theme: ThemeSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val custom = remember(theme.customTheme, theme.assetRev) { theme.customTheme?.let { ThemeStore.spec(context, it) } }
    val p = resolvePalette(theme, custom)
    val scheme = if (p.dark) {
        darkColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, onSurfaceVariant = p.textDim, outline = p.line, secondary = p.accent)
    } else {
        lightColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, onSurfaceVariant = p.textDim, outline = p.line, secondary = p.accent)
    }
    val loaded by produceState<LoadedImages?>(null, custom?.id, theme.assetRev) {
        value = custom?.let { LoadedImages(it.id, theme.assetRev, ThemeStore.loadImages(context, it)) }
    }
    val images = loaded?.takeIf { it.id == custom?.id && it.rev == theme.assetRev }?.map ?: emptyMap()
    val themeFont = custom != null && theme.font == AppFont.THEME
    val bodyFont = remember(custom, theme.font, theme.assetRev) {
        if (themeFont) Fonts.fromFile(ThemeStore.fontFile(context, custom!!, custom.fonts.body)) else null
    }
    val displayFont = remember(custom, theme.font, theme.assetRev) {
        if (themeFont) Fonts.fromFile(ThemeStore.fontFile(context, custom!!, custom.fonts.display ?: custom.fonts.body)) else null
    }
    val clockFont = remember(custom, theme.assetRev) {
        custom?.let { Fonts.fromFile(ThemeStore.fontFile(context, it, it.fonts.clock ?: it.fonts.display ?: it.fonts.body)) }
    }
    val family = remember(theme.font, theme.assetRev, bodyFont) { bodyFont ?: Fonts.family(theme.font, context) }
    val typography = remember(family) { Fonts.typography(family) }
    val look = remember(custom, p, images, displayFont, clockFont, theme.background) {
        if (custom == null) Look() else buildLook(custom, p, images, displayFont, clockFont, scene = theme.background == Background.THEME)
    }
    CompositionLocalProvider(LocalPalette provides p, LocalAppFont provides family, LocalLook provides look) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
