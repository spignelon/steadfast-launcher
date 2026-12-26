package app.steadfast.launcher.ui.settings

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.MorningPolicy
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.MorningSettings
import app.steadfast.launcher.model.ProfileSchedule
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
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/** What the page says about changing the morning lock right now. */
internal fun morningChangeNote(m: MorningSettings, t: LocalDateTime): String? {
    MorningPolicy.current(m, t)?.let { return "The morning lock is on until ${ProfileSchedules.clock(it.endMin)}. Nothing can be changed until it ends." }
    return if (MorningPolicy.isFrozen(m, t)) "The morning lock starts within 12 hours. Until it ends you can only make it stricter." else null
}

/** "Mon to Fri, 09:00 to 11:00", one part for each time that has days. */
internal fun describeMorning(m: MorningSettings): String {
    val parts = m.windows.filter { it.days != 0 && it.startMin != it.endMin }.map { ProfileSchedules.describe(it) }
    return if (parts.isEmpty()) "no times set" else parts.joinToString("; ")
}

/** The window suggested when another one is added: the days not used yet, later in the day for a weekend. */
private fun nextWindow(windows: List<ProfileSchedule>): ProfileSchedule {
    val free = windows.fold(ProfileSchedule.ALL_DAYS) { left, w -> left and w.days.inv() }
    return ProfileSchedule(days = free, startMin = 12 * 60, endMin = 14 * 60)
}

