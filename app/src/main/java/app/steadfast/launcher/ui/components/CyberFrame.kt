package app.steadfast.launcher.ui.components

import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette

/**
 * The Cyberpunk panel edge: a thin outline plus two bright corner ticks (top-right and bottom-left) like the
 * game's HUD frames. Does nothing in the other themes.
 */
@Composable
fun Modifier.cyberFrame(shape: Shape, tick: Dp = 22.dp, bottomTick: Boolean = true): Modifier {
    val look = LocalLook.current
    if (!look.cyber) return this
    val p = LocalPalette.current
    return this
        .border(1.dp, p.accent.copy(alpha = 0.40f), shape)
        .drawWithContent {
            drawContent()
            val t = tick.toPx()
            val w = 2.5.dp.toPx()
            drawLine(p.accent, Offset(size.width - t, w / 2), Offset(size.width, w / 2), strokeWidth = w)
            if (bottomTick) drawLine(look.cyan, Offset(0f, size.height - w / 2), Offset(t, size.height - w / 2), strokeWidth = w)
        }
}
