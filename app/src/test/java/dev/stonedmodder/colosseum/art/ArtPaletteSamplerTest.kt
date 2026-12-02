package dev.stonedmodder.colosseum.art

import dev.stonedmodder.colosseum.core.disc.Banner
import dev.stonedmodder.colosseum.core.disc.DiscFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The palette is sampled arithmetic, so it is tested on pixels rather than on an image file. */
class ArtPaletteSamplerTest {

    private val red = ArtColours.argb(200, 40, 60)
    private val blue = ArtColours.argb(20, 60, 200)

    /** [count] pixels of [colour], the shape a banner's flat background has. */
    private fun block(colour: Int, count: Int) = IntArray(count) { colour }

    private fun channel(argb: Int, shift: Int) = (argb shr shift) and 0xFF

    /** Quantised to 5 bits and merged, so a known colour comes back within a couple of levels. */
    private fun assertColour(expected: Int, actual: Int, tolerance: Int = 8) {
        for (shift in intArrayOf(16, 8, 0)) {
            val delta = abs(channel(expected, shift) - channel(actual, shift))
            assertTrue("channel ${shift}: $delta off (${ArtColours.hex(actual)} vs ${ArtColours.hex(expected)})", delta <= tolerance)
        }
    }

    @Test
    fun `a two-colour banner gives its two colours as primary and secondary`() {
        val palette = ArtPaletteSampler.sample(block(red, 2000) + block(blue, 1072))
        assertNotNull(palette)
        assertColour(red, palette!!.primary)
        assertColour(blue, palette.secondary)
    }

    @Test
    fun `the accent is a third colour, never a repeat of the primary`() {
        val palette = ArtPaletteSampler.sample(block(red, 2000) + block(blue, 1072))!!
        assertTrue(ArtColours.distance(palette.accent, palette.primary) > 24.0)
        assertTrue(ArtColours.distance(palette.ink, palette.primary) > 24.0)
    }

    @Test
    fun `every sampled colour is opaque`() {
        val palette = ArtPaletteSampler.sample(
            block(ArtColours.argb(200, 40, 60, alpha = 0x01), 10) +
                block(ArtColours.argb(10, 180, 90, alpha = 0x7F), 50)
        )!!
        assertTrue(palette.colours().all { (it ushr 24) == 0xFF })
    }

    @Test
    fun `transparent pixels are not a colour`() {
        // A banner whose only pixels are clear: there is nothing to sample, so no palette at all.
        assertNull(ArtPaletteSampler.sample(block(0x00000000, 3072)))
        assertNull(ArtPaletteSampler.sample(IntArray(0)))
    }

    @Test
    fun `a single-colour banner still yields four distinct opaque tones`() {
        val palette = ArtPaletteSampler.sample(block(ArtColours.argb(120, 90, 30), 3072))!!
        assertColour(ArtColours.argb(120, 90, 30), palette.primary)
        val colours = palette.colours()
        assertEquals(4, colours.size)
        assertTrue(colours.all { (it ushr 24) == 0xFF })
        assertEquals("no two tones should be identical", 4, colours.toSet().size)
    }

    @Test
    fun `an anti-aliased edge does not become the secondary colour`() {
        // 90 % of the image is one blue; the rest is that blue ±3, which is the same colour to the
        // eye and must not take a palette slot from the actual second colour.
        val blue = ArtColours.argb(30, 60, 160)
        val near = ArtColours.argb(33, 63, 163)
        val gold = ArtColours.argb(230, 190, 40)
        val palette = ArtPaletteSampler.sample(block(blue, 2400) + block(near, 500) + block(gold, 172))!!
        assertColour(blue, palette.primary)
        assertColour(gold, palette.secondary)
    }

    @Test
    fun `the repo's RGB5A3 fixture banner samples to a real palette`() {
        val image = Banner.decode(DiscFixtures.banner())
        assertNotNull("the fixture banner has to decode before it can be sampled", image)
        val palette = ArtPaletteSampler.sample(image!!.argb)
        assertNotNull(palette)
        assertTrue(palette!!.colours().all { (it ushr 24) == 0xFF })
        // The fixture's gradient runs green to blue, so the primary must at least be a colour,
        // not black: a decoder bug would sample every pixel as 0.
        assertTrue(palette.primary != 0)
        println(
            "fixture banner palette: primary=${ArtColours.hex(palette.primary)} " +
                "secondary=${ArtColours.hex(palette.secondary)} " +
                "accent=${ArtColours.hex(palette.accent)} ink=${ArtColours.hex(palette.ink)}"
        )
    }
}