@Composable
fun MorningPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val enabled = rememberGuardEnabled()
    var info by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var pickingProfile by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<((MorningSettings) -> MorningSettings)?>(null) }
    val m = s.morning
    var shownAt by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); shownAt = LocalDateTime.now() } }
    val note = morningChangeNote(m, shownAt)

    /** Applies [f], asking first when it would freeze the lock at once (it then can't be undone until the lock has ended). */
    fun apply(f: (MorningSettings) -> MorningSettings) {
        val now = LocalDateTime.now()
        val new = MorningPolicy.clean(f(m))
        val freezes = !MorningPolicy.isFrozen(m, now) && MorningPolicy.isFrozen(new, now)
        if (freezes && !MorningPolicy.overlaps(s.bedtime, new)) confirm = f else vm.updateMorning(f)
    }

    fun setWindow(index: Int, w: ProfileSchedule) {
        val old = m.windows[index]
        val usedElsewhere = m.windows.filterIndexed { i, _ -> i != index }.fold(0) { all, o -> all or o.days }
        if (w.days and usedElsewhere != 0) { vm.toast("That day already has a time of its own."); return }
        var next = w
        // Moving the start keeps the length; the end can't be further than six hours from it.
        if (w.startMin != old.startMin) next = w.copy(endMin = (w.startMin + MorningPolicy.length(old)) % (24 * 60))
        else if (MorningPolicy.length(w) > MorningSettings.MAX_LENGTH_MIN) vm.toast("A morning lock can be 6 hours at most.")
        apply { it.copy(windows = it.windows.toMutableList().also { list -> if (index in list.indices) list[index] = next }) }
    }

    Box {
        PageScaffold("Morning lock", onBack = { vm.pop() }) {
            Note("For the first hours of your day, only the phone, messages, contacts, the clock and the apps you pick can be opened, with your tasks and notes on screen. So the morning doesn't disappear into a feed.")
            SectionLabel("Status")
            AccessStatus(enabled, s.guard.keepElsewhere) { info = true }
            ToggleRow("Morning lock", if (m.enabled) "On · ${describeMorning(m)}" else "Off", m.enabled) { on ->
                apply { it.copy(enabled = on) }
                if (on && !enabled) info = true
            }
            if (m.enabled) KeepElsewhereRow(vm, s)
            if (note != null) Text(note, color = p.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))

            m.windows.forEachIndexed { i, w ->
                SectionLabel(if (m.windows.size == 1) "When" else "Time ${i + 1}")
                ScheduleEditor(w, onChange = { setWindow(i, it) }, fromLabel = "Lock starts", untilLabel = "Lock ends")
                if (w.days == 0) Note("No days chosen, so this time never starts.")
                else if (w.startMin == w.endMin) Note("Start and end are the same, so this time never starts.")
                if (m.windows.size > 1) SettingRow("Remove this time", onClick = { apply { it.copy(windows = it.windows.filterIndexed { n, _ -> n != i }) } })
            }
            if (m.windows.size < MorningSettings.MAX_WINDOWS) SettingRow(
                "Add another time", "For days that start differently, such as weekends",
                onClick = { apply { it.copy(windows = it.windows + nextWindow(it.windows)) } },
            )
            Note("Each day has one time, 6 hours at most. It can't overlap bedtime: start it when bedtime ends, or later.")

            SectionLabel("Always open")
            Note("Phone, Messages, Contacts and your clock. Calls and emergency numbers always work. Your tasks and notes are on the lock's screen.")

            SectionLabel("Your morning apps (up to ${MorningSettings.MAX_APPS})")
            Note("Picked from your home screen apps, such as a meditation or a to-do app.")
            m.apps.forEach { ref ->
                SettingRow(s.appPrefs[ref.key]?.label ?: ref.label, "Tap to remove", onClick = { vm.updateMorning { it.copy(apps = it.apps.filter { a -> a.key != ref.key }) } })
            }
            if (m.apps.size < MorningSettings.MAX_APPS) SettingRow("Add an app", onClick = { picking = true })

            SectionLabel("Work apps")
            Note("Choose a profile and a time. From then until the lock ends, that profile's home apps open too.")
            val work = s.profiles.firstOrNull { it.id == m.workProfileId }
            SettingRow("Profile", work?.name ?: "None", onClick = { pickingProfile = true }) { Chevron() }
            if (work != null) {
                SettingRow("Open from", ProfileSchedules.clock(m.workFromMin), onClick = {
                    TimePickerDialog(ctx, { _, h, min -> apply { it.copy(workFromMin = h * 60 + min) } }, m.workFromMin / 60, m.workFromMin % 60, true).show()
                }) { Chevron() }
                Note("It only counts inside a lock time. A time outside one does nothing on those days.")
            }

            SectionLabel("Good to know")
            Note("There is no way to end the morning lock early, not even from Steadfast. Settings is closed during it too.")
            Note("From 12 hours before it starts until it ends you can only make it stricter, so it can't be undone the night before.")
            Note("It closes apps with the Accessibility permission. Without that permission only Steadfast's home screen changes.")
        }

        SheetHost(picking, { picking = false }) {
            Text("Add a morning app", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            val taken = m.apps.mapTo(HashSet()) { it.key }
            val shown = s.profiles.flatMap { it.apps }.filter { !it.isShortcut && it.key !in taken }.distinctBy { it.key }
            if (shown.isEmpty()) Note("Nothing left to add. Only apps on your home screen can be picked.")
            LazyColumn(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.5f).dp)) {
                items(shown, key = { it.key }) { ref ->
                    SheetAction(s.appPrefs[ref.key]?.label ?: ref.label, SIcons.Plus) { picking = false; apply { it.copy(apps = it.apps + ref) } }
                }
            }
        }

        SheetHost(pickingProfile, { pickingProfile = false }) {
            Text("Which profile has your work apps?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            SheetAction("None", SIcons.Close) { pickingProfile = false; apply { it.copy(workProfileId = null) } }
            s.profiles.forEach { profile ->
                SheetAction(profile.name, SIcons.Plus) { pickingProfile = false; apply { it.copy(workProfileId = profile.id) } }
            }
            if (s.profiles.size < 2) Note("You have one profile. Add a Work profile under Settings, Profiles, to keep work apps apart.")
        }

        SheetHost(confirm != null, { confirm = null }) {
            val f = confirm
            Text("Lock this in?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            Text(
                "With these times the morning lock starts within 12 hours. You won't be able to switch it off or loosen it until it has ended.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(10.dp))
            PillButton("Yes, do it", { confirm = null; if (f != null) vm.updateMorning(f) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            PillButton("Not now", { confirm = null }, filled = false, modifier = Modifier.fillMaxWidth())
        }
        AccessDisclosureSheet(info) { info = false }
    }
}
