package app.steadfast.launcher.ui.onboarding

import app.steadfast.launcher.data.CoolingOffPolicy
import app.steadfast.launcher.ui.theme.pageBackground
import app.steadfast.launcher.ui.theme.LocalLook
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.Route
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.rememberDefaultLauncher
import app.steadfast.launcher.ui.settings.AppPicker
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcons

/** The setup screens in order. Each one names the next, so adding a screen never means renumbering the others. */
private enum class Step { WELCOME, LOOK, HOME, WAIT, APPS, WEATHER, TRACK, SAFE_WEB;
    val next: Step get() = entries[(ordinal + 1).coerceAtMost(entries.size - 1)]
    val previous: Step get() = entries[(ordinal - 1).coerceAtLeast(0)]
}
private val STEPS = Step.entries.size

@Composable
fun Onboarding(vm: AppViewModel) {
    val p = LocalPalette.current
    val installed by vm.installed.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var askEverythingFor by remember { mutableStateOf<app.steadfast.launcher.data.themes.ThemeSpec?>(null) }
    var step by remember { mutableStateOf(Step.WELCOME) }
    var addWait by remember { mutableIntStateOf(CoolingOffPolicy.DEFAULT_WAIT_HOURS) }
    var picked by remember { mutableStateOf(listOf<AppRef>()) }
    var guard by remember { mutableStateOf(app.steadfast.launcher.model.GuardSettings()) }
    var bedtime by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf(false) }
    val guardOn = app.steadfast.launcher.ui.settings.rememberGuardEnabled()
    val default = rememberDefaultLauncher()
    val restore = app.steadfast.launcher.ui.settings.rememberRestorePicker(vm)
    BackHandler(enabled = step != Step.WELCOME) { step = step.previous }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().pageBackground(p).statusBarsPadding().navigationBarsPadding(),
    ) {
        // progress dots
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.Center) {
            repeat(STEPS) { i ->
                Box(
                    Modifier.padding(horizontal = 4.dp).width(if (i == step.ordinal) 22.dp else 8.dp).height(8.dp)
                        .background(if (i <= step.ordinal) p.accent else p.text.copy(alpha = 0.18f), LocalLook.current.bar(4.dp)),
                )
            }
        }
        AnimatedContent(
            step, modifier = Modifier.weight(1f),
            transitionSpec = {
                if (targetState.ordinal > initialState.ordinal) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            },
            label = "onboarding",
        ) { s ->
            when (s) {
                Step.WELCOME -> Page("Steadfast", "A calm home screen for the apps you actually need. Nothing else.") {
                    PillButton("Get started", onClick = { step = step.next })
                    Spacer(Modifier.height(12.dp))
                    PillButton("Restore from a backup", onClick = restore, filled = false)
                }
                Step.LOOK -> LookStep(
                    vm, settings ?: app.steadfast.launcher.model.Settings(), installed,
                    onAskUseEverything = { askEverythingFor = it }, onContinue = { step = step.next },
                )
                Step.HOME -> Page(
                    "Make it your home",
                    if (default.isDefault) "Steadfast is already your default launcher." else "Set Steadfast as the default home app so the Home button brings you here.",
                ) {
                    if (!default.isDefault) PillButton("Set as default", onClick = default.request)
                    Spacer(Modifier.height(12.dp))
                    PillButton(if (default.isDefault) "Continue" else "Skip for now", onClick = { step = step.next }, filled = default.isDefault)
                }
                Step.WAIT -> Page(
                    "Your apps",
                    "Steadfast only shows the apps you choose. Later, a new app can only be added after a wait, and then you decide whether to add it. There is no limit on how many apps you can have. How long should the wait be?",
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        CircleIconButton("M5 12h14", onClick = { if (addWait > CoolingOffPolicy.MIN_WAIT_HOURS) addWait -= CoolingOffPolicy.STEP_HOURS }, size = 48.dp, description = "One day less")
                        Text(CoolingOffPolicy.waitLabel(addWait), color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Light, modifier = Modifier.width(120.dp), textAlign = TextAlign.Center)
                        CircleIconButton(SIcons.Plus, onClick = { if (addWait < CoolingOffPolicy.MAX_WAIT_HOURS) addWait += CoolingOffPolicy.STEP_HOURS }, size = 48.dp, description = "One day more")
                    }
                    Text("At least 2 days. You can make it longer later, never shorter. Removing an app is always instant.", color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                    Spacer(Modifier.height(12.dp))
                    PillButton("Continue", onClick = { step = step.next })
                }
                Step.WEATHER -> WeatherStep(vm, settings ?: app.steadfast.launcher.model.Settings(), onContinue = { step = step.next })
                Step.TRACK -> Page(
                    "Stay on track",
                    "Optional extras. They use one Accessibility permission that you can switch off any time. You can change them later in Settings.",
                ) {
                    app.steadfast.launcher.ui.settings.StayOnTrackOptions(guard, guardOn, { f -> guard = f(guard) }, onAllow = { disclosure = true }, bedtime = bedtime, onBedtime = { bedtime = it })
                    Spacer(Modifier.height(16.dp))
                    PillButton(if (guard.any || bedtime) "Next" else "Skip", onClick = { step = step.next }, filled = !(guard.any || bedtime) || guardOn)
                }
                Step.SAFE_WEB -> Page(
                    "Block adult sites?",
                    "Safe web hides adult websites in every browser and app on this phone. You choose how strict it is and how it runs, here and in Settings. Turning it off later takes 7 days.",
                ) {
                    PillButton("Set it up", onClick = {
                        vm.finishOnboarding(picked, guard, bedtime, addWait)
                        vm.push(Route.SAFE_WEB)
                    })
                    Spacer(Modifier.height(10.dp))
                    PillButton("Not now", onClick = { vm.finishOnboarding(picked, guard, bedtime, addWait) }, filled = false)
                }
                Step.APPS -> Column(Modifier.fillMaxSize()) {
                    Text(
                        "Choose your apps", color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Light,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 4.dp),
                    )
                    AppPicker(
                        all = installed, selected = picked, modifier = Modifier.weight(1f), icon = vm::icon,
                        onToggle = { ref -> picked = if (picked.any { it.key == ref.key }) picked.filterNot { it.key == ref.key } else picked + ref },
                    )
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        PillButton(
                            if (picked.isEmpty()) "Choose at least one app" else "Done",
                            onClick = { step = step.next },
                            enabled = picked.isNotEmpty(),
                        )
                    }
                }
            }
        }
    }
    app.steadfast.launcher.ui.settings.AccessDisclosureSheet(disclosure) { disclosure = false }
    app.steadfast.launcher.ui.components.SheetHost(askEverythingFor != null, { askEverythingFor = null }) {
        val spec = askEverythingFor
        Text("Use everything from ${spec?.name ?: "this theme"}?", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
        Text(
            "Also switch the background, font, clock, logo, effects and app list to the theme's. Swiping back to a built-in look puts everything back.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        app.steadfast.launcher.ui.components.SheetAction("Yes, use everything", SIcons.Check) { val sp = askEverythingFor; askEverythingFor = null; if (sp != null) vm.update { app.steadfast.launcher.data.ThemePacks.applyEverything(it, sp) } }
        app.steadfast.launcher.ui.components.SheetAction("Just the colours", SIcons.Back) { askEverythingFor = null }
    }
    }
}

@Composable
private fun Page(title: String, body: String, actions: @Composable () -> Unit) {
    val p = LocalPalette.current
    // Scrolls when the content is taller than the screen (a small phone, large text, the three switches of the last step).
    Column(
        Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 36.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = p.text, fontSize = 40.sp, fontWeight = FontWeight.ExtraLight, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        Text(body, color = p.textDim, fontSize = 17.sp, textAlign = TextAlign.Center, lineHeight = 25.sp)
        Spacer(Modifier.height(36.dp))
        actions()
    }
}
