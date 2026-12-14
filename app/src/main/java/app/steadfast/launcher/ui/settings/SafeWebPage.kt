package app.steadfast.launcher.ui.settings

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.data.PrivateDnsStatus
import app.steadfast.launcher.data.SafeWebPolicy
import app.steadfast.launcher.model.DnsProvider
import app.steadfast.launcher.model.PendingSafeWeb
import app.steadfast.launcher.model.SafeWebChange
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.safeweb.PrivateDnsCheck
import app.steadfast.launcher.safeweb.Blocklist
import app.steadfast.launcher.safeweb.SafeWebController
import app.steadfast.launcher.safeweb.SafeWebState
import app.steadfast.launcher.safeweb.SafeWebStrict
import app.steadfast.launcher.safeweb.dns.DotProviders
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.SheetHost
import app.steadfast.launcher.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What one of the pending requests is for, in words. */
internal fun safeWebChangeTitle(kind: SafeWebChange): String = when (kind) {
    SafeWebChange.OFF -> "Turn Safe web off"
    SafeWebChange.LEVEL_ADULT_ONLY -> "Switch to adult sites only"
    SafeWebChange.METHOD_PRIVATE_DNS -> "Switch to Private DNS"
    SafeWebChange.LEAVE_STRICT -> "Leave Strict"
}

internal fun safeWebPendingStatus(p: PendingSafeWeb, now: Stamp): String = when (SafeWebPolicy.phase(p, now)) {
    SafeWebPolicy.Phase.WAITING -> "You can confirm in ${formatDuration(SafeWebPolicy.remainingMs(p, now))}"
    SafeWebPolicy.Phase.READY -> "Ready. Confirm to put it into effect."
}

internal fun strengthText(s: SafeWebPolicy.Strength): String = when (s) {
    SafeWebPolicy.Strength.OFF -> "Off"
    SafeWebPolicy.Strength.STANDARD -> "Standard"
    SafeWebPolicy.Strength.SELF_HEALING -> "Self-healing"
    SafeWebPolicy.Strength.ENFORCED -> "Strict (enforced by Android)"
}

/** What the setup is waiting for after the user chose a method. */
private enum class Wait { NONE, LIST, VPN, DNS, UPGRADE }

