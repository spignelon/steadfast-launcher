package app.steadfast.launcher.ui.pause

import app.steadfast.launcher.ui.theme.pageBackground
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.components.EffectText
import app.steadfast.launcher.ui.components.ThemeLogoImage
import app.steadfast.launcher.ui.theme.rememberAnimationsOn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay

/**
 * Full-screen pause before opening an app. A slow breathing circle and a countdown; the app can only be
 * opened once the countdown ends, and "Not now" is always one tap away.
 */
@Composable
fun MindfulPause(label: String, seconds: Int, onOpen: () -> Unit, onCancel: () -> Unit) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    var left by remember { mutableIntStateOf(seconds) }
    var inhale by remember { mutableStateOf(true) }

    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) {
        while (left > 0) { delay(1000); left-- }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    LaunchedEffect(Unit) { while (true) { delay(4000); inhale = !inhale } }

    // Breathing: grow on the in-breath, shrink on the out-breath.
    val scale by animateFloatAsState(if (inhale) 1f else 0.72f, tween(4000, easing = FastOutSlowInEasing), label = "breath")
    val done = left == 0

    val look = LocalLook.current
    val spec = look.spec
    val pause = spec?.pause
    val animate = rememberAnimationsOn()
    val image = look.images["pause"]
    val spin = rememberInfiniteTransition(label = "spin")
    val turn by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(((pause?.spinSeconds ?: 24f).coerceIn(3f, 120f) * 1000).toInt(), easing = LinearEasing), RepeatMode.Restart), label = "turn")
    val pulse by spin.animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val ringColor = look.ringColor ?: p.accent
    val ring2 = if (look.custom) look.secondary else p.accent
    val ring3 = if (look.custom) look.tertiary else p.accent

    Box(
        Modifier
            .fillMaxSize()
            .pageBackground(p, Color(0xF2101015))
            // Swallow touches so nothing underneath can be tapped during the pause.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        look.images["pausebg"]?.let { bg ->
            Canvas(Modifier.fillMaxSize()) {
                val k = maxOf(size.width / bg.width, size.height / bg.height)
                val sw = (size.width / k).toInt().coerceIn(1, bg.width)
                val sh = (size.height / k).toInt().coerceIn(1, bg.height)
                drawImage(bg, androidx.compose.ui.unit.IntOffset((bg.width - sw) / 2, (bg.height - sh) / 2), androidx.compose.ui.unit.IntSize(sw, sh),
                    androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
                drawRect(Color.Black.copy(alpha = (pause?.backgroundDim ?: 0.6f).coerceIn(0f, 0.95f)))
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (look.custom && spec?.logo?.showOnPause == true && look.images["logo"] != null) {
                ThemeLogoImage(spec.logo.size.coerceAtMost(150f), 0.9f, Modifier.padding(bottom = 18.dp))
            }
            if (look.custom) {
                spec?.texts?.pauseTag?.let { Text(it, color = look.labelColor ?: p.accent, fontSize = 14.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium, fontFamily = look.displayFont) }
                EffectText(
                    if (look.titleCaps) label.uppercase() else label, look.titleColor ?: p.text, 36.sp, Modifier.padding(top = 6.dp),
                    fontWeight = FontWeight(look.titleWeight.coerceIn(100, 900)), letterSpacing = look.titleSpacing.sp, fontFamily = look.displayFont,
                    textAlign = TextAlign.Center, maxLines = 2,
                )
                Text(spec?.texts?.pauseTitle ?: "Do you need to open it?", color = p.textDim, fontSize = 15.sp, letterSpacing = if (look.titleCaps) 2.sp else 0.sp, modifier = Modifier.padding(top = 4.dp), fontFamily = look.displayFont)
            } else {
                Text("Do you need to open", color = p.textDim, fontSize = 16.sp)
                Text(label, color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(40.dp))

            Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                val ringShape = pause?.rings ?: app.steadfast.launcher.data.themes.RingShape.CIRCLE
                if (ringShape != app.steadfast.launcher.data.themes.RingShape.NONE) Canvas(Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale }) {
                    val r = size.minDimension / 2f
                    val line = 2.dp.toPx()
                    fun ring(rad: Float, c: Color, fill: Float) {
                        val path = polygon(ringShape, center, rad)
                        if (path == null) {
                            if (fill > 0f) drawCircle(c.copy(alpha = fill), rad, center)
                            drawCircle(c, rad, center, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                        } else {
                            if (fill > 0f) drawPath(path, c.copy(alpha = fill))
                            drawPath(path, c, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                        }
                    }
                    if (!look.custom) {
                        drawCircle(p.accent.copy(alpha = 0.10f))
                        drawCircle(p.accent.copy(alpha = 0.22f), radius = size.minDimension * 0.40f)
                        drawCircle(p.accent.copy(alpha = 0.55f), radius = size.minDimension * 0.22f)
                    } else {
                        ring(r, ringColor, 0.10f)
                        ring(r * 0.78f, ring2, 0f)
                        ring(r * 0.52f, ring3, 0.28f)
                    }
                }
                if (image != null) {
                    val m = when (pause?.motion) {
                        app.steadfast.launcher.data.themes.PauseMotion.ROTATE -> Modifier.graphicsLayer { rotationZ = if (animate) turn else 0f }
                        app.steadfast.launcher.data.themes.PauseMotion.PULSE -> Modifier.graphicsLayer { val k = if (animate) pulse else 1f; scaleX = k; scaleY = k }
                        app.steadfast.launcher.data.themes.PauseMotion.BREATHE -> Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                        else -> Modifier
                    }
                    androidx.compose.foundation.Image(
                        image, null, m.size((pause?.imageSize ?: 170f).dp.coerceAtMost(220.dp)),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                    )
                } else {
                    if (done) SIcon(SIcons.Check, p.text, size = 44.dp, strokeWidth = 1.6f)
                    else if (look.custom) EffectText(left.toString(), look.titleColor ?: p.text, 64.sp, fontWeight = FontWeight.Bold, fontFamily = look.displayFont)
                    else Text(left.toString(), color = p.text, fontSize = 56.sp, fontWeight = FontWeight.ExtraLight)
                }
            }
            if (image != null) {
                Spacer(Modifier.height(6.dp))
                if (done) SIcon(SIcons.Check, p.text, size = 40.dp, strokeWidth = 1.6f)
                else EffectText(left.toString(), look.titleColor ?: p.text, 48.sp, fontWeight = FontWeight.Light, fontFamily = look.displayFont)
            }
            Spacer(Modifier.height(16.dp))
            val t = spec?.texts
            Text(
                if (done) t?.stillWant ?: "Still want it?" else if (inhale) t?.breatheIn ?: "Breathe in" else t?.breatheOut ?: "Breathe out",
                color = if (look.custom) look.labelColor ?: p.textDim else p.textDim, fontSize = 16.sp,
                letterSpacing = if (look.custom && look.labelCaps) 2.sp else 1.sp, fontFamily = look.displayFont,
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PillButton("Not now", onCancel, Modifier.fillMaxWidth())
            PillButton(
                if (done) "Open $label" else "Open in $left",
                onOpen, Modifier.fillMaxWidth().alpha(if (done) 1f else 0.6f), filled = false, enabled = done,
            )
        }
    }
}

/** The outline points of a ring shape, or null for a circle. */
private fun polygon(shape: app.steadfast.launcher.data.themes.RingShape, c: androidx.compose.ui.geometry.Offset, r: Float): androidx.compose.ui.graphics.Path? {
    val n = when (shape) {
        app.steadfast.launcher.data.themes.RingShape.OCTAGON -> 8
        app.steadfast.launcher.data.themes.RingShape.SQUARE -> 4
        else -> return null
    }
    val start = if (n == 8) 22.5 else 45.0
    return androidx.compose.ui.graphics.Path().apply {
        for (i in 0 until n) {
            val a = Math.toRadians(start + i * 360.0 / n)
            val x = c.x + (r * kotlin.math.cos(a)).toFloat()
            val y = c.y + (r * kotlin.math.sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
