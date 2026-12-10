package app.steadfast.launcher.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val RowHeight = 60.dp

/**
 * The home apps in order, each with a handle on the right: press it and drag to move the app. The list scrolls itself when
 * you drag near the top or bottom. [onMove] gets the old and new position once you let go. TalkBack users get
 * "Move up" and "Move down" actions on each row instead.
 */
@Composable
fun ArrangeList(apps: List<AppRef>, onMove: (from: Int, to: Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val rowPx = with(density) { RowHeight.toPx() }
    val edgePx = with(density) { 72.dp.toPx() }
    val scroll = rememberScrollState()
    // Shown order. Changes at once on drop so the list never flashes back while the setting saves.
    val order: SnapshotStateList<AppRef> = remember(apps) { apps.toMutableStateList() }
    var dragging by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    var viewport by remember { mutableIntStateOf(0) }
    val last = order.lastIndex

    fun target(): Int = if (dragging < 0) -1 else ((dragging * rowPx + offset + rowPx / 2) / rowPx).toInt().coerceIn(0, maxOf(last, 0))

    // Scroll while the finger is near an edge. The dragged row stays under the finger.
    LaunchedEffect(dragging) {
        while (dragging >= 0) {
            val fingerY = dragging * rowPx + offset + rowPx / 2 - scroll.value
            val speed = when {
                fingerY < edgePx -> -((edgePx - fingerY) / edgePx).coerceIn(0f, 1f) * 28f
                fingerY > viewport - edgePx -> ((fingerY - (viewport - edgePx)) / edgePx).coerceIn(0f, 1f) * 28f
                else -> 0f
            }
            if (speed != 0f) offset += scroll.scrollBy(speed)
            delay(16)
        }
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in order.indices || to !in order.indices) return
        order.add(to, order.removeAt(from))
        onMove(from, to)
    }

    Column(modifier.onSizeChanged { viewport = it.height }.verticalScroll(scroll)) {
        val t = target()
        order.forEachIndexed { i, ref ->
            val shift = when {
                dragging < 0 || i == dragging -> 0f
                dragging < t && i in (dragging + 1)..t -> -rowPx
                t < dragging && i in t until dragging -> rowPx
                else -> 0f
            }
            val animatedShift by animateFloatAsState(shift, label = "shift")
            val isDragged = i == dragging
            Row(
                Modifier
                    .fillMaxWidth().height(RowHeight)
                    .graphicsLayer { translationY = if (isDragged) offset else animatedShift; alpha = if (isDragged) 0.95f else 1f }
                    .then(if (isDragged) Modifier.shadow(8.dp, RoundedCornerShape(14.dp)).background(p.surface.copy(alpha = 1f), RoundedCornerShape(14.dp)) else Modifier)
                    .padding(start = 24.dp)
                    .semantics {
                        customActions = buildList {
                            if (i > 0) add(CustomAccessibilityAction("Move up") { move(i, i - 1); true })
                            if (i < last) add(CustomAccessibilityAction("Move down") { move(i, i + 1); true })
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ref.label, color = p.text, fontSize = 18.sp, modifier = Modifier.weight(1f), maxLines = 1)
                Box(
                    Modifier.size(width = 72.dp, height = RowHeight)
                        .pointerInput(ref.key) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = order.indexOfFirst { it.key == ref.key }
                                    offset = 0f
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, amount -> change.consume(); offset += amount.y },
                                onDragEnd = {
                                    val from = dragging
                                    val to = target()
                                    dragging = -1; offset = 0f
                                    if (from >= 0) move(from, to)
                                },
                                onDragCancel = { dragging = -1; offset = 0f },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) { SIcon(SIcons.Drag, p.textDim, size = 24.dp, description = "Drag to move ${ref.label}") }
            }
        }
        if (order.isEmpty()) Text("No apps chosen yet.", color = p.textDim, modifier = Modifier.padding(24.dp))
    }
}
