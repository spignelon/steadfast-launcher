package app.steadfast.launcher.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.BedtimePolicy
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.SheetAction
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.components.ToggleRow
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcons
import java.time.LocalDateTime

/** What the page says about changing bedtime right now. */
internal fun bedtimeChangeNote(b: BedtimeSettings, t: LocalDateTime): String? = when {
    !b.enabled -> null
    BedtimePolicy.isActive(b, t) -> "Bedtime is on until ${ProfileSchedules.clock(b.schedule.endMin)}. Nothing can be changed until it ends."
    BedtimePolicy.isFrozen(b, t) -> "Bedtime starts at ${ProfileSchedules.clock(b.schedule.startMin)}. Until it ends you can only make it stricter."
    else -> null
}

@Composable
fun BedtimePage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val enabled = rememberGuardEnabled()
    val installed by vm.installed.collectAsStateWithLifecycle()
    var info by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<((BedtimeSettings) -> BedtimeSettings)?>(null) }
    val b = s.bedtime
    // The note follows the clock while the page stays open.
    var shownAt by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); shownAt = LocalDateTime.now() } }
    val note = bedtimeChangeNote(b, shownAt)

    /** Applies [f], asking first when it would lock the phone right away or within the hour (there is no way out). */
    fun apply(f: (BedtimeSettings) -> BedtimeSettings) {
        val now = LocalDateTime.now() // not the time the page was drawn: it may have been open for hours
        val new = BedtimePolicy.clean(f(b))
        val freezes = !BedtimePolicy.isFrozen(b, now) && BedtimePolicy.isFrozen(new, now)
        if (freezes && !app.steadfast.launcher.data.MorningPolicy.overlaps(new, s.morning)) confirm = f else vm.updateBedtime(f)
    }

    Box {
        PageScaffold("Bedtime", onBack = { vm.pop() }) {
            Note("From the time you choose, only the phone, messages, contacts, the clock, the camera and up to two apps of your choice can be opened, until the morning. Everything else is closed, so a late night can't turn into hours of scrolling.")
            SectionLabel("Status")
            AccessStatus(enabled, s.guard.keepElsewhere) { info = true }
            ToggleRow("Bedtime lock", if (b.enabled) "On · ${ProfileSchedules.describe(b.schedule)}" else "Off", b.enabled) { on ->
                apply { it.copy(enabled = on) }
                if (on && !enabled) info = true
            }
            if (b.enabled) KeepElsewhereRow(vm, s)
            if (note != null) Text(note, color = p.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))

            SectionLabel("When")
            ScheduleEditor(b.schedule, onChange = { n -> apply { it.copy(schedule = n) } }, fromLabel = "Bedtime starts", untilLabel = "Bedtime ends")
            if (b.schedule.startMin == b.schedule.endMin) Note("Start and end are the same, so bedtime never starts.")

            SectionLabel("Always open")
            Note("Phone, Messages, Contacts, your clock (so an alarm can ring and be stopped) and the camera. Calls and emergency numbers always work.")

            SectionLabel("Your extra apps (up to ${BedtimeSettings.MAX_EXTRA})")
            Note("For things you may really need at night, such as a payment app or a cab.")
            b.extraApps.forEach { ref ->
                SettingRow(s.appPrefs[ref.key]?.label ?: ref.label, "Tap to remove", onClick = { vm.updateBedtime { it.copy(extraApps = it.extraApps.filter { a -> a.key != ref.key }) } })
            }
            if (b.extraApps.size < BedtimeSettings.MAX_EXTRA) SettingRow("Add an app", onClick = { query = ""; picking = true })

            SectionLabel("Good to know")
            Note("There is no way to end bedtime early, not even from Steadfast. Settings is closed during bedtime too.")
            Note("From an hour before bedtime until it ends you can only make it stricter: more days, an earlier start, a later end or fewer apps.")
            Note("It closes apps with the Accessibility permission. Without that permission only Steadfast's home screen changes.")
        }

        SheetHost(picking, { picking = false }) {
            Text("Add an app for bedtime", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            TextBox(query, { query = it }, "Filter apps", Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp))
            val taken = b.extraApps.mapTo(HashSet()) { it.pkg }
            val shown = remember(installed, query, taken) {
                installed.filter { !it.isShortcut && it.pkg !in taken && it.pkg != "app.steadfast.launcher" && !it.pkg.startsWith("app.steadfast.launcher.") }
                    .filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
                    .distinctBy { it.pkg }
            }
            LazyColumn(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.5f).dp)) {
                items(shown, key = { it.key }) { ref ->
                    SheetAction(ref.label, SIcons.Plus) { picking = false; vm.updateBedtime { it.copy(extraApps = it.extraApps + ref) } }
                }
            }
        }

        SheetHost(confirm != null, { confirm = null }) {
            val f = confirm
            Text("Start bedtime now?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            Text(
                "With these times, bedtime is on now or within the hour. Once it starts you can't change or end it until ${ProfileSchedules.clock(b.schedule.endMin)}.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(10.dp))
            PillButton("Yes, turn it on", { confirm = null; if (f != null) vm.updateBedtime(f) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            PillButton("Not now", { confirm = null }, filled = false, modifier = Modifier.fillMaxWidth())
        }
        AccessDisclosureSheet(info) { info = false }
    }
}
