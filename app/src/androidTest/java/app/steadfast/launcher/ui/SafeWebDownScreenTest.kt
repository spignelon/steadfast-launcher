package app.steadfast.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.home.BedtimeContent
import app.steadfast.launcher.ui.home.BedtimeEntry
import app.steadfast.launcher.ui.theme.SteadfastTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The screen that replaces home while Safe web is switched on but not working: the essentials and a way to fix it. */
class SafeWebDownScreenTest {
    @get:Rule val rule = createComposeRule()

    private val opened = mutableListOf<String>()
    private var fixes = 0

    private fun show() {
        val entries = listOf("Phone", "Messages", "Contacts", "Clock").map { n -> BedtimeEntry(n, null) { opened += n } }
        rule.setContent {
            SteadfastTheme(ThemeSettings()) {
                BedtimeContent(
                    Settings(onboarded = true), entries, icon = { _, _ -> null },
                    headline = "Safe web is off", message = "Its filter stopped, so your apps are closed until it is back.",
                    action = { Box { PillButton("Fix it", { fixes++ }) } },
                )
            }
        }
    }

    @Test fun saysWhatIsWrongAndOffersOnlyTheEssentials() {
        show()
        rule.onNodeWithText("Safe web is off").assertIsDisplayed()
        for (n in listOf("Phone", "Messages", "Contacts", "Clock")) rule.onNodeWithText(n).assertIsDisplayed()
        for (n in listOf("Search", "Chrome", "Focus mode")) rule.onNodeWithText(n).assertDoesNotExist()
    }

    @Test fun theFixButtonAndTheEssentialsAreTappable() {
        show()
        rule.onNodeWithText("Fix it").performClick()
        rule.onNodeWithText("Clock").performClick()
        assertEquals(1, fixes)
        assertEquals(listOf("Clock"), opened)
    }
}
