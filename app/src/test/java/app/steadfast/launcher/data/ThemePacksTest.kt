package app.steadfast.launcher.data

import app.steadfast.launcher.data.themes.ThemeFonts
import app.steadfast.launcher.data.themes.ThemeHome
import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ClockStyle
import app.steadfast.launcher.model.HAlign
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
    private val spec = ThemeSpec(
        id = "demo", name = "Demo", fonts = ThemeFonts(body = "body.ttf"),
        home = ThemeHome(caps = "upper", weight = 500, sizeSp = 34, align = "center"),
    )
    private val before = Settings(
        theme = ThemeSettings(preset = ThemePreset.NORD, background = Background.ANIMATED, font = AppFont.FRAUNCES, accentOverride = 0xFF34D399),
        home = HomeSettings(clockStyle = ClockStyle.ANALOG, caps = TextCaps.LOWER, listWeight = 200, listSizeSp = 26, align = HAlign.END),
    )

    @Test fun everythingSwitchesTheLookAndRemembersTheOldOne() {
        val s = ThemePacks.applyEverything(before, spec)
        assertEquals("demo", s.theme.customTheme)
        assertEquals(Background.THEME, s.theme.background)
        assertEquals(AppFont.THEME, s.theme.font)
        assertNull(s.theme.accentOverride)
        assertEquals(ClockStyle.THEME, s.home.clockStyle)
        assertEquals(TextCaps.UPPER, s.home.caps)
        assertEquals(500, s.home.listWeight)
        assertEquals(34, s.home.listSizeSp)
        assertEquals(HAlign.CENTER, s.home.align)
        assertTrue(ThemePacks.canRestore(s))
        assertEquals(Background.ANIMATED, s.theme.packRestore?.background)
    }

    @Test fun aThemeWithoutAFontKeepsTheChosenFont() {
        val s = ThemePacks.applyEverything(before, spec.copy(fonts = ThemeFonts()))
        assertEquals(AppFont.FRAUNCES, s.theme.font)
    }

    @Test fun coloursOnlyChangesNothingElseAndSavesNothing() {
        val s = ThemePacks.applyColours(before, spec)
        assertEquals("demo", s.theme.customTheme)
        assertEquals(Background.ANIMATED, s.theme.background)
        assertEquals(AppFont.FRAUNCES, s.theme.font)
        assertEquals(ClockStyle.ANALOG, s.home.clockStyle)
        assertFalse(ThemePacks.canRestore(s))
    }

    @Test fun restoreBringsTheOldLookBack() {
        val back = ThemePacks.restorePrevious(ThemePacks.switchToBuiltIn(ThemePacks.applyEverything(before, spec), ThemePreset.PAPER))
        assertEquals(ThemePreset.PAPER, back.theme.preset)
        assertEquals(Background.ANIMATED, back.theme.background)
        assertEquals(AppFont.FRAUNCES, back.theme.font)
        assertEquals(0xFF34D399, back.theme.accentOverride)
        assertEquals(ClockStyle.ANALOG, back.home.clockStyle)
        assertEquals(TextCaps.LOWER, back.home.caps)
        assertEquals(200, back.home.listWeight)
        assertEquals(26, back.home.listSizeSp)
        assertEquals(HAlign.END, back.home.align)
        assertNull(back.theme.customTheme)
        assertFalse(ThemePacks.canRestore(back))
    }

    @Test fun leavingForABuiltInThemeNeverLeavesThemePartsBehind() {
        val s = ThemePacks.switchToBuiltIn(ThemePacks.applyEverything(before, spec), ThemePreset.MIDNIGHT)
        assertNull(s.theme.customTheme)
        assertEquals(Background.GRADIENT, s.theme.background)
        assertEquals(AppFont.SYSTEM, s.theme.font)
        assertEquals(ClockStyle.THIN, s.home.clockStyle)
        assertTrue(ThemePacks.canRestore(s)) // still asking
    }

    @Test fun switchingBetweenThemesKeepsTheOriginalLook() {
        val twice = ThemePacks.applyEverything(ThemePacks.applyEverything(before, spec), spec.copy(id = "other", name = "Other"))
        assertEquals("other", twice.theme.customTheme)
        assertEquals(AppFont.FRAUNCES, twice.theme.packRestore?.font)
        assertEquals(ClockStyle.ANALOG, twice.theme.packRestore?.clockStyle)
    }

    @Test fun forgetKeepsTheCurrentLook() {
        val s = ThemePacks.forgetPrevious(ThemePacks.switchToBuiltIn(ThemePacks.applyEverything(before, spec), ThemePreset.SAND))
        assertEquals(AppFont.SYSTEM, s.theme.font)
        assertFalse(ThemePacks.canRestore(s))
    }

    @Test fun removingTheActiveThemeRestoresThePreviousLook() {
        val s = ThemePacks.themeRemoved(ThemePacks.applyEverything(before, spec))
        assertNull(s.theme.customTheme)
        assertEquals(Background.ANIMATED, s.theme.background)
        assertEquals(AppFont.FRAUNCES, s.theme.font)
    }

    @Test fun removingAColoursOnlyThemeFallsBackToDefaults() {
        val s = ThemePacks.themeRemoved(ThemePacks.applyColours(before, spec))
        assertNull(s.theme.customTheme)
        assertEquals(Background.ANIMATED, s.theme.background)
    }

    @Test fun restoreWithNothingSavedChangesNothing() {
        assertEquals(before, ThemePacks.restorePrevious(before))
    }

    @Test fun aMissingPictureOrFontOnRestoreFallsBack() {
        val withPic = before.copy(theme = before.theme.copy(background = Background.IMAGE, hasImage = true, font = AppFont.CUSTOM, customFontName = "x.ttf"))
        val gone = ThemePacks.applyEverything(withPic, spec).let { it.copy(theme = it.theme.copy(hasImage = false, customFontName = "")) }
        val back = ThemePacks.restorePrevious(gone)
        assertEquals(Background.GRADIENT, back.theme.background)
        assertEquals(AppFont.SYSTEM, back.theme.font)
    }
}
