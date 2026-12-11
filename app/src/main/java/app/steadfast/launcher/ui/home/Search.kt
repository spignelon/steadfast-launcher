package app.steadfast.launcher.ui.home

import app.steadfast.launcher.ui.theme.pageBackground
import app.steadfast.launcher.ui.theme.panelFrame
import app.steadfast.launcher.ui.theme.LocalLook
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.data.HomeSearch
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.blockTouchesBelow
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

@Composable
fun SearchOverlay(vm: AppViewModel, settings: Settings, homeApps: List<AppRef>, onClose: () -> Unit) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    BackHandler(onBack = onClose)

    val results = remember(query, homeApps, settings.appPrefs) {
        HomeSearch.search(homeApps, query) { settings.appPrefs[it.key]?.label ?: it.label }
    }

    LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }

    fun open(ref: AppRef) {
        keyboard?.hide()
        if (vm.open(ref)) onClose() else vm.refreshApps()
    }

    Column(
        Modifier
            .fillMaxSize()
            .pageBackground(p, Color(0xF2101015))
            .blockTouchesBelow()
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)
                .panelFrame(LocalLook.current.pill, p.text.copy(alpha = 0.08f))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SIcon(SIcons.Search, tint = p.textDim, size = 22.dp)
            Box(Modifier.weight(1f).padding(start = 12.dp)) {
                if (query.isEmpty()) Text(LocalLook.current.spec?.texts?.searchHint ?: "Search your apps", color = p.textDim, fontSize = 18.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 18.sp),
                    cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let { open(it.app) } }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Box(Modifier.pressable(onClick = onClose).padding(4.dp)) { SIcon(SIcons.Close, tint = p.textDim, size = 22.dp, description = "Close search") }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            items(results, key = { it.app.key }) { hit ->
                Row(
                    Modifier.fillMaxWidth()
                        .pressable(pressedScale = 0.98f) { open(hit.app) }
                        .padding(horizontal = 32.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(hit.label, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
                }
            }
            if (results.isEmpty() && query.isNotBlank()) item("none") {
                Text("Nothing on your home screen matches.", color = p.textDim, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 32.dp, vertical = 14.dp))
            }
            if (query.isNotBlank() && "settings".startsWith(query.trim().lowercase())) item("settings") {
                Row(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onClose(); vm.push(Route.SETTINGS) }
                        .padding(horizontal = 32.dp, vertical = 14.dp),
                ) { Text("Steadfast settings", color = p.accent, fontSize = 22.sp, fontWeight = FontWeight.Light) }
            }
        }
    }
}
