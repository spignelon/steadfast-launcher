package app.steadfast.launcher.guard

import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The floating clock's own behaviour: dragging, keeping inside the screen, and a readable text colour. The view isn't put on
 * screen (that needs the accessibility service), but touches can be sent to it directly.
 */
class TimerBubbleTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val moves = mutableListOf<Pair<Float, Float>>()
    private lateinit var bubble: TimerBubble

    @Before fun setUp() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            bubble = TimerBubble(ctx, android.view.WindowManager.LayoutParams.TYPE_APPLICATION_PANEL) { x, y -> moves += x to y }
        }
    }

    private fun touch(action: Int, x: Float, y: Float): MotionEvent {
        val t = SystemClock.uptimeMillis()
        return MotionEvent.obtain(t, t, action, x, y, 0)
    }

    private fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float) = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        bubble.view.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN, fromX, fromY))
        bubble.view.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, (fromX + toX) / 2, (fromY + toY) / 2))
        bubble.view.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, toX, toY))
        bubble.view.dispatchTouchEvent(touch(MotionEvent.ACTION_UP, toX, toY))
    }

    @Test fun aDragReportsWhereTheClockWasLeftAsFractionsOfTheScreen() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { bubble.setPosition(0f, 0f) }
        drag(0f, 0f, 200f, 300f)
        assertEquals(1, moves.size)
        val (x, y) = moves.single()
        assertTrue("x=$x", x in 0f..1f)
        assertTrue("y=$y", y in 0f..1f)
        assertTrue("it should have moved right and down: $x,$y", x > 0f && y > 0f)
    }

    @Test fun draggingFarOutsideTheScreenStopsAtTheEdges() {
        drag(0f, 0f, 100_000f, 100_000f)
        val (x, y) = moves.last()
        assertEquals(1f, x, 0.0001f)
        assertEquals(1f, y, 0.0001f)
        drag(0f, 0f, -100_000f, -100_000f)
        val (x2, y2) = moves.last()
        assertEquals(0f, x2, 0.0001f)
        assertEquals(0f, y2, 0.0001f)
    }

    @Test fun theTextStaysReadableOnLightAndDarkPills() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            bubble.setColor(0xE61E1E22L)
            assertEquals(0xFFFFFFFF.toInt(), bubble.view.currentTextColor) // white on dark
            bubble.setColor(0xE6FFFFFFL)
            assertEquals(0xFF111111.toInt(), bubble.view.currentTextColor) // near black on white
            bubble.setColor(0xE63DDC97L)
            assertEquals(0xFF111111.toInt(), bubble.view.currentTextColor) // green is light enough for dark text
            bubble.setColor(0xE6000000L)
            assertEquals(0xFFFFFFFF.toInt(), bubble.view.currentTextColor)
        }
    }

    @Test fun setTextChangesTheShownTime() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            bubble.setText("1:02:03")
            assertEquals("1:02:03", bubble.view.text.toString())
            bubble.setText("1:02:04")
            assertEquals("1:02:04", bubble.view.text.toString())
        }
    }

    @Test fun showingAndHidingWithoutAServiceNeverCrashes() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            bubble.hide() // never shown
            bubble.relayout()
            bubble.show() // a panel window needs a token: must fail quietly
            bubble.hide()
        }
    }
}
