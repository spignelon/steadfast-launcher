package app.steadfast.launcher.ui.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.data.HomeRulePolicy
import app.steadfast.launcher.data.LimitPolicy
import app.steadfast.launcher.model.GuardRule
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import app.steadfast.launcher.guard.DayWindow
import app.steadfast.launcher.guard.GuardAccess
import app.steadfast.launcher.guard.UsageDay
import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.components.ToggleRow
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.components.rememberDefaultLauncher
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcons

/** True while the accessibility service is switched on. Looked at again each time the user comes back from system settings. */
@Composable
fun rememberGuardEnabled(): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(GuardAccess.isEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { on = GuardAccess.isEnabled(context) }
    return on
}

private fun open(context: Context, intent: android.content.Intent) { try { context.startActivity(intent) } catch (_: Exception) {} }

/** The honest explanation shown before the user is sent to Android's accessibility screen. */
@Composable
fun AccessDisclosureSheet(visible: Boolean, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    SheetHost(visible, onDismiss) {
        Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.62f).dp).verticalScroll(rememberScrollState())) {
        Text("Allow Steadfast in Accessibility", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
        Text(
            "Android asks for this permission for anything that needs to know which app is open. Steadfast uses it for that one thing.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Text(
            "It does not read your screen, your messages or what you type. It only learns which app is showing. Nothing leaves your phone, and you can switch it off any time in Accessibility settings.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        )
        Text(
            "On the next screen, open Steadfast and switch it on. If Android says \"Restricted setting\", Steadfast was installed from a file: open its App info, tap the three dots and choose \"Allow restricted settings\", then try again.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        }
        Spacer(Modifier.height(14.dp))
        PillButton("Open Accessibility settings", { onDismiss(); open(context, GuardAccess.settingsIntent()) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        PillButton("Open Steadfast's App info", { onDismiss(); open(context, GuardAccess.appInfoIntent(context)) }, filled = false, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        PillButton("Not now", onDismiss, filled = false, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun Note(text: String) {
    Text(text, color = LocalPalette.current.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
}

/** Whether the guard can work now, in words. */
@Composable
internal fun AccessStatus(enabled: Boolean, keepElsewhere: Boolean, onFix: () -> Unit) {
    val default = rememberDefaultLauncher()
    SettingRow(
        "Accessibility permission",
        if (enabled) "On" else "Off. Tap to turn it on",
        onClick = if (enabled) null else onFix,
    )
    if (!default.isDefault) SettingRow(
        "Default launcher",
        if (keepElsewhere) "Not set. Your rules still apply. Tap to choose Steadfast" else "Not set. Closing apps only works when Steadfast is your home app. Tap to choose it",
        onClick = default.request,
    )
}

/** The "keep these rules in other launchers" switch, shown under each set of rules. */
@Composable
internal fun KeepElsewhereRow(vm: AppViewModel, s: Settings) {
    val g = HomeRulePolicy.effective(s, java.time.LocalDateTime.now()) { vm.now() }.guard
    ToggleRow(
        "Keep these rules in other launchers",
        if (g.keepElsewhere) "On: switching the home app doesn't lift them" else "Off: they stop when Steadfast isn't your home app",
        g.keepElsewhere,
    ) { on -> vm.setGuardRule(GuardRule.KEEP_ELSEWHERE, on) }
    PendingOffRow(vm, g, GuardRule.KEEP_ELSEWHERE)
}

/** A waiting request to switch something off, with its countdown. */
@Composable
private fun PendingOffRow(vm: AppViewModel, g: GuardSettings, rule: GuardRule) {
    val pending = HomeRulePolicy.pendingFor(g, rule) ?: return
    var left by remember(pending) { mutableStateOf(HomeRulePolicy.remainingMs(pending, vm.now())) }
    LaunchedEffect(pending) { while (true) { delay(1000); left = HomeRulePolicy.remainingMs(pending, vm.now()) } }
    SettingRow(
        if (left > 0) "Turns off in ${formatDuration(left)}" else "Turns off after the lock",
        "Tap to cancel and keep it on",
        onClick = { vm.cancelGuardOff(rule) },
    )
}

@Composable
fun GuardPage(vm: AppViewModel, s: Settings) {
    val enabled = rememberGuardEnabled()
    var info by remember { mutableStateOf(false) }
    val g = HomeRulePolicy.effective(s, java.time.LocalDateTime.now()) { vm.now() }.guard
    Box {
        PageScaffold("App guard", onBack = { vm.pop() }) {
            Note("Closes any app that isn't one of yours the moment it opens, wherever it was opened from: the Play Store, Gemini, a notification or the recent apps.")
            SectionLabel("Status")
            AccessStatus(enabled, s.guard.keepElsewhere) { info = true }
            SectionLabel("Rules")
            ToggleRow("Close apps I didn't choose", "The apps in your groups and your clock, calendar and weather apps are always allowed", g.closeOthers) { on ->
                vm.setGuardRule(GuardRule.CLOSE_OTHERS, on)
                if (on && !enabled) info = true
            }
            PendingOffRow(vm, g, GuardRule.CLOSE_OTHERS)
            ToggleRow(
                "Allow links and sign-ins",
                if (g.allowHandoffs) "On: one of your apps may open a sign-in or payment page of another app" else "Off: a screen of another app opened from one of yours is closed too",
                g.allowHandoffs,
            ) { on -> vm.updateGuard { it.copy(allowHandoffs = on) } }
            KeepElsewhereRow(vm, s)
            SectionLabel("Never closed")
            Note("Steadfast, Settings, the phone and calls, your keyboard, file pickers, and anything you open from Steadfast itself (such as the camera or a web app shortcut).")
            Note("A web app shortcut from a browser runs inside that browser, so it only opens from Steadfast. Coming back to it from the recent apps closes it.")
            Note("Turning it off takes the same wait as your daily limits (${LimitPolicy.waitLabel(g.limitWaitHours)}). Switching Steadfast off in Accessibility settings stops it at once.")
        }
        AccessDisclosureSheet(info) { info = false }
    }
}

private val TimerColors = listOf(
    0xE61E1E22L, 0xE6FFFFFFL, 0xE6E5484DL, 0xE6F2A33AL, 0xE63DDC97L, 0xE64DA3FFL, 0xE69B7BFFL, 0xE6F472B6L,
)

@Composable
fun TimerPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val enabled = rememberGuardEnabled()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    var info by remember { mutableStateOf(false) }
    val g = s.guard
    val use24 = s.home.use24h ?: android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    Box {
        PageScaffold("Floating timer", onBack = { vm.pop() }) {
            Note("A small clock that floats over the apps you pick and counts how long you have used that app today. Drag it anywhere.")
            SectionLabel("Status")
            AccessStatus(enabled, s.guard.keepElsewhere) { info = true }
            ToggleRow("Show the timer", if (g.timer) "On" else "Off", g.timer) { on ->
                vm.updateGuard { it.copy(timer = on) }
                if (on && !enabled) info = true
            }

            SectionLabel("Look")
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { TimerPreview(g.timerColor, "1:23:45") }
            FlowRow(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (TimerColors + (0xE6000000L or (p.accent.toArgb().toLong() and 0xFFFFFFL))).distinct().forEach { c ->
                    val on = c == g.timerColor
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(Color(c.toInt())).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, CircleShape)
                            .pressable(pressedScale = 0.9f) { vm.updateGuard { it.copy(timerColor = c) } },
                    )
                }
            }
            Note("Drag the timer itself on your screen to move it. It remembers where you left it.")

            SectionLabel("A new day starts at")
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                CircleIconButton("M5 12h14", { vm.updateGuard { it.copy(dayStartMin = (it.dayStartMin - 30 + DayWindow.MINUTES_PER_DAY) % DayWindow.MINUTES_PER_DAY) } }, size = 48.dp, description = "Earlier")
                Text(DayWindow.label(g.dayStartMin, use24), color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
                CircleIconButton(SIcons.Plus, { vm.updateGuard { it.copy(dayStartMin = (it.dayStartMin + 30) % DayWindow.MINUTES_PER_DAY) } }, size = 48.dp, description = "Later")
            }
            Note("Every app's time for today starts again at this time. If you go to sleep at 3 am, set it to 4:00 am so a late night counts as one day.")

            SectionLabel("Show on these apps")
            val now = System.currentTimeMillis()
            val zone = java.time.ZoneId.systemDefault()
            // With the guard on, only your own apps can be open; otherwise any app can be timed.
            val choices = if (s.guard.closeOthers) s.profile.apps.filter { !it.isShortcut } else installed.filter { !it.isShortcut }
            if (choices.isEmpty()) Note("No apps yet.")
            choices.distinctBy { it.pkg }.forEach { ref ->
                val used = usage.usedMs(ref.pkg, now, zone, g.dayStartMin)
                ToggleRow(
                    s.appPrefs[ref.key]?.label ?: ref.label,
                    if (used > 0) "Today ${UsageDay.clock(used)}" else null,
                    ref.pkg in g.timerPkgs,
                ) { on -> vm.setTimerApp(ref.pkg, on) }
            }
        }
        AccessDisclosureSheet(info) { info = false }
    }
}

/** What the timer will look like on screen. */
@Composable
fun TimerPreview(color: Long, text: String) {
    val c = Color(color.toInt())
    val dark = Color(color.toInt() or 0xFF000000.toInt()).luminance() > 0.5f
    Box(Modifier.clip(LocalLook.current.shape(14.dp)).background(c).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(text, color = if (dark) Color(0xFF111111) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** The last onboarding step: two optional extras that use the one accessibility permission. */
@Composable
fun StayOnTrackOptions(
    guard: GuardSettings, enabled: Boolean, onChange: ((GuardSettings) -> GuardSettings) -> Unit, onAllow: () -> Unit,
    bedtime: Boolean = false, onBedtime: ((Boolean) -> Unit)? = null,
) {
    val p = LocalPalette.current
    ToggleRow("Close apps I didn't choose", "Stops the Play Store, Gemini or a link from opening anything else", guard.closeOthers) { on -> onChange { it.copy(closeOthers = on) } }
    ToggleRow("Show a usage timer", "A small floating clock on your apps, counting today's time", guard.timer) { on -> onChange { it.copy(timer = on) } }
    if (onBedtime != null) ToggleRow("Bedtime lock", "Midnight to 7:00 am: only the phone, messages, contacts and clock", bedtime, onBedtime)
    if (guard.closeOthers || bedtime) ToggleRow("Keep these rules in other launchers", "Switching the home app doesn't lift them", guard.keepElsewhere) { on -> onChange { it.copy(keepElsewhere = on) } }
    Spacer(Modifier.height(10.dp))
    if ((guard.any || bedtime) && !enabled) PillButton("Allow in Accessibility", onAllow)
    else if (guard.any || bedtime) Text("Accessibility is on", color = p.accent, fontSize = 15.sp, modifier = Modifier.padding(vertical = 8.dp))
}
