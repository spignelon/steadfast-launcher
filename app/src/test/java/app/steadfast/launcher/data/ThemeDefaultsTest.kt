package app.steadfast.launcher.data

import androidx.compose.ui.graphics.Color
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.ThemePreset
import app.steadfast.launcher.ui.theme.Palette
import app.steadfast.launcher.ui.theme.Palettes
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeDefaultsTest {
    private fun lum(c: Color): Double {
        fun f(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * f(c.red) + 0.7152 * f(c.green) + 0.0722 * f(c.blue)
    }
    private fun contrast(a: Color, b: Color): Double {
        val x = lum(a); val y = lum(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }
    private val lively = listOf(ThemePreset.OCEAN, ThemePreset.INDIGO, ThemePreset.CYAN_NIGHT, ThemePreset.AURORA, ThemePreset.EMBER, ThemePreset.NEON_ROSE)
    private val minimal = listOf(ThemePreset.MONO_BLACK, ThemePreset.GRAPHITE, ThemePreset.INK_SAGE, ThemePreset.PAPER_WHITE, ThemePreset.FOG, ThemePreset.BONE)

    @Test fun aFreshInstallStartsOnMaterialYouWithOceanAsItsFallback() {
        assertEquals(ThemePreset.MATERIAL_YOU, Settings().theme.preset)
        assertEquals(ThemePreset.MATERIAL_YOU, ThemePreset.entries.first())
        assertEquals(Palettes.Ocean, Palettes.of(Settings().theme.preset))
    }

    @Test fun anInstallThatHadMidnightKeepsMidnight() {
        // The saved file always spells the preset out, so a new default never changes an existing phone.
        val saved = AppJson.encodeToString(Settings(theme = Settings().theme.copy(preset = ThemePreset.MIDNIGHT)))
        assertTrue(saved.contains("\"MIDNIGHT\""))
        assertEquals(ThemePreset.MIDNIGHT, AppJson.decodeFromString<Settings>(saved).theme.preset)
        // and so does the default, so it is written for the next start
        assertTrue(AppJson.encodeToString(Settings()).contains("\"MATERIAL_YOU\""))
    }

    @Test fun everyPresetHasANameAndAPalette() {
        ThemePreset.entries.forEach { assertNotNull("name of $it", Palettes.names[it]); assertNotNull(Palettes.of(it)) }
        assertEquals(ThemePreset.entries.size, Palettes.names.values.toSet().size)
    }

    @Test fun theLivelyThemesComeFirstAndMinimalOnesFollow() {
        assertEquals(lively + minimal, ThemePreset.entries.drop(1).take(lively.size + minimal.size))
    }

    @Test fun theLivelyThemesHaveAClearAccentAndATintedBackground() {
        lively.forEach { preset ->
            val p = Palettes.of(preset)
            fun sat(c: Color): Float { val mx = maxOf(c.red, c.green, c.blue); val mn = minOf(c.red, c.green, c.blue); return if (mx == 0f) 0f else (mx - mn) / mx }
            assertTrue("$preset accent is vivid", sat(p.accent) >= 0.45f)
            assertTrue("$preset background has a tint at the bottom", sat(p.bgEnd) >= 0.5f)
        }
    }

    @Test fun theLivelyAndMinimalThemesAreReadable() {
        (lively + minimal).forEach { preset ->
            val p: Palette = Palettes.of(preset)
            assertTrue("$preset text", contrast(p.text, p.bg) >= 7.0)
            assertTrue("$preset secondary text", contrast(p.textDim, p.bg) >= 4.5)
            assertTrue("$preset secondary text at the bottom of the gradient", contrast(p.textDim, p.bgEnd) >= 4.5)
            assertTrue("$preset text at the bottom of the gradient", contrast(p.text, p.bgEnd) >= 7.0)
            assertTrue("$preset accent", contrast(p.accent, p.bg) >= 4.5)
            assertTrue("$preset button label", contrast(p.onAccent, p.accent) >= 4.5)
            assertTrue("$preset text on cards", contrast(p.text, p.surface) >= 7.0)
            assertEquals("$preset dark flag", lum(p.bg) < 0.4, p.dark)
        }
    }
}
