package dev.stonedmodder.colosseum.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The stick mapping and the button bitmask.
 *
 * These are the numbers the native side will act on, so each test pins a property that a plausible
 * rewrite would break: the deadzone leaving `0f` (not `0.0001f`) behind, the clamp at the rim, the
 * diagonal keeping its direction, and the bit values staying where the contract says they are.
 */
class PadMappingTest {

    private val tolerance = 1e-4f

    private fun assertStick(expectedX: Float, expectedY: Float, actual: Stick, message: String = "") {
        assertEquals("$message x", expectedX, actual.x, tolerance)
        assertEquals("$message y", expectedY, actual.y, tolerance)
    }

    @Test
    fun `a released stick is exactly zero`() {
        val stick = PadMapping.stick(0f, 0f)
        assertEquals(0f, stick.x, 0f)
        assertEquals(0f, stick.y, 0f)
        assertEquals(Stick(0f, 0f), stick)

        val state = PadMapping.resolve(0f, 0f, emptySet())
        assertEquals(0f, state.stickX, 0f)
        assertEquals(0f, state.stickY, 0f)
        assertEquals(PadState.Empty, state)
        assertTrue(state.isNeutral)
    }

    @Test
    fun `inside the deadzone nothing moves`() {
        listOf(0.05f to 0.05f, 0.1f to 0f, 0f to -0.15f, -0.12f to 0.1f).forEach { (x, y) ->
            val stick = PadMapping.stick(x, y)
            assertEquals("x for ($x,$y)", 0f, stick.x, 0f)
            assertEquals("y for ($x,$y)", 0f, stick.y, 0f)
        }
    }

    @Test
    fun `leaving the deadzone starts from zero instead of jumping`() {
        // Just outside the deadzone the reading must be small — a deadzone that clamps to the
        // radius instead of rescaling from it shows up as a 0.18 jump the moment you nudge.
        val stick = PadMapping.stick(PadMapping.DEFAULT_DEADZONE + 0.01f, 0f)
        assertTrue("expected a small deflection, got ${stick.x}", stick.x > 0f && stick.x < 0.05f)
        assertEquals(0f, stick.y, tolerance)
    }

    @Test
    fun `an axis past the rim clamps to one`() {
        assertStick(1f, 0f, PadMapping.stick(3f, 0f), "far right")
        assertStick(-1f, 0f, PadMapping.stick(-12f, 0f), "far left")
        assertStick(0f, 1f, PadMapping.stick(0f, 40f), "far up")
        assertStick(0f, -1f, PadMapping.stick(0f, -2.5f), "far down")
    }

    @Test
    fun `a full deflection on an axis is exactly one`() {
        assertStick(1f, 0f, PadMapping.stick(1f, 0f))
        assertStick(0f, -1f, PadMapping.stick(0f, -1f))
    }

    @Test
    fun `a diagonal is normalised to magnitude one`() {
        listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f).forEach { (x, y) ->
            val stick = PadMapping.stick(x, y)
            assertEquals("magnitude for ($x,$y)", 1f, stick.magnitude, tolerance)
            // 1/sqrt(2): a corner is not "twice as far" as an edge.
            assertEquals("|x| for ($x,$y)", 0.7071f, abs(stick.x), 1e-3f)
            assertEquals("|y| for ($x,$y)", 0.7071f, abs(stick.y), 1e-3f)
            assertEquals("sign x for ($x,$y)", if (x < 0) -1f else 1f, kotlin.math.sign(stick.x), 0f)
            assertEquals("sign y for ($x,$y)", if (y < 0) -1f else 1f, kotlin.math.sign(stick.y), 0f)
        }
    }

    @Test
    fun `a diagonal keeps its ratio`() {
        // A 3-4-5 push must stay on that line: the direction is preserved, only the length changes.
        val stick = PadMapping.stick(0.6f, 0.8f)
        assertEquals(1f, stick.magnitude, tolerance)
        assertEquals(0.6f, stick.x, 1e-3f)
        assertEquals(0.8f, stick.y, 1e-3f)
    }

    @Test
    fun `an off-axis push is not axis locked`() {
        val stick = PadMapping.stick(0.30f, 0.08f)
        assertTrue("y should stay non-zero", abs(stick.y) > 0.02f)
        assertTrue("x should dominate", stick.x > stick.y * 2f)
    }

    @Test
    fun `an invalid reading is treated as centred`() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { bad ->
            val stick = PadMapping.stick(bad, bad)
            assertEquals("x for $bad", 0f, stick.x, 0f)
            assertEquals("y for $bad", 0f, stick.y, 0f)
        }
    }

    @Test
    fun `button bits are the documented values`() {
        assertEquals(0x0001, PadButton.A.bit)
        assertEquals(0x0002, PadButton.B.bit)
        assertEquals(0x0004, PadButton.X.bit)
        assertEquals(0x0008, PadButton.Y.bit)
        assertEquals(0x0010, PadButton.L.bit)
        assertEquals(0x0020, PadButton.R.bit)
        assertEquals(0x0040, PadButton.Z.bit)
        assertEquals(0x0080, PadButton.START.bit)
        assertEquals(0x0100, PadButton.DPAD_UP.bit)
        assertEquals(0x0200, PadButton.DPAD_DOWN.bit)
        assertEquals(0x0400, PadButton.DPAD_LEFT.bit)
        assertEquals(0x0800, PadButton.DPAD_RIGHT.bit)
    }

    @Test
    fun `every button owns a distinct bit`() {
        val bits = PadButton.ALL.map { it.bit }
        assertEquals(bits.size, bits.toSet().size)
        assertTrue(bits.all { Integer.bitCount(it) == 1 })
    }

    @Test
    fun `held buttons combine into one mask`() {
        val state = PadMapping.resolve(0f, 0f, setOf(PadButton.A, PadButton.START))
        assertEquals(0x0081, state.buttons)
        assertTrue(state.isDown(PadButton.A))
        assertTrue(state.isDown(PadButton.START))
        assertFalse(state.isDown(PadButton.B))
        assertEquals(2, Integer.bitCount(state.buttons))
    }

    @Test
    fun `with sets and clears one bit without touching the others`() {
        val held = PadState.Empty.with(PadButton.A, true).with(PadButton.Z, true)
        assertEquals(0x0041, held.buttons)

        val released = held.with(PadButton.A, false)
        assertEquals(0x0040, released.buttons)
        assertFalse(released.isDown(PadButton.A))
        assertTrue(released.isDown(PadButton.Z))

        // Setting a bit that is already set is a no-op, not a toggle.
        assertEquals(0x0040, released.with(PadButton.Z, true).buttons)
        // Clearing a bit that is already clear is a no-op too.
        assertEquals(0x0040, released.with(PadButton.B, false).buttons)
    }

    @Test
    fun `all twelve buttons at once fit the mask`() {
        val all = PadButton.ALL.fold(PadState.Empty) { state, button -> state.with(button, true) }
        assertEquals(0x0FFF, all.buttons)
        assertEquals(PadButton.ALL.size, Integer.bitCount(all.buttons))
    }
}