@Composable
fun SafeWebPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = context.applicationContext as SteadfastApp
    val sw = s.safeWeb
    val running by SafeWebState.running.collectAsStateWithLifecycle()
    val dns by app.safeWebMonitor.privateDns.collectAsStateWithLifecycle()
    val down by app.safeWebMonitor.down.collectAsStateWithLifecycle()
    val strictDns by app.safeWebMonitor.strictPrivateDns.collectAsStateWithLifecycle()
    val dnsFallback by SafeWebState.dnsFallback.collectAsStateWithLifecycle()
    val now by rememberStampNow(vm, 1000)
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    var level by remember { mutableStateOf(if (sw.enabled) sw.level else SafeWebLevel.FAMILY) }
    var method by remember { mutableStateOf(if (sw.enabled) sw.method else SafeWebMethod.LOCAL_VPN) }
    var waiting by remember { mutableStateOf(Wait.NONE) }
    var asking by remember { mutableStateOf<SafeWebChange?>(null) }
    var power by remember { mutableStateOf(false) }
    // what is waiting to be switched on after the VPN is allowed, when Safe web is already on (changing method to the filter)
    var switchToVpn by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var upgradeStatus by remember { mutableStateOf(PrivateDnsStatus.UNKNOWN) }

    var deviceOwner by remember { mutableStateOf(SafeWebStrict.isDeviceOwner(context)) }
    var secure by remember { mutableStateOf(SafeWebStrict.canWriteSecureSettings(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        deviceOwner = SafeWebStrict.isDeviceOwner(context); secure = SafeWebStrict.canWriteSecureSettings(context)
        app.safeWebMonitor.refreshPrivateDns()
    }
    val strength = SafeWebPolicy.strength(sw, secure, deviceOwner)

    fun copy(text: String) { scope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(ClipData.newPlainText("Steadfast", text))) } }

    // The VPN: allowed by the user in Android's own dialog, then started.
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) { SafeWebController.start(context, setup = true, level = level); waiting = Wait.VPN }
        else { waiting = Wait.NONE; switchToVpn = false; Toast.makeText(context, "Safe web needs the VPN to be allowed", Toast.LENGTH_SHORT).show() }
    }
    fun startLocal() {
        val i = SafeWebController.consentIntent(context)
        if (i == null) { SafeWebController.start(context, setup = true, level = level); waiting = Wait.VPN } else consent.launch(i)
    }

    /** Downloads the list (the first time), then asks Android to allow the VPN and starts the filter. */
    fun begin() { listError = null; waiting = Wait.LIST }

    // Wait for the filter to be up, then switch Safe web on (or the method over to it).
    LaunchedEffect(waiting) {
        if (waiting == Wait.LIST) {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Blocklist.ensure(context, force = Blocklist.load(context) == null) }
            if (ok) { waiting = Wait.NONE; startLocal() }
            else {
                waiting = Wait.NONE; switchToVpn = false
                listError = "Couldn't download the list. Check your internet connection and try again."
                Toast.makeText(context, "Couldn't download the list", Toast.LENGTH_SHORT).show()
            }
        }
        if (waiting == Wait.VPN) {
            val ok = kotlinx.coroutines.withTimeoutOrNull(15_000) { SafeWebState.running.first { it } } != null
            if (ok) {
                if (switchToVpn) vm.tightenSafeWeb { it.copy(method = SafeWebMethod.LOCAL_VPN, level = maxOf(it.level, level)) }
                else vm.enableSafeWeb(level, SafeWebMethod.LOCAL_VPN, strict = SafeWebStrict.isDeviceOwner(context))
            } else Toast.makeText(context, "The filter didn't start. Try again.", Toast.LENGTH_LONG).show()
            switchToVpn = false; waiting = Wait.NONE
        }
        if (waiting == Wait.UPGRADE) {
            val host = SafeWebPolicy.privateDnsHost(SafeWebLevel.FAMILY)
            if (secure) SafeWebStrict.setPrivateDns(context, host)
            while (true) {
                upgradeStatus = PrivateDnsCheck.status(context, host)
                if (upgradeStatus == PrivateDnsStatus.OK) {
                    vm.tightenSafeWeb { it.copy(level = SafeWebLevel.FAMILY) }; waiting = Wait.NONE; break
                }
                delay(1500)
            }
        }
        if (waiting == Wait.DNS) {
            val host = SafeWebPolicy.privateDnsHost(level)
            if (secure) SafeWebStrict.setPrivateDns(context, host)
            while (true) {
                app.safeWebMonitor.refreshPrivateDns()
                if (app.safeWebMonitor.privateDns.value == PrivateDnsStatus.OK) { vm.enableSafeWeb(level, SafeWebMethod.PRIVATE_DNS, strict = SafeWebStrict.isDeviceOwner(context)); waiting = Wait.NONE; break }
                delay(1500)
            }
        }
    }

    Box {
        PageScaffold("Safe web", onBack = { vm.pop() }) {
            Note("Blocks adult websites on this phone, in every browser and app. It works by hiding those sites' names, with a list that stays on the phone. You choose how strict it is, and turning it off takes 7 days, so a weak moment can't undo it.")

            if (!sw.enabled) {
                SectionLabel("1. How strict")
                ChoiceRow("Family-friendly", "Adult sites blocked. Google, Bing and DuckDuckGo are kept on safe search and YouTube on Restricted mode.", level == SafeWebLevel.FAMILY) { level = SafeWebLevel.FAMILY }
                ChoiceRow("Adult sites only", "Adult sites blocked. Searching and YouTube are left alone.", level == SafeWebLevel.ADULT_ONLY) { level = SafeWebLevel.ADULT_ONLY }

                SectionLabel("2. How it runs")
                ChoiceRow("Filter on this phone", "Recommended. A filter built into Steadfast, using Android's VPN slot. Not a real VPN: it only sees site names and sends nothing anywhere.", method == SafeWebMethod.LOCAL_VPN) { method = SafeWebMethod.LOCAL_VPN }
                ChoiceRow(
                    "I use my own VPN", if (android.os.Build.VERSION.SDK_INT >= 28) "Android allows one VPN at a time. Pick this to keep yours: Steadfast then uses a family Private DNS instead." else "Needs Android 9 or newer.",
                    method == SafeWebMethod.PRIVATE_DNS, enabled = android.os.Build.VERSION.SDK_INT >= 28,
                ) { method = SafeWebMethod.PRIVATE_DNS }

                if (method == SafeWebMethod.PRIVATE_DNS) PrivateDnsSteps(level, dns, secure, ::copy, waiting == Wait.DNS)
                if (method == SafeWebMethod.LOCAL_VPN && strictDns) StrictPrivateDnsWarning()

                listError?.let { Text(it, color = p.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.padding(horizontal = 24.dp)) {
                    PillButton(
                        when { waiting == Wait.LIST -> "Downloading the list…"; waiting != Wait.NONE -> "Checking…"; method == SafeWebMethod.LOCAL_VPN -> "Allow the filter and turn on"; else -> "I've set it, check now" },
                        { if (method == SafeWebMethod.LOCAL_VPN) begin() else waiting = Wait.DNS },
                        enabled = waiting == Wait.NONE, modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (method == SafeWebMethod.LOCAL_VPN) Note("The first time, Steadfast downloads the list of adult sites (about 2 MB, from the open StevenBlack project on GitHub) and keeps it on the phone, then refreshes it about once a week.")
                Note("Once it is on, making it stricter is instant. Making it weaker (or turning it off) waits 7 days and then asks you to confirm.")
            } else {
                SectionLabel("Status")
                SettingRow(
                    if (down) "Not working" else "On",
                    when {
                        down && sw.method == SafeWebMethod.LOCAL_VPN -> "The filter isn't running. Apps other than the essentials stay closed until it is back."
                        down -> "Private DNS isn't set to ${SafeWebPolicy.privateDnsHost(sw.level)}. Apps other than the essentials stay closed until it is."
                        else -> "Strength: ${strengthText(strength)}"
                    },
                )
                if (sw.method == SafeWebMethod.LOCAL_VPN && strictDns) StrictPrivateDnsWarning()
                if (down && sw.method == SafeWebMethod.LOCAL_VPN) Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                    PillButton(if (waiting == Wait.LIST) "Downloading the list…" else "Start the filter", { switchToVpn = false; begin() }, small = true, enabled = waiting == Wait.NONE)
                }
                if (down) listError?.let { Text(it, color = p.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) }
                if (down && sw.method == SafeWebMethod.PRIVATE_DNS) PrivateDnsSteps(sw.level, dns, secure, ::copy, false)

                SectionLabel("How strict")
                if (sw.level == SafeWebLevel.FAMILY) {
                    SettingRow("Family-friendly", "Adult sites blocked, safe search and YouTube Restricted on.")
                    SettingRow("Switch to adult sites only", "Weaker. Takes 7 days.", onClick = { asking = SafeWebChange.LEVEL_ADULT_ONLY }.takeIf { SafeWebPolicy.find(sw, SafeWebChange.LEVEL_ADULT_ONLY) == null })
                } else {
                    SettingRow("Adult sites only", "Searching and YouTube are left alone.")
                    if (sw.method == SafeWebMethod.LOCAL_VPN)
                        SettingRow("Make it family-friendly", "Stronger. Takes effect at once.", onClick = { vm.tightenSafeWeb { it.copy(level = SafeWebLevel.FAMILY) } })
                    else if (waiting != Wait.UPGRADE)
                        SettingRow("Make it family-friendly", "Stronger. Needs Private DNS changed to ${SafeWebPolicy.HOST_FAMILY}.", onClick = { waiting = Wait.UPGRADE })
                    else {
                        // The family level uses another Private DNS host: it is switched on once Android shows that host.
                        PrivateDnsSteps(SafeWebLevel.FAMILY, upgradeStatus, secure, ::copy, true, hostLevel = SafeWebLevel.FAMILY)
                        Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) { PillButton("Not now", { waiting = Wait.NONE }, filled = false, small = true) }
                    }
                }

                SectionLabel("How it runs")
                if (sw.method == SafeWebMethod.LOCAL_VPN) {
                    SettingRow("Filter on this phone", "Uses Android's VPN slot, so another VPN can't run at the same time.")
                    SettingRow("Switch to Private DNS", "For people who use their own VPN. Weaker. Takes 7 days.", onClick = { asking = SafeWebChange.METHOD_PRIVATE_DNS }.takeIf { SafeWebPolicy.find(sw, SafeWebChange.METHOD_PRIVATE_DNS) == null })
                } else {
                    SettingRow("Private DNS", SafeWebPolicy.privateDnsHost(sw.level))
                    SettingRow("Use the filter on this phone", "Stronger. It needs Android's VPN slot.", onClick = { level = sw.level; switchToVpn = true; begin() })
                }

                if (sw.method == SafeWebMethod.LOCAL_VPN) {
                    DnsLookups(sw, dnsFallback) { f -> vm.update { cur -> cur.copy(safeWeb = cur.safeWeb.let(f)) } }
                }

                SectionLabel("Extra protection")
                when {
                    sw.strict && !deviceOwner -> {
                        SettingRow("Strict isn't active", "Steadfast is no longer the device owner, so Android isn't holding it any more. Run the adb command again to restore it.", onClick = { power = true })
                        SettingRow("Leave Strict", "Takes 7 days.", onClick = { asking = SafeWebChange.LEAVE_STRICT }.takeIf { SafeWebPolicy.find(sw, SafeWebChange.LEAVE_STRICT) == null })
                    }
                    sw.strict -> {
                        SettingRow("Strict is on", "Android itself refuses: changing Private DNS or VPN settings, uninstalling Steadfast, safe mode, new users, factory reset, the clock.")
                        SettingRow("Leave Strict", "Takes 7 days.", onClick = { asking = SafeWebChange.LEAVE_STRICT }.takeIf { SafeWebPolicy.find(sw, SafeWebChange.LEAVE_STRICT) == null })
                    }
                    deviceOwner -> SettingRow("Turn on Strict", "Steadfast is the device owner. Strict is stronger and can only be left after 7 days.", onClick = { vm.tightenSafeWeb { it.copy(strict = true) } })
                    else -> {
                        SettingRow(
                            "Make it hard to undo", if (secure) "Self-healing is on. Strict needs one more adb command." else "For power users: one adb command from a computer.",
                            onClick = { power = true },
                        )
                    }
                }

                val items = sw.pending
                if (items.isNotEmpty()) {
                    SectionLabel("Waiting")
                    items.forEach { r ->
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 10.dp)) {
                            Text(safeWebChangeTitle(r.kind), color = p.text, fontSize = 17.sp)
                            Text(safeWebPendingStatus(r, now), color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                                if (SafeWebPolicy.phase(r, now) == SafeWebPolicy.Phase.READY) PillButton("Confirm", { vm.confirmSafeWeb(r.id) }, small = true)
                                PillButton("Cancel", { vm.cancelSafeWeb(r.id) }, filled = false, small = true)
                            }
                        }
                    }
                }

                SectionLabel("Turn off")
                SettingRow("Turn Safe web off", "Takes 7 days, then you confirm. Cancel any time.", onClick = { asking = SafeWebChange.OFF }.takeIf { SafeWebPolicy.find(sw, SafeWebChange.OFF) == null })
            }

            SectionLabel("Good to know")
            Note("It hides adult sites by name. Sites it doesn't know about, and apps that skip the phone's name lookup, are not covered. It is not a substitute for talking about it.")
            Note("The filter's list of adult sites is downloaded from the open StevenBlack project on GitHub and refreshed about weekly. Name lookups go to your network's usual DNS server, or to the provider you chose under Name lookups (it then sees the names you visit).")
        }

        SheetHost(asking != null, { asking = null }) {
            val kind = asking
            if (kind != null) {
                Text(safeWebChangeTitle(kind) + "?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                Text(
                    "This makes Safe web weaker, so it waits 7 days. After that you can confirm it, and until then you can cancel it. Asking again doesn't restart the wait." +
                        if (kind == SafeWebChange.LEVEL_ADULT_ONLY && sw.method == SafeWebMethod.PRIVATE_DNS) " Once it is confirmed, Private DNS must be changed to ${SafeWebPolicy.HOST_ADULT_ONLY}." else "",
                    color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                )
                Spacer(Modifier.height(10.dp))
                PillButton("Start the 7 days", { asking = null; vm.requestSafeWeb(kind) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                PillButton("Keep it as it is", { asking = null }, filled = false, modifier = Modifier.fillMaxWidth())
            }
        }

        SheetHost(power, { power = false }) {
            Text("Make it hard to undo", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            Text(
                "Both steps use a computer with adb (USB debugging on). Nothing is changed on the computer, and Steadfast does nothing more unless you run them.",
                color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Text("Self-healing", color = p.text, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
            Text("Steadfast can set Private DNS itself and switches its accessibility permission back on the moment it is turned off. Works with accounts on the phone.", color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp))
            CommandBox(SafeWebStrict.grantCommand(context), onCopy = { copy(it) })
            Text("Strict", color = p.text, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
            Text("Android itself blocks changing Private DNS or VPN settings, uninstalling Steadfast, safe mode, adding users and a factory reset from Settings. Android only allows this on a phone with no accounts on it: remove them first and add them back afterwards.", color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp))
            CommandBox(SafeWebStrict.ownerCommand(context), onCopy = { copy(it) })
            Text("Leaving Strict later takes 7 days from the Safe web page.", color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
            Spacer(Modifier.height(6.dp))
            PillButton("Done", { power = false }, filled = false, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CommandBox(text: String, indent: androidx.compose.ui.unit.Dp = 8.dp, onCopy: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = indent, vertical = 6.dp)) {
        Text(text, color = p.text, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, modifier = Modifier.padding(vertical = 6.dp))
        PillButton("Copy", { onCopy(text) }, filled = false, small = true)
    }
}

/** Steps to set Private DNS by hand, with the live result. */
@Composable
private fun PrivateDnsSteps(level: SafeWebLevel, status: PrivateDnsStatus, secure: Boolean, onCopy: (String) -> Unit, checking: Boolean, hostLevel: SafeWebLevel = level) {
    val context = LocalContext.current
    val host = SafeWebPolicy.privateDnsHost(hostLevel)
    Note("1. Copy the name below.\n2. Open Network settings, then Private DNS (often under Advanced or Connections).\n3. Choose \"Private DNS provider hostname\", paste the name and save.")
    CommandBox(host, 24.dp, onCopy)
    Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        PillButton("Open network settings", {
            val tries = listOf(Intent("android.settings.PRIVATE_DNS_SETTINGS"), Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS), Intent(AndroidSettings.ACTION_SETTINGS))
            for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break
        }, filled = false, small = true)
    }
    val text = when (status) {
        PrivateDnsStatus.OK -> "✓ Private DNS is set to $host."
        PrivateDnsStatus.WRONG -> "○ Private DNS is set to something else."
        PrivateDnsStatus.OFF -> "○ Private DNS is off or automatic."
        PrivateDnsStatus.UNSUPPORTED -> "Private DNS needs Android 9 or newer."
        PrivateDnsStatus.UNKNOWN -> "○ Can't tell yet."
    }
    Note(text + if (secure) "\nSteadfast has the secure-settings grant, so it sets this itself." else "")
    if (checking) Note("Checking every few seconds. Safe web turns on as soon as it sees it.")
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    SettingRow(title, subtitle, onClick = if (enabled) onClick else null) {
        Text(if (selected) "●" else "○", color = if (selected) p.accent else p.textDim, fontSize = 20.sp)
    }
}


/** Android's Private DNS is set to a provider hostname: with the local filter on, every name lookup would fail. */
@Composable
private fun StrictPrivateDnsWarning() {
    val p = LocalPalette.current
    val context = LocalContext.current
    Text(
        "Private DNS on this phone is set to a provider hostname. The filter can't work with that: sites would stop loading. Set Private DNS to Automatic or Off.",
        color = p.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
    )
    Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        PillButton("Open Private DNS settings", {
            val tries = listOf(Intent("android.settings.PRIVATE_DNS_SETTINGS"), Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS), Intent(AndroidSettings.ACTION_SETTINGS))
            for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break
        }, filled = false, small = true)
    }
}

/** Where the local filter sends the lookups it lets through. Choosing never weakens the blocking, so it takes effect at once. */
@Composable
private fun DnsLookups(sw: app.steadfast.launcher.model.SafeWebSettings, fallback: Boolean, change: ((app.steadfast.launcher.model.SafeWebSettings) -> app.steadfast.launcher.model.SafeWebSettings) -> Unit) {
    val p = LocalPalette.current
    var host by remember(sw.dnsHost) { mutableStateOf(sw.dnsHost) }
    val hostOk = DotProviders.cleanHost(host) != null
    SectionLabel("Name lookups")
    Note("Sites that aren't on the list are looked up by someone. Choose who. Providers are reached over encrypted DNS (DNS-over-TLS), and the blocking is done by Steadfast whichever you pick.")
    val options = listOf(
        DnsProvider.NETWORK to "Plain DNS from your Wi-Fi or mobile network. The default.",
        DnsProvider.CLOUDFLARE to "1.1.1.1, encrypted.",
        DnsProvider.QUAD9 to "9.9.9.9, encrypted.",
        DnsProvider.ADGUARD to "AdGuard's resolver without its own blocking, encrypted.",
        DnsProvider.CUSTOM to "Any DNS-over-TLS host you type below.",
    )
    options.forEach { (opt, text) ->
        ChoiceRow(DotProviders.label(opt), text, sw.dns == opt) { change { it.copy(dns = opt, dnsHost = if (opt == DnsProvider.CUSTOM) it.dnsHost else "") } }
    }
    if (sw.dns == DnsProvider.CUSTOM) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) {
            TextBox(host, { host = it }, "dns.example.com", Modifier.fillMaxWidth(), onDone = { if (hostOk) change { it.copy(dnsHost = DotProviders.cleanHost(host) ?: it.dnsHost) } })
            Spacer(Modifier.height(8.dp))
            PillButton("Save", { change { it.copy(dnsHost = DotProviders.cleanHost(host) ?: it.dnsHost) } }, small = true, enabled = hostOk && DotProviders.cleanHost(host) != sw.dnsHost)
            if (host.isNotBlank() && !hostOk) Text("Type a host name such as dns.example.com, without https:// or a port.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            if (sw.dnsHost.isBlank()) Text("Until you save a host, your network's DNS is used.", color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
    if (fallback && sw.dns != DnsProvider.NETWORK)
        Text("${DotProviders.label(sw.dns, sw.dnsHost)} isn't answering right now, so your network's DNS is used until it does. Blocking is not affected.", color = p.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
}
