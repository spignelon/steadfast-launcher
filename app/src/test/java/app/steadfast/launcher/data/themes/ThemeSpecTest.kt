package app.steadfast.launcher.data.themes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSpecTest {
    @Test fun aMinimalThemeGetsDefaults() {
        val s = ThemeSpec.parse("""{"id":"mini","name":"Mini"}""")
        assertEquals(1, s.format)
        assertEquals(Corners.ROUND, s.shape.corners)
        assertEquals(FrameStyle.NONE, s.panel.style)
        assertNull(s.effects.particles)
        assertTrue(s.referencedFiles().isEmpty())
    }

    @Test fun unknownKeysAndValuesAreIgnored() {
        val s = ThemeSpec.parse("""{"id":"x","name":"X","future":{"a":1},"shape":{"corners":"wobbly","radius":2},"panel":{"style":"hologram"}}""")
        assertEquals(Corners.ROUND, s.shape.corners)
        assertEquals(2f, s.shape.radius, 0f)
        assertEquals(FrameStyle.NONE, s.panel.style)
    }

    @Test fun commentsAndTrailingCommasAreAllowed() {
        val s = ThemeSpec.parse("""{ // my theme
            "id":"x", "name":"X", "colors": {"accent": "#FCEE0A",},
        }""")
        assertEquals("#FCEE0A", s.colors.accent)
    }

    @Test fun enumsReadTheirLowerCaseNames() {
        val s = ThemeSpec.parse("""{"id":"x","name":"X","shape":{"corners":"cut4","buttons":"square","dots":"octagon"},"panel":{"style":"ticks"},"type":{"titleEffect":"glitch"},"background":{"overlay":"scanlines"}}""")
        assertEquals(Corners.CUT4, s.shape.corners)
        assertEquals(ButtonShape.SQUARE, s.shape.buttons)
        assertEquals(DotShape.OCTAGON, s.shape.dots)
        assertEquals(FrameStyle.TICKS, s.panel.style)
        assertEquals(TitleEffect.GLITCH, s.type.titleEffect)
        assertEquals(Overlay.SCANLINES, s.background.overlay)
    }

    @Test fun everyReferencedFileIsListed() {
        val s = ThemeSpec.parse("""{"id":"x","name":"X","fonts":{"body":"f/a.ttf"},"background":{"image":"bg.jpg"},"logo":{"image":"logo.png"},
            "effects":{"particles":{"image":"p.png"}},"pause":{"image":"pz.png"},"panel":{"image":"panel.png"},"icons":{"phone":"i/phone.png"}}""")
        assertEquals(setOf("f/a.ttf", "bg.jpg", "logo.png", "p.png", "pz.png", "panel.png", "i/phone.png"), s.referencedFiles().toSet())
    }

    @Test fun idsMustBeSimple() {
        assertTrue(ThemeSpec.ID.matches("cyberpunk-2077"))
        assertFalse(ThemeSpec.ID.matches("../evil"))
        assertFalse(ThemeSpec.ID.matches("Has Space"))
        assertFalse(ThemeSpec.ID.matches(""))
        assertFalse(ThemeSpec.ID.matches("a".repeat(41)))
    }
}
