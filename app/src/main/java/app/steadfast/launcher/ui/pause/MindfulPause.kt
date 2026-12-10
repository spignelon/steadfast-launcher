package app.steadfast.launcher.ui.pause

import app.steadfast.launcher.ui.theme.pageBackground
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.components.GlitchText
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

    Box(
        Modifier
            .fillMaxSize()
            .pageBackground(p, Color(0xF2101015))
            // Swallow touches so nothing underneath can be tapped during the pause.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val look = LocalLook.current
            if (look.cyber) {
                Text("/// PAUSE.PROTOCOL_", color = look.cyan, fontSize = 14.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium)
                GlitchText(label.uppercase(), p.accent, 36.sp, Modifier.padding(top = 6.dp), letterSpacing = 1.sp)
                Text("DO YOU NEED TO OPEN IT?", color = p.textDim, fontSize = 14.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 4.dp))
            } else {
                Text("Do you need to open", color = p.textDim, fontSize = 16.sp)
                Text(label, color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(48.dp))

            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale }) {
                    if (look.cyber) {
                        // Three octagon rings (yellow, cyan, pink) that swell and shrink with the breath.
                        fun octagon(r: Float): androidx.compose.ui.graphics.Path = androidx.compose.ui.graphics.Path().apply {
                            for (i in 0 until 8) {
                                val a = Math.toRadians(22.5 + i * 45.0)
                                val x = center.x + (r * kotlin.math.cos(a)).toFloat()
                                val y = center.y + (r * kotlin.math.sin(a)).toFloat()
                                if (i == 0) moveTo(x, y) else lineTo(x, y)
                            }
                            close()
                        }
                        val r = size.minDimension / 2f
                        val line = 2.dp.toPx()
                        drawPath(octagon(r), p.accent.copy(alpha = 0.10f))
                        drawPath(octagon(r), p.accent, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                        drawPath(octagon(r * 0.72f), look.cyan.copy(alpha = 0.9f), style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                        drawPath(octagon(r * 0.44f), look.magenta.copy(alpha = 0.35f))
                        drawPath(octagon(r * 0.44f), look.magenta, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                    } else {
                        drawCircle(p.accent.copy(alpha = 0.10f))
                        drawCircle(p.accent.copy(alpha = 0.22f), radius = size.minDimension * 0.40f)
                        drawCircle(p.accent.copy(alpha = 0.55f), radius = size.minDimension * 0.22f)
                    }
                }
                if (done) SIcon(SIcons.Check, p.text, size = 44.dp, strokeWidth = 1.6f)
                else if (look.cyber) GlitchText(left.toString(), p.text, 64.sp)
                else Text(left.toString(), color = p.text, fontSize = 56.sp, fontWeight = FontWeight.ExtraLight)
            }
            Spacer(Modifier.height(20.dp))
            Text(
                if (look.cyber) (if (done) "/// STILL WANT IT?_" else if (inhale) "/// BREATHE IN_" else "/// BREATHE OUT_")
                else if (done) "Still want it?" else if (inhale) "Breathe in" else "Breathe out",
                color = if (look.cyber) look.cyan else p.textDim, fontSize = 16.sp, letterSpacing = if (look.cyber) 2.sp else 1.sp,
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
