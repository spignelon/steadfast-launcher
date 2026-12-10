package app.steadfast.launcher.ui.settings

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay

/** Searchable checklist of every installed app with a hard cap on how many can be selected. */
@Composable
fun AppPicker(
    all: List<AppRef>,
    selected: List<AppRef>,
    limit: Int,
    onToggle: (AppRef) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp = 24.dp,
) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    var query by remember { mutableStateOf("") }
    var flashLimit by remember { mutableStateOf(false) }
    LaunchedEffect(flashLimit) { if (flashLimit) { delay(1400); flashLimit = false } }
    val selectedKeys = remember(selected) { selected.mapTo(HashSet()) { it.key } }
    val shown = remember(all, query) {
        if (query.isBlank()) all else all.mapNotNull { a -> Fuzzy.score(a.label, query).takeIf { it >= 0 }?.let { a to it } }.sortedByDescending { it.second }.map { it.first }
    }
    val counterColor by animateColorAsState(if (flashLimit) Color(0xFFFF6B6B) else p.accent, label = "counter")

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(p.text.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SIcon(SIcons.Search, tint = p.textDim, size = 20.dp)
                Box(Modifier.weight(1f).padding(start = 10.dp)) {
                    if (query.isEmpty()) Text("Filter apps", color = p.textDim, fontSize = 16.sp)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 16.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
                }
            }
            Text(
                "${selected.size}/$limit", color = counterColor, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        if (flashLimit) Text(
            "Limit reached. Remove an app first.", color = Color(0xFFFF6B6B), fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomPadding)) {
            items(shown, key = { it.key }) { ref ->
                val on = ref.key in selectedKeys
                Row(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.985f) {
                        if (!on && selected.size >= limit) {
                            haptic.performHapticFeedback(HapticFeedbackType.Reject)
                            flashLimit = true
                        } else onToggle(ref)
                    }.padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(ref.label, color = p.text, fontSize = 18.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Box(
                        Modifier.size(26.dp).clip(CircleShape)
                            .background(if (on) p.accent else Color.Transparent)
                            .border(1.5.dp, if (on) p.accent else p.text.copy(alpha = 0.25f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (on) SIcon(SIcons.Check, tint = p.onAccent, size = 16.dp, strokeWidth = 2.6f) }
                }
            }
        }
    }
}
