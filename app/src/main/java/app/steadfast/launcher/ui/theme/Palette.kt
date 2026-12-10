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
    val Midnight = Palette(c(0x000000), c(0x0C0C14), c(0x15151D), c(0xF2F2F5), c(0x8D8D9C), c(0xFFB454), Color.Black, true)
    val Nord = Palette(c(0x2E3440), c(0x232832), c(0x3B4252), c(0xECEFF4), c(0xA3ABBA), c(0x88C0D0), Color.Black, true)
    val Dracula = Palette(c(0x282A36), c(0x1D1E27), c(0x343746), c(0xF8F8F2), c(0x9DA2C2), c(0xBD93F9), Color.Black, true)
    val Gruvbox = Palette(c(0x282828), c(0x1B1D1E), c(0x3C3836), c(0xEBDBB2), c(0xA89984), c(0xFABD2F), Color.Black, true)
    val Catppuccin = Palette(c(0x1E1E2E), c(0x11111B), c(0x313244), c(0xCDD6F4), c(0xA6ADC8), c(0xCBA6F7), Color.Black, true)
    val RosePine = Palette(c(0x191724), c(0x0F0D1A), c(0x26233A), c(0xE0DEF4), c(0x908CAA), c(0xEBBCBA), Color.Black, true)
    val Paper = Palette(c(0xF6F3EE), c(0xEAE4DA), c(0xFFFFFF), c(0x1C1B1A), c(0x75716B), c(0xC2410C), Color.White, false)
    val Sand = Palette(c(0xEFE6D6), c(0xE0D3B8), c(0xF8F1E4), c(0x2B2418), c(0x7A6C55), c(0x0F766E), Color.White, false)
    val Glass = Palette(Color.Transparent, Color.Transparent, Color(0x24FFFFFF), Color.White, Color(0xB3FFFFFF), c(0x9CC9FF), Color.Black, true, glass = true)

    /** Black, signal yellow, cyan: the game's HUD. Text is a warm off-white; dim text is a muted grey-blue. */
    val Cyberpunk = Palette(c(0x000000), c(0x050A0E), c(0x0B1014), c(0xF4F1DE), c(0x7F8B94), c(0xFCEE0A), Color.Black, true)

    fun of(preset: ThemePreset): Palette = when (preset) {
        ThemePreset.MIDNIGHT -> Midnight
        ThemePreset.NORD -> Nord
        ThemePreset.DRACULA -> Dracula
        ThemePreset.GRUVBOX -> Gruvbox
        ThemePreset.CATPPUCCIN -> Catppuccin
        ThemePreset.ROSEPINE -> RosePine
        ThemePreset.PAPER -> Paper
        ThemePreset.SAND -> Sand
        ThemePreset.GLASS -> Glass
        ThemePreset.CYBERPUNK -> Cyberpunk
        ThemePreset.MATERIAL_YOU -> Midnight // resolved with a Context in SteadfastTheme
    }

    val names = mapOf(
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
        ThemePreset.CYBERPUNK to "Cyberpunk",
    )
}

val LocalPalette = staticCompositionLocalOf { Palettes.Midnight }

@Composable
fun resolvePalette(theme: ThemeSettings): Palette {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    var p = if (theme.preset == ThemePreset.MATERIAL_YOU && Build.VERSION.SDK_INT >= 31) {
        val s = if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        Palette(s.surface, s.surfaceContainerLowest, s.surfaceContainerHigh, s.onSurface, s.onSurfaceVariant, s.primary, s.onPrimary, systemDark)
    } else Palettes.of(theme.preset)
    theme.accentOverride?.let { p = p.withAccent(Color(it.toInt())) }
    // A light theme over a photo or wallpaper would put dark text on a dimmed picture, so read as light-on-dark there.
    if (!p.dark && (theme.background == app.steadfast.launcher.model.Background.WALLPAPER || theme.background == app.steadfast.launcher.model.Background.IMAGE)) {
        p = Palette(Color.Transparent, Color.Transparent, Color(0x24FFFFFF), Color.White, Color(0xB3FFFFFF), p.accent, p.onAccent, dark = true, glass = true)
    }
    return p
}

@Composable
fun SteadfastTheme(theme: ThemeSettings, content: @Composable () -> Unit) {
    val p = resolvePalette(theme)
    val scheme = if (p.dark) {
        darkColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, onSurfaceVariant = p.textDim, outline = p.line, secondary = p.accent)
    } else {
        lightColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, onSurfaceVariant = p.textDim, outline = p.line, secondary = p.accent)
    }
    val context = LocalContext.current
    val family = remember(theme.font, theme.assetRev) { Fonts.family(theme.font, context) }
    val typography = remember(family) { Fonts.typography(family) }
    val look = when {
        theme.preset != ThemePreset.CYBERPUNK -> Looks.Soft
        theme.background == app.steadfast.launcher.model.Background.CYBER -> Looks.Cyber
        else -> Looks.CyberFlat
    }
    CompositionLocalProvider(LocalPalette provides p, LocalAppFont provides family, LocalLook provides look) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
