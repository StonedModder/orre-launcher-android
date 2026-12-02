package dev.stonedmodder.colosseum.art.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The HP bar's arithmetic.
 *
 * The failures this guards against are the ones a screenshot cannot show: a bar that is amber at
 * 19% HP, a slide that has not finished after its duration, a green bar that flashes when the
 * Pokémon *gains* health.
 */
class HpBarPlanTest {

    private val tolerance = 0.0001f

    // Thresholds -------------------------------------------------------------

    @Test
    fun `the bar is green above half, amber down to a fifth, red below`() {
        assertEquals(HpTone.GREEN, HpBarPlan.toneFor(1f))
        assertEquals(HpTone.GREEN, HpBarPlan.toneFor(0.5001f))
        assertEquals(HpTone.AMBER, HpBarPlan.toneFor(0.5f))
        assertEquals(HpTone.AMBER, HpBarPlan.toneFor(0.2001f))
        assertEquals(HpTone.RED, HpBarPlan.toneFor(0.2f))
        assertEquals(HpTone.RED, HpBarPlan.toneFor(0f))
    }

    @Test
    fun `a fainted member is red whatever its ratio says`() {
        assertEquals(HpTone.RED, HpBarPlan.toneFor(1f, fainted = true))
        assertEquals(HpTone.RED, HpBarPlan.toneFor(0.5f, fainted = true))
    }

    @Test
    fun `ratios outside the bar are clamped rather than trusted`() {
        assertEquals(HpTone.GREEN, HpBarPlan.toneFor(1.7f))
        assertEquals(HpTone.RED, HpBarPlan.toneFor(-0.4f))
        assertEquals(HpTone.RED, HpBarPlan.toneFor(Float.NaN))
        assertEquals(1f, HpBarPlan.clampRatio(4f), tolerance)
        assertEquals(0f, HpBarPlan.clampRatio(-4f), tolerance)
    }

    @Test
    fun `a colour far from a threshold is a single settled tone`() {
        assertTrue(HpBarPlan.colourFor(0.9f).settled)
        assertEquals(HpTone.GREEN, HpBarPlan.colourFor(0.9f).base)
        assertTrue(HpBarPlan.colourFor(0.1f).settled)
        assertEquals(HpTone.RED, HpBarPlan.colourFor(0.1f).base)
        // Just outside the band on both sides of 0.5: the settled tones, not a blend.
        assertTrue(HpBarPlan.colourFor(0.54f).settled)
        assertEquals(HpTone.GREEN, HpBarPlan.colourFor(0.54f).base)
        assertTrue(HpBarPlan.colourFor(0.46f).settled)
        assertEquals(HpTone.AMBER, HpBarPlan.colourFor(0.46f).base)
    }

    @Test
    fun `a colour exactly on a threshold is half of each tone`() {
        val half = HpBarPlan.colourFor(0.5f)
        assertFalse(half.settled)
        assertEquals(HpTone.AMBER, half.base)
        assertEquals(HpTone.GREEN, half.blend)
        assertEquals(0.5f, half.blendFraction, tolerance)

        val low = HpBarPlan.colourFor(0.2f)
        assertEquals(HpTone.RED, low.base)
        assertEquals(HpTone.AMBER, low.blend)
        assertEquals(0.5f, low.blendFraction, tolerance)
    }

    @Test
    fun `the blend runs from the lower tone to the higher one as the ratio rises`() {
        val justBelow = HpBarPlan.colourFor(0.48f)
        val justAbove = HpBarPlan.colourFor(0.52f)

        assertEquals(HpTone.AMBER, justBelow.base)
        assertEquals(HpTone.GREEN, justBelow.blend)
        assertTrue(justBelow.blendFraction < 0.5f)
        assertTrue(justAbove.blendFraction > 0.5f)
        assertEquals(HpTone.GREEN, justAbove.dominant)
        assertEquals(HpTone.AMBER, justBelow.dominant)
    }

    @Test
    fun `an explicit colour crossfade ends on the new tone`() {
        assertEquals(HpTone.AMBER, HpBarPlan.crossfade(HpTone.AMBER, HpTone.GREEN, 0f).base)
        assertEquals(HpTone.GREEN, HpBarPlan.crossfade(HpTone.AMBER, HpTone.GREEN, 1f).base)
        val mid = HpBarPlan.crossfade(HpTone.AMBER, HpTone.GREEN, 0.5f)
        assertEquals(HpTone.AMBER, mid.base)
        assertEquals(HpTone.GREEN, mid.blend)
        assertEquals(0.5f, mid.blendFraction, tolerance)
    }

    // The slide --------------------------------------------------------------

    @Test
    fun `the slide starts at the old value and ends at the new one`() {
        val slide = HpBarSlide(from = 0.8f, to = 0.4f)

        assertEquals(0.8f, slide.fractionAt(0), tolerance)
        assertEquals(0.4f, slide.fractionAt(HpBarPlan.DEFAULT_DURATION_MILLIS.toLong()), tolerance)
        assertEquals(0.4f, slide.fractionAt(10_000), tolerance)
        assertEquals(0.8f, slide.fractionAt(-50), tolerance)
    }

