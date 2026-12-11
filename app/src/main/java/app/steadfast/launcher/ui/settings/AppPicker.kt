package app.steadfast.launcher.ui.settings

import app.steadfast.launcher.ui.theme.LocalLook
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.data.Fuzzy
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay

/**
 * Searchable checklist of every installed app. [limit] caps how many can be selected (null = no cap).
 *
 * With [vm] set (the settings page), tapping an unselected app asks for it to be added after the 7 + 3 day delay
 * and rows show the state of waiting requests. Without it (first-time setup) selection is immediate.
 */
@Composable
fun AppPicker(
    all: List<AppRef>,
    selected: List<AppRef>,
    limit: Int?,
    onToggle: (AppRef) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp = 24.dp,
    vm: app.steadfast.launcher.AppViewModel? = null,
    pending: List<app.steadfast.launcher.model.PendingApp> = emptyList(),
    pendingCount: Int = 0,
) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by remember { mutableStateOf("") }
    var flashLimit by remember { mutableStateOf(false) }
    LaunchedEffect(flashLimit) { if (flashLimit) { delay(1400); flashLimit = false } }
    val selectedKeys = remember(selected) { selected.mapTo(HashSet()) { it.key } }
    val shown = remember(all, query) {
        if (query.isBlank()) all else all.mapNotNull { a -> Fuzzy.score(a.label, query).takeIf { it >= 0 }?.let { a to it } }.sortedByDescending { it.second }.map { it.first }
    }
    val pendingByKey = remember(pending) { pending.associateBy { it.app.key } }
    val now = if (vm != null && pending.isNotEmpty()) rememberStampNow(vm, 1000).value else null
    var expanded by remember { mutableStateOf<String?>(null) }
    val counterColor by animateColorAsState(if (flashLimit) LocalLook.current.danger else p.accent, label = "counter")

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).clip(LocalLook.current.pill).background(p.text.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SIcon(SIcons.Search, tint = p.textDim, size = 20.dp)
                Box(Modifier.weight(1f).padding(start = 10.dp)) {
                    if (query.isEmpty()) Text("Filter apps", color = p.textDim, fontSize = 16.sp)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 16.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
                }
            }
            Text(
                if (limit == null) "${selected.size} selected" else "${selected.size + pendingCount}/$limit", color = counterColor, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        if (flashLimit) Text(
            "Your home is full. Remove an app first.", color = LocalLook.current.danger, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
        )
        if (shown.isEmpty()) Text(
            if (query.isBlank()) "No apps found." else "No apps match \u201c${query.trim()}\u201d.",
            color = p.textDim, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomPadding)) {
            items(shown, key = { it.key }) { ref ->
                val on = ref.key in selectedKeys
                val waiting = pendingByKey[ref.key]
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().pressable(
                            pressedScale = 0.985f,
                            // A shortcut can be taken away from here; apps can only be uninstalled in Android's settings.
                            onLongClick = if (ref.isShortcut && vm != null && waiting == null) { { expanded = if (expanded == ref.key) null else ref.key } } else null,
                        ) {
                            when {
                                waiting != null -> expanded = if (expanded == ref.key) null else ref.key
                                !on && limit != null && selected.size + pendingCount >= limit -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.Reject)
                                    flashLimit = true
                                }
                                else -> onToggle(ref)
                            }
                        }.padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(ref.label, color = p.text, fontSize = 18.sp, maxLines = 1)
                            if (waiting != null && now != null) Text(pendingStatus(waiting, now), color = p.textDim, fontSize = 12.sp, maxLines = 1)
                            else if (ref.isShortcut) {
                                val source = remember(ref.pkg) { appLabelOf(context, ref.pkg) }
                                Text(if (source != null) "Shortcut · $source" else "Shortcut", color = p.textDim, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        Box(
                            Modifier.size(26.dp).clip(LocalLook.current.round)
                                .background(if (on) p.accent else Color.Transparent)
                                .border(1.5.dp, if (on || waiting != null) p.accent else p.text.copy(alpha = 0.25f), LocalLook.current.round),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) SIcon(SIcons.Check, tint = p.onAccent, size = 16.dp, strokeWidth = 2.6f)
                            else if (waiting != null) SIcon(SIcons.Clock, tint = p.accent, size = 14.dp)
                        }
                    }
                    if (ref.isShortcut && vm != null && waiting == null && expanded == ref.key) {
                        Text("This only removes it from Steadfast. The browser keeps its own copy.", color = p.textDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp))
                        PillButton("Remove shortcut", { vm.deleteShortcut(ref); expanded = null }, filled = false, small = true, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp))
                    }
                    if (waiting != null && now != null && expanded == ref.key) {
                        PendingControls(vm!!, waiting, now, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), showStatus = false)
                    }
                }
            }
        }
    }
}

private fun appLabelOf(context: android.content.Context, pkg: String): String? = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrNull()
