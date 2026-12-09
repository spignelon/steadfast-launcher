package app.steadfast.launcher.ui.cards

import androidx.compose.runtime.Composable
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.model.CardPrefs
import app.steadfast.launcher.model.CardType

fun CardType.title(): String = when (this) {
    CardType.TODO -> "Tasks"
    CardType.NOTES -> "Notes"
    CardType.TIMER -> "Timer"
}

@Composable
fun CardItem(vm: AppViewModel, prefs: CardPrefs, collapsible: Boolean) {
    val toggle = { vm.setCard(prefs.type) { it.copy(expanded = !it.expanded) } }
    when (prefs.type) {
        CardType.TODO -> TodoCard(vm, prefs.expanded, collapsible, toggle)
        CardType.NOTES -> NotesCard(vm, prefs.expanded, collapsible, toggle)
        CardType.TIMER -> TimerCard(vm, prefs.expanded, collapsible, toggle)
    }
}
