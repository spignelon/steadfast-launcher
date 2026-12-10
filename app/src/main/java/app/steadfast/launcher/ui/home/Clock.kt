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
import app.steadfast.launcher.ui.theme.Fonts
import app.steadfast.launcher.ui.theme.rememberAnimationsOn
import app.steadfast.launcher.ui.components.GlitchText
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

@Composable
fun ClockHeader(
    home: HomeSettings,
    onClockClick: () -> Unit,
    onDateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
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

    Column(modifier.padding(horizontal = 32.dp), horizontalAlignment = align.horizontal()) {
        Column(
            Modifier.pressable(pressedScale = 0.985f, onClick = onClockClick),
            horizontalAlignment = align.horizontal(),
        ) {
            when (home.clockStyle) {
                ClockStyle.THIN -> Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "$hNoPad:$mm" + if (home.showSeconds) ":$ss" else "",
                        color = p.text, fontSize = if (home.showSeconds) 64.sp else 88.sp,
                        fontWeight = FontWeight.ExtraLight, letterSpacing = (-2).sp, maxLines = 1,
                    )
                    if (ampm.isNotEmpty()) Text(ampm, color = p.textDim, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp))
                }
                ClockStyle.BOLD_STACK -> Column(horizontalAlignment = align.horizontal()) {
                    Text(hNoPad, color = p.text, fontSize = 104.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 92.sp, letterSpacing = (-4).sp, textAlign = align.textAlign())
                    Text(mm, color = p.accent, fontSize = 104.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 92.sp, letterSpacing = (-4).sp, textAlign = align.textAlign())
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
                            w, color = if (i == lines.lastIndex) p.accent else p.text, fontSize = 44.sp, lineHeight = 48.sp,
                            fontWeight = if (i == lines.lastIndex) FontWeight.Normal else FontWeight.ExtraLight, textAlign = align.textAlign(),
                        )
                    }
                }
                ClockStyle.CYBER -> CyberClock("$hNoPad:$mm", ss, ampm, now.minute, home.showSeconds, align)
                ClockStyle.MONO -> Text(
                    "$hNoPad:$mm" + (if (home.showSeconds) ":$ss" else "") + (if (ampm.isNotEmpty()) " $ampm" else ""),
                    color = p.text, fontSize = 52.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Light, maxLines = 1,
                )
            }
        }
        if (home.showDate) {
            val cyber = home.clockStyle == ClockStyle.CYBER
            val date = now.format(DateTimeFormatter.ofPattern(
                when (home.clockStyle) { ClockStyle.MONO -> "EEE d MMM yyyy"; ClockStyle.CYBER -> "EEE · dd.MM.yyyy"; else -> "EEEE, d MMMM" }, locale))
            Text(
                if (home.clockStyle == ClockStyle.MONO) date.lowercase() else date.uppercase(),
                color = if (cyber) LocalLook.current.cyan else if (home.clockStyle == ClockStyle.BOLD_STACK) p.textDim else p.accent,
                fontFamily = if (cyber) Fonts.hud() else null,
                fontSize = if (cyber) 16.sp else 14.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 6.dp).pressable(pressedScale = 0.97f, onClick = onDateClick),
            )
        }
    }
}

/**
 * The Cyberpunk clock: a code label, the time in big yellow with a colour-split edge, and a bar of
 * segments that fills through the hour. It twitches for 0.3 s when it appears and each minute, unless the
 * system has animations turned off.
 */
@Composable
private fun CyberClock(time: String, seconds: String, ampm: String, minute: Int, showSeconds: Boolean, align: HAlign) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val jitter = remember { Animatable(0f) }
    val animate = rememberAnimationsOn()
    LaunchedEffect(time) {
        if (animate) {
            jitter.snapTo(1f)
            jitter.animateTo(0f, tween(300))
        }
    }
    val hud = Fonts.hud()
    Column(horizontalAlignment = align.horizontal()) {
        Text("/// SYS.TIME_", color = look.cyan, fontFamily = hud, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom) {
            GlitchText(time, p.accent, 104.sp, fontFamily = hud, letterSpacing = (-1).sp, jitter = jitter.value)
            val tail = listOfNotNull(if (showSeconds) seconds else null, ampm.ifEmpty { null }).joinToString(" ")
            if (tail.isNotEmpty()) Text(tail, color = p.textDim, fontFamily = hud, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp, bottom = 22.dp))
        }
        val lit = minute * 20 / 60 + 1
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 0 until 20) {
                Box(Modifier.width(9.dp).height(4.dp).background(if (i < lit) p.accent else p.text.copy(alpha = 0.14f)))
            }
        }
    }
}
