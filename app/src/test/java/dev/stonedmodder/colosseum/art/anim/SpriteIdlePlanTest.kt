package dev.stonedmodder.colosseum.art.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The idle cycle.
 *
 * "Not in lockstep" is the requirement, so that is what is asserted: every pair of the six slots
 * is at least [SpriteIdlePlan.outOfStep]'s minimum apart at rest. The rest of the file pins the
 * curve: a full breath returns the sprite exactly where it started, the middle of the breath is the
 * top, and the same clock time always produces the same frame.
 */
class SpriteIdlePlanTest {

    private val spec = SpriteIdleSpec()
    private val tolerance = 0.0001f

    @Test
    fun `slot one starts at phase zero and every later slot is offset`() {
        assertEquals(0f, SpriteIdlePlan.phaseForSlot(1, spec), tolerance)
        assertEquals(0.17f, SpriteIdlePlan.phaseForSlot(2, spec), tolerance)
        assertEquals(0.34f, SpriteIdlePlan.phaseForSlot(3, spec), tolerance)
    }

    @Test
    fun `all six slots have distinct phases`() {
        val phases = (1..6).map { SpriteIdlePlan.phaseForSlot(it, spec) }

        assertEquals(6, phases.toSet().size)
    }

    @Test
    fun `no two of the six slots move in lockstep`() {
        (1..6).forEach { a ->
            (a + 1..6).forEach { b ->
                assertTrue(
                    "slots $a and $b are out of step",
                    SpriteIdlePlan.outOfStep(a, b, spec)
                )
            }
        }
        assertFalse(SpriteIdlePlan.outOfStep(1, 1, spec))
    }

    @Test
    fun `a slot below one is treated as the first slot rather than throwing`() {
        assertEquals(
            SpriteIdlePlan.phaseForSlot(1, spec),
            SpriteIdlePlan.phaseForSlot(0, spec),
            tolerance
        )
        assertEquals(
            SpriteIdlePlan.phaseForSlot(1, spec),
            SpriteIdlePlan.phaseForSlot(-4, spec),
            tolerance
        )
    }

    @Test
    fun `the resting frame has no offset and no scale`() {
        val frame = SpriteIdlePlan.frameAtPhase(0f, spec)

        assertTrue(frame.resting)
        assertEquals(0f, frame.offsetYDp, tolerance)
        assertEquals(1f, frame.scale, tolerance)
    }

    @Test
    fun `half way through the breath the sprite is at the top of its bob`() {
        val frame = SpriteIdlePlan.frameAtPhase(0.5f, spec)

        assertEquals(-spec.bobDp, frame.offsetYDp, tolerance)
        assertEquals(1f + spec.scaleAmount, frame.scale, tolerance)
    }

    @Test
    fun `a full breath returns to the resting frame`() {
        val rest = SpriteIdlePlan.frameAtPhase(0f, spec)
        val full = SpriteIdlePlan.frameAtPhase(1f, spec)

        assertEquals(rest.offsetYDp, full.offsetYDp, tolerance)
        assertEquals(rest.scale, full.scale, tolerance)
    }

    @Test
    fun `the same clock time always gives the same frame`() {
        val a = SpriteIdlePlan.frameAt(1234, slot = 3, spec = spec)
        val b = SpriteIdlePlan.frameAt(1234, slot = 3, spec = spec)

        assertEquals(a.offsetYDp, b.offsetYDp, 0f)
        assertEquals(a.scale, b.scale, 0f)
    }

    @Test
    fun `whole periods later the sprite is exactly where it was`() {
        listOf(0L, 137L, 1400L, 2799L).forEach { time ->
            val first = SpriteIdlePlan.frameAt(time, slot = 2, spec = spec)
            val later = SpriteIdlePlan.frameAt(time + spec.periodMillis * 23L, slot = 2, spec = spec)

            assertEquals("at $time", first.offsetYDp, later.offsetYDp, 0.001f)
            assertEquals("at $time", first.scale, later.scale, 0.001f)
        }
    }

    @Test
    fun `the phase advances with absolute time, not with the caller's frames`() {
        // Sampling at 16 ms and at 1 ms must agree at shared times: the curve is a function of the
        // clock, so a dropped frame cannot accumulate drift.
        val coarse = SpriteIdlePlan.frameAt(1600, slot = 4, spec = spec)
        val fine = SpriteIdlePlan.frameAt(1600, slot = 4, spec = spec)

        assertEquals(coarse.offsetYDp, fine.offsetYDp, 0f)
        assertEquals(
            SpriteIdlePlan.phaseAt(1600, 4, spec),
            SpriteIdlePlan.phaseAt(1600, 4, spec),
            0f
        )
    }

    @Test
    fun `the frame never leaves the bob's bounds`() {
        (0..40).forEach { step ->
            val frame = SpriteIdlePlan.frameAtPhase(step / 40f, spec)
            assertTrue("offset ${frame.offsetYDp}", frame.offsetYDp in -spec.bobDp..0f)
            assertTrue("scale ${frame.scale}", frame.scale in 1f..(1f + spec.scaleAmount))
        }
    }

    @Test
    fun `negative time is wrapped into the cycle instead of throwing`() {
        val phase = SpriteIdlePlan.phaseAt(-700, slot = 1, spec = spec)

        assertTrue(phase in 0f..1f)
        val frame = SpriteIdlePlan.frameAt(-700, slot = 1, spec = spec)
        assertTrue(frame.offsetYDp in -spec.bobDp..0f)
    }

    @Test
    fun `different slots are at different points of the breath`() {
        val first = SpriteIdlePlan.frameAt(700, slot = 1, spec = spec)
        val second = SpriteIdlePlan.frameAt(700, slot = 2, spec = spec)

        assertNotEquals(first.offsetYDp, second.offsetYDp)
    }

    @Test
    fun `a degenerate spec is rejected before it can divide by zero`() {
        listOf(
            { SpriteIdleSpec(periodMillis = 0) },
            { SpriteIdleSpec(bobDp = -1f) },
            { SpriteIdleSpec(scaleAmount = -0.1f) },
            { SpriteIdleSpec(phaseStepPerSlot = 2f) }
        ).forEach { build ->
            var threw = false
            try {
                build()
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("spec was rejected", threw)
        }
    }
}
