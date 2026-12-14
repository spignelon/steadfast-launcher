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
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.settings.PendingButtons
import app.steadfast.launcher.ui.theme.SteadfastTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The request buttons used to be cut off ("CAN") in a theme with wide capitals or at a large text size. */
class PendingButtonsTest {
    @get:Rule val rule = createComposeRule()

    private fun show(ready: Boolean, widthDp: Int, fontScale: Float = 1f, add: () -> Unit = {}, decline: () -> Unit = {}, cancel: () -> Unit = {}) =
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SteadfastTheme(ThemeSettings()) { PendingButtons(ready, Modifier.width(widthDp.dp), add, decline, cancel) }
            }
        }

    @Test fun readyShowsAddAndDeclineEvenWhenNarrowAndLarge() {
        show(ready = true, widthDp = 160, fontScale = 2f)
        rule.onNodeWithText("Add").assertIsDisplayed()
        rule.onNodeWithText("Decline").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test fun waitingOnlyAllowsCancel() {
        show(ready = false, widthDp = 320)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Add").assertDoesNotExist()
        rule.onNodeWithText("Decline").assertDoesNotExist()
    }

    @Test fun addAndDeclineCallTheirOwnActions() {
        val calls = mutableListOf<String>()
        show(true, 400, add = { calls += "add" }, decline = { calls += "decline" }, cancel = { calls += "cancel" })
        rule.onNodeWithText("Add").performClick()
        rule.onNodeWithText("Decline").performClick()
        assertEquals(listOf("add", "decline"), calls)
    }

    @Test fun cancelCallsItsOwnAction() {
        val calls = mutableListOf<String>()
        show(false, 400, add = { calls += "add" }, decline = { calls += "decline" }, cancel = { calls += "cancel" })
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("cancel"), calls)
    }
}
