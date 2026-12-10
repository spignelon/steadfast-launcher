package app.steadfast.launcher.ui.cards

import app.steadfast.launcher.ui.components.cyberFrame
import app.steadfast.launcher.ui.theme.LocalLook
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.Palette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

/** Card surface colour: a soft lift above the background, translucent on Glass. */
val Palette.card: Color get() = if (glass) surface else if (dark) surface.copy(alpha = 0.92f) else surface

/** Collapsible rounded card used by To-do, Notes and Timer. */
@Composable
fun CardFrame(
    title: String,
    subtitle: String?,
    expanded: Boolean,
    collapsible: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    val open = expanded || !collapsible
    val rotation by animateFloatAsState(if (open) 180f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "chevron")
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(LocalLook.current.shape(26.dp))
            .background(p.card)
            .cyberFrame(LocalLook.current.shape(26.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .let { if (collapsible) it.pressable(pressedScale = 0.99f, onClick = onToggle) else it }
                .padding(start = 22.dp, end = 18.dp, top = 18.dp, bottom = if (open) 6.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (LocalLook.current.cyber) title.uppercase() else title, color = if (LocalLook.current.cyber) p.accent else p.text,
                    fontSize = 19.sp, fontWeight = FontWeight.Medium, letterSpacing = if (LocalLook.current.cyber) 1.5.sp else 0.sp,
                )
                if (subtitle != null) Text(subtitle, color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp), maxLines = 1)
            }
            if (open) actions()
            if (collapsible) SIcon(SIcons.ChevronDown, p.textDim, Modifier.graphicsLayer { rotationZ = rotation }, size = 22.dp)
        }
        AnimatedVisibility(
            open,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 20.dp), content = content)
        }
    }
}
