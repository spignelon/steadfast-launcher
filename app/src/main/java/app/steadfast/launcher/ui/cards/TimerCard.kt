package app.steadfast.launcher.ui.cards

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.model.PomoPhase
import app.steadfast.launcher.model.PomoPreset
import app.steadfast.launcher.model.TimerMode
import app.steadfast.launcher.timer.TimerEngine
import app.steadfast.launcher.ui.components.ChoiceChips
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay

private val CD_PRESETS = listOf(1, 5, 10, 15, 30)

@Composable
fun TimerCard(vm: AppViewModel, expanded: Boolean, collapsible: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val st by vm.timer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val visible = expanded || !collapsible
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastDueHandled by remember { mutableLongStateOf(0L) }

    val anyRunning = st.swRunning || st.cdRunning || st.pomoRunning
    // Tick while something runs. Fast for the stopwatch when visible; once a second otherwise.
    LaunchedEffect(anyRunning, visible, st.mode, lifecycle) {
        now = System.currentTimeMillis()
        if (!anyRunning) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                val due = TimerEngine.nextAlarmAt(st)
                if (due != null && now >= due && lastDueHandled != due) { lastDueHandled = due; vm.timerCheckDue() }
                delay(if (!visible) 1000L else if (st.mode == TimerMode.STOPWATCH && st.swRunning) 40L else 200L)
            }
        }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ensureNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Android 12+ makes "alarms & reminders" a user toggle. Offer it while a timer runs, and re-arm when they come back.
    var exactOk by remember { mutableStateOf(vm.canRingExactly()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exactOk = vm.canRingExactly()
        if (anyRunning && exactOk) vm.timerCheckDue()
    }

    val subtitle = when {
        st.pomoRunning -> "${if (st.pomoPhase == PomoPhase.FOCUS) "Focus" else "Break"} ${TimerEngine.format(TimerEngine.pomoRemaining(st, now))}"
        st.cdRunning -> "Timer ${TimerEngine.format(TimerEngine.cdRemaining(st, now))}"
        st.swRunning -> "Stopwatch ${TimerEngine.format(TimerEngine.swElapsed(st, now))}"
        else -> "Stopwatch, timer, Pomodoro"
    }

    CardFrame("Timer", subtitle, expanded, collapsible, onToggle) {
        ChoiceChips(
            listOf(TimerMode.STOPWATCH to "Stopwatch", TimerMode.TIMER to "Timer", TimerMode.POMODORO to "Pomodoro"),
            st.mode, { m -> vm.timerEdit { s, _ -> s.copy(mode = m) } }, horizontalPadding = 0.dp,
        )
        // The stopwatch never rings, so only a running timer or Pomodoro needs the exact-alarm offer.
        if ((st.cdRunning || st.pomoRunning) && !exactOk) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Alerts may be a few minutes late.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                PillButton("Allow exact", {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }, filled = false, small = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        when (st.mode) {
            TimerMode.STOPWATCH -> {
                val elapsed = TimerEngine.swElapsed(st, now)
                Ring(progress = null, text = TimerEngine.format(elapsed, showCentis = true), caption = if (st.swRunning) "running" else if (elapsed > 0) "paused" else "ready")
                Controls(
                    left = { CircleIconButton(SIcons.Reset, onClick = { vm.timerEdit { s, _ -> TimerEngine.swReset(s) } }, size = 56.dp) },
                    main = { PlayPause(st.swRunning) { vm.timerEdit { s, t -> if (s.swRunning) TimerEngine.swPause(s, t) else TimerEngine.swStart(s, t) } } },
                    right = { CircleIconButton(SIcons.Flag, onClick = { vm.timerEdit { s, t -> TimerEngine.swLap(s, t) } }, size = 56.dp) },
                )
                st.laps.withIndex().toList().takeLast(5).reversed().forEach { (i, total) ->
                    val prev = if (i == 0) 0L else st.laps[i - 1]
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("Lap ${i + 1}", color = p.textDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("+${TimerEngine.format(total - prev, true)}", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(end = 16.dp))
                        Text(TimerEngine.format(total, true), color = p.text, fontSize = 14.sp)
                    }
                }
            }
            TimerMode.TIMER -> {
                val left = TimerEngine.cdRemaining(st, now)
                if (!st.cdRunning) ChoiceChips(
                    CD_PRESETS.map { m -> m * 60_000L to "${m}m" }, st.cdTotalMs, { ms -> vm.timerEdit { s, _ -> TimerEngine.cdSetDuration(s, ms) } }, horizontalPadding = 0.dp,
                )
                Ring(progress = if (st.cdTotalMs > 0) left.toFloat() / st.cdTotalMs else 0f, text = TimerEngine.format(left), caption = if (st.cdRunning) "remaining" else "set a time")
                Controls(
                    left = { CircleIconButton(SIcons.Reset, onClick = { vm.timerEdit { s, _ -> TimerEngine.cdReset(s) } }, size = 56.dp) },
                    main = { PlayPause(st.cdRunning) { ensureNotifications(); vm.timerEdit { s, t -> if (s.cdRunning) TimerEngine.cdPause(s, t) else TimerEngine.cdStart(s, t) } } },
                    right = {
                        if (!st.cdRunning) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircleIconButton("M5 12h14", onClick = { vm.timerEdit { s, _ -> TimerEngine.cdSetDuration(s, (s.cdTotalMs - 60_000L).coerceAtLeast(60_000L)) } }, size = 44.dp)
                            CircleIconButton(SIcons.Plus, onClick = { vm.timerEdit { s, _ -> TimerEngine.cdSetDuration(s, (s.cdTotalMs + 60_000L).coerceAtMost(6 * 3_600_000L)) } }, size = 44.dp)
                        } else Spacer(Modifier.size(56.dp))
                    },
                )
            }
            TimerMode.POMODORO -> {
                val left = TimerEngine.pomoRemaining(st, now)
                val total = TimerEngine.phaseMs(st.pomoPreset, st.pomoPhase)
                val isCustom = TimerEngine.PRESETS.none { it == st.pomoPreset }
                if (!st.pomoRunning) {
                    val selected = if (isCustom) 3 else TimerEngine.PRESETS.indexOf(st.pomoPreset)
                    ChoiceChips(
                        TimerEngine.PRESETS.mapIndexed { i, pr -> i to pr.label } + (3 to "Custom"),
                        selected,
                        { i ->
                            vm.timerEdit { s, _ ->
                                TimerEngine.pomoSetPreset(s, if (i < 3) TimerEngine.PRESETS[i] else if (isCustom) s.pomoPreset else PomoPreset(30, 5, 15))
                            }
                        },
                        horizontalPadding = 0.dp,
                    )
                    if (isCustom) {
                        Stepper("Focus", "${st.pomoPreset.focusMin} min", { d -> vm.timerEdit { s, _ -> customPreset(s, focusDelta = d * 5) } })
                        Stepper("Break", "${st.pomoPreset.shortMin} min", { d -> vm.timerEdit { s, _ -> customPreset(s, breakDelta = d) } })
                    }
                }
                Ring(
                    progress = if (total > 0) left.toFloat() / total else 0f,
                    text = TimerEngine.format(left),
                    caption = when (st.pomoPhase) {
                        PomoPhase.FOCUS -> "focus · round ${st.pomoRound} of ${TimerEngine.ROUNDS_BEFORE_LONG}"
                        PomoPhase.SHORT_BREAK -> "short break"
                        PomoPhase.LONG_BREAK -> "long break"
                    },
                )
                Controls(
                    left = { CircleIconButton(SIcons.Reset, onClick = { vm.timerEdit { s, _ -> TimerEngine.pomoReset(s) } }, size = 56.dp) },
                    main = { PlayPause(st.pomoRunning) { ensureNotifications(); vm.timerEdit { s, t -> if (s.pomoRunning) TimerEngine.pomoPause(s, t) else TimerEngine.pomoStart(s, t) } } },
                    right = { CircleIconButton(SIcons.Skip, onClick = { vm.timerEdit { s, _ -> TimerEngine.pomoSkip(s) } }, size = 56.dp) },
                )
            }
        }
    }
}

