package app.steadfast.launcher.ui.home

import android.content.Intent
import android.provider.AlarmClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import app.steadfast.launcher.data.MorningPolicy
import app.steadfast.launcher.data.ProfileSchedules
import app.steadfast.launcher.model.CardType
import app.steadfast.launcher.ui.cards.CardItem
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.ui.theme.LocalPalette

/** One thing the bedtime screen can open. The essentials have no [ref] (they are found by what they do). */
internal class BedtimeEntry(val label: String, val ref: AppRef?, val open: () -> Unit)

/** Phone, Messages, Contacts and the clock: what stays open when everything else is closed (bedtime, or Safe web being off). */
internal fun essentialEntries(vm: AppViewModel, settings: Settings): List<BedtimeEntry> {
    fun clock() {
        val app = settings.clockApp
        if (app != null && vm.launch(app)) return
        vm.launchHomeIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS), "No clock app found")
    }
    return listOf(
        BedtimeEntry("Phone", null) { vm.launchHomeIntent(Intent(Intent.ACTION_DIAL), "No phone app found") },
        BedtimeEntry("Messages", null) { vm.launchHomeIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING), "No messages app found") },
        BedtimeEntry("Contacts", null) { vm.launchHomeIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS), "No contacts app found") },
        BedtimeEntry("Clock", null) { clock() },
    )
}

/**
 * What replaces the home screen while the bedtime lock is on: the clock, when bedtime ends, and a short list. Nothing else
 * (no search, cards, quick panel, gestures or settings) so there is nothing to scroll.
 */
@Composable
fun BedtimeScreen(vm: AppViewModel, settings: Settings) {
    val p = LocalPalette.current
    val home = settings.home
    BackHandler(enabled = true) {} // Back does nothing: there is no screen behind this one

    val entries = essentialEntries(vm, settings) +
        settings.bedtime.extraApps.map { ref -> BedtimeEntry(settings.appPrefs[ref.key]?.label ?: ref.label, ref) { vm.launch(ref) } }
    BedtimeContent(settings, entries, icon = { ref, px -> vm.icon(ref, px) })
}

/** The bedtime screen itself, apart from how each row opens its app, so it can be tested on its own. */
@Composable
internal fun BedtimeContent(
    settings: Settings, entries: List<BedtimeEntry>,
    headline: String = "Bedtime until ${ProfileSchedules.clock(settings.bedtime.schedule.endMin)}",
    message: String = "Everything else is closed. Rest well.",
    action: @Composable () -> Unit = {},
    below: @Composable () -> Unit = {},
    icon: (AppRef, Int) -> androidx.compose.ui.graphics.ImageBitmap?,
) {
    val p = LocalPalette.current
    val home = settings.home
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        // The status bar's space is outside the scroll, so rows never run under its icons.
        Modifier.fillMaxSize().padding(top = statusTop).imePadding().verticalScroll(rememberScrollState()).padding(top = 40.dp, bottom = navBottom + 32.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.Start,
    ) {
        ClockHeader(home, onClockClick = {}, onDateClick = {}, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        Text(
            headline,
            color = p.accent, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 32.dp),
        )
        Text(
            message,
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Start, modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(20.dp))
        action()
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            entries.forEach { e ->
                AppRow(
                    ref = e.ref ?: AppRef("", "bedtime:${e.label}", 0L, e.label), label = e.label, home = home,
                    icon = { px -> e.ref?.let { icon(it, px) } }, onClick = e.open, onLongClick = {},
                )
            }
        }
        below()
    }
}

/**
 * What replaces the home screen during the morning lock: the clock, when it ends, the allowed apps, and the Tasks and Notes
 * cards. [now] is the minute on screen, so the work apps appear on time.
 */
@Composable
fun MorningScreen(vm: AppViewModel, settings: Settings, now: java.time.LocalDateTime) {
    val t = maxOf(now, java.time.LocalDateTime.now())
    BackHandler(enabled = true) {}

    val apps = MorningPolicy.allowedApps(settings, t).map { ref ->
        BedtimeEntry(settings.appPrefs[ref.key]?.label ?: ref.label, ref) { vm.open(ref) } // the mindful pause still applies
    }
    val later = MorningPolicy.workLaterAt(settings, t)
    BedtimeContent(
        settings, essentialEntries(vm, settings) + apps, icon = { ref, px -> vm.icon(ref, px) },
        headline = "Morning lock until ${ProfileSchedules.clock(MorningPolicy.current(settings.morning, t)?.endMin ?: 0)}",
        message = if (later != null) "Your work apps open at ${ProfileSchedules.clock(later)}." else "Start your day first. The rest can wait.",
        below = {
            Spacer(Modifier.height(18.dp))
            for (type in listOf(CardType.TODO, CardType.NOTES)) {
                settings.cards.firstOrNull { it.type == type }?.let { CardItem(vm, it, collapsible = true) }
            }
        },
    )
}

/**
 * What replaces the home screen while Safe web is switched on but not working (see SafeWebPolicy.isDown): the essentials, and a
 * button to the page that fixes it. Settings pages still open above this screen.
 */
@Composable
fun SafeWebDownScreen(vm: AppViewModel, settings: Settings, onFix: () -> Unit) {
    val entries = essentialEntries(vm, settings)
    BedtimeContent(
        settings, entries, icon = { ref, px -> vm.icon(ref, px) },
        headline = "Safe web is off",
        message = if (settings.safeWeb.method == app.steadfast.launcher.model.SafeWebMethod.LOCAL_VPN)
            "Its filter stopped, so your apps are closed until it is back."
        else "Private DNS isn't set to the Safe web provider, so your apps are closed until it is.",
        action = { Box(Modifier.padding(horizontal = 32.dp)) { app.steadfast.launcher.ui.components.PillButton("Fix it", onFix) } },
    )
}
