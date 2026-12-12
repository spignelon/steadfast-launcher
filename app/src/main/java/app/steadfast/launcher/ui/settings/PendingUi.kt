package app.steadfast.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.CoolingOffPolicy
import app.steadfast.launcher.data.CoolingOffPolicy.Phase
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** A clock that ticks every [periodMs], for countdowns. */
@Composable
fun rememberStampNow(vm: AppViewModel, periodMs: Long = 1000): State<Stamp> =
    produceState(vm.now()) { while (true) { value = vm.now(); delay(periodMs) } }

/** One-line status of a waiting request. */
fun pendingStatus(p: PendingApp, now: Stamp): String = when (CoolingOffPolicy.phase(p, now)) {
    Phase.WAITING -> "You can confirm in ${formatDuration(CoolingOffPolicy.remainingMs(p, now))}"
    Phase.READY -> "Ready to confirm. It arrives 3 days after you do."
    Phase.SETTLING -> "Arrives in ${formatDuration(CoolingOffPolicy.remainingMs(p, now))}"
    Phase.DUE -> "Arriving now"
}

/** The status of a waiting request with the buttons that apply in its current phase. */
@Composable
fun PendingControls(vm: AppViewModel, p: PendingApp, now: Stamp, modifier: Modifier = Modifier, showStatus: Boolean = true) {
    val c = LocalPalette.current
    val phase = CoolingOffPolicy.phase(p, now)
    Column(modifier.fillMaxWidth()) {
        if (showStatus) Text(pendingStatus(p, now), color = c.textDim, fontSize = 14.sp, lineHeight = 20.sp)
        PendingButtons(
            phase, Modifier.padding(top = if (showStatus) 8.dp else 0.dp),
            onConfirm = { vm.confirmPending(p.id) }, onStartOver = { vm.resetPending(p.id) }, onCancel = { vm.cancelPending(p.id) },
        )
    }
}

/** The buttons that apply in [phase]. They wrap onto a second line when a theme's wide capitals leave no room. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PendingButtons(phase: Phase, modifier: Modifier = Modifier, onConfirm: () -> Unit, onStartOver: () -> Unit, onCancel: () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (phase == Phase.READY) PillButton("Confirm", onConfirm, small = true)
        if (phase == Phase.WAITING || phase == Phase.READY) PillButton("Start over", onStartOver, filled = false, small = true)
        PillButton("Cancel", onCancel, filled = false, small = true)
    }
}
