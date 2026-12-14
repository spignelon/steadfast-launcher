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
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.ui.components.CircleIconButton
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.rememberDefaultLauncher
import app.steadfast.launcher.ui.settings.AppPicker
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcons

private const val STEPS = 6 // welcome, default launcher, count choice, how many, apps, stay on track

@Composable
fun Onboarding(vm: AppViewModel) {
    val p = LocalPalette.current
    val installed by vm.installed.collectAsStateWithLifecycle()
    var step by remember { mutableIntStateOf(0) }
    var limit by remember { mutableIntStateOf(8) }
    /** true = a fixed number of apps; false = pick any number, no count. */
    var counted by remember { mutableStateOf(true) }
    var addWait by remember { mutableIntStateOf(CoolingOffPolicy.DEFAULT_WAIT_HOURS) }
    var picked by remember { mutableStateOf(listOf<AppRef>()) }
    var guard by remember { mutableStateOf(app.steadfast.launcher.model.GuardSettings()) }
    var bedtime by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf(false) }
    val guardOn = app.steadfast.launcher.ui.settings.rememberGuardEnabled()
    val default = rememberDefaultLauncher()
    val restore = app.steadfast.launcher.ui.settings.rememberRestorePicker(vm)
    BackHandler(enabled = step > 0) { step = if (step == 4 && !counted) 2 else step - 1 }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().pageBackground(p).statusBarsPadding().navigationBarsPadding(),
    ) {
        // progress dots
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.Center) {
            repeat(STEPS) { i ->
                Box(
                    Modifier.padding(horizontal = 4.dp).width(if (i == minOf(step, STEPS - 1)) 22.dp else 8.dp).height(8.dp)
                        .background(if (i <= minOf(step, STEPS - 1)) p.accent else p.text.copy(alpha = 0.18f), LocalLook.current.bar(4.dp)),
                )
            }
        }
        AnimatedContent(
            step, modifier = Modifier.weight(1f),
            transitionSpec = {
                if (targetState > initialState) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            },
            label = "onboarding",
        ) { s ->
            when (s) {
                0 -> Page("Steadfast", "A calm home screen for the apps you actually need. Nothing else.") {
                    PillButton("Get started", onClick = { step = 1 })
                    Spacer(Modifier.height(12.dp))
                    PillButton("Restore from a backup", onClick = restore, filled = false)
                }
                1 -> Page(
                    "Make it your home",
                    if (default.isDefault) "Steadfast is already your default launcher." else "Set Steadfast as the default home app so the Home button brings you here.",
                ) {
                    if (!default.isDefault) PillButton("Set as default", onClick = default.request)
                    Spacer(Modifier.height(12.dp))
                    PillButton(if (default.isDefault) "Continue" else "Skip for now", onClick = { step = 2 }, filled = default.isDefault)
                }
                2 -> Page(
                    "Your apps",
                    "Steadfast only shows the apps you choose. Later, a new app can only be added after a wait, and then you confirm it. Choose with care. How long should the wait be?",
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        CircleIconButton("M5 12h14", onClick = { if (addWait > CoolingOffPolicy.MIN_WAIT_HOURS) addWait -= CoolingOffPolicy.STEP_HOURS }, size = 48.dp, description = "One day less")
                        Text(CoolingOffPolicy.waitLabel(addWait), color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Light, modifier = Modifier.width(120.dp), textAlign = TextAlign.Center)
                        CircleIconButton(SIcons.Plus, onClick = { if (addWait < CoolingOffPolicy.MAX_WAIT_HOURS) addWait += CoolingOffPolicy.STEP_HOURS }, size = 48.dp, description = "One day more")
                    }
                    Text("At least 2 days. You can make it longer later, never shorter. Removing an app is always instant.", color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                    Spacer(Modifier.height(12.dp))
                    PillButton("Choose a number of apps", onClick = { counted = true; step = 3 })
                    Spacer(Modifier.height(12.dp))
                    PillButton("Just pick my apps, no count", onClick = { counted = false; step = 4 }, filled = false)
                }
                3 -> Page(
                    "How many apps?",
                    "Pick the number of apps on your home screen. You can lower it any time, but raising it later is locked for 7 days.",
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        CircleIconButton(
                            "M5 12h14", onClick = { if (limit > 3) limit-- }, size = 60.dp, description = "Fewer apps",
                        )
                        Text("$limit", color = p.text, fontSize = 72.sp, fontWeight = FontWeight.ExtraLight, modifier = Modifier.width(110.dp), textAlign = TextAlign.Center)
                        CircleIconButton(SIcons.Plus, onClick = { if (limit < 30) limit++ }, size = 60.dp, description = "More apps")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Most people are happy with 6 to 10", color = p.textDim, fontSize = 14.sp)
                    Spacer(Modifier.height(24.dp))
                    PillButton("Continue", onClick = { picked = picked.take(limit); step = 4 })
                }
                5 -> Page(
                    "Stay on track",
                    "Optional extras. They use one Accessibility permission that you can switch off any time. You can change them later in Settings.",
                ) {
                    app.steadfast.launcher.ui.settings.StayOnTrackOptions(guard, guardOn, { f -> guard = f(guard) }, onAllow = { disclosure = true }, bedtime = bedtime, onBedtime = { bedtime = it })
                    Spacer(Modifier.height(16.dp))
                    PillButton(if (guard.any || bedtime) "Finish" else "Skip", onClick = { vm.finishOnboarding(if (counted) limit else null, picked, guard, bedtime, addWait) }, filled = !(guard.any || bedtime) || guardOn)
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Text(
                        "Choose your apps", color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Light,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 4.dp),
                    )
                    AppPicker(
                        all = installed, selected = picked, limit = if (counted) limit else null, modifier = Modifier.weight(1f),
                        onToggle = { ref -> picked = if (picked.any { it.key == ref.key }) picked.filterNot { it.key == ref.key } else picked + ref },
                    )
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        PillButton(
                            if (picked.isEmpty()) "Choose at least one app" else "Done",
                            onClick = { step = 5 },
                            enabled = picked.isNotEmpty(),
                        )
                    }
                }
            }
        }
    }
    app.steadfast.launcher.ui.settings.AccessDisclosureSheet(disclosure) { disclosure = false }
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
