package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSearchTest {
    private fun app(label: String) = AppRef("pkg.${label.lowercase().replace(' ', '.')}", "Main", 0, label)
    private val home = listOf(app("Gmail"), app("Maps"), app("YouTube Music"), app("Messages"))

    @Test fun onlyAppsOnHomeCanBeFound() {
        // Instagram is installed but not on home: it was never passed in, so it can never appear.
        assertTrue(HomeSearch.search(home, "insta").isEmpty())
        assertEquals(listOf("Maps", "Messages"), HomeSearch.search(home, "m").map { it.label }.filter { it.startsWith("M") }.sorted())
    }

    @Test fun blankQueryListsEveryHomeAppAlphabetically() {
        assertEquals(listOf("Gmail", "Maps", "Messages", "YouTube Music"), HomeSearch.search(home, "").map { it.label })
    }

    @Test fun usesTheRenamedLabel() {
        val hits = HomeSearch.search(home, "inbox") { if (it.label == "Gmail") "Inbox" else it.label }
        assertEquals(listOf("Inbox"), hits.map { it.label })
    }

    @Test fun bestMatchesComeFirst() {
        assertEquals("Maps", HomeSearch.search(home, "map").first().label)
        assertEquals("YouTube Music", HomeSearch.search(home, "ytm").first().label)
    }

    private fun groups(focus: Boolean, active: String = "home") = Settings(
        profiles = listOf(
            Profile("home", "Home", listOf(app("Gmail"), app("Feed")), distractingKeys = setOf(app("Feed").key)),
            Profile("work", "Work", listOf(app("Teams"), app("Gmail"), app("Video")), distractingKeys = setOf(app("Video").key)),
        ),
        activeProfile = active, focusMode = focus,
    )

    @Test fun coversEveryGroupListingEachAppOnce() {
        assertEquals(listOf("Gmail", "Feed", "Teams", "Video"), HomeSearch.apps(groups(false)).map { it.label })
        assertEquals(listOf("Teams", "Gmail", "Video", "Feed"), HomeSearch.apps(groups(false, "work")).map { it.label })
    }

    @Test fun focusModeHidesWhatEachGroupHides() {
        assertEquals(listOf("Gmail", "Teams"), HomeSearch.apps(groups(true)).map { it.label })
        assertEquals(listOf("Teams", "Gmail"), HomeSearch.apps(groups(true, "work")).map { it.label })
    }
}

class FuzzyTest {
    @Test fun exactBeatsPrefixBeatsWordBeatsSubstringBeatsSubsequence() {
        val exact = Fuzzy.score("maps", "maps")
        val prefix = Fuzzy.score("maps go", "maps")
        val word = Fuzzy.score("google maps", "maps")
        val sub = Fuzzy.score("gmapsx", "maps")
        val subseq = Fuzzy.score("m a p s", "maps")
        assertTrue(exact > prefix && prefix > word && word > sub && sub > subseq && subseq > 0)
    }

    @Test fun noMatchIsMinusOneAndBlankMatchesAll() {
        assertEquals(-1, Fuzzy.score("Gmail", "xyz"))
        assertEquals(0, Fuzzy.score("Gmail", "  "))
    }

    @Test fun ignoresCase() {
        assertEquals(1000, Fuzzy.score("Gmail", "GMAIL"))
    }
}
