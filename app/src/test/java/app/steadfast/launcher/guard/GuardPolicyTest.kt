package app.steadfast.launcher.guard

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureSettings
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardPolicyTest {
    private fun app(pkg: String) = AppRef(pkg, "$pkg.Main", 0, pkg)
    private val world = GuardWorld(
        launchable = setOf("mine", "mail", "shop", "browser", "gemini", "play"),
        launcherClasses = setOf("mine/mine.Main", "mail/mail.Main", "shop/shop.Main", "browser/browser.Main", "gemini/gemini.Main", "play/play.Main"),
        neverBlock = setOf("app.steadfast.launcher", "com.android.systemui", "com.android.settings", "dialer"),
    )

    private fun decide(pkg: String, cls: String? = "$pkg.Main", activity: Boolean = true, now: Long = 1000, chosen: Set<String> = setOf("mine", "mail"),
                       handoffs: Boolean = false, memory: GuardMemory = GuardMemory()) =
        GuardPolicy.decide(pkg, cls, activity, now, chosen, handoffs, world, memory)

    // ---- who is chosen ----

    @Test fun chosenAreEveryGroupsAppsClockCalendarWeatherAndGestureApps() {
        val s = Settings(
            profiles = listOf(Profile("p", "P", apps = listOf(app("a"), app("b"))), Profile("q", "Q", apps = listOf(app("c")))), activeProfile = "p",
            clockApp = app("clock"), calendarApp = app("cal"), weatherApp = app("wx"),
            gestures = GestureSettings(swipeUp = GestureAction(GestureType.APP, app("g")), swipeDown = GestureAction(GestureType.SEARCH)),
        )
        assertEquals(setOf("a", "b", "c", "clock", "cal", "wx", "g"), GuardPolicy.chosen(s))
    }

    @Test fun focusModeRemovesTheAppsItHides() {
        val p = Profile("p", "P", apps = listOf(app("a"), app("b")), distractingKeys = setOf(app("b").key))
        assertEquals(setOf("a", "b"), GuardPolicy.chosen(Settings(profiles = listOf(p), activeProfile = "p", focusMode = false)))
        assertEquals(setOf("a"), GuardPolicy.chosen(Settings(profiles = listOf(p), activeProfile = "p", focusMode = true)))
    }

    @Test fun aShortcutDoesNotAllowItsBrowser() {
        val p = Profile("p", "P", apps = listOf(AppRef.shortcut("browser", "id", 0, "Site"), app("a")))
        assertEquals(setOf("a"), GuardPolicy.chosen(Settings(profiles = listOf(p), activeProfile = "p")))
    }

    // ---- the camera ----

    @Test fun thePhonesCameraStaysOpenInEveryModeButSafeWebDown() {
        val s = Settings(profiles = listOf(Profile("p", "P", apps = listOf(app("a")))), activeProfile = "p")
        val cameras = setOf("camera")
        fun rules(bedtime: Boolean = false, morning: Set<String>? = null, down: Boolean = false) =
            GuardPolicy.rules(s, bedtime, setOf("dialer"), world, down, morning, cameras).chosen
        assertTrue("camera" in rules())
        assertEquals(setOf("dialer", "camera"), rules(bedtime = true))
        assertEquals(setOf("dialer", "m", "camera"), rules(morning = setOf("m")))
        assertEquals(setOf("dialer", "camera"), rules(morning = setOf("m"), down = true))
        assertEquals(setOf("dialer"), rules(down = true))
    }

    // ---- decisions ----

    @Test fun yourAppsAreLetThrough() = assertEquals(Verdict.CHOSEN, decide("mine"))

    @Test fun anAppYouDidNotChooseIsClosed() = assertEquals(Verdict.BLOCK, decide("play"))

    @Test fun systemAppsAreNeverClosed() {
        for (p in world.neverBlock) assertEquals(p, Verdict.SYSTEM, decide(p, chosen = emptySet()))
    }

    @Test fun dialogsAndOtherNonActivitiesAreNeverJudged() {
        assertEquals(Verdict.SKIP, decide("play", cls = "android.app.AlertDialog", activity = false))
        assertEquals(Verdict.SKIP, decide("mine", cls = null, activity = false))
    }

    @Test fun anAppWithoutALauncherIconIsNeverClosed() {
        // permission prompts, share sheets, installers
        assertEquals(Verdict.SKIP, decide("com.google.android.permissioncontroller", cls = "GrantPermissionsActivity"))
    }

    @Test fun whatSteadfastJustStartedIsLetThroughOnce() {
        val mem = GuardMemory().withPass(1000)
        assertEquals(Verdict.PASS, decide("play", now = 1500, memory = mem))
        val after = GuardPolicy.after(mem, "play", Verdict.PASS)
        assertEquals(0L, after.passUntil)
        // another app straight afterwards is not covered by the same pass
        assertEquals(Verdict.BLOCK, decide("shop", now = 1600, memory = after))
        // the app that used the pass may open more screens
        assertEquals(Verdict.CONTINUE, decide("play", cls = "play.Second", now = 1600, memory = after))
    }

    @Test fun aPassIsSpentWhenOneOfYoursComesToTheFront() {
        // Steadfast starts one of your apps; that app must not let a second, unchosen app slip in on the same pass.
        val mem = GuardPolicy.after(GuardMemory().withPass(1000), "mine", Verdict.CHOSEN)
        assertEquals(0L, mem.passUntil)
        assertEquals(Verdict.BLOCK, decide("play", now = 1200, memory = mem))
    }

    @Test fun steadfastsOwnWindowsDoNotSpendThePass() {
        val mem = GuardPolicy.after(GuardMemory().withPass(1000), "app.steadfast.launcher", Verdict.SYSTEM)
        assertEquals(Verdict.PASS, decide("play", now = 1200, memory = mem))
    }

    @Test fun aPassRunsOut() {
        val mem = GuardMemory().withPass(1000)
        assertEquals(Verdict.BLOCK, decide("play", now = 1000 + GuardPolicy.PASS_MS + 1, memory = mem))
    }

    @Test fun aClosedAppStaysClosedEvenIfItOpensAnotherScreen() {
        val mem = GuardPolicy.after(GuardMemory(), "play", Verdict.BLOCK)
        assertEquals(Verdict.BLOCK, decide("play", cls = "play.Other", memory = mem))
    }

    // ---- hand-offs ----

    @Test fun strictModeClosesAScreenOpenedFromYourApp() {
        val mem = GuardPolicy.after(GuardMemory(), "mine", Verdict.CHOSEN)
        assertEquals(Verdict.BLOCK, decide("browser", cls = "browser.CustomTabActivity", handoffs = false, memory = mem))
    }

    @Test fun handoffsLetYourAppOpenAnInnerScreenOfAnotherApp() {
        val mem = GuardPolicy.after(GuardMemory(), "mine", Verdict.CHOSEN)
        assertEquals(Verdict.HANDOFF, decide("browser", cls = "browser.CustomTabActivity", handoffs = true, memory = mem))
    }

    @Test fun handoffsDoNotLetYourAppOpenAnotherAppsMainScreen() {
        val mem = GuardPolicy.after(GuardMemory(), "mine", Verdict.CHOSEN)
        assertEquals(Verdict.BLOCK, decide("play", cls = "play.Main", handoffs = true, memory = mem))
    }

    @Test fun handoffsNeedYourAppToBeInFront() {
        val fromHome = GuardPolicy.after(GuardMemory(), "app.steadfast.launcher", Verdict.SYSTEM)
        assertEquals(Verdict.BLOCK, decide("browser", cls = "browser.CustomTabActivity", handoffs = true, memory = fromHome))
        val fromUnchosen = GuardPolicy.after(GuardMemory(), "shop", Verdict.BLOCK)
        assertEquals(Verdict.BLOCK, decide("browser", cls = "browser.CustomTabActivity", handoffs = true, memory = fromUnchosen))
    }

    @Test fun aHandedOffAppCanOpenMoreOfItsOwnScreensButNotAThirdApp() {
        var mem = GuardPolicy.after(GuardMemory(), "mine", Verdict.CHOSEN)
        mem = GuardPolicy.after(mem, "browser", Verdict.HANDOFF)
        assertEquals(Verdict.CONTINUE, decide("browser", cls = "browser.Second", handoffs = true, memory = mem))
        assertEquals(Verdict.BLOCK, decide("play", cls = "play.Detail", handoffs = true, memory = mem))
    }

    @Test fun leavingToHomeEndsAHandoff() {
        var mem = GuardPolicy.after(GuardMemory(), "mine", Verdict.CHOSEN)
        mem = GuardPolicy.after(mem, "browser", Verdict.HANDOFF)
        mem = GuardPolicy.after(mem, "app.steadfast.launcher", Verdict.SYSTEM)
        assertEquals(Verdict.BLOCK, decide("browser", cls = "browser.Second", handoffs = true, memory = mem))
    }

    @Test fun skippedWindowsLeaveTheMemoryAlone() {
        val mem = GuardPolicy.after(GuardMemory(), "mine", Verdict.CHOSEN)
        assertEquals(mem, GuardPolicy.after(mem, "play", Verdict.SKIP))
        assertTrue(mem.frontChosen)
        assertFalse(GuardPolicy.after(mem, "play", Verdict.BLOCK).frontAllowed)
    }

    // ---- Safe web is down: only the essentials ----

    @Test fun whenSafeWebIsDownOnlyTheEssentialsAreAllowed() {
        val s = Settings(profiles = listOf(Profile("p", "P", apps = listOf(app("mine")))), activeProfile = "p")
        val ok = GuardPolicy.rules(s, bedtimeActive = false, essentials = setOf("dialer"), world = world, safeWebDown = false)
        assertTrue("mine" in ok.chosen)
        val down = GuardPolicy.rules(s, bedtimeActive = false, essentials = setOf("dialer"), world = world, safeWebDown = true)
        assertEquals(setOf("dialer"), down.chosen)
        // Settings stays reachable so the fault can be fixed, unlike bedtime.
        assertTrue("com.android.settings" in down.neverBlock)
        assertTrue("app.steadfast.launcher" in down.neverBlock)
    }

    @Test fun bedtimeStillClosesSettingsEvenWhenSafeWebIsAlsoDown() {
        val s = Settings()
        val r = GuardPolicy.rules(s, bedtimeActive = true, essentials = setOf("dialer"), world = world.copy(settingsPkgs = setOf("com.android.settings")), safeWebDown = true)
        assertFalse("com.android.settings" in r.neverBlock)
    }

    // ---- which app the usage timer follows ----

    private val timerWorld = world.copy(launchable = world.launchable + setOf("com.android.settings", "dialer", "app.steadfast.launcher", "com.android.systemui"))
    private fun timed(verdict: Verdict, pkg: String, closing: Boolean = false, picked: Set<String>) =
        GuardPolicy.timedApp(verdict, pkg, closing, picked, timerWorld, "app.steadfast.launcher")

    @Test fun anAppYouPickedIsTimedEvenWhenItIsNeverClosed() {
        // Files, the phone app and Settings are never closed (SYSTEM), but they can be on the timer list.
        assertEquals("dialer", timed(Verdict.SYSTEM, "dialer", picked = setOf("dialer")))
        assertEquals("com.android.settings", timed(Verdict.SYSTEM, "com.android.settings", picked = setOf("com.android.settings", "mine")))
    }

    @Test fun neverClosedAppsNotOnTheListAreNotTimed() {
        assertEquals(null, timed(Verdict.SYSTEM, "dialer", picked = setOf("mine")))
    }

    @Test fun steadfastAndTheSystemUiAreNeverTimedEvenIfListed() {
        assertEquals(null, timed(Verdict.SYSTEM, "app.steadfast.launcher", picked = setOf("app.steadfast.launcher")))
        // The system UI is not an app with a launcher icon of its own that the timer list offers, and it is not in the world's launchable set here.
        assertEquals(null, timed(Verdict.SYSTEM, "unknown.system", picked = setOf("unknown.system")))
    }

    @Test fun chosenAndContinuedAppsAreTimedAsBefore() {
        assertEquals("mine", timed(Verdict.CHOSEN, "mine", picked = emptySet()))
        assertEquals("mine", timed(Verdict.CONTINUE, "mine", picked = emptySet()))
        assertEquals("mine", timed(Verdict.PASS, "mine", picked = emptySet()))
    }

    @Test fun anAppBeingClosedIsNotTimedAndASkippedWindowChangesNothing() {
        assertEquals(null, timed(Verdict.BLOCK, "shop", closing = true, picked = emptySet()))
        assertEquals("shop", timed(Verdict.BLOCK, "shop", closing = false, picked = emptySet()))
        assertEquals(null, timed(Verdict.SKIP, "mine", picked = setOf("mine")))
    }
}
