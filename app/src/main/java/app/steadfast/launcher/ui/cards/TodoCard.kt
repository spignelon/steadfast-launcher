package app.steadfast.launcher.ui.cards

import android.app.DatePickerDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.model.Task
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Danger = Color(0xFFFF6B6B)

fun dueLabel(day: Long): String {
    val today = LocalDate.now().toEpochDay()
    return when (day) {
        today -> "Today"
        today + 1 -> "Tomorrow"
        today - 1 -> "Yesterday"
        else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
    }
}

@Composable
private fun rememberDatePicker(onPick: (Long) -> Unit): () -> Unit {
    val context = LocalContext.current
    val cb = rememberUpdatedState(onPick)
    return {
        val now = LocalDate.now()
        DatePickerDialog(context, { _, y, m, d -> cb.value(LocalDate.of(y, m + 1, d).toEpochDay()) }, now.year, now.monthValue - 1, now.dayOfMonth).show()
    }
}

@Composable
fun TodoCard(vm: AppViewModel, expanded: Boolean, collapsible: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val open = tasks.filter { !it.done }
    val done = tasks.filter { it.done }
    var draft by remember { mutableStateOf("") }
    var draftDue by remember { mutableStateOf<Long?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var showDone by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<Pair<Task, Int>?>(null) }
    LaunchedEffect(undo) { if (undo != null) { delay(4500); undo = null } }
    val pickDraftDue = rememberDatePicker { draftDue = it }

    CardFrame(
        title = "Tasks",
        subtitle = if (open.isEmpty()) "All clear" else "${open.size} open",
        expanded = expanded, collapsible = collapsible, onToggle = onToggle,
    ) {
        Column(Modifier.animateContentSize()) {
            // add row
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.text.copy(alpha = 0.07f)).padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (draft.isEmpty()) Text("Add a task", color = p.textDim, fontSize = 16.sp)
                    BasicTextField(
                        draft, { draft = it }, singleLine = true, textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 16.sp),
                        cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.addTask(draft, draftDue); draft = ""; draftDue = null }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(Modifier.size(40.dp).clip(CircleShape).pressable(onClick = pickDraftDue), contentAlignment = Alignment.Center) {
                    SIcon(SIcons.Calendar, if (draftDue != null) p.accent else p.textDim, size = 20.dp, description = "Set due date")
                }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(if (draft.isNotBlank()) p.accent else p.text.copy(alpha = 0.08f))
                        .pressable(enabled = draft.isNotBlank(), onClick = { vm.addTask(draft, draftDue); draft = ""; draftDue = null }),
                    contentAlignment = Alignment.Center,
                ) { SIcon(SIcons.Plus, if (draft.isNotBlank()) p.onAccent else p.textDim, size = 20.dp, description = "Add task") }
            }
            if (draftDue != null) {
                Row(Modifier.padding(top = 8.dp, start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Due ${dueLabel(draftDue!!)}", color = p.accent, fontSize = 13.sp)
                    Box(Modifier.padding(start = 6.dp).size(24.dp).pressable { draftDue = null }, contentAlignment = Alignment.Center) { SIcon(SIcons.Close, p.textDim, size = 14.dp, description = "Clear due date") }
                }
            }
            Spacer(Modifier.padding(top = 6.dp))

            open.forEach { task ->
                androidx.compose.runtime.key(task.id) {
                    TaskRow(
                        task = task, editing = editingId == task.id,
                        onStartEdit = { editingId = task.id },
                        onEndEdit = { text -> if (editingId == task.id) editingId = null; vm.editTask(task.id, text) },
                        onToggle = { vm.toggleTask(task.id) },
                        onDelete = { undo = task to tasks.indexOfFirst { it.id == task.id }; vm.deleteTask(task.id) },
                        // In tabs mode the pager owns horizontal swipes, so rows get a delete button instead.
                        swipeable = collapsible,
                        onSetDue = { vm.setTaskDue(task.id, it) },
                    )
                }
            }
            if (open.isEmpty() && done.isEmpty()) Text("Nothing to do. Enjoy the quiet.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp))

            if (done.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).pressable(pressedScale = 0.98f) { showDone = !showDone }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Completed (${done.size})", color = p.textDim, fontSize = 13.sp, letterSpacing = 0.5.sp)
                    }
                    if (showDone) Text("Clear", color = p.accent, fontSize = 13.sp, modifier = Modifier.pressable { vm.clearDoneTasks() }.padding(8.dp))
                }
                if (showDone) done.forEach { task ->
                    androidx.compose.runtime.key(task.id) {
                        Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.99f) { vm.toggleTask(task.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Check(true)
                            Spacer(Modifier.width(14.dp))
                            Text(task.text, color = p.textDim, fontSize = 16.sp, textDecoration = TextDecoration.LineThrough, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            undo?.let { (task, index) ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(p.text.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Task deleted", color = p.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("Undo", color = p.accent, fontSize = 14.sp, modifier = Modifier.pressable { vm.restoreTask(task, index); undo = null }.padding(10.dp))
                }
            }
        }
    }
}

@Composable
private fun Check(on: Boolean) {
    val p = LocalPalette.current
    val bg by animateColorAsState(if (on) p.accent else Color.Transparent, label = "check")
    Box(
        Modifier.size(24.dp).clip(CircleShape).background(bg).border(1.5.dp, if (on) p.accent else p.text.copy(alpha = 0.3f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) SIcon(SIcons.Check, p.onAccent, size = 15.dp, strokeWidth = 2.6f) }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TaskRow(
    task: Task,
    editing: Boolean,
    onStartEdit: () -> Unit,
    onEndEdit: (String) -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    swipeable: Boolean,
    onSetDue: (Long?) -> Unit,
) {
    val p = LocalPalette.current
    val toggle = rememberUpdatedState(onToggle)
    val delete = rememberUpdatedState(onDelete)
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { toggle.value(); false } // complete, then snap back
            SwipeToDismissBoxValue.EndToStart -> { delete.value(); true }
            SwipeToDismissBoxValue.Settled -> false
        }
    })
    val pickDue = rememberDatePicker(onSetDue)
    val overdue = task.dueDay != null && task.dueDay < LocalDate.now().toEpochDay()
    val dragging = state.dismissDirection != SwipeToDismissBoxValue.Settled

    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = swipeable,
        enableDismissFromEndToStart = swipeable,
        gesturesEnabled = swipeable,
        backgroundContent = {
            val dir = state.dismissDirection
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(
                    when (dir) {
                        SwipeToDismissBoxValue.StartToEnd -> p.accent.copy(alpha = 0.35f)
                        SwipeToDismissBoxValue.EndToStart -> Danger.copy(alpha = 0.35f)
                        else -> Color.Transparent
                    },
                ).padding(horizontal = 16.dp),
                contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (dir == SwipeToDismissBoxValue.StartToEnd) SIcon(SIcons.Check, p.text, size = 22.dp)
                if (dir == SwipeToDismissBoxValue.EndToStart) SIcon(SIcons.Trash, p.text, size = 22.dp)
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth()
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Mark done") { onToggle(); true },
                        CustomAccessibilityAction("Delete task") { onDelete(); true },
                    )
                }
                .let { if (dragging) it.background(if (p.glass) Color(0xFF22222B) else p.card) else it }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.semantics { contentDescription = "Mark ${task.text} as done" }.pressable(pressedScale = 0.88f, onClick = onToggle).padding(end = 14.dp)) { Check(false) }
            if (editing) {
                val focus = remember { FocusRequester() }
                var text by remember { mutableStateOf(task.text) }
                var focused by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(
                    text, { text = it }, singleLine = true, textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 16.sp), cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onEndEdit(text) }),
                    modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged {
                        if (focused && !it.isFocused) onEndEdit(text)
                        focused = it.isFocused
                    },
                )
                Box(Modifier.size(36.dp).pressable(onClick = pickDue), contentAlignment = Alignment.Center) { SIcon(SIcons.Calendar, if (task.dueDay != null) p.accent else p.textDim, size = 19.dp, description = "Set due date") }
                if (task.dueDay != null) Box(Modifier.size(36.dp).pressable { onSetDue(null) }, contentAlignment = Alignment.Center) { SIcon(SIcons.Close, p.textDim, size = 16.dp, description = "Clear due date") }
            } else {
                Text(task.text, color = p.text, fontSize = 16.sp, modifier = Modifier.weight(1f).pressable(pressedScale = 0.99f, onClick = onStartEdit))
                if (task.dueDay != null) Text(dueLabel(task.dueDay), color = if (overdue) Danger else p.textDim, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
            }
            if (!swipeable) Box(Modifier.size(36.dp).pressable(onClick = onDelete), contentAlignment = Alignment.Center) { SIcon(SIcons.Trash, p.textDim, size = 18.dp, description = "Delete task") }
        }
    }
}
