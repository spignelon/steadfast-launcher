package app.steadfast.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.data.themes.FrameSpec
import app.steadfast.launcher.data.themes.ThemeSpec

private fun Color.lum(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** The palette an imported theme asks for. Missing colours are worked out from the ones given. */
fun paletteOf(spec: ThemeSpec): Palette {
    val c = spec.colors
    val bg = parseColor(c.background) ?: Color.Black
    val dark = c.dark
    val text = parseColor(c.text) ?: if (dark) Color(0xFFF2F2F5) else Color(0xFF1C1B1A)
    val accent = parseColor(c.accent) ?: Color(0xFFFFB454)
    return Palette(
        bg = bg,
        bgEnd = parseColor(c.backgroundEnd) ?: bg,
        surface = parseColor(c.surface) ?: if (dark) lerp(bg, Color.White, 0.07f) else Color.White,
        text = text,
        textDim = parseColor(c.textDim) ?: lerp(text, bg, 0.45f),
        accent = accent,
        onAccent = parseColor(c.onAccent) ?: if (accent.lum() > 0.5f) Color.Black else Color.White,
        dark = dark,
    )
}

/** Resolves a colour written as hex or as a role name (accent, secondary, tertiary, text, textDim, background, surface, danger). */
class Roles(private val p: Palette, val secondary: Color, val tertiary: Color, val danger: Color) {
    fun color(s: String?, fallback: Color): Color = when (s?.trim()) {
        null, "" -> fallback
        "accent" -> p.accent
        "secondary" -> secondary
        "tertiary" -> tertiary
        "text" -> p.text
        "textDim" -> p.textDim
        "background" -> p.bg
        "surface" -> p.surface
        "danger" -> danger
        "onAccent" -> p.onAccent
        else -> parseColor(s) ?: fallback
    }
    fun colorOrNull(s: String?): Color? = if (s.isNullOrBlank()) null else color(s, Color.Unspecified).takeIf { it != Color.Unspecified }
}

private fun frame(f: FrameSpec, r: Roles, p: Palette, images: Map<String, ImageBitmap>, key: String): ResolvedFrame {
    val border = r.color(f.border, p.accent)
    return ResolvedFrame(
        style = f.style,
        fill = r.colorOrNull(f.fill),
        border = border,
        borderWidth = f.borderWidth.coerceIn(0.5f, 6f).dp,
        accent = r.color(f.accent, r.secondary),
        glow = r.color(f.glow, border),
        glowRadius = f.glowRadius.coerceIn(2f, 30f).dp,
        tick = f.tick.coerceIn(6f, 60f).dp,
        image = images[key],
        imageActive = images["$key-active"],
        slice = f.slice.let { if (it.size == 4) it.map { v -> v.coerceAtLeast(0) } else listOf(8, 8, 8, 8) },
        scale = f.scale.coerceIn(0.25f, 8f),
        pixelated = f.pixelated,
        textColor = r.colorOrNull(f.textColor),
        textShadow = f.textShadow,
        inset = f.inset.coerceIn(0f, 40f).dp,
    )
}

/**
 * The Look of an imported theme. [fontIsTheme] says whether the theme's own font is chosen, and [scene] whether
 * its wallpaper, logo and particles are switched on; the shape, frame and label styling always follow the theme.
 */
fun buildLook(
    spec: ThemeSpec,
    p: Palette,
    images: Map<String, ImageBitmap>,
    display: FontFamily?,
    clock: FontFamily?,
    scene: Boolean,
): Look {
    val c = spec.colors
    val secondary = parseColor(c.secondary) ?: p.accent
    val tertiary = parseColor(c.tertiary) ?: secondary
    val danger = parseColor(c.danger) ?: Color(0xFFFF6B6B)
    val r = Roles(p, secondary, tertiary, danger)
    val t = spec.type
    val cl = spec.clock
    return Look(
        spec = spec,
        danger = danger, secondary = secondary, tertiary = tertiary,
        panel = frame(spec.panel, r, p, images, "panel"),
        button = frame(spec.button, r, p, images, "button"),
        labelColor = r.colorOrNull(t.labelColor),
        titleColor = r.colorOrNull(t.titleColor),
        cardTitleColor = r.colorOrNull(t.cardTitleColor),
        displayFont = display, clockFont = clock,
        clockColor = r.colorOrNull(cl.color),
        clockGlow = if (cl.glow > 0f) r.color(cl.glowColor ?: cl.color, p.accent) else null,
        dateColor = r.colorOrNull(cl.dateColor),
        ringColor = r.colorOrNull(spec.pause.ringColor),
        images = images, scene = scene,
    )
}
