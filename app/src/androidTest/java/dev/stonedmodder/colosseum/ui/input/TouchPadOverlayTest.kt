package dev.stonedmodder.colosseum.ui.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.stonedmodder.colosseum.input.PadButton
import dev.stonedmodder.colosseum.input.PadState
import dev.stonedmodder.colosseum.input.TouchPadBridge
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 * Multi-touch, through the real pointer pipeline.
 *
 * The JVM tests prove the geometry and the mapping; this one proves the wiring between them — that
 * two simultaneous pointers reach the composable, each keeps its own control, and the state that
 * comes out the far side (the [TouchPadBridge]) has both the stick and the button in it. It runs on
 * a device or emulator because Compose's pointer bookkeeping only exists there.
 */
@RunWith(AndroidJUnit4::class)
class TouchPadOverlayTest {

    @get:Rule
    val compose = createComposeRule()

    private val pushed = CopyOnWriteArrayList<PadState>()

    private val bridge = object : TouchPadBridge {
        override fun push(state: PadState) {
            pushed += state
        }
    }

    private fun showOverlay() {
        compose.setContent {
            ColosseumTheme {
                TouchPadOverlay(bridge = bridge)
            }
        }
    }

    @Test
    fun twoFingersDriveTheStickAndAFaceButtonTogether() {
        showOverlay()

        compose.onRoot().performTouchInput {
            val layout = PadLayout(width.toFloat(), height.toFloat())
            down(0, Offset(layout.stick.cx, layout.stick.cy - layout.stickTravel))
            down(1, Offset(layout.A.cx, layout.A.cy))
            advanceEventTime(32)
            up(0)
            up(1)
        }

        val both = pushed.firstOrNull { it.isDown(PadButton.A) && it.stickY > 0.5f }
        assertTrue("no state carried both the stick and A: $pushed", both != null)
        assertEquals(0f, both!!.stickX, 1e-3f)
        assertTrue("stick was not fully deflected: ${both.stickY}", both.stickY > 0.9f)
    }

    @Test
    fun aSecondFingerOnAnotherButtonAddsToTheMaskInsteadOfReplacingIt() {
        showOverlay()

        compose.onRoot().performTouchInput {
            val layout = PadLayout(width.toFloat(), height.toFloat())
            down(0, Offset(layout.A.cx, layout.A.cy))
            advanceEventTime(32)
            down(1, Offset(layout.B.cx, layout.B.cy))
            advanceEventTime(32)
            up(0)
            up(1)
        }

        assertTrue(
            "A and B never overlapped: $pushed",
            pushed.any { it.isDown(PadButton.A) && it.isDown(PadButton.B) }
        )
        // A before B was pressed: the first finger's bit must survive the second finger.
        assertTrue(
            "A was dropped when B arrived: $pushed",
            pushed.any { it.isDown(PadButton.A) && !it.isDown(PadButton.B) }
        )
    }

    @Test
    fun aFingerDraggedOffAButtonKeepsItHeldUntilItLifts() {
        showOverlay()

        compose.onRoot().performTouchInput {
            val layout = PadLayout(width.toFloat(), height.toFloat())
            down(0, Offset(layout.A.cx, layout.A.cy))
            advanceEventTime(32)
            // Off the button and across the empty middle: still A, not B, not nothing.
            moveTo(0, Offset(width * 0.5f, height * 0.5f))
            advanceEventTime(32)
            up(0)
        }

        val held = pushed.filter { it.isDown(PadButton.A) }
        assertTrue("A was never reported: $pushed", held.isNotEmpty())
        assertTrue(
            "a drag off the button reported something else: $pushed",
            held.none { it.isDown(PadButton.B) }
        )
    }

    @Test
    fun releasingEverythingReturnsThePadToEmpty() {
        showOverlay()

        compose.onRoot().performTouchInput {
            val layout = PadLayout(width.toFloat(), height.toFloat())
            down(0, Offset(layout.A.cx, layout.A.cy))
            down(1, Offset(layout.stick.cx, layout.stick.cy + layout.stickTravel))
            advanceEventTime(32)
            up(0)
            up(1)
        }

        compose.waitUntil(5_000) { pushed.any { it.isNeutral } }
        val last = pushed.last()
        assertEquals("the pad did not finish neutral: $last", PadState.Empty, last)
        assertFalse(last.isDown(PadButton.A))
        assertEquals(0f, last.stickX, 0f)
        assertEquals(0f, last.stickY, 0f)
        assertTrue(abs(last.stickY) == 0f)
    }
}
