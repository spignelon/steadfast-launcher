package app.steadfast.launcher.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

fun List<Note>.sortedForDisplay(): List<Note> = filterNot { it.isBlank }.sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updated })

@Composable
fun NoteRow(note: Note, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.985f, onLongClick = onLongClick, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(note.heading.ifBlank { "Untitled" }, color = p.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note.preview.isNotBlank()) Text(note.preview, color = p.textDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        if (note.pinned) SIcon(SIcons.Pin, p.accent, Modifier.padding(start = 8.dp), size = 16.dp)
    }
}

@Composable
fun NotesCard(vm: AppViewModel, expanded: Boolean, collapsible: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val notes by vm.notes.collectAsStateWithLifecycle()
    val shown = remember(notes) { notes.sortedForDisplay() }
    CardFrame(
        title = "Notes",
        subtitle = if (shown.isEmpty()) "Nothing yet" else "${shown.size} ${if (shown.size == 1) "note" else "notes"}",
        expanded = expanded, collapsible = collapsible, onToggle = onToggle,
    ) {
        shown.take(3).forEach { n -> NoteRow(n, onClick = { vm.openNote(n.id) }) }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            PillButton("New note", onClick = vm::newNote, small = true)
            if (shown.size > 3) Text("All notes (${shown.size})", color = p.accent, fontSize = 14.sp, modifier = Modifier.pressable { vm.push(Route.NOTES_LIST) }.padding(10.dp))
        }
    }
}
