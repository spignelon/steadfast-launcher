package app.steadfast.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import app.steadfast.launcher.ui.components.blockTouchesBelow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Regression for the 1.3.0 bug "I tapped blank space on a page and it opened an app": a page drawn over the home screen
 * let taps in its empty areas fall through to the home row underneath.
 */
class TouchBlockingTest {
    @get:Rule val rule = createComposeRule()

    private var underneath by mutableIntStateOf(0)
    private var inside by mutableIntStateOf(0)

    /** Something clickable fills the screen, with a small page on top that has a button at the top and empty space below. */
    private fun setContent(blocking: Boolean) = rule.setContent {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("home").clickable { underneath++ })
            Box(Modifier.fillMaxSize().then(if (blocking) Modifier.blockTouchesBelow() else Modifier).testTag("page")) {
                Column {
                    Box(Modifier.width(120.dp).height(48.dp).background(Color.Gray).clickable { inside++ }) { Text("Inside") }
                }
            }
        }
    }

    @Test fun controlWithoutTheModifierTheTapFallsThrough() {
        setContent(blocking = false)
        rule.onNodeWithTag("page").performTouchInput { click(Offset(width / 2f, height * 0.8f)) }
        assertEquals("this is the bug the modifier fixes", 1, underneath)
    }

    @Test fun tapsOnEmptySpaceOfAPageStopThere() {
        setContent(blocking = true)
        rule.onNodeWithTag("page").performTouchInput {
            click(Offset(width / 2f, height * 0.8f))
            click(Offset(width - 5f, 5f))
            click(Offset(5f, height - 5f))
        }
        assertEquals(0, underneath)
    }

    @Test fun theControlsOnThePageStillWork() {
        setContent(blocking = true)
        rule.onNodeWithText("Inside").assertIsDisplayed().performClick()
        assertEquals(1, inside)
        rule.onNodeWithTag("page").performTouchInput { click(Offset(60.dp.toPx(), 24.dp.toPx())) }
        assertEquals(2, inside)
        assertEquals(0, underneath)
    }

    @Test fun longPressAndDragOnEmptySpaceAreAbsorbedToo() {
        setContent(blocking = true)
        rule.onNodeWithTag("page").performTouchInput {
            longClick(Offset(width / 2f, height * 0.8f))
            swipe(Offset(width / 2f, height * 0.9f), Offset(width / 2f, height * 0.5f))
            doubleClick(Offset(width / 2f, height * 0.7f))
        }
        assertEquals(0, underneath)
    }
}
