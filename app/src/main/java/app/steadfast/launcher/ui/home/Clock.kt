package app.steadfast.launcher.ui.home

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
                ClockStyle.MONO -> Text(
                    "$hNoPad:$mm" + (if (home.showSeconds) ":$ss" else "") + (if (ampm.isNotEmpty()) " $ampm" else ""),
                    color = p.text, fontSize = 52.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Light, maxLines = 1,
                )
            }
        }
        if (home.showDate) {
            val date = now.format(DateTimeFormatter.ofPattern(if (home.clockStyle == ClockStyle.MONO) "EEE d MMM yyyy" else "EEEE, d MMMM", locale))
            Text(
                if (home.clockStyle == ClockStyle.MONO) date.lowercase() else date.uppercase(),
                color = if (home.clockStyle == ClockStyle.BOLD_STACK) p.textDim else p.accent,
                fontSize = 14.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 6.dp).pressable(pressedScale = 0.97f, onClick = onDateClick),
            )
        }
    }
}
