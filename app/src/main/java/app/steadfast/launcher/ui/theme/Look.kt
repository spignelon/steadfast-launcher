package app.steadfast.launcher.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.data.themes.ButtonShape
import app.steadfast.launcher.data.themes.Corners
import app.steadfast.launcher.data.themes.DotShape
import app.steadfast.launcher.data.themes.FrameSpec
import app.steadfast.launcher.data.themes.FrameStyle
import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.data.themes.TitleEffect
import app.steadfast.launcher.data.themes.TitleRule

/** One panel or button style with its colours already worked out. */
@Immutable
class ResolvedFrame(
    val style: FrameStyle,
    val fill: Color?,
    val border: Color,
    val borderWidth: Dp,
    val accent: Color,
    val glow: Color,
    val glowRadius: Dp,
    val tick: Dp,
    val image: ImageBitmap?,
    val imageActive: ImageBitmap?,
    val slice: List<Int>,
    val scale: Float,
    val pixelated: Boolean,
    val textColor: Color?,
    val textShadow: Boolean,
    val inset: Dp,
) {
    val isImage: Boolean get() = style == FrameStyle.IMAGE && image != null

    companion object {
        val None = ResolvedFrame(FrameStyle.NONE, null, Color.Transparent, 1.dp, Color.Transparent, Color.Transparent, 10.dp, 20.dp,
            null, null, listOf(8, 8, 8, 8), 1f, false, null, false, 0.dp)
    }
}

/**
 * How shapes, frames, labels and a few state colours look in the current theme. Screens ask the Look for a shape
 * or frame instead of hard-coding rounded corners, so an imported theme restyles every screen from one place.
 * For the built-in themes [spec] is null and everything is the normal soft look.
 */
@Immutable
class Look(
    val spec: ThemeSpec? = null,
    /** Destructive actions and errors. */
    val danger: Color = Color(0xFFFF6B6B),
    val secondary: Color = Color(0xFF60A5FA),
    val tertiary: Color = Color(0xFFE879F9),
    val panel: ResolvedFrame = ResolvedFrame.None,
    val button: ResolvedFrame = ResolvedFrame.None,
    val labelColor: Color? = null,
    val titleColor: Color? = null,
    val cardTitleColor: Color? = null,
    /** Set only when the theme's own font is in use. */
    val displayFont: FontFamily? = null,
    val clockFont: FontFamily? = null,
    val clockColor: Color? = null,
    val clockGlow: Color? = null,
    val dateColor: Color? = null,
    val ringColor: Color? = null,
    val images: Map<String, ImageBitmap> = emptyMap(),
    /** True when the wallpaper, logo and particles of the theme are switched on (Background = Theme). */
    val scene: Boolean = false,
) {
    /** Square-ish themes use mitred, square-capped line art and butt-ended rings. */
    val squareish: Boolean get() = spec != null && corners != Corners.ROUND

    /** An imported theme is in use. */
    val custom: Boolean get() = spec != null
    private val corners = spec?.shape?.corners ?: Corners.ROUND
    private val radius = spec?.shape?.radius ?: 1f
    private val buttons = spec?.shape?.buttons ?: ButtonShape.PILL
    private val dots = spec?.shape?.dots ?: DotShape.CIRCLE
    private val type get() = spec?.type

    val labelCaps: Boolean get() = type?.labelCaps ?: false
    val labelPrefix: String get() = type?.labelPrefix ?: ""
    val labelSuffix: String get() = type?.labelSuffix ?: ""
    val titleCaps: Boolean get() = type?.titleCaps ?: false
    val titleEffect: TitleEffect get() = type?.titleEffect ?: TitleEffect.NONE
    val titleRule: TitleRule get() = type?.titleRule ?: TitleRule.NONE
    val titleWeight: Int get() = type?.titleWeight ?: 300
    val titleSize: Int get() = type?.titleSize ?: 34
    val titleSpacing: Float get() = type?.letterSpacing ?: 0f
    val buttonCaps: Boolean get() = type?.buttonCaps ?: false
    val buttonSpacing: Float get() = type?.buttonSpacing ?: 0f
    val buttonWeight: Int get() = type?.buttonWeight ?: 500

    /** A card or field with corner radius [r]: rounded, or cut like the theme asks. */
    fun shape(r: Dp): Shape = when (corners) {
        Corners.ROUND -> RoundedCornerShape(r * radius)
        Corners.CUT -> Chamfer(maxOf(6.dp, r * 0.6f * radius))
        Corners.CUT4 -> Chamfer(maxOf(5.dp, r * 0.5f * radius), all = true)
        Corners.SHARP -> RectangleShape
    }

    /** Buttons and chips: a pill, cut bar, square or rounded box. */
    val pill: Shape = when (buttons) {
        ButtonShape.PILL -> RoundedCornerShape(50)
        ButtonShape.CUT -> Chamfer(10.dp, all = corners == Corners.CUT4)
        ButtonShape.SQUARE -> RectangleShape
        ButtonShape.ROUND -> RoundedCornerShape(12.dp * radius)
    }

    /** Round icon buttons, swatches and dots. */
    val round: Shape = when (dots) {
        DotShape.CIRCLE -> CircleShape
        DotShape.SQUARE -> RectangleShape
        DotShape.OCTAGON -> CutCornerShape(30)
    }

    /** Top corners of a bottom sheet. */
    val sheet: Shape = when (corners) {
        Corners.ROUND -> RoundedCornerShape(topStart = 28.dp * radius, topEnd = 28.dp * radius)
        Corners.CUT -> Chamfer(18.dp, top = true)
        Corners.CUT4 -> Chamfer(14.dp, top = true, all = true)
        Corners.SHARP -> RectangleShape
    }

    /** A thin bar (progress, handles). Sharp when the theme's corners are not round. */
    fun bar(r: Dp): Shape = if (corners == Corners.ROUND) RoundedCornerShape(r) else RoundedCornerShape(0.dp)
}

val LocalLook = staticCompositionLocalOf { Look() }

/** Corners cut at 45 degrees: top-left and bottom-right (or all four with [all]); [top] leaves the bottom square. */
class Chamfer(private val cut: Dp, private val top: Boolean = false, private val all: Boolean = false) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { cut.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(c, 0f)
            if (all) { lineTo(w - c, 0f); lineTo(w, c) } else lineTo(w, 0f)
            if (top) lineTo(w, h)
            else if (all) { lineTo(w, h - c); lineTo(w - c, h); lineTo(c, h); lineTo(0f, h - c) }
            else { lineTo(w, h - c); lineTo(w - c, h) }
            if (top) lineTo(0f, h) else if (!all) lineTo(0f, h)
            lineTo(0f, c)
            close()
        }
        return Outline.Generic(path)
    }
}

/** Colour from "#RGB", "#RRGGBB" or "#AARRGGBB"; null if it isn't one. */
fun parseColor(s: String?): Color? {
    val t = s?.trim()?.removePrefix("#") ?: return null
    val v = t.toLongOrNull(16) ?: return null
    return when (t.length) {
        3 -> Color(0xFF000000 or ((t[0].digitToInt(16) * 17L) shl 16) or ((t[1].digitToInt(16) * 17L) shl 8) or (t[2].digitToInt(16) * 17L))
        6 -> Color(0xFF000000 or v)
        8 -> Color(v)
        else -> null
    }
}