    @Test
    fun `the slide is half-way through its easing at half its duration`() {
        val slide = HpBarSlide(from = 0.8f, to = 0.4f)

        // easeOutCubic(0.5) is 0.875, so the bar has covered 87.5% of the distance.
        assertEquals(0.45f, slide.fractionAt(HpBarPlan.DEFAULT_DURATION_MILLIS / 2L), tolerance)
    }

    @Test
    fun `the slide never overshoots the two endpoints`() {
        val slide = HpBarSlide(from = 0.1f, to = 0.9f)

        (0..450 step 25).forEach { elapsed ->
            val fraction = slide.fractionAt(elapsed.toLong())
            assertTrue("$elapsed ms is inside the bar: $fraction", fraction in 0.1f..0.9f)
        }
    }

    @Test
    fun `a first poll snaps to the value instead of sliding up from zero`() {
        val slide = HpBarSlide(from = null, to = 0.6f)

        assertEquals(0.6f, slide.fractionAt(0), tolerance)
        assertEquals(0.6f, slide.ratio, tolerance)
        assertFalse(slide.animates)
    }

    @Test
    fun `an unchanged value does not animate`() {
        assertFalse(HpBarSlide(from = 0.6f, to = 0.6f).animates)
        assertTrue(HpBarSlide(from = 0.6f, to = 0.4f).animates)
    }

    @Test
    fun `a zero duration lands on the new value immediately`() {
        assertEquals(0.4f, HpBarSlide(from = 0.8f, to = 0.4f, durationMillis = 0).fractionAt(0), tolerance)
    }

    // Direction --------------------------------------------------------------

    @Test
    fun `losing HP is damage and gaining it is a heal`() {
        assertEquals(HpChange.DAMAGE, HpBarPlan.changeBetween(0.9f, 0.4f))
        assertEquals(HpChange.HEAL, HpBarPlan.changeBetween(0.4f, 0.9f))
        assertEquals(HpChange.NONE, HpBarPlan.changeBetween(0.4f, 0.4f))
        assertEquals(HpChange.NONE, HpBarPlan.changeBetween(null, 0.4f))
    }

    @Test
    fun `whole-HP noise is not a change`() {
        assertEquals(HpChange.NONE, HpBarPlan.changeBetween(0.5f, 0.5005f))
        assertEquals(HpChange.NONE, HpBarPlan.changeBetween(0.5005f, 0.5f))
    }

    @Test
    fun `a slide knows which way it went`() {
        assertEquals(HpChange.DAMAGE, HpBarSlide(from = 0.9f, to = 0.4f).changeFrom(0.9f))
        assertEquals(HpChange.HEAL, HpBarSlide(from = 0.4f, to = 0.9f).changeFrom(0.4f))
        assertEquals(HpChange.NONE, HpBarSlide(from = null, to = 0.4f).changeFrom(null))
    }

    // The damage flash -------------------------------------------------------

    @Test
    fun `the damage flash is brightest on its first frame and gone at the end`() {
        assertEquals(HpBarPlan.FLASH_PEAK, HpBarPlan.flashAlpha(0f), tolerance)
        assertEquals(HpBarPlan.FLASH_PEAK * 0.25f, HpBarPlan.flashAlpha(0.5f), tolerance)
        assertEquals(0f, HpBarPlan.flashAlpha(1f), tolerance)
    }

    @Test
    fun `the damage flash decays and never goes negative`() {
        var previous = HpBarPlan.flashAlpha(0f)
        (1..20).forEach { step ->
            val alpha = HpBarPlan.flashAlpha(step / 20f)
            assertTrue("step $step fades", alpha <= previous + tolerance)
            assertTrue("step $step is an opacity", alpha in 0f..1f)
            previous = alpha
        }
        assertEquals(HpBarPlan.FLASH_PEAK, HpBarPlan.flashAlpha(-1f), tolerance)
        assertEquals(0f, HpBarPlan.flashAlpha(2f), tolerance)
    }

    @Test
    fun `the flash peak can be toned down without breaking the curve`() {
        assertEquals(0.2f, HpBarPlan.flashAlpha(0f, peak = 0.2f), tolerance)
        assertEquals(0f, HpBarPlan.flashAlpha(0f, peak = 4f) - 1f, tolerance)
    }

    // Easing -----------------------------------------------------------------

    @Test
    fun `the easing curve is pinned at both ends`() {
        assertEquals(0f, easeOutCubic(0f), tolerance)
        assertEquals(1f, easeOutCubic(1f), tolerance)
        assertEquals(0.875f, easeOutCubic(0.5f), tolerance)
    }

    @Test
    fun `the easing curve decelerates`() {
        // Each quarter covers less ground than the one before it.
        val first = easeOutCubic(0.25f) - easeOutCubic(0f)
        val second = easeOutCubic(0.5f) - easeOutCubic(0.25f)
        val third = easeOutCubic(0.75f) - easeOutCubic(0.5f)

        assertTrue(first > second)
        assertTrue(second > third)
    }
}
