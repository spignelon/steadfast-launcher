package app.steadfast.launcher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.SheetAction
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Opens the system picker for a backup file; returns the launcher to call. */
@Composable
fun rememberRestorePicker(vm: AppViewModel): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.readBackup(uri) }
    return { launcher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/plain", "application/octet-stream")) }
}

@Composable
fun BackupPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) vm.exportBackup(uri) }
    val restore = rememberRestorePicker(vm)
    PageScaffold("Backup", onBack = { vm.backupMessage = null; vm.pop() }) {
        SectionLabel("Your data")
        SettingRow("Back up to a file", "Everything: settings, look, themes, tasks and notes, in one .zip", onClick = {
            vm.backupMessage = null
            export.launch("steadfast-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip")
        }) { SIcon(SIcons.Chevron, p.textDim, size = 20.dp) }
        SettingRow("Restore from a file", "Tasks and notes are added to what you have", onClick = {
            vm.backupMessage = null
            restore()
        }) { SIcon(SIcons.Chevron, p.textDim, size = 20.dp) }
        SettingRow("Finish setup", "Permissions and apps to switch back on after a restore", onClick = { vm.push(Route.SETUP_CHECK) }) {
            SIcon(SIcons.Chevron, p.textDim, size = 20.dp)
        }
        vm.backupMessage?.let {
            Text(it, color = p.accent, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
        }
        SectionLabel("Good to know")
        Text(
            "The backup holds your background picture, imported font, imported themes, notes and tasks. It isn't encrypted, so keep it somewhere private. " +
                "It stays on the device or in the place you save it. After reinstalling, restore it from the first setup screen: your look and data come back, " +
                "and Steadfast lists the Android permissions to switch on again. Waits that were running start again. " +
                "Web app shortcuts and the phone's own wallpaper can't be saved.\n\n" +
                "Restoring over a set-up phone never adds an app straight away: apps the backup has that this phone doesn't wait their turn first.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}

/** Confirmation shown after a backup file has been read and checked. Lives in Root so onboarding can use it too. */
@Composable
fun RestoreSheet(vm: AppViewModel) {
    val p = LocalPalette.current
    val b = vm.pendingRestore
    SheetHost(b != null, vm::cancelRestore) {
        if (b == null) return@SheetHost
        val whenText = if (b.exportedAt > 0) SimpleDateFormat("d MMM yyyy", LocalConfiguration.current.locales[0]).format(Date(b.exportedAt)) else null
        Text("Restore this backup?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            val files = vm.restoreFiles
            val extras = if (files == null) emptyList() else listOfNotNull(
                files.themes.size.takeIf { it > 0 }?.let { "$it imported ${if (it == 1) "theme" else "themes"}" },
                "your background picture".takeIf { files.image != null },
                "your font".takeIf { files.font != null },
            )
            if (extras.isNotEmpty()) Text("Includes " + extras.joinToString(", ") + ".", color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp)
            Text(
                (if (whenText != null) "Made on $whenText. " else "") +
                    "${b.settings.profiles.size} ${if (b.settings.profiles.size == 1) "profile" else "profiles"}, " +
                    "${b.tasks.size} ${if (b.tasks.size == 1) "task" else "tasks"}, ${b.notes.size} ${if (b.notes.size == 1) "note" else "notes"}.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp,
            )
            Text(
                "Your settings are replaced. Tasks and notes are added to what you already have.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        SheetAction("Restore", SIcons.Check) { vm.confirmRestore() }
        SheetAction("Cancel", SIcons.Back) { vm.cancelRestore() }
    }
}
