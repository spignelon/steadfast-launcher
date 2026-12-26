package app.steadfast.launcher.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.home.BedtimeContent
import app.steadfast.launcher.ui.home.BedtimeEntry
import app.steadfast.launcher.ui.theme.SteadfastTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** While bedtime is on the home screen is one short list: nothing to search, no settings, no other apps. */
class BedtimeScreenTest {
    @get:Rule val rule = createComposeRule()

    private val opened = mutableListOf<String>()
    private val pay = AppRef("pay", "pay.Main", 0, "GPay")
    private val settings = Settings(onboarded = true, bedtime = BedtimeSettings(true, ProfileSchedule(ProfileSchedule.ALL_DAYS, 0, 7 * 60), listOf(pay)))

    private fun show(s: Settings = settings) {
        val entries = buildList {
            for (n in listOf("Phone", "Messages", "Contacts", "Clock")) add(BedtimeEntry(n, null) { opened += n })
            for (a in s.bedtime.extraApps) add(BedtimeEntry(a.label, a) { opened += a.label })
        }
        rule.setContent { SteadfastTheme(ThemeSettings()) { BedtimeContent(s, entries) { _, _ -> null } } }
    }

    @Test fun showsWhenBedtimeEndsAndOnlyTheAllowedApps() {
        show()
        rule.onNodeWithText("Bedtime until 07:00").assertIsDisplayed()
        for (n in listOf("Phone", "Messages", "Contacts", "Clock", "GPay")) rule.onNodeWithText(n).assertIsDisplayed()
    }

    @Test fun hasNoWayToSearchOrOpenSettings() {
        show()
        for (n in listOf("Search", "Settings", "Quick open", "Steadfast settings", "Focus mode")) rule.onNodeWithText(n).assertDoesNotExist()
    }

    @Test fun tappingARowOpensThatApp() {
        show()
        rule.onNodeWithText("GPay").performClick()
        rule.onNodeWithText("Phone").performClick()
        assertEquals(listOf("GPay", "Phone"), opened)
    }

    @Test fun withNoExtraAppsOnlyTheFourEssentialsShow() {
        show(settings.copy(bedtime = settings.bedtime.copy(extraApps = emptyList())))
        rule.onNodeWithText("GPay").assertDoesNotExist()
        rule.onNodeWithText("Contacts").assertIsDisplayed()
    }

    @Test fun theMorningLockShowsItsOwnHeadlineAndWhatGoesUnderTheList() {
        rule.setContent {
            SteadfastTheme(ThemeSettings()) {
                BedtimeContent(
                    settings, listOf(BedtimeEntry("Phone", null) {}),
                    headline = "Morning lock until 11:00", below = { androidx.compose.material3.Text("Tasks go here") },
                ) { _, _ -> null }
            }
        }
        rule.onNodeWithText("Morning lock until 11:00").assertIsDisplayed()
        rule.onNodeWithText("Tasks go here").assertExists()
    }
}
