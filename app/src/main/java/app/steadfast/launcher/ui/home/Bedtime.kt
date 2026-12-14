package app.steadfast.launcher.ui.home

import android.content.Intent
import android.provider.AlarmClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.theme.LocalPalette

/** One thing the bedtime screen can open. The essentials have no [ref] (they are found by what they do). */
internal class BedtimeEntry(val label: String, val ref: AppRef?, val open: () -> Unit)

/**
 * What replaces the home screen while the bedtime lock is on: the clock, when bedtime ends, and a short list. Nothing else
 * (no search, cards, quick panel, gestures or settings) so there is nothing to scroll.
 */
@Composable
fun BedtimeScreen(vm: AppViewModel, settings: Settings) {
    val p = LocalPalette.current
    val home = settings.home
    BackHandler(enabled = true) {} // Back does nothing: there is no screen behind this one

    fun clock() {
        val app = settings.clockApp
        if (app != null && vm.launch(app)) return
        vm.launchHomeIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS), "No clock app found")
    }
    val entries = buildList {
        add(BedtimeEntry("Phone", null) { vm.launchHomeIntent(Intent(Intent.ACTION_DIAL), "No phone app found") })
        add(BedtimeEntry("Messages", null) { vm.launchHomeIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING), "No messages app found") })
        add(BedtimeEntry("Contacts", null) { vm.launchHomeIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS), "No contacts app found") })
        add(BedtimeEntry("Clock", null) { clock() })
        for (ref in settings.bedtime.extraApps) add(BedtimeEntry(settings.appPrefs[ref.key]?.label ?: ref.label, ref) { vm.launch(ref) })
    }

    BedtimeContent(settings, entries, icon = { ref, px -> vm.icon(ref, px) })
}

/** The bedtime screen itself, apart from how each row opens its app, so it can be tested on its own. */
@Composable
internal fun BedtimeContent(settings: Settings, entries: List<BedtimeEntry>, icon: (AppRef, Int) -> androidx.compose.ui.graphics.ImageBitmap?) {
    val p = LocalPalette.current
    val home = settings.home
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = statusTop + 40.dp, bottom = navBottom + 32.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.Start,
    ) {
        ClockHeader(home, onClockClick = {}, onDateClick = {}, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        Text(
            "Bedtime until ${ProfileSchedules.clock(settings.bedtime.schedule.endMin)}",
            color = p.accent, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 32.dp),
        )
        Text(
            "Everything else is closed. Rest well.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Start, modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            entries.forEach { e ->
                AppRow(
                    ref = e.ref ?: AppRef("", "bedtime:${e.label}", 0L, e.label), label = e.label, home = home,
                    icon = { px -> e.ref?.let { icon(it, px) } }, onClick = e.open, onLongClick = {},
                )
            }
        }
    }
}
