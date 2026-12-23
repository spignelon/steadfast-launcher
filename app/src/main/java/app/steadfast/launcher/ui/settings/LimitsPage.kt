package app.steadfast.launcher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.Fuzzy
import app.steadfast.launcher.data.LimitPolicy
import app.steadfast.launcher.guard.GuardAccess
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalAppFont
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

/**
 * Settings > Stay on track > Daily limits. An app that has been used for its limit today is closed and can't be opened again until
 * the next day. A new or lower limit is instant; a higher one, or removing it, waits (24 hours at least) and then takes effect.
 */
@Composable
fun LimitsPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val enabled = rememberGuardEnabled()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val now by rememberStampNow(vm, 1000)
    var info by remember { mutableStateOf(false) }
    var openPkg by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    // What is in force now: waiting requests whose wait is over count as done, even before they are saved.
    val g = LimitPolicy.effective(s.guard) { now }
    val never = remember { GuardAccess.protectedApps(context).neverBlock }
    val apps = remember(installed) { installed.filter { !it.isShortcut }.distinctBy { it.pkg } }
    val byPkg = remember(apps) { apps.associateBy { it.pkg } }
    val zone = java.time.ZoneId.systemDefault()
    val wall = System.currentTimeMillis()
    val waitText = LimitPolicy.waitLabel(g.limitWaitHours)

    Box {
        PageScaffold("Daily limits", onBack = { vm.pop() }) {
            Note("Pick an app and a time. Once you have used the app that long in a day, it closes, and it closes again every time you open it, until the next day starts.")
            Note("A stricter limit is instant. A longer one, or removing a limit, only takes effect after $waitText, so a limit that is used up can't be lifted the same day.")
            SectionLabel("Status")
            AccessStatus(enabled, s.guard.keepElsewhere) { info = true }
            if (g.limits.isNotEmpty()) KeepElsewhereRow(vm, s)

            if (g.limits.isNotEmpty()) {
                SectionLabel("Your limits")
                g.limits.forEach { lim ->
                    val ref = byPkg[lim.pkg]
                    val label = ref?.let { s.appPrefs[it.key]?.label ?: it.label } ?: lim.pkg
                    val usedMs = usage.usedMs(lim.pkg, wall, zone, s.guard.dayStartMin)
                    val pending = LimitPolicy.pendingFor(g, lim.pkg)
                    val sub = buildString {
                        if (LimitPolicy.used(lim.minutes, usedMs)) append("Used up. Opens again tomorrow")
                        else append("${LimitPolicy.label(lim.minutes)} a day · ${LimitPolicy.label((usedMs / 60_000L).toInt().coerceAtLeast(0))} used today")
                        if (pending != null) append(
                            "\n" + (if (pending.minutes == 0) "Limit goes away" else "Changes to ${LimitPolicy.label(pending.minutes)}") +
                                " in ${formatDuration(LimitPolicy.remainingMs(pending, now))}",
                        )
                    }
                    AppLine(ref, label, sub, onClick = { openPkg = if (openPkg == lim.pkg) null else lim.pkg }, vm = vm)
                    if (openPkg == lim.pkg) {
                        LimitEditor(
                            current = lim.minutes, waitText = waitText, pending = pending != null,
                            onSet = { m -> vm.setLimit(lim.pkg, m); openPkg = null },
                            onRemove = { vm.removeLimit(lim.pkg); openPkg = null },
                            onCancelRequest = { pending?.let { vm.cancelLimitRequest(it.id) }; openPkg = null },
                        )
                    }
                }
            }

            SectionLabel("Add a limit")
            val limited = g.limits.mapTo(HashSet()) { it.pkg }
            val candidates = remember(apps, limited, query) {
                val base = apps.filter { it.pkg !in never && it.pkg !in limited }
                if (query.isBlank()) base else base.mapNotNull { a -> Fuzzy.score(a.label, query).takeIf { it >= 0 }?.let { a to it } }.sortedByDescending { it.second }.map { it.first }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).clip(LocalLook.current.pill).background(p.text.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SIcon(SIcons.Search, tint = p.textDim, size = 20.dp)
                Box(Modifier.weight(1f).padding(start = 10.dp)) {
                    if (query.isEmpty()) Text("Filter apps", color = p.textDim, fontSize = 16.sp)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(fontFamily = LocalAppFont.current, color = p.text, fontSize = 16.sp), cursorBrush = SolidColor(p.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (candidates.isEmpty()) Note(if (query.isBlank()) "Every app already has a limit." else "No apps match.")
            candidates.take(60).forEach { ref ->
                val label = s.appPrefs[ref.key]?.label ?: ref.label
                AppLine(ref, label, null, onClick = { openPkg = if (openPkg == ref.pkg) null else ref.pkg }, vm = vm)
                if (openPkg == ref.pkg) {
                    LimitEditor(
                        current = null, waitText = waitText, pending = false,
                        onSet = { m -> vm.setLimit(ref.pkg, m); openPkg = null; query = "" },
                        onRemove = {}, onCancelRequest = {},
                    )
                }
            }

            SectionLabel("Loosening takes")
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                CircleIconButton("M5 12h14", { vm.setLimitWait(g.limitWaitHours - LimitPolicy.STEP_HOURS) }, size = 48.dp, description = "A day less")
                Text(waitText, color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
                CircleIconButton(SIcons.Plus, { vm.setLimitWait(g.limitWaitHours + LimitPolicy.STEP_HOURS) }, size = 48.dp, description = "A day more")
            }
            Note(
                if (g.limits.isEmpty() && g.pendingLimits.isEmpty()) "Choose now: 1 to 7 days. Once you have a limit this can only be made longer."
                else "This can only be made longer now. A request that is already waiting keeps the wait it was made with.",
            )

            SectionLabel("Good to know")
            Note("The day starts at the time you chose under Floating timer > A new day starts at. Time is counted while the app is in front and the screen is on.")
            Note("It works with the Accessibility permission, like the app guard. Switching the permission off in Android's settings stops it; Steadfast says so here.")
            Note("Steadfast, Settings, the phone and calls, your keyboard and file pickers can't be limited.")
        }
        AccessDisclosureSheet(info) { info = false }
    }
}

/** An app with its round icon, name and an optional second line. */
@Composable
private fun AppLine(ref: AppRef?, label: String, sub: String?, onClick: () -> Unit, vm: AppViewModel) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.985f, onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ref != null) { RoundAppIcon(ref, 40.dp, vm::icon); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(label, color = p.text, fontSize = 18.sp, maxLines = 1)
            if (sub != null) Text(sub, color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** The minutes stepper with what the choice will do: set it now, wait, remove, or cancel a waiting request. */
@Composable
private fun LimitEditor(
    current: Int?, waitText: String, pending: Boolean,
    onSet: (Int) -> Unit, onRemove: () -> Unit, onCancelRequest: () -> Unit,
) {
    val p = LocalPalette.current
    var minutes by remember(current) { mutableStateOf(current ?: LimitPolicy.DEFAULT_MINUTES) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            CircleIconButton("M5 12h14", { minutes = LimitPolicy.step(minutes, up = false) }, size = 48.dp, description = "Less time")
            Text("${LimitPolicy.label(minutes)} a day", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
            CircleIconButton(SIcons.Plus, { minutes = LimitPolicy.step(minutes, up = true) }, size = 48.dp, description = "More time")
        }
        val action = when {
            current == null -> "Set the limit"
            minutes < current -> "Lower it now"
            minutes > current -> "Raise it after $waitText"
            else -> null
        }
        Spacer(Modifier.padding(top = 10.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (action != null) PillButton(action, { onSet(minutes) }, enabled = !(pending && current != null && minutes > current), small = true)
            if (current != null && !pending) PillButton("Remove after $waitText", onRemove, filled = false, small = true)
            if (pending) PillButton("Cancel the change", onCancelRequest, filled = false, small = true)
        }
        if (pending) Text("A change is already waiting for this app.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.padding(bottom = 8.dp))
    }
}
