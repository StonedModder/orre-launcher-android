package dev.stonedmodder.colosseum.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The colour arithmetic the palette and the chrome both depend on. */
class ArtColoursTest {

    @Test
    fun `hex is RRGGBB in upper case and drops the alpha channel`() {
        assertEquals("#1E90FF", ArtColours.hex(0xFF1E90FF.toInt()))
        assertEquals("#000000", ArtColours.hex(0x00000000))
        assertEquals("#123456", ArtColours.hex(0x00123456))
        assertEquals("#FFFFFF", ArtColours.hex(0xFFFFFFFF.toInt()))
    }

    @Test
    fun `six digits parse as an opaque ARGB colour`() {
        assertEquals(0xFF1E90FF.toInt(), ArtColours.parse("#1E90FF"))
        assertEquals(0xFF1E90FF.toInt(), ArtColours.parse("1e90ff"))
    }

    @Test
    fun `eight digits keep their alpha`() {
        assertEquals(0x801E90FF.toInt(), ArtColours.parse("#801E90FF"))
    }

    @Test
    fun `text that is not a colour parses to null`() {
        assertNull(ArtColours.parse(""))
        assertNull(ArtColours.parse("#12345"))
        assertNull(ArtColours.parse("#GGGGGG"))
        assertNull(ArtColours.parse("# 1E90FF"))
    }

    @Test
    fun `hex and parse round-trip`() {
        for (colour in listOf(0xFF102030.toInt(), 0xFFABCDEF.toInt(), 0xFF000000.toInt())) {
            assertEquals(colour, ArtColours.parse(ArtColours.hex(colour)))
        }
    }

    @Test
    fun `argb clamps channels and defaults to opaque`() {
        assertEquals(0xFFFFFFFF.toInt(), ArtColours.argb(300, 300, 300))
        assertEquals(0xFF000000.toInt(), ArtColours.argb(-40, -1, 0))
        assertEquals(0x00000000, ArtColours.argb(0, 0, 0, alpha = 0))
    }

    @Test
    fun `luma follows the eye rather than the channel average`() {
        assertEquals(0.0, ArtColours.luma(0xFF000000.toInt()), 0.001)
        assertEquals(1.0, ArtColours.luma(0xFFFFFFFF.toInt()), 0.001)
        // Green reads far brighter than blue at the same channel value.
        assertTrue(ArtColours.luma(0xFF00FF00.toInt()) > ArtColours.luma(0xFF0000FF.toInt()))
    }

    @Test
    fun `chroma is the spread between the strongest and weakest channel`() {
        assertEquals(0, ArtColours.chroma(0xFF808080.toInt()))
        assertEquals(255, ArtColours.chroma(0xFFFF0000.toInt()))
    }

    @Test
    fun `distance is zero for equal colours and grows with the difference`() {
        assertEquals(0.0, ArtColours.distance(0xFF123456.toInt(), 0xFF123456.toInt()), 0.001)
        assertTrue(ArtColours.distance(0xFF000000.toInt(), 0xFFFFFFFF.toInt()) > 400.0)
    }

    @Test
    fun `mix moves towards the target and stays opaque`() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        assertEquals(black, ArtColours.mix(black, white, 0f))
        assertEquals(white, ArtColours.mix(black, white, 1f))
        val half = ArtColours.mix(black, white, 0.5f)
        assertEquals(128, (half shr 16) and 0xFF)
        assertEquals(0xFF, (half ushr 24))
    }

    @Test
    fun `withAlpha replaces only the alpha channel`() {
        val faded = ArtColours.withAlpha(0xFF204060.toInt(), 0.5f)
        assertEquals(0x00204060, faded and 0x00FFFFFF)
        assertEquals(128, faded ushr 24)
    }
}
