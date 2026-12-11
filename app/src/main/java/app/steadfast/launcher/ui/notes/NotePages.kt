package app.steadfast.launcher.ui.notes

import app.steadfast.launcher.ui.theme.pageBackground
import app.steadfast.launcher.ui.theme.LocalLook
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.ui.cards.NoteRow
import app.steadfast.launcher.ui.cards.sortedForDisplay
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.SheetAction
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.delay

private fun fileName(note: Note, ext: String): String {
    val base = note.heading.ifBlank { "note" }.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().take(40).ifBlank { "note" }
    return "$base.$ext"
}

private fun Note.asText(markdown: Boolean): String = buildString {
    if (title.isNotBlank()) append(if (markdown) "# $title\n\n" else "$title\n\n")
    append(body)
}

@Composable
fun NoteEditor(vm: AppViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val id = vm.editingNoteId
    val notes by vm.notes.collectAsStateWithLifecycle()
    // A note created a moment ago may not have reached the store yet: fall back to the in-memory draft.
    // Never pop from here: the exit animation keeps this composable alive after the page has been popped.
    val note = notes.firstOrNull { it.id == id } ?: vm.draftNote?.takeIf { it.id == id }
    if (id == null || note == null) return
    var title by remember(id) { mutableStateOf(note.title) }
    var body by remember(id) { mutableStateOf(note.body) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val bodyFocus = remember { FocusRequester() }
    // A brand-new note opens ready to type.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(id) {
        androidx.compose.runtime.withFrameNanos { }  // let the field attach first
        if (note.isBlank && vm.stack.lastOrNull() == app.steadfast.launcher.Route.NOTE_EDIT) {
            titleFocus.requestFocus()
            keyboard?.show()
        }
    }

    // Auto-save shortly after typing stops.
    LaunchedEffect(title, body) {
        delay(350)
        vm.saveNote(id, title, body)
    }
    fun close() {
        if (title.isBlank() && body.isBlank()) vm.deleteNote(id) else vm.saveNote(id, title, body)
        vm.pop()
    }
    BackHandler(enabled = !menu && !confirmDelete, onBack = ::close)

    val current = note.copy(title = title, body = body)
    val saveMd = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        uri?.let { saveTo(context, it, current.asText(true)) }
    }
    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let { saveTo(context, it, current.asText(false)) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().pageBackground(p).statusBarsPadding().imePadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(LocalLook.current.round).pressable(onClick = ::close), contentAlignment = Alignment.Center) { SIcon(SIcons.Back, p.text, size = 26.dp, description = "Back") }
                Box(Modifier.weight(1f))
                Box(Modifier.size(48.dp).clip(LocalLook.current.round).pressable { vm.togglePin(id) }, contentAlignment = Alignment.Center) { SIcon(SIcons.Pin, if (note.pinned) p.accent else p.textDim, size = 22.dp, description = if (note.pinned) "Unpin note" else "Pin note") }
                Box(Modifier.size(48.dp).clip(LocalLook.current.round).pressable { menu = true }, contentAlignment = Alignment.Center) { SIcon(SIcons.Share, p.textDim, size = 22.dp, description = "Share or export") }
                Box(Modifier.size(48.dp).clip(LocalLook.current.round).pressable { if (current.isBlank) close() else confirmDelete = true }, contentAlignment = Alignment.Center) { SIcon(SIcons.Trash, p.textDim, size = 22.dp, description = "Delete note") }
            }
            Column(Modifier.weight(1f).padding(horizontal = 24.dp, vertical = 8.dp)) {
                Box {
                    if (title.isEmpty()) Text("Title", color = p.textDim.copy(alpha = 0.7f), fontSize = 28.sp, fontWeight = FontWeight.Light)
                    BasicTextField(
                        title, { title = it.replace("\n", "") }, singleLine = true,
                        textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 28.sp, fontWeight = FontWeight.Light), cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { bodyFocus.requestFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                    )
                }
                // The body fills all the remaining space, so a tap anywhere in it puts the cursor in (the field scrolls itself).
                Box(Modifier.padding(top = 12.dp).fillMaxWidth().weight(1f)) {
                    if (body.isEmpty()) Text("Write something…", color = p.textDim.copy(alpha = 0.7f), fontSize = 17.sp)
                    BasicTextField(
                        body, { body = it },
                        textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 17.sp, lineHeight = 26.sp),
                        cursorBrush = SolidColor(p.accent),
                        modifier = Modifier.fillMaxSize().focusRequester(bodyFocus),
                    )
                }
            }
        }
        SheetHost(menu, onDismiss = { menu = false }) {
            SheetAction("Share as text", SIcons.Share) {
                menu = false
                runCatching {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, current.asText(false)).putExtra(Intent.EXTRA_SUBJECT, current.heading), null))
                }.onFailure { android.widget.Toast.makeText(context, "Couldn't share this note.", android.widget.Toast.LENGTH_SHORT).show() }
            }
            SheetAction("Save as Markdown (.md)", SIcons.Download) { menu = false; saveMd.launch(fileName(current, "md")) }
            SheetAction("Save as text (.txt)", SIcons.Download) { menu = false; saveTxt.launch(fileName(current, "txt")) }
        }
        SheetHost(confirmDelete, onDismiss = { confirmDelete = false }) {
            Text("Delete this note?", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
            SheetAction("Delete", SIcons.Trash, danger = true) { confirmDelete = false; vm.deleteNote(id); vm.pop() }
            SheetAction("Cancel", SIcons.Close) { confirmDelete = false }
        }
    }
}

@Composable
fun NotesListPage(vm: AppViewModel) {
    val p = LocalPalette.current
    val notes by vm.notes.collectAsStateWithLifecycle()
    val shown = remember(notes) { notes.sortedForDisplay() }
    var target by remember { mutableStateOf<Note?>(null) }
    Box(Modifier.fillMaxSize()) {
        PageScaffold("Notes", onBack = { vm.pop() }, actions = { CircleIconButton(SIcons.Plus, onClick = vm::newNote, size = 44.dp, description = "New note") }) {
            if (shown.isEmpty()) Text("No notes yet. Tap + to write one.", color = p.textDim, modifier = Modifier.padding(24.dp))
            shown.forEach { n -> Box(Modifier.padding(horizontal = 24.dp)) { NoteRow(n, onClick = { vm.openNote(n.id) }, onLongClick = { target = n }) } }
        }
        SheetHost(target != null, onDismiss = { target = null }) {
            target?.let { n ->
                Text(n.heading.ifBlank { "Untitled" }, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp), maxLines = 1)
                SheetAction(if (n.pinned) "Unpin" else "Pin to top", SIcons.Pin) { vm.togglePin(n.id); target = null }
                SheetAction("Delete", SIcons.Trash, danger = true) { vm.deleteNote(n.id); target = null }
            }
        }
    }
}

/** Writes an exported note, telling the user when the chosen place can't be written (full storage, revoked access). */
private fun saveTo(context: android.content.Context, uri: android.net.Uri, text: String) {
    val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
    android.widget.Toast.makeText(context, if (ok) "Saved." else "Couldn't save the note there.", android.widget.Toast.LENGTH_SHORT).show()
}
