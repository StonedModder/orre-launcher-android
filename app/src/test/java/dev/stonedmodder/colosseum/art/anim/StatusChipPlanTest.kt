package dev.stonedmodder.colosseum.art.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The status chip's mapping and pulse.
 *
 * The important case is the *unknown* status: a port that starts sending a new condition must get
 * a neutral chip, not a crash and not silence. A Pokémon that is not healthy should never look
 * healthy because the launcher did not recognise the number.
 */
class StatusChipPlanTest {

    @Test
    fun `a healthy member has no chip`() {
        assertNull(StatusChipPlan.forStatus(0))
        assertNull(StatusChipPlan.forStatus(-1))
    }

    @Test
    fun `every known generation three condition maps to its label`() {
        assertEquals("SLP", StatusChipPlan.forStatus(1)!!.label)
        assertEquals("PSN", StatusChipPlan.forStatus(2)!!.label)
        assertEquals("BRN", StatusChipPlan.forStatus(4)!!.label)
        assertEquals("FRZ", StatusChipPlan.forStatus(8)!!.label)
        assertEquals("PAR", StatusChipPlan.forStatus(16)!!.label)
    }

    @Test
    fun `each known condition gets its own tone`() {
        val tones = listOf(1, 2, 4, 8, 16).map { StatusChipPlan.forStatus(it)!!.tone }

        assertEquals(StatusTone.SLEEP, tones[0])
        assertEquals(StatusTone.POISON, tones[1])
        assertEquals(StatusTone.BURN, tones[2])
        assertEquals(StatusTone.FROZEN, tones[3])
        assertEquals(StatusTone.PARALYSIS, tones[4])
        assertEquals(5, tones.toSet().size)
    }

    @Test
    fun `an unknown id is a neutral chip, never a crash and never null`() {
        listOf(3, 6, 32, 64, 255, 4096).forEach { id ->
            val chip = StatusChipPlan.forStatus(id)
            assertNotNull("status $id has a chip", chip)
            assertEquals("STATUS", chip!!.label)
            assertEquals(StatusTone.NEUTRAL, chip.tone)
            assertEquals(id, chip.statusId)
        }
    }

    @Test
    fun `the chip keeps the raw id that produced it and a spoken description`() {
        val chip = StatusChipPlan.forStatus(4)!!

        assertEquals(4, chip.statusId)
        assertTrue(chip.description.isNotBlank())
        assertEquals("Burned", chip.description)
        assertEquals("Status condition", StatusChipPlan.forStatus(99)!!.description)
    }

    @Test
    fun `the labels are short enough for the row`() {
        (1..16).mapNotNull { StatusChipPlan.forStatus(it) }.forEach { chip ->
            assertTrue("${chip.label} fits", chip.label.length in 1..6)
        }
    }

    // Pulse ------------------------------------------------------------------

    @Test
    fun `the chip is at its faintest at both ends of its pulse`() {
        assertEquals(1f, StatusChipPlan.pulseScale(0f), 0.0001f)
        assertEquals(1f, StatusChipPlan.pulseScale(1f), 0.0001f)
        assertEquals(StatusChipPlan.PULSE_MIN_ALPHA, StatusChipPlan.pulseAlpha(0f), 0.0001f)
        assertEquals(StatusChipPlan.PULSE_MIN_ALPHA, StatusChipPlan.pulseAlpha(1f), 0.0001f)
    }

    @Test
    fun `the chip is largest and most opaque in the middle`() {
        assertEquals(1f + StatusChipPlan.PULSE_SCALE, StatusChipPlan.pulseScale(0.5f), 0.0001f)
        assertEquals(1f, StatusChipPlan.pulseAlpha(0.5f), 0.0001f)
    }

    @Test
    fun `the pulse rises then falls and stays visible`() {
        var previous = StatusChipPlan.pulseScale(0f)
        (1..10).forEach { step ->
            val scale = StatusChipPlan.pulseScale(step / 20f)
            assertTrue("step $step rises", scale >= previous - 0.0001f)
            previous = scale
        }
        var alpha = StatusChipPlan.pulseAlpha(10 / 20f)
        (11..20).forEach { step ->
            val next = StatusChipPlan.pulseAlpha(step / 20f)
            assertTrue("step $step fades", next <= alpha + 0.0001f)
            alpha = next
        }
        assertTrue(StatusChipPlan.PULSE_MIN_ALPHA in 0.5f..1f)
        (0..20).forEach { step ->
            val a = StatusChipPlan.pulseAlpha(step / 20f)
            assertTrue("alpha $a is visible", a >= StatusChipPlan.PULSE_MIN_ALPHA - 0.0001f)
        }
    }

    @Test
    fun `out-of-range phases are clamped rather than wrapped`() {
        assertEquals(1f, StatusChipPlan.pulseScale(-1f), 0.0001f)
        assertEquals(1f, StatusChipPlan.pulseScale(3f), 0.0001f)
        assertFalse(StatusChipPlan.pulseScale(0.5f) < 1f)
    }
}
