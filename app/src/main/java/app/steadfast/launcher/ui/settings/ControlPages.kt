package app.steadfast.launcher.ui.settings

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.ChoiceChips
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.SheetAction
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.components.ToggleRow
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

@Composable
private fun Chevron() = SIcon(SIcons.Chevron, LocalPalette.current.textDim, size = 20.dp)

@Composable
private fun TextBox(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    val p = LocalPalette.current
    BasicTextField(
        value, { onChange(it.replace("\n", "")) }, singleLine = true,
        textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 18.sp), cursorBrush = SolidColor(p.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.clip(RoundedCornerShape(16.dp)).background(p.text.copy(alpha = 0.07f)).padding(horizontal = 16.dp, vertical = 14.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text(placeholder, color = p.textDim, fontSize = 18.sp)
            inner()
        },
    )
}

// ---------------- Profiles ----------------

@Composable
fun ProfilesPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    fun add() {
        val id = vm.addProfile(name) ?: return
        name = ""
        vm.editingProfileId = id
        vm.push(Route.PROFILE_EDIT)
    }
    PageScaffold("Profiles", onBack = { vm.pop() }) {
        Text(
            "Keep a separate set of apps for work, personal life or trading. Switch from the chips on your home screen, or let a schedule do it.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        SectionLabel("Your profiles")
        s.profiles.forEach { prof ->
            val active = prof.id == s.activeProfile
            SettingRow(
                prof.name,
                buildString {
                    append(prof.countLabel())
                    append(" · ")
                    append(prof.schedule?.let { ProfileSchedules.describe(it) } ?: "Manual")
                },
                onClick = { vm.editingProfileId = prof.id; vm.push(Route.PROFILE_EDIT) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (active) Text("Active", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Chevron()
                }
            }
        }
        if (s.profiles.size < 6) {
            SectionLabel("Add a profile")
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextBox(name, { name = it }, "Work, Trading, Weekend…", Modifier.weight(1f), onDone = ::add)
                PillButton("Add", ::add, enabled = name.isNotBlank())
            }
        } else {
            Text("You have the maximum of 6 profiles.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(24.dp))
        }
    }
}

@Composable
fun ProfileEditPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val prof: Profile? = s.profiles.firstOrNull { it.id == vm.editingProfileId }
    // The profile can disappear (deleted); step back instead of drawing an empty page.
    if (prof == null) { LaunchedEffect(Unit) { vm.pop() }; Box(Modifier.fillMaxSize()); return }

    var name by remember(prof.id) { mutableStateOf(prof.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    val active = prof.id == s.activeProfile
    val sched = prof.schedule

    fun pickTime(initial: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, initial / 60, initial % 60, true).show() // 24-hour, matching how times are shown
    }
    fun setSchedule(f: (ProfileSchedule) -> ProfileSchedule) = vm.editProfile(prof.id) { it.copy(schedule = it.schedule?.let(f)) }

    Box(Modifier.fillMaxSize()) {
        PageScaffold(prof.name, onBack = { vm.pop() }) {
            SectionLabel("Name")
            TextBox(
                name, { name = it; if (it.isNotBlank()) vm.editProfile(prof.id) { p -> p.copy(name = it.trim()) } }, "Profile name",
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )

            SectionLabel("Apps")
            SettingRow(
                if (active) "This profile is showing now" else "Switch to this profile",
                if (active) "Its apps are on your home screen" else "Shows its apps on your home screen",
                onClick = if (active) null else ({ vm.switchProfile(prof.id) }),
            )
            SettingRow(
                "Choose apps", if (prof.unlimited) "${prof.apps.size} apps" else "${prof.apps.size} of ${prof.limit}",
                onClick = { vm.switchProfile(prof.id); vm.push(Route.PICKER) },
            ) { Chevron() }

            SectionLabel("Schedule")
            ToggleRow(
                "Switch automatically", sched?.let { ProfileSchedules.describe(it) } ?: "Off. You switch by hand.",
                checked = sched != null,
            ) { on -> vm.editProfile(prof.id) { it.copy(schedule = if (on) ProfileSchedule() else null) } }
            if (sched != null) {
                val names = listOf("M", "T", "W", "T", "F", "S", "S")
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEachIndexed { i, n ->
                        val on = sched.days shr i and 1 == 1
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(CircleShape)
                                .background(if (on) p.accent else p.text.copy(alpha = 0.08f))
                                .pressable(pressedScale = 0.92f) { setSchedule { it.copy(days = it.days xor (1 shl i)) } },
                            contentAlignment = Alignment.Center,
                        ) { Text(n, color = if (on) p.onAccent else p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                    }
                }
                SettingRow("From", ProfileSchedules.clock(sched.startMin), onClick = { pickTime(sched.startMin) { m -> setSchedule { it.copy(startMin = m) } } }) { Chevron() }
                SettingRow("Until", ProfileSchedules.clock(sched.endMin), onClick = { pickTime(sched.endMin) { m -> setSchedule { it.copy(endMin = m) } } }) { Chevron() }
                Text(
                    if (sched.startMin == sched.endMin) "Start and end are the same, so this schedule never switches on."
                    else "When the window ends, Steadfast returns to your first profile without a schedule. You can still switch by hand at any time.",
                    color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }

            if (s.profiles.size > 1) {
                SectionLabel("Danger zone")
                SettingRow("Delete profile", "Removes its app list and limit", onClick = { confirmDelete = true })
            }
        }
        SheetHost(confirmDelete, { confirmDelete = false }) {
            Text("Delete “${prof.name}”?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
            Text("Its home apps and limit are removed. Your installed apps are not affected.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            SheetAction("Delete", SIcons.Trash, danger = true) { confirmDelete = false; vm.deleteProfile(prof.id) }
            SheetAction("Keep it", SIcons.Back) { confirmDelete = false }
        }
    }
}

// ---------------- Mindful pause ----------------

@Composable
fun PauseSettingsPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val installed by vm.installed.collectAsStateWithLifecycle()
    // Apps on any profile's home screen, plus anything that already has a pause set.
    val apps = remember(s.profiles, s.appPrefs, installed) {
        val byKey = LinkedHashMap<String, app.steadfast.launcher.model.AppRef>()
        s.profiles.forEach { pr -> pr.apps.forEach { byKey[it.key] = it } }
        installed.forEach { if ((s.appPrefs[it.key]?.pauseSeconds ?: 0) > 0) byKey[it.key] = it }
        byKey.values.sortedBy { (s.appPrefs[it.key]?.label ?: it.label).lowercase() }
    }
    PageScaffold("Mindful pause", onBack = { vm.pop() }) {
        Text(
            "Add a short breathing pause before an app opens. It can only be opened once the countdown ends, and “Not now” is always there. You can also set this by long-pressing an app on your home screen.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        SectionLabel("Apps")
        if (apps.isEmpty()) Text("Add apps to your home screen first.", color = p.textDim, modifier = Modifier.padding(24.dp))
        apps.forEach { ref ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(s.appPrefs[ref.key]?.label ?: ref.label, color = p.text, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 24.dp))
                ChoiceChips(listOf(0 to "Off", 5 to "5 s", 10 to "10 s", 30 to "30 s"), s.appPrefs[ref.key]?.pauseSeconds ?: 0, { vm.setPause(ref, it) })
            }
        }
    }
}

// ---------------- Focus mode ----------------

@Composable
fun FocusSettingsPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val prof = s.profile
    PageScaffold("Focus mode", onBack = { vm.pop() }) {
        Text(
            "Focus mode hides the apps you pick below until you turn it off. Toggle it any time with the moon button on your home screen.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        SectionLabel("Status")
        ToggleRow("Focus mode", if (s.focusMode) "On" else "Off", s.focusMode) { vm.toggleFocus() }
        SectionLabel(if (s.profiles.size > 1) "Hidden in ${prof.name}" else "Apps to hide")
        if (prof.apps.isEmpty()) Text("This profile has no home apps yet.", color = p.textDim, modifier = Modifier.padding(24.dp))
        prof.apps.forEach { ref ->
            ToggleRow(
                s.appPrefs[ref.key]?.label ?: ref.label, checked = ref.key in prof.distractingKeys,
                onChange = { vm.setDistracting(ref, it) },
            )
        }
        if (s.profiles.size > 1) Text(
            "Each profile keeps its own hidden apps.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}
