package app.steadfast.launcher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.ChooserTarget
import app.steadfast.launcher.slot
import app.steadfast.launcher.gestures.SystemActions
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.LayoutMode
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.ChoiceChips
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

private fun GestureAction.describe(): String = when (type) {
    GestureType.NONE -> "Off"
    GestureType.SEARCH -> "Opens search"
    GestureType.NOTIFICATIONS -> "Pulls down notifications"
    GestureType.LOCK -> "Locks the screen"
    GestureType.SETTINGS -> "Opens settings"
    GestureType.APP -> app?.let { "Opens ${it.label}" } ?: "Choose an app"
    GestureType.QUICK_PANEL -> "Shows settings, contacts, phone and messages"
    GestureType.CAMERA -> "Opens the camera"
}

@Composable
fun GesturesPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val g = s.gestures
    val notificationsOk = remember { SystemActions.notificationsAvailable(ctx) }
    var rev by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { rev++ } // re-check the lock permission after the system screen closes
    val canLock = remember(rev) { SystemActions.canLock(ctx) }
    val needsLock = listOf(g.swipeUp, g.swipeDown, g.swipeLeft, g.swipeRight, g.doubleTap).any { it.type == GestureType.LOCK }
    val askLock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { rev++ }

    val types = buildList {
        add(GestureType.NONE to "Off")
        add(GestureType.SEARCH to "Search")
        if (notificationsOk) add(GestureType.NOTIFICATIONS to "Notifications")
        add(GestureType.LOCK to "Lock")
        add(GestureType.SETTINGS to "Settings")
        add(GestureType.QUICK_PANEL to "Quick panel")
        add(GestureType.CAMERA to "Camera")
        add(GestureType.APP to "App")
    }

    @Composable
    fun Gesture(title: String, target: ChooserTarget, action: GestureAction, note: String? = null) {
        SectionLabel(title)
        ChoiceChips(types, action.type, { t ->
            if (t == GestureType.APP) {
                // An app can only be added after the wait, so this just opens the chooser.
                if (action.type != GestureType.APP) vm.chooseApp(target)
            } else {
                vm.setGesture(target, GestureAction(t))
                if (t == GestureType.LOCK && !canLock) askLock.launch(SystemActions.lockPermissionIntent(ctx))
            }
        })
        val waiting = s.pending.firstOrNull { it.slot == target.slot() }
        if (action.type == GestureType.APP) {
            SettingRow(action.app?.label ?: "No app chosen", "Tap to change", onClick = { vm.chooseApp(target) }) {
                SIcon(SIcons.Chevron, p.textDim, size = 20.dp)
            }
        } else if (waiting != null) {
            SettingRow("${waiting.app.label} is waiting", "Tap to see the countdown", onClick = { vm.chooseApp(target) }) {
                SIcon(SIcons.Chevron, p.textDim, size = 20.dp)
            }
        } else if (action.type != GestureType.NONE) {
            Text(action.describe(), color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        }
        if (note != null) Text(note, color = p.textDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
    }

    PageScaffold("Gestures", onBack = { vm.pop() }) {
        Text(
            "Everything here is optional. Touch and hold an empty spot on your home screen to open settings, always. Apps chosen here wait the same as home apps, and you add them the same way.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        Gesture("Double tap", ChooserTarget.DOUBLE_TAP, g.doubleTap, "Tap twice on an empty part of the screen.")
        Gesture("Swipe down", ChooserTarget.SWIPE_DOWN, g.swipeDown, "Works when the home screen is scrolled to the top.")
        Gesture("Swipe up", ChooserTarget.SWIPE_UP, g.swipeUp, "Works when the home screen is scrolled to the end.")
        val tabs = s.layout == LayoutMode.TABS
        Gesture(
            "Swipe left", ChooserTarget.SWIPE_LEFT, g.swipeLeft,
            if (tabs) "Not available with swipe tabs, which already use sideways swipes." else null,
        )
        Gesture(
            "Swipe right", ChooserTarget.SWIPE_RIGHT, g.swipeRight,
            if (tabs) "Not available with swipe tabs, which already use sideways swipes." else null,
        )

        if (needsLock || canLock) {
            SectionLabel("Locking the screen")
            Text(
                if (canLock) "Allowed. Steadfast can turn the screen off, and nothing else. Some phones ask for your PIN or pattern after a lock like this."
                else "Locking needs a one-time permission. Android will ask you to confirm; it only lets Steadfast turn the screen off.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                if (canLock) PillButton("Remove permission", { SystemActions.removeLockPermission(ctx); rev++ }, filled = false)
                else PillButton("Allow locking", { askLock.launch(SystemActions.lockPermissionIntent(ctx)) })
            }
        }
    }
}
