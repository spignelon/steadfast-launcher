package app.steadfast.launcher.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.data.themes.TitleEffect
import app.steadfast.launcher.ui.theme.LocalLook

/**
 * Text with one of a theme's title effects: a colour-split glitch edge (secondary and tertiary copies a hair either
 * side), a soft glow, or a hard shadow. [jitter] (0..1) pushes the glitch copies apart for a moment.
 */
@Composable
fun EffectText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    effect: TitleEffect = LocalLook.current.titleEffect,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = 0.sp,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    glow: Color? = null,
    split: Dp = 1.2.dp,
    jitter: Float = 0f,
    maxLines: Int = 1,
    lineHeight: TextUnit = TextUnit.Unspecified,
) {
    val look = LocalLook.current
    val base = LocalTextStyle.current
    // Wide display fonts report very tight line metrics, so a name that wraps (a long app name on the pause screen) would
    // draw its lines on top of each other. Give wrapping text a normal line height.
    val lines = if (lineHeight == TextUnit.Unspecified && maxLines > 1) fontSize * 1.2f else lineHeight
    @Composable
    fun copy(c: Color, m: Modifier = Modifier, shadow: Shadow? = null) = Text(
        text, color = c, fontSize = fontSize, fontWeight = fontWeight, letterSpacing = letterSpacing, fontFamily = fontFamily,
        maxLines = maxLines, softWrap = maxLines > 1, textAlign = textAlign, lineHeight = lines, modifier = m,
        style = if (shadow != null) base.copy(shadow = shadow) else base,
    )
    when (effect) {
        TitleEffect.GLITCH -> {
            val dx = split + 6.dp * jitter
            Box(modifier) {
                copy(look.secondary, Modifier.offset(x = -dx).alpha(0.85f))
                copy(look.tertiary, Modifier.offset(x = dx).alpha(0.75f))
                copy(color)
            }
        }
        TitleEffect.GLOW -> Box(modifier) { copy(color, shadow = Shadow(glow ?: color, Offset.Zero, 28f)) }
        TitleEffect.SHADOW -> Box(modifier) { copy(color, shadow = Shadow(glow ?: Color.Black.copy(alpha = 0.85f), Offset(4f, 4f), 0f)) }
        TitleEffect.NONE -> Box(modifier) { copy(color, shadow = glow?.let { Shadow(it, Offset.Zero, 28f) }) }
    }
}
