package dev.stonedmodder.colosseum.core.disc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The banner decoder: RGB5A3 is the only thing between the disc and art on screen. */
class BannerTest {

    @Test
    fun `the fixture banner decodes at its real size`() {
        val image = Banner.decode(DiscFixtures.banner())
        assertNotNull(image)
        assertEquals(96, image!!.width)
        assertEquals(32, image.height)
        assertEquals(96 * 32, image.argb.size)
    }

    @Test
    fun `RGB5A3 opaque pixels keep their colour and full alpha`() {
        val pixels = Banner.decode(DiscFixtures.banner())!!.argb
        // 0xFFFF: RGB555 white.
        assertEquals(0xFFFFFFFF.toInt(), pixels[0])
        // 0x801F: RGB555 with only blue set -> 0x000000FF.
        assertEquals(0xFF0000FF.toInt(), pixels[3])
    }

    @Test
    fun `RGB4A3 pixels get their three-bit alpha expanded`() {
        val pixels = Banner.decode(DiscFixtures.banner())!!.argb
        // 0x7FFF: RGB4A3, alpha 7 (opaque), white.
        assertEquals(0xFFFFFFFF.toInt(), pixels[2])
        // 0x0000: RGB4A3, alpha 0, black.
        assertEquals(0x00000000, pixels[1])
    }

    @Test
    fun `a banner with the wrong magic is not decoded`() {
        val bytes = DiscFixtures.banner()
        "BNR3".toByteArray(Charsets.ISO_8859_1).copyInto(bytes, 0)
        assertNull(Banner.decode(bytes))
    }

    @Test
    fun `a truncated banner is not decoded`() {
        assertNull(Banner.decode(DiscFixtures.banner().copyOf(0x100)))
    }

    @Test
    fun `a memory-card banner with BNR1 magic decodes the same way`() {
        val bytes = DiscFixtures.banner()
        "BNR1".toByteArray(Charsets.ISO_8859_1).copyInto(bytes, 0)
        assertNotNull(Banner.decode(bytes))
    }

    /**
     * The disc's opening.bnr stores its pixels as 4x4 tiles, not rows. Reading it linearly is what
     * put colour bands on the Thor's second screen instead of the wordmark, so this pins the order:
     * a word at (tileX, tileY, x, y) must land at image pixel (tileX*4+x, tileY*4+y).
     */
    @Test
    fun `pixels are read in 4x4 tiles, not in rows`() {
        // decodeRgb5a3 is the layout itself, so this can use a small image: 8x8 is two tiles each way.
        val w = 8
        val h = 8
        val bytes = ByteArray(w * h * 2)
        var at = 0
        for (tileY in 0 until h / 4) {
            for (tileX in 0 until w / 4) {
                for (y in 0 until 4) {
                    for (x in 0 until 4) {
                        val px = tileX * 4 + x
                        val py = tileY * 4 + y
                        val word = 0x8000 or (px shl 10) or (py shl 5) or 0
                        bytes[at++] = ((word ushr 8) and 0xFF).toByte()
                        bytes[at++] = (word and 0xFF).toByte()
                    }
                }
            }
        }
        val argb = Banner.decodeRgb5a3(bytes, 0, w, h)
        // expand5(5) = 41, expand5(1) = 8; a row-ordered read would put a different pixel there.
        assertEquals("red at (5,1)", 41, (argb[1 * w + 5] ushr 16) and 0xFF)
        assertEquals("green at (5,1)", 8, (argb[1 * w + 5] ushr 8) and 0xFF)
        assertEquals("red at (7,7)", 57, (argb[7 * w + 7] ushr 16) and 0xFF)
        assertEquals("green at (7,7)", 57, (argb[7 * w + 7] ushr 8) and 0xFF)
    }
}
