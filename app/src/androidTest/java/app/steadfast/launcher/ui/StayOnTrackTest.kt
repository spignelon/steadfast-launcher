package app.steadfast.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.steadfast.launcher.guard.UsageDay
import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.settings.StayOnTrackOptions
import app.steadfast.launcher.ui.settings.TimerPreview
import app.steadfast.launcher.ui.theme.SteadfastTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The last onboarding step: two optional switches, and the button to allow Accessibility only when it is needed. */
class StayOnTrackTest {
    @get:Rule val rule = createComposeRule()

    private var guard by mutableStateOf(GuardSettings())
    private var allowed = 0

    private fun show(enabled: Boolean) = rule.setContent {
        SteadfastTheme(ThemeSettings()) {
            Column { StayOnTrackOptions(guard, enabled, { f -> guard = f(guard) }, onAllow = { allowed++ }) }
        }
    }

    @Test fun nothingIsOnAtFirstAndNoPermissionButtonShows() {
        show(enabled = false)
        rule.onNodeWithText("Close apps I didn't choose").assertIsDisplayed()
        rule.onNodeWithText("Show a usage timer").assertIsDisplayed()
        rule.onNodeWithText("Allow in Accessibility").assertDoesNotExist()
        assertFalse(guard.any)
    }

    @Test fun turningAnOptionOnOffersTheAccessibilityButton() {
        show(enabled = false)
        rule.onNodeWithText("Close apps I didn't choose").performClick()
        assertTrue(guard.closeOthers)
        assertFalse(guard.timer)
        rule.onNodeWithText("Allow in Accessibility").assertIsDisplayed().performClick()
        assertEquals(1, allowed)
    }

    @Test fun onceAccessibilityIsOnTheButtonGivesWayToAConfirmation() {
        show(enabled = true)
        rule.onNodeWithText("Show a usage timer").performClick()
        assertTrue(guard.timer)
        rule.onNodeWithText("Allow in Accessibility").assertDoesNotExist()
        rule.onNodeWithText("Accessibility is on").assertIsDisplayed()
    }

    @Test fun switchingBothOffAgainHidesEverything() {
        show(enabled = false)
        rule.onNodeWithText("Show a usage timer").performClick()
        rule.onNodeWithText("Show a usage timer").performClick()
        assertFalse(guard.any)
        rule.onNodeWithText("Allow in Accessibility").assertDoesNotExist()
    }

    @Test fun thePreviewShowsTheTime() {
        rule.setContent { SteadfastTheme(ThemeSettings()) { TimerPreview(GuardSettings.DEFAULT_TIMER_COLOR, UsageDay.clock(5_025_000)) } }
        rule.onNodeWithText("1:23:45").assertIsDisplayed()
    }
}