private fun customPreset(s: app.steadfast.launcher.model.TimerState, focusDelta: Int = 0, breakDelta: Int = 0): app.steadfast.launcher.model.TimerState {
    val cur = s.pomoPreset
    val focus = (cur.focusMin + focusDelta).coerceIn(5, 120)
    val brk = (cur.shortMin + breakDelta).coerceIn(1, 30)
    return TimerEngine.pomoSetPreset(s, PomoPreset(focus, brk, (brk * 3).coerceAtMost(60)))
}

@Composable
private fun Stepper(label: String, value: String, onDelta: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = p.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        CircleIconButton("M5 12h14", onClick = { onDelta(-1) }, size = 36.dp)
        Text(value, color = p.text, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 10.dp).size(width = 64.dp, height = 20.dp))
        CircleIconButton(SIcons.Plus, onClick = { onDelta(1) }, size = 36.dp)
    }
}

@Composable
private fun Ring(progress: Float?, text: String, caption: String) {
    val p = LocalPalette.current
    val look = app.steadfast.launcher.ui.theme.LocalLook.current
    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(210.dp)) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2
            val sz = Size(size.width - stroke, size.height - stroke)
            drawArc(if (look.custom) look.secondary.copy(alpha = 0.18f) else p.text.copy(alpha = 0.09f), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(stroke))
            if (progress != null) drawArc(p.accent, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), sz, style = Stroke(stroke, cap = if (look.squareish) StrokeCap.Butt else StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = p.text, fontSize = if (text.length > 6) 36.sp else 48.sp, fontWeight = FontWeight.ExtraLight, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"), maxLines = 1)
            Text(caption, color = p.textDim, fontSize = 13.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun Controls(left: @Composable () -> Unit, main: @Composable () -> Unit, right: @Composable () -> Unit) {
    // Fixed-width side slots keep the main button centred whatever the side controls are.
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(104.dp), contentAlignment = Alignment.Center) { left() }
        main()
        Box(Modifier.width(104.dp), contentAlignment = Alignment.Center) { right() }
    }
}

@Composable
private fun PlayPause(running: Boolean, onClick: () -> Unit) {
    CircleIconButton(if (running) SIcons.Pause else SIcons.Play, onClick = onClick, active = true, size = 72.dp)
}
