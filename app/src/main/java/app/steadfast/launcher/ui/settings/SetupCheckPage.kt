package app.steadfast.launcher.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.data.IconPacks
import app.steadfast.launcher.data.PrivateDnsStatus
import app.steadfast.launcher.data.SafeWebPolicy
import app.steadfast.launcher.guard.GuardAccess
import app.steadfast.launcher.model.CardType
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.WeatherSource
import app.steadfast.launcher.safeweb.PrivateDnsCheck
import app.steadfast.launcher.safeweb.SafeWebController
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.rememberDefaultLauncher
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

private fun Context.granted(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

private fun Context.open(intent: Intent) { runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

private fun Context.packageUri() = Uri.parse("package:$packageName")

/**
 * What a restore can't do by itself: Android only lets the person grant permissions and install apps. One row per thing the
 * restored settings need; a tick once it is done. Looked at again every time the person comes back.
 */
@Composable
fun SetupCheckPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    val installed by vm.installed.collectAsStateWithLifecycle()
    val loaded by vm.installedLoaded.collectAsStateWithLifecycle()
    val home = rememberDefaultLauncher()
    val vpnDown by (context.applicationContext as SteadfastApp).safeWebMonitor.down.collectAsStateWithLifecycle()

    // Asked for once; if Android no longer shows its question, the second tap opens the settings page instead.
    var askedNotify by remember { androidx.compose.runtime.mutableStateOf(false) }
    var askedLocation by remember { androidx.compose.runtime.mutableStateOf(false) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }
    val askVpn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) SafeWebController.start(context)
        checks++
    }

    @Composable
    fun Step(title: String, why: String, done: Boolean, onClick: () -> Unit) {
        SettingRow(title, if (done) "Done" else why, onClick = onClick.takeUnless { done }) {
            SIcon(if (done) SIcons.Check else SIcons.Chevron, if (done) p.accent else p.textDim, size = 20.dp)
        }
    }

    @Composable
    fun Note(text: String) {
        Text(text, color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    }

    PageScaffold("Finish setup", onBack = { vm.backupMessage = null; vm.pop() }) {
        vm.backupMessage?.let { Note(it) }
        // Reading [checks] makes the rows look again after the person comes back from a system screen.
        val again = checks
        SectionLabel("Permissions")
        Step("Default home app", "So the Home button brings you to Steadfast", home.isDefault, home.request)

        if (s.guard.any || s.bedtime.enabled || s.morning.enabled || s.safeWeb.enabled) {
            val on = remember(again) { GuardAccess.isEnabled(context) }
            Step("Accessibility", "Needed for the app guard, bedtime, the morning lock, daily limits, the timer and Safe web. Steadfast only learns which app is open", on) {
                context.open(GuardAccess.settingsIntent())
            }
            if (!on && Build.VERSION.SDK_INT >= 33) SettingRow(
                "Switch greyed out?", "Open App info, then the three dots, then Allow restricted settings",
                onClick = { context.open(GuardAccess.appInfoIntent(context)) },
            ) { SIcon(SIcons.Chevron, p.textDim, size = 20.dp) }
        }

        if (s.safeWeb.enabled && s.safeWeb.method == SafeWebMethod.LOCAL_VPN) {
            val allowed = remember(again) { SafeWebController.consentIntent(context) == null }
            Step("Safe web filter", if (allowed) "Allowed, but not running yet. Tap to open Safe web" else "Allow Steadfast to run its filter (a local VPN)", allowed && !vpnDown) {
                val consent = SafeWebController.consentIntent(context)
                if (consent != null) askVpn.launch(consent) else vm.push(Route.SAFE_WEB)
            }
        }
        if (s.safeWeb.enabled && s.safeWeb.method == SafeWebMethod.PRIVATE_DNS) {
            val ok = remember(again) { PrivateDnsCheck.status(context, SafeWebPolicy.privateDnsHost(s.safeWeb.level)) == PrivateDnsStatus.OK }
            Step("Safe web Private DNS", "Set Android's Private DNS again. Safe web shows the steps", ok) { vm.push(Route.SAFE_WEB) }
        }

        if (Build.VERSION.SDK_INT >= 33) {
            val on = remember(again) { context.granted(Manifest.permission.POST_NOTIFICATIONS) }
            Step("Notifications", "For finished timers and apps that are ready to add", on) {
                if (!askedNotify) { askedNotify = true; askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }
                else context.open(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }
        if (s.weather.enabled && s.weather.source == WeatherSource.GPS) {
            val on = remember(again) { context.granted(Manifest.permission.ACCESS_COARSE_LOCATION) }
            Step("Location", "For the weather where you are", on) {
                if (!askedLocation) { askedLocation = true; askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
                else context.open(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, context.packageUri()))
            }
        }
        if (Build.VERSION.SDK_INT >= 31 && s.cards.any { it.type == CardType.TIMER && it.enabled }) {
            val on = remember(again) { context.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms() }
            Step("Exact alarms", "So the timer rings on the second", on) {
                context.open(Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, context.packageUri()))
            }
        }

        val wanted = s.profiles.flatMap { it.apps }.distinctBy { it.key }
        val here = installed.mapTo(HashSet()) { it.key }
        val missing = if (loaded) wanted.filter { it.key !in here } else emptyList()
        val missingApps = missing.filter { !it.isShortcut }
        val missingShortcuts = missing.filter { it.isShortcut }
        val pack = s.home.iconPack
        val packMissing = pack != null && remember(again) { IconPacks.installed(context).none { it.pkg == pack } }
        if (missingApps.isNotEmpty() || missingShortcuts.isNotEmpty() || packMissing) SectionLabel("To install again")
        if (missingApps.isNotEmpty()) Note(
            "Not on this phone yet: " + missingApps.joinToString(", ") { s.appPrefs[it.key]?.label ?: it.label } +
                ". Install them and they appear on your home screen again, with no waiting.",
        )
        if (missingShortcuts.isNotEmpty()) Note(
            "Web app shortcuts can't be saved by any backup: " + missingShortcuts.joinToString(", ") { it.label } +
                ". Add them again from your browser (\"Add to Home screen\").",
        )
        if (packMissing) Note("The icon pack you used isn't installed: $pack.")

        if (s.safeWeb.enabled || vm.restoredHadStrict) {
            SectionLabel("Only with a computer")
            Note("If you had turned on Safe web's Strict or Self-healing, those adb commands have to be run again. See Safe web > Make it hard to undo.")
        }
    }
}
