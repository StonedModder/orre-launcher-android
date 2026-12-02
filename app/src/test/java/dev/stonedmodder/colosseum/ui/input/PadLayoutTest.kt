package dev.stonedmodder.colosseum.ui.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The overlay's geometry, at the two shapes a window can be: the Thor's 1920×1080 landscape and a
 * phone in portrait.
 *
 * Hit testing is pure, so these tests can prove that every control is reachable and that no two of
 * them claim the same finger before anyone installs the APK. The failures they exist to catch are
 * the boring ones: a button that drifted under the stick, a D-pad arm that ended up outside the
 * window, a stick that reads "up" when the finger went down.
 */
class PadLayoutTest {

    private val landscape = PadLayout(1920f, 1080f)
    private val portrait = PadLayout(1080f, 2400f)

    private fun assertHits(layout: PadLayout, control: PadControl, x: Float, y: Float) {
        assertEquals("$control at ($x,$y)", control, layout.hitTest(x, y))
    }

    @Test
    fun `every control is reachable at its own centre`() {
        val centres = listOf(
            PadControl.A to (landscape.A.cx to landscape.A.cy),
            PadControl.B to (landscape.B.cx to landscape.B.cy),
            PadControl.X to (landscape.X.cx to landscape.X.cy),
            PadControl.Y to (landscape.Y.cx to landscape.Y.cy),
            PadControl.L to (landscape.L.cx to landscape.L.cy),
            PadControl.R to (landscape.R.cx to landscape.R.cy),
            PadControl.Z to (landscape.Z.cx to landscape.Z.cy),
            PadControl.START to (landscape.START.cx to landscape.START.cy),
            PadControl.DPAD_UP to (landscape.dpadUp.cx to landscape.dpadUp.cy),
            PadControl.DPAD_DOWN to (landscape.dpadDown.cx to landscape.dpadDown.cy),
            PadControl.DPAD_LEFT to (landscape.dpadLeft.cx to landscape.dpadLeft.cy),
            PadControl.DPAD_RIGHT to (landscape.dpadRight.cx to landscape.dpadRight.cy)
        )
        centres.forEach { (control, point) ->
            assertHits(landscape, control, point.first, point.second)
        }
        assertHits(landscape, PadControl.STICK, landscape.stick.cx, landscape.stick.cy)
    }

    @Test
    fun `every control is reachable in portrait too`() {
        listOf(
            PadControl.A to (portrait.A.cx to portrait.A.cy),
            PadControl.B to (portrait.B.cx to portrait.B.cy),
            PadControl.X to (portrait.X.cx to portrait.X.cy),
            PadControl.Y to (portrait.Y.cx to portrait.Y.cy),
            PadControl.L to (portrait.L.cx to portrait.L.cy),
            PadControl.START to (portrait.START.cx to portrait.START.cy),
            PadControl.DPAD_UP to (portrait.dpadUp.cx to portrait.dpadUp.cy)
        ).forEach { (control, point) -> assertHits(portrait, control, point.first, point.second) }
        assertHits(portrait, PadControl.STICK, portrait.stick.cx, portrait.stick.cy)
    }

    @Test
    fun `every control sits fully inside the landscape window`() {
        val shapes = landscape.shapes()
        shapes.forEach { (control, shape) ->
            when (shape) {
                is CircleShape -> {
                    assertTrue("$control left", shape.cx - shape.r >= 0f)
                    assertTrue("$control top", shape.cy - shape.r >= 0f)
                    assertTrue("$control right", shape.cx + shape.r <= 1920f)
                    assertTrue("$control bottom", shape.cy + shape.r <= 1080f)
                }
                is RectShape -> {
                    assertTrue("$control left", shape.left >= 0f)
                    assertTrue("$control top", shape.top >= 0f)
                    assertTrue("$control right", shape.right <= 1920f)
                    assertTrue("$control bottom", shape.bottom <= 1080f)
                }
            }
        }
        assertTrue(landscape.stick.cx - landscape.stick.r >= 0f)
        assertTrue(landscape.stick.cy + landscape.stick.r <= 1080f)
    }

    @Test
    fun `the middle of the screen is not a control`() {
        assertNull(landscape.hitTest(960f, 540f))
    }

    @Test
    fun `the A button is not swallowed by the stick`() {
        // The two controls are far apart; this is the regression guard for a layout change that
        // moves the stick's circle under the face buttons.
        assertNotEquals(PadControl.STICK, landscape.hitTest(landscape.A.cx, landscape.A.cy))
        assertTrue(
            kotlin.math.hypot(
                landscape.A.cx - landscape.stick.cx,
                landscape.A.cy - landscape.stick.cy
            ) > landscape.stick.r
        )
    }

    @Test
    fun `a finger above the stick centre reads as up`() {
        val raw = landscape.stickRaw(landscape.stick.cx, landscape.stick.cy - landscape.stickTravel)
        assertEquals(0f, raw.x, 1e-4f)
        assertEquals(1f, raw.y, 1e-4f)
    }

    @Test
    fun `a finger right of the stick centre reads as right`() {
        val raw = landscape.stickRaw(landscape.stick.cx + landscape.stickTravel, landscape.stick.cy)
        assertEquals(1f, raw.x, 1e-4f)
        assertEquals(0f, raw.y, 1e-4f)
    }

    @Test
    fun `a finger at the stick centre reads as centred`() {
        val raw = landscape.stickRaw(landscape.stick.cx, landscape.stick.cy)
        assertEquals(0f, raw.x, 1e-4f)
        assertEquals(0f, raw.y, 1e-4f)
    }

    @Test
    fun `dragging past the rim saturates without shearing the direction`() {
        // Three travel radii to the upper right: the magnitude caps at 1 and the 45 degrees survive.
        val raw = landscape.stickRaw(
            landscape.stick.cx + 3f * landscape.stickTravel,
            landscape.stick.cy - 3f * landscape.stickTravel
        )
        assertEquals(1f, raw.magnitude, 1e-4f)
        assertEquals(0.7071f, abs(raw.x), 1e-3f)
        assertEquals(0.7071f, abs(raw.y), 1e-3f)
    }

    @Test
    fun `the knob is drawn where the state says it is`() {
        val (cx, cy) = landscape.knobCentre(0f, 0f)
        assertEquals(landscape.stick.cx, cx, 1e-4f)
        assertEquals(landscape.stick.cy, cy, 1e-4f)

        val (kx, ky) = landscape.knobCentre(1f, 1f)
        assertEquals(landscape.stick.cx + landscape.stickTravel, kx, 1e-4f)
        assertEquals(landscape.stick.cy - landscape.stickTravel, ky, 1e-4f)
    }

    @Test
    fun `a reused layout gives the same answers`() {
        val again = PadLayout(1920f, 1080f)
        assertEquals(landscape.A, again.A)
        assertEquals(landscape.dpadLeft, again.dpadLeft)
        assertTrue(landscape.landscape)
        assertTrue(!portrait.landscape)
    }
}
