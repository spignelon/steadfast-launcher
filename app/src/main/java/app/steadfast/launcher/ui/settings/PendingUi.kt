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
fun pendingStatus(p: PendingApp, now: Stamp): String =
    if (CoolingOffPolicy.isDue(p, now)) "Arriving now" else "Arrives in ${formatDuration(CoolingOffPolicy.remainingMs(p, now))}"

/** The status of a waiting request with the one thing that can be done to it: cancel. */
@Composable
fun PendingControls(vm: AppViewModel, p: PendingApp, now: Stamp, modifier: Modifier = Modifier, showStatus: Boolean = true) {
    val c = LocalPalette.current
    Column(modifier.fillMaxWidth()) {
        if (showStatus) Text(pendingStatus(p, now), color = c.textDim, fontSize = 14.sp, lineHeight = 20.sp)
        PendingButtons(Modifier.padding(top = if (showStatus) 8.dp else 0.dp), onCancel = { vm.cancelPending(p.id) })
    }
}

/** The button of a waiting request. Kept in a row that can wrap, so a theme's wide capitals or a large text size never cut it off. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PendingButtons(modifier: Modifier = Modifier, onCancel: () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PillButton("Cancel", onCancel, filled = false, small = true)
    }
}
