package app.steadfast.launcher.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.ui.theme.Fonts
import app.steadfast.launcher.ui.theme.LocalLook

/**
 * Text with the colour-split edge the Cyberpunk theme uses: a magenta and a cyan copy sit a hair either side
 * of the real text. [jitter] (0..1) pushes them further apart for a moment, for the short glitch on the clock.
 */
@Composable
fun GlitchText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Bold,
    letterSpacing: TextUnit = 0.sp,
    fontFamily: FontFamily = Fonts.hud(),
    split: Dp = 1.2.dp,
    jitter: Float = 0f,
) {
    val look = LocalLook.current
    val dx = split + 6.dp * jitter
    Box(modifier) {
        Text(text, color = look.magenta, fontSize = fontSize, fontWeight = fontWeight, letterSpacing = letterSpacing, fontFamily = fontFamily, maxLines = 1, softWrap = false,
            modifier = Modifier.offset(x = -dx).alpha(0.85f))
        Text(text, color = look.cyan, fontSize = fontSize, fontWeight = fontWeight, letterSpacing = letterSpacing, fontFamily = fontFamily, maxLines = 1, softWrap = false,
            modifier = Modifier.offset(x = dx).alpha(0.75f))
        Text(text, color = color, fontSize = fontSize, fontWeight = fontWeight, letterSpacing = letterSpacing, fontFamily = fontFamily, maxLines = 1, softWrap = false)
    }
}
