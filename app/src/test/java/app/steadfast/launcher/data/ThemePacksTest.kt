package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ClockStyle
import app.steadfast.launcher.model.HomeSettings
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.TextCaps
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.model.ThemeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePacksTest {
    private val before = Settings(
        theme = ThemeSettings(preset = ThemePreset.NORD, background = Background.ANIMATED, font = AppFont.FRAUNCES, accentOverride = 0xFF34D399),
        home = HomeSettings(clockStyle = ClockStyle.ANALOG, caps = TextCaps.LOWER, listWeight = 200),
    )

    @Test fun cyberpunkSwitchesEverythingAndRemembersTheOldLook() {
        val s = ThemePacks.applyCyberpunk(before)
        assertEquals(ThemePreset.CYBERPUNK, s.theme.preset)
        assertEquals(Background.CYBER, s.theme.background)
        assertEquals(AppFont.RAJDHANI, s.theme.font)
        assertNull(s.theme.accentOverride)
        assertEquals(ClockStyle.CYBER, s.home.clockStyle)
        assertEquals(TextCaps.UPPER, s.home.caps)
        assertTrue(ThemePacks.canRestore(s))
        assertEquals(Background.ANIMATED, s.theme.packRestore?.background)
    }

    @Test fun restoreBringsTheOldLookBack() {
        val back = ThemePacks.restorePrevious(ThemePacks.applyCyberpunk(before))
        assertEquals(Background.ANIMATED, back.theme.background)
        assertEquals(AppFont.FRAUNCES, back.theme.font)
        assertEquals(0xFF34D399, back.theme.accentOverride)
        assertEquals(ClockStyle.ANALOG, back.home.clockStyle)
        assertEquals(TextCaps.LOWER, back.home.caps)
        assertEquals(200, back.home.listWeight)
        assertFalse(ThemePacks.canRestore(back))
    }

    @Test fun applyingTwiceKeepsTheOriginalLook() {
        val twice = ThemePacks.applyCyberpunk(ThemePacks.applyCyberpunk(before))
        assertEquals(AppFont.FRAUNCES, twice.theme.packRestore?.font)
        assertEquals(ClockStyle.ANALOG, twice.theme.packRestore?.clockStyle)
    }

    @Test fun forgetKeepsTheCurrentLook() {
        val s = ThemePacks.forgetPrevious(ThemePacks.applyCyberpunk(before))
        assertEquals(AppFont.RAJDHANI, s.theme.font)
        assertFalse(ThemePacks.canRestore(s))
    }

    @Test fun restoreWithNothingSavedChangesNothing() {
        assertEquals(before, ThemePacks.restorePrevious(before))
    }

    @Test fun aMissingPictureOrFontOnRestoreFallsBack() {
        val withPic = before.copy(theme = before.theme.copy(background = Background.IMAGE, hasImage = true, font = AppFont.CUSTOM, customFontName = "x.ttf"))
        val gone = ThemePacks.applyCyberpunk(withPic).let { it.copy(theme = it.theme.copy(hasImage = false, customFontName = "")) }
        val back = ThemePacks.restorePrevious(gone)
        assertEquals(Background.GRADIENT, back.theme.background)
        assertEquals(AppFont.SYSTEM, back.theme.font)
    }
}
