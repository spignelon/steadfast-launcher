package app.steadfast.launcher.ui.home

import app.steadfast.launcher.data.WordClock
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.size
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import app.steadfast.launcher.model.ClockStyle
import app.steadfast.launcher.model.HAlign
import app.steadfast.launcher.model.HomeSettings
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.rememberAnimationsOn
import app.steadfast.launcher.ui.components.EffectText
import app.steadfast.launcher.data.themes.ClockKind
import app.steadfast.launcher.data.themes.TitleEffect
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/** Current time, ticking only while the screen is visible, aligned to the minute (or second). */
@Composable
fun rememberNow(seconds: Boolean): State<ZonedDateTime> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember { mutableStateOf(ZonedDateTime.now()) }
    DisposableEffect(context) {
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                TimeZone.setDefault(null)
                state.value = ZonedDateTime.now()
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, r, IntentFilter(Intent.ACTION_TIMEZONE_CHANGED).apply { addAction(Intent.ACTION_TIME_CHANGED) },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(r) }
    }
    LaunchedEffect(seconds, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now()
                state.value = now
                val ms = System.currentTimeMillis()
                delay((if (seconds) 1000 - ms % 1000 else 60_000 - ms % 60_000) + 8)
            }
        }
    }
    return state
}

/** A minimal analog face: twelve ticks, two hands, an optional second hand in the accent colour. */
@Composable
private fun AnalogClock(hour: Int, minute: Int, second: Int, showSeconds: Boolean) {
    val p = LocalPalette.current
    val description = WordClock.text(hour, minute)
    androidx.compose.foundation.Canvas(
        Modifier.size(210.dp).padding(vertical = 4.dp)
            .semantics { contentDescription = "Clock: $description" },
    ) {
        val r = size.minDimension / 2f
        val c = center
        fun dir(deg: Double) = Offset(kotlin.math.cos(Math.toRadians(deg - 90)).toFloat(), kotlin.math.sin(Math.toRadians(deg - 90)).toFloat())
        for (i in 0 until 12) {
            val d = dir(i * 30.0)
            val major = i % 3 == 0
            drawLine(
                if (major) p.text else p.textDim, c + d * (r * if (major) 0.84f else 0.9f), c + d * r,
                strokeWidth = (if (major) 3.dp else 1.5.dp).toPx(), cap = StrokeCap.Round,
            )
        }
        val hourDeg = ((hour % 12) + minute / 60.0) * 30
        val minDeg = (minute + second / 60.0) * 6
        drawLine(p.text, c, c + dir(hourDeg) * (r * 0.5f), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(p.text, c, c + dir(minDeg) * (r * 0.74f), strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round)
        if (showSeconds) drawLine(p.accent, c, c + dir(second * 6.0) * (r * 0.8f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(p.accent, radius = 5.dp.toPx(), center = c)
    }
}

/**
 * Keeps the time on one line on any screen: it is measured at its natural width and, only when that is wider than the
 * space available (narrow phone, large system font, a theme's big clock), drawn scaled down to fit.
 */
internal fun Modifier.shrinkToFit(): Modifier = layout { measurable, constraints ->
    val content = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val scale = if (content.width > constraints.maxWidth) constraints.maxWidth / content.width.toFloat() else 1f
    layout((content.width * scale).toInt(), (content.height * scale).toInt()) {
        content.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

private fun HAlign.horizontal(): Alignment.Horizontal = when (this) {
    HAlign.START -> Alignment.Start
    HAlign.CENTER -> Alignment.CenterHorizontally
    HAlign.END -> Alignment.End
}

private fun HAlign.textAlign(): TextAlign = when (this) {
    HAlign.START -> TextAlign.Start
    HAlign.CENTER -> TextAlign.Center
    HAlign.END -> TextAlign.End
}

private fun ClockKind.style(): ClockStyle = when (this) {
    ClockKind.THIN -> ClockStyle.THIN
    ClockKind.BOLD -> ClockStyle.BOLD_STACK
    ClockKind.MONO -> ClockStyle.MONO
    ClockKind.ANALOG -> ClockStyle.ANALOG
    ClockKind.WORDS -> ClockStyle.WORDS
    ClockKind.HUD -> ClockStyle.HUD
}

@Composable
fun ClockHeader(
    home: HomeSettings,
    onClockClick: () -> Unit,
    onDateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val context = LocalContext.current
    val now by rememberNow(home.showSeconds)
    val is24 = home.use24h ?: DateFormat.is24HourFormat(context)
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val align = home.align
    val hh = now.format(DateTimeFormatter.ofPattern(if (is24) "HH" else "hh", locale))
    val mm = now.format(DateTimeFormatter.ofPattern("mm", locale))
    val ss = now.format(DateTimeFormatter.ofPattern("ss", locale))
    val ampm = if (is24) "" else now.format(DateTimeFormatter.ofPattern("a", locale)).uppercase()
    val hNoPad = if (is24) hh else hh.trimStart('0').ifEmpty { "12" }

    // "Theme" clock: the imported theme picks the layout, and may add its own font, colour and glow.
    val spec = look.spec
    val themed = home.clockStyle == ClockStyle.THEME && spec != null
    val style = if (themed) spec!!.clock.style.style() else if (home.clockStyle == ClockStyle.THEME) ClockStyle.THIN else home.clockStyle
    val timeColor = if (themed) look.clockColor ?: p.text else p.text
    val font = if (themed) look.clockFont else null
    val glow = if (themed) look.clockGlow else null
    val bigSize = if (themed && spec!!.clock.size > 0) spec.clock.size else 0
    val textStyle = LocalTextStyle.current.let { if (glow != null) it.copy(shadow = Shadow(glow, Offset.Zero, 30f)) else it }

    Column(modifier.padding(horizontal = 32.dp), horizontalAlignment = align.horizontal()) {
        Column(
            Modifier.pressable(pressedScale = 0.985f, onClick = onClockClick),
            horizontalAlignment = align.horizontal(),
        ) {
            when (style) {
                ClockStyle.THIN, ClockStyle.THEME -> Row(Modifier.shrinkToFit(), verticalAlignment = Alignment.Bottom) {
                    Text(
                        "$hNoPad:$mm" + if (home.showSeconds) ":$ss" else "",
                        color = timeColor, fontSize = if (bigSize > 0) bigSize.sp else if (home.showSeconds) 64.sp else 88.sp, fontFamily = font, style = textStyle,
                        fontWeight = FontWeight.ExtraLight, letterSpacing = (-2).sp, maxLines = 1, softWrap = false,
                    )
                    if (ampm.isNotEmpty()) Text(ampm, color = p.textDim, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp))
                }
                ClockStyle.BOLD_STACK -> Column(horizontalAlignment = align.horizontal()) {
                    val sz = if (bigSize > 0) bigSize.sp else 104.sp
                    Text(hNoPad, color = timeColor, fontSize = sz, fontWeight = FontWeight.ExtraBold, lineHeight = sz * 0.88f, letterSpacing = (-4).sp, textAlign = align.textAlign(), fontFamily = font, style = textStyle)
                    Text(mm, color = p.accent, fontSize = sz, fontWeight = FontWeight.ExtraBold, lineHeight = sz * 0.88f, letterSpacing = (-4).sp, textAlign = align.textAlign(), fontFamily = font, style = textStyle)
                    if (home.showSeconds || ampm.isNotEmpty()) Text(
                        listOfNotNull(if (home.showSeconds) ss else null, ampm.ifEmpty { null }).joinToString(" "),
                        color = p.textDim, fontSize = 16.sp, letterSpacing = 3.sp,
                    )
                }
                ClockStyle.ANALOG -> AnalogClock(now.hour, now.minute, now.second, home.showSeconds)
                ClockStyle.WORDS -> Column(horizontalAlignment = align.horizontal()) {
                    val lines = WordClock.lines(now.hour, now.minute)
                    lines.forEachIndexed { i, w ->
                        Text(
                            w, color = if (i == lines.lastIndex) p.accent else timeColor, fontSize = 44.sp, lineHeight = 48.sp, fontFamily = font,
                            fontWeight = if (i == lines.lastIndex) FontWeight.Normal else FontWeight.ExtraLight, textAlign = align.textAlign(),
                        )
                    }
                }
                ClockStyle.HUD -> HudClock(
                    "$hNoPad:$mm", ss, ampm, now.minute, home.showSeconds, align, timeColor, font, glow,
                    label = if (themed) spec!!.clock.label else null, glitch = themed && spec!!.clock.glitch, size = bigSize,
                )
                ClockStyle.MONO -> Text(
                    modifier = Modifier.shrinkToFit(), softWrap = false,
                    text = "$hNoPad:$mm" + (if (home.showSeconds) ":$ss" else "") + (if (ampm.isNotEmpty()) " $ampm" else ""),
                    color = timeColor, fontSize = if (bigSize > 0) bigSize.sp else 52.sp, fontFamily = font ?: FontFamily.Monospace, fontWeight = FontWeight.Light, maxLines = 1, style = textStyle,
                )
            }
        }
        if (home.showDate) {
            val hud = style == ClockStyle.HUD
            val pattern = (if (themed) spec!!.clock.dateFormat else null)
                ?: when (style) { ClockStyle.MONO -> "EEE d MMM yyyy"; ClockStyle.HUD -> "EEE · dd.MM.yyyy"; else -> "EEEE, d MMMM" }
            val date = runCatching { now.format(DateTimeFormatter.ofPattern(pattern, locale)) }.getOrElse { now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)) }
            Text(
                if (style == ClockStyle.MONO) date.lowercase() else date.uppercase(),
                color = (if (themed) look.dateColor else null) ?: if (hud) (if (look.custom) look.secondary else p.accent) else if (style == ClockStyle.BOLD_STACK) p.textDim else p.accent,
                fontFamily = font ?: look.displayFont,
                fontSize = if (hud) 16.sp else 14.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 6.dp).pressable(pressedScale = 0.97f, onClick = onDateClick),
            )
        }
    }
}

/**
 * A heads-up-display clock: a small code label, the time big, and a bar of segments that fills through the hour.
 * With [glitch] the time twitches for 0.3 s when it appears and each minute, unless system animations are off.
 */
@Composable
private fun HudClock(
    time: String, seconds: String, ampm: String, minute: Int, showSeconds: Boolean, align: HAlign,
    color: Color, font: FontFamily?, glow: Color?, label: String?, glitch: Boolean, size: Int,
) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val accent = if (look.custom) look.secondary else p.accent
    val jitter = remember { Animatable(0f) }
    val animate = rememberAnimationsOn()
    LaunchedEffect(time, glitch) {
        if (animate && glitch) {
            jitter.snapTo(1f)
            jitter.animateTo(0f, tween(300))
        }
    }
    Column(horizontalAlignment = align.horizontal()) {
        Text(label ?: "/// TIME_", color = accent, fontFamily = font, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.shrinkToFit(), verticalAlignment = Alignment.Bottom) {
            EffectText(
                time, color, if (size > 0) size.sp else 104.sp, effect = if (glitch) TitleEffect.GLITCH else TitleEffect.NONE,
                fontWeight = FontWeight.Bold, fontFamily = font, letterSpacing = (-1).sp, glow = glow, jitter = jitter.value,
            )
            val tail = listOfNotNull(if (showSeconds) seconds else null, ampm.ifEmpty { null }).joinToString(" ")
            if (tail.isNotEmpty()) Text(tail, color = p.textDim, fontFamily = font, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp, bottom = 22.dp))
        }
        val lit = minute * 20 / 60 + 1
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 0 until 20) {
                Box(Modifier.width(9.dp).height(4.dp).background(if (i < lit) p.accent else p.text.copy(alpha = 0.14f)))
            }
        }
    }
}
