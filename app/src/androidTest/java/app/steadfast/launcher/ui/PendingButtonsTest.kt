package app.steadfast.launcher.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.data.CoolingOffPolicy.Phase
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.settings.PendingButtons
import app.steadfast.launcher.ui.theme.SteadfastTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The waiting-request buttons used to be cut off ("CAN") in a theme with wide capitals or at a large text size. */
class PendingButtonsTest {
    @get:Rule val rule = createComposeRule()

    private fun show(phase: Phase, widthDp: Int, fontScale: Float = 1f, confirm: () -> Unit = {}, over: () -> Unit = {}, cancel: () -> Unit = {}) =
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SteadfastTheme(ThemeSettings()) { PendingButtons(phase, Modifier.width(widthDp.dp), confirm, over, cancel) }
            }
        }

    @Test fun readyShowsAllThreeEvenWhenNarrowAndLarge() {
        show(Phase.READY, widthDp = 220, fontScale = 2f)
        for (t in listOf("Confirm", "Start over", "Cancel")) rule.onNodeWithText(t).assertIsDisplayed()
    }

    @Test fun waitingHasNoConfirm() {
        show(Phase.WAITING, widthDp = 320)
        rule.onNodeWithText("Start over").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Confirm").assertDoesNotExist()
    }

    @Test fun settlingOnlyAllowsCancel() {
        show(Phase.SETTLING, widthDp = 320)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Confirm").assertDoesNotExist()
        rule.onNodeWithText("Start over").assertDoesNotExist()
    }

    @Test fun eachButtonCallsItsOwnAction() {
        val calls = mutableListOf<String>()
        show(Phase.READY, 400, confirm = { calls += "confirm" }, over = { calls += "over" }, cancel = { calls += "cancel" })
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Start over").performClick()
        rule.onNodeWithText("Confirm").performClick()
        assertEquals(listOf("cancel", "over", "confirm"), calls)
    }
}
