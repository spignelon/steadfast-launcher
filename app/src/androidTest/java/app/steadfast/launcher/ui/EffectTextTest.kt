package app.steadfast.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.data.themes.TitleEffect
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.components.EffectText
import app.steadfast.launcher.ui.theme.SteadfastTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A long app name wrapping onto two lines on the pause screen used to draw the lines on top of each other. */
class EffectTextTest {
    @get:Rule val rule = createComposeRule()

    private fun heightOf(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }

    @Test fun wrappedTextGetsAReadableLineHeightForEveryEffect() {
        rule.setContent {
            SteadfastTheme(ThemeSettings()) {
                Column {
                    for (effect in TitleEffect.entries) {
                        EffectText("EXAMPLE DOMAIN", Color.White, 30.sp, Modifier.width(120.dp).testTag("wrap-$effect"), effect = effect, maxLines = 2)
                    }
                    EffectText("Hi", Color.White, 30.sp, Modifier.width(120.dp).testTag("one"), effect = TitleEffect.GLOW, maxLines = 1)
                }
            }
        }
        for (effect in TitleEffect.entries) {
            rule.onNodeWithTag("wrap-$effect").assertIsDisplayed()
            // Two lines at 1.2 x the font size (30sp is 30dp at font scale 1).
            assertTrue("$effect: height ${heightOf("wrap-$effect")}", heightOf("wrap-$effect") >= 2 * 30 * 1.2f - 1f)
        }
        assertTrue(heightOf("one") < 2 * 30 * 1.2f) // a single line is not stretched
    }
}
