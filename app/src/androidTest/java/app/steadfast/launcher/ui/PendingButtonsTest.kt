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

/** The waiting-request button used to be cut off ("CAN") in a theme with wide capitals or at a large text size. */
class PendingButtonsTest {
    @get:Rule val rule = createComposeRule()

    private fun show(widthDp: Int, fontScale: Float = 1f, cancel: () -> Unit = {}) =
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SteadfastTheme(ThemeSettings()) { PendingButtons(Modifier.width(widthDp.dp), cancel) }
            }
        }

    @Test fun cancelShowsEvenWhenNarrowAndLarge() {
        show(widthDp = 140, fontScale = 2f)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test fun thereIsNoConfirmOrStartOverAnymore() {
        show(widthDp = 320)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Confirm").assertDoesNotExist()
        rule.onNodeWithText("Start over").assertDoesNotExist()
    }

    @Test fun cancelCallsItsAction() {
        val calls = mutableListOf<String>()
        show(400, cancel = { calls += "cancel" })
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("cancel"), calls)
    }
}
