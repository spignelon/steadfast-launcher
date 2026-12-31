package app.steadfast.launcher.ui.home

import android.content.Intent
import app.steadfast.launcher.model.GestureType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.telecom.TelecomManager
import android.provider.Telephony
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

/** One thing the bedtime screen can open. [ref] gives the row its icon; an essential whose app can't be found has none. */
internal class BedtimeEntry(val label: String, val ref: AppRef?, val open: () -> Unit)

/** Phone, Messages, Contacts and the clock: what stays open when everything else is closed (bedtime, or Safe web being off). */
@Composable
internal fun essentialEntries(vm: AppViewModel, settings: Settings): List<BedtimeEntry> {
    val context = LocalContext.current
    val installed by vm.installed.collectAsStateWithLifecycle()
    val dial = Intent(Intent.ACTION_DIAL)
    val messages = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
    val contacts = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS)
    val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    // The app each row opens, for its icon.
    val icons = remember(installed, settings.clockApp) {
        fun of(pkg: String?) = installed.firstOrNull { !it.isShortcut && it.pkg == pkg }
        fun handler(i: Intent) = runCatching { i.resolveActivity(context.packageManager)?.packageName }.getOrNull()
        listOf(
            of(runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()) ?: of(handler(dial)),
            of(runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()) ?: of(handler(messages)),
            of(handler(contacts)),
            settings.clockApp ?: of(handler(alarms)),
        )
    }
    fun clock() {
        val app = settings.clockApp
        if (app != null && vm.launch(app)) return
        vm.launchHomeIntent(alarms, "No clock app found")
    }
    return listOf(
        BedtimeEntry("Phone", icons[0]) { vm.launchHomeIntent(dial, "No phone app found") },
        BedtimeEntry("Messages", icons[1]) { vm.launchHomeIntent(messages, "No messages app found") },
        BedtimeEntry("Contacts", icons[2]) { vm.launchHomeIntent(contacts, "No contacts app found") },
        BedtimeEntry("Clock", icons[3]) { clock() },
    )
}

/** The Tasks and Notes cards under a lock screen's list, unless switched off in Cards & layout. */
@Composable
private fun LockCards(vm: AppViewModel, settings: Settings) {
    if (!settings.lockCards) return
    Spacer(Modifier.height(18.dp))
    settings.cards.filter { it.type == CardType.TODO || it.type == CardType.NOTES }.forEach { CardItem(vm, it, collapsible = true) }
}

/** A swipe on a lock screen does one thing only: open the camera, when that swipe is set to the camera. */
private fun cameraSwipes(vm: AppViewModel, settings: Settings): Modifier {
    val g = settings.gestures
    val camera = GestureType.CAMERA
    return Modifier
        .pointerInput(g.swipeLeft.type, g.swipeRight.type) {
            var dx = 0f
            detectHorizontalDragGestures(
                onDragStart = { dx = 0f },
                onDragEnd = {
                    val action = if (dx > 0) g.swipeRight else g.swipeLeft
                    if (kotlin.math.abs(dx) > 72.dp.toPx() && action.type == camera) vm.openCamera()
                },
            ) { change, amount -> dx += amount; change.consume() }
        }
        .pointerInput(g.doubleTap.type) {
            if (g.doubleTap.type == camera) detectTapGestures(onDoubleTap = { vm.openCamera() })
        }
}

/**
 * What replaces the home screen while the bedtime lock is on: the clock, when bedtime ends, a short list, and tasks and notes.
 * Nothing else (no search, quick panel or settings); the only gesture is the camera.
 */
@Composable
fun BedtimeScreen(vm: AppViewModel, settings: Settings) {
    val p = LocalPalette.current
    val home = settings.home
    BackHandler(enabled = true) {} // Back does nothing: there is no screen behind this one

    val entries = essentialEntries(vm, settings) +
        settings.bedtime.extraApps.map { ref -> BedtimeEntry(settings.appPrefs[ref.key]?.label ?: ref.label, ref) { vm.launch(ref) } }
    BedtimeContent(
        settings, entries, modifier = cameraSwipes(vm, settings), icon = { ref, px -> vm.icon(ref, px) },
        below = { LockCards(vm, settings) },
    )
}

/** The bedtime screen itself, apart from how each row opens its app, so it can be tested on its own. */
@Composable
internal fun BedtimeContent(
    settings: Settings, entries: List<BedtimeEntry>,
    headline: String = "Bedtime until ${ProfileSchedules.clock(settings.bedtime.schedule.endMin)}",
    message: String = "Everything else is closed. Rest well.",
    action: @Composable () -> Unit = {},
    below: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    icon: (AppRef, Int) -> androidx.compose.ui.graphics.ImageBitmap?,
) {
    val p = LocalPalette.current
    val home = settings.home
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        // The status bar's space is outside the scroll, so rows never run under its icons.
        modifier.fillMaxSize().padding(top = statusTop).imePadding().verticalScroll(rememberScrollState()).padding(top = 40.dp, bottom = navBottom + 32.dp),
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
        settings, essentialEntries(vm, settings) + apps, modifier = cameraSwipes(vm, settings), icon = { ref, px -> vm.icon(ref, px) },
        headline = "Morning lock until ${ProfileSchedules.clock(MorningPolicy.current(settings.morning, t)?.endMin ?: 0)}",
        message = if (later != null) "Your work apps open at ${ProfileSchedules.clock(later)}." else "Start your day first. The rest can wait.",
        below = { LockCards(vm, settings) },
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
        below = { LockCards(vm, settings) },
        action = { Box(Modifier.padding(horizontal = 32.dp)) { app.steadfast.launcher.ui.components.PillButton("Fix it", onFix) } },
    )
}
