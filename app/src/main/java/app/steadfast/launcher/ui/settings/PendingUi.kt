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
    if (CoolingOffPolicy.isReady(p, now)) "Ready. Add it or decline it." else "Ready in ${formatDuration(CoolingOffPolicy.remainingMs(p, now))}"

/** The status of a request with what can be done to it: Add and Decline once the wait is over, Cancel before. */
@Composable
fun PendingControls(vm: AppViewModel, p: PendingApp, now: Stamp, modifier: Modifier = Modifier, showStatus: Boolean = true) {
    val c = LocalPalette.current
    val ready = CoolingOffPolicy.isReady(p, now)
    Column(modifier.fillMaxWidth()) {
        if (showStatus) Text(pendingStatus(p, now), color = c.textDim, fontSize = 14.sp, lineHeight = 20.sp)
        PendingButtons(
            ready, Modifier.padding(top = if (showStatus) 8.dp else 0.dp),
            onAdd = { vm.acceptPending(p.id) }, onDecline = { vm.cancelPending(p.id) }, onCancel = { vm.cancelPending(p.id) },
        )
    }
}

/** The buttons for a request: Add and Decline when [ready], otherwise Cancel. They wrap onto a second line when a theme's wide capitals leave no room. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PendingButtons(ready: Boolean, modifier: Modifier = Modifier, onAdd: () -> Unit, onDecline: () -> Unit, onCancel: () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ready) {
            PillButton("Add", onAdd, small = true)
            PillButton("Decline", onDecline, filled = false, small = true)
        } else {
            PillButton("Cancel", onCancel, filled = false, small = true)
        }
    }
}
