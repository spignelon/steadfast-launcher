package app.steadfast.launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.data.themes.Direction
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.rememberAnimationsOn
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The theme's logo picture at its chosen width, or nothing when the theme has none. */
@Composable
fun ThemeLogoImage(widthDp: Float, opacity: Float, modifier: Modifier = Modifier) {
    val img = LocalLook.current.images["logo"] ?: return
    Image(
        img, contentDescription = null, alpha = opacity.coerceIn(0f, 1f), filterQuality = FilterQuality.Medium,
        modifier = modifier.width(widthDp.coerceIn(30f, 420f).dp).aspectRatio(img.width.toFloat() / img.height),
    )
}

private class Mote(val x: Float, val y: Float, val size: Float, val speed: Float, val phase: Float, val spin: Float)

/**
 * A few small pictures drifting over the home screen (petals, embers, rain...). Positions are worked out from
 * the clock each frame, so there is no per-particle state; with system animations off it draws them still.
 */
@Composable
fun ParticleLayer(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val spec = look.spec?.effects?.particles ?: return
    val sprite = look.images["particle"] ?: return
    val animate = rememberAnimationsOn()
    val motes = remember(spec) {
        val r = Random(42)
        List(spec.count.coerceIn(1, 40)) {
            Mote(r.nextFloat(), r.nextFloat(), spec.minSize + (spec.maxSize - spec.minSize).coerceAtLeast(0f) * r.nextFloat(),
                0.6f + 0.8f * r.nextFloat(), r.nextFloat() * (2 * PI).toFloat(), if (r.nextBoolean()) 1f else -1f)
        }
    }
    var nanos by remember { mutableLongStateOf(0L) }
    if (animate) LaunchedEffect(Unit) {
        var start = -1L
        while (true) androidx.compose.runtime.withFrameNanos { now -> if (start < 0) start = now; nanos = now - start }
    }
    Canvas(modifier.fillMaxSize()) {
        val sec = nanos / 1e9f
        val w = size.width
        val h = size.height
        val d = density
        for (m in motes) {
            val v = 0.045f * spec.speed * m.speed
            val t = (m.y + sec * v * if (spec.direction == Direction.DRIFT) 0.35f else 1f)
            val f = t - kotlin.math.floor(t)
            val fy = if (spec.direction == Direction.UP) 1f - f else f
            val swayDp = if (spec.direction == Direction.DRIFT) spec.sway * 1.8f else spec.sway
            val x = m.x * w + sin(sec * 0.8f * m.speed + m.phase) * swayDp * d
            val y = fy * (h + m.size * d * 2) - m.size * d
            val s = (m.size * d).toInt().coerceAtLeast(2)
            val edge = (minOf(fy, 1f - fy) * 7f).coerceIn(0f, 1f)
            rotate(spec.spin * m.spin * sec + m.phase * 57f * (if (spec.spin == 0f) 0f else 1f), pivot = Offset(x, y)) {
                drawImage(sprite, IntOffset.Zero, IntSize(sprite.width, sprite.height), IntOffset((x - s / 2f).toInt(), (y - s / 2f).toInt()), IntSize(s, s),
                    alpha = (spec.opacity * edge).coerceIn(0f, 1f), filterQuality = FilterQuality.Medium)
            }
        }
    }
}
