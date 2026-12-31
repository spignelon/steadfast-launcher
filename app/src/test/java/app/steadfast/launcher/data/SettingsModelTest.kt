package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.TimerState
import app.steadfast.launcher.ui.settings.formatDuration
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is stored on disk has to keep loading across versions: old files, newer files, and half-written ones. */
class SettingsModelTest {
    private fun decode(text: String) = AppJson.decodeFromString(Settings.serializer(), text)

    @Test fun emptyObjectGivesTheDefaults() {
        assertEquals(Settings(), decode("{}"))
    }

    @Test fun defaultsRoundTrip() {
        val s = Settings()
        assertEquals(s, decode(AppJson.encodeToString(Settings.serializer(), s)))
    }

    @Test fun unknownKeysFromANewerVersionAreIgnored() {
        val s = decode("""{"onboarded":true,"somethingNew":{"a":1},"home":{"showDate":false,"alsoNew":3}}""")
        assertTrue(s.onboarded)
        assertFalse(s.home.showDate)
    }

    @Test fun unknownEnumValuesFallBackToTheDefault() {
        val s = decode("""{"theme":{"preset":"HOLOGRAM","background":"LASER"},"home":{"clockStyle":"QUANTUM"}}""")
        assertEquals(Settings().theme.preset, s.theme.preset)
        assertEquals(Settings().theme.background, s.theme.background)
        assertEquals(Settings().home.clockStyle, s.home.clockStyle)
    }

    @Test fun aVersionOneFileGetsTheNewGestureDefaults() {
        val old = decode("""{"version":1,"gestures":{"swipeLeft":{"type":"NONE"},"swipeRight":{"type":"NONE"}}}""")
        val migrated = SettingsMigration.migrate(old)
        assertEquals(Settings.CURRENT_VERSION, migrated.version)
        assertEquals(GestureType.CAMERA, migrated.gestures.swipeLeft.type)
        assertEquals(GestureType.QUICK_PANEL, migrated.gestures.swipeRight.type)
    }

    @Test fun migrationKeepsGesturesTheUserChose() {
        val old = decode("""{"version":1,"gestures":{"swipeLeft":{"type":"LOCK"}}}""")
        assertEquals(GestureType.LOCK, SettingsMigration.migrate(old).gestures.swipeLeft.type)
    }

    @Test fun migrationIsIdempotent() {
        val once = SettingsMigration.migrate(Settings(version = 1))
        assertEquals(once, SettingsMigration.migrate(once))
    }

    @Test fun activeProfileFallsBackToTheFirstWhenItIsGone() {
        val s = Settings(profiles = listOf(Profile("a", "A"), Profile("b", "B")), activeProfile = "gone")
        assertEquals("a", s.profile.id)
    }

    @Test fun timerStateDefaultsRoundTrip() {
        val t = TimerState()
        assertEquals(t, AppJson.decodeFromString(TimerState.serializer(), AppJson.encodeToString(TimerState.serializer(), t)))
    }

    @Test fun noteHeadingAndPreview() {
        assertEquals("Groceries", Note("1", "Groceries", "Milk\nEggs").heading)
        assertEquals("Milk", Note("1", "Groceries", "\n\nMilk\nEggs").preview)
        // No title: the first line is the heading and the second is the preview.
        assertEquals("Milk", Note("1", "", "\nMilk\nEggs").heading)
        assertEquals("Eggs", Note("1", "", "\nMilk\nEggs").preview)
        assertTrue(Note("1", " ", "\n ").isBlank)
        assertFalse(Note("1", "", "x").isBlank)
    }

    @Test fun shortcutRefsNeverCollideWithApps() {
        val app = AppRef("com.brave.browser", "com.brave.browser.Main", 0, "Brave")
        val sc = AppRef.shortcut("com.brave.browser", "memos", 0, "Memos")
        assertTrue(sc.isShortcut); assertFalse(app.isShortcut)
        assertEquals("memos", sc.shortcutId)
        assertTrue(app.key != sc.key)
        // The same shortcut for a work profile is a different entry.
        assertTrue(sc.key != sc.copy(user = 10).key)
    }

    @Test fun formatDurationReadsNaturally() {
        assertEquals("0m 00s", formatDuration(0))
        assertEquals("0m 59s", formatDuration(59_999))
        assertEquals("1m 05s", formatDuration(65_000))
        assertEquals("1h 0m", formatDuration(3_600_000))
        assertEquals("6d 23h", formatDuration(7L * 86_400_000 - 1_000))
        assertEquals("7d 0h", formatDuration(7L * 86_400_000))
    }

    @Test fun lockScreenCardsAreOnUnlessSwitchedOff() {
        assertTrue(Settings().lockCards)
        assertEquals(false, BackupCodec.sanitize(Settings(lockCards = false)).lockCards)
    }
}
