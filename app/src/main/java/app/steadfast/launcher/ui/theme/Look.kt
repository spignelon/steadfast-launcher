package app.steadfast.launcher.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * How shapes and a few state colours look in the current theme. Screens ask the Look for a shape instead of
 * hard-coding rounded corners, so a theme can restyle everything from one place.
 */
@Immutable
class Look(
    val cyber: Boolean,
    /** Destructive actions and errors. */
    val danger: Color,
    val cyan: Color,
    val magenta: Color,
    /** Whether full-screen pages wear the neon-grid backdrop (only when the Neon grid background is chosen). */
    val grid: Boolean = false,
) {
    /** A card or field with corner radius [r] (rounded), or the game's cut corners (cyber). */
    fun shape(r: Dp): Shape = if (cyber) Chamfer(maxOf(6.dp, r * 0.6f)) else RoundedCornerShape(r)

    /** A fully rounded pill (soft) or a chamfered bar (cyber). */
    val pill: Shape = if (cyber) Chamfer(10.dp) else RoundedCornerShape(50)

    /** A round button or dot (soft) or a small cut-corner square (cyber). */
    val round: Shape = if (cyber) CutCornerShape(30) else CircleShape

    /** Top corners of a bottom sheet. */
    val sheet: Shape = if (cyber) Chamfer(18.dp, top = true) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    /** A thin bar (progress, handles). Sharp in cyber. */
    fun bar(r: Dp): Shape = if (cyber) RoundedCornerShape(0.dp) else RoundedCornerShape(r)
}

object Looks {
    val Soft = Look(cyber = false, danger = Color(0xFFFF6B6B), cyan = Color(0xFF60A5FA), magenta = Color(0xFFE879F9))
    val Cyber = Look(cyber = true, danger = Color(0xFFFE1038), cyan = Color(0xFF00F0FF), magenta = Color(0xFFFF2A6D), grid = true)
    val CyberFlat = Look(cyber = true, danger = Color(0xFFFE1038), cyan = Color(0xFF00F0FF), magenta = Color(0xFFFF2A6D), grid = false)
}

val LocalLook = staticCompositionLocalOf { Looks.Soft }

/** Top-left and bottom-right corners cut at 45 degrees, the shape the game's panels and buttons use. */
class Chamfer(private val cut: Dp, private val top: Boolean = false) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { cut.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(c, 0f)
            lineTo(w, 0f)
            if (top) lineTo(w, h) else { lineTo(w, h - c); lineTo(w - c, h) }
            lineTo(0f, h)
            lineTo(0f, c)
            close()
        }
        return Outline.Generic(path)
    }
}
