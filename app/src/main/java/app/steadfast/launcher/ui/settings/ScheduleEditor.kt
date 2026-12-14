package app.steadfast.launcher.ui.settings

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette

/** Day chips plus "From" and "Until" rows. Shared by a profile's schedule and the bedtime lock. */
@Composable
fun ScheduleEditor(schedule: ProfileSchedule, onChange: (ProfileSchedule) -> Unit, fromLabel: String = "From", untilLabel: String = "Until") {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    fun pickTime(initial: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, initial / 60, initial % 60, true).show() // 24-hour, matching how times are shown
    }
    val names = listOf("M", "T", "W", "T", "F", "S", "S")
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, n ->
            val on = schedule.days shr i and 1 == 1
            Box(
                Modifier.weight(1f).height(44.dp).clip(LocalLook.current.round)
                    .background(if (on) p.accent else p.text.copy(alpha = 0.08f))
                    .pressable(pressedScale = 0.92f) { onChange(schedule.copy(days = schedule.days xor (1 shl i))) },
                contentAlignment = Alignment.Center,
            ) { Text(n, color = if (on) p.onAccent else p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
        }
    }
    SettingRow(fromLabel, ProfileSchedules.clock(schedule.startMin), onClick = { pickTime(schedule.startMin) { m -> onChange(schedule.copy(startMin = m)) } }) { Chevron() }
    SettingRow(untilLabel, ProfileSchedules.clock(schedule.endMin), onClick = { pickTime(schedule.endMin) { m -> onChange(schedule.copy(endMin = m)) } }) { Chevron() }
}
