package dev.stonedmodder.colosseum.core.disc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The file table, `dataEnd()`, DOL sizing and CISO block mapping. */
class DiscImageTest {

    private fun image(bytes: ByteArray = DiscFixtures.iso()): DiscImage =
        DiscImage.open(DiscFixtures.memory(bytes))

    @Test
    fun `the file table lists files with lower-case paths`() {
        val files = image().files
        assertEquals(3, files.size)
        assertEquals(0x5000L, files["opening.bnr"]!!.offset)
        assertEquals(0x1860L, files["opening.bnr"]!!.size)
        assertEquals(0x7000L, files["common/battle.dat"]!!.offset)
        assertEquals(0x100L, files["common/battle.dat"]!!.size)
        assertEquals(0x7200L, files["common/party.dat"]!!.offset)
        assertEquals(0x80L, files["common/party.dat"]!!.size)
    }

    @Test
    fun `parseFst lower-cases names and keeps nested folders apart`() {
        val fst = ByteArray(11 * 12)
        DiscFixtures.putU32be(fst, 8, 4)
        // root: entries 1..3
        DiscFixtures.putU32be(fst, 0, (1L shl 24))
        DiscFixtures.putU32be(fst, 8, 4)
        // entry 1: folder "MODELS", spans entries 2..3
        DiscFixtures.putU32be(fst, 12, (1L shl 24) or 7)
        DiscFixtures.putU32be(fst, 12 + 8, 3)
        // entry 2: file "Hero.bin" inside it
        DiscFixtures.putU32be(fst, 24, 14L)
        DiscFixtures.putU32be(fst, 24 + 4, 0x1000)
        DiscFixtures.putU32be(fst, 24 + 8, 0x20)
        // entry 3: file "top.bin" at the root
        DiscFixtures.putU32be(fst, 36, 23L)
        DiscFixtures.putU32be(fst, 36 + 4, 0x2000)
        DiscFixtures.putU32be(fst, 36 + 8, 0x10)
        // names start at 4 * 12 = 48
        val names = "unused\u0000MODELS\u0000Hero.bin\u0000top.bin\u0000"
        names.toByteArray(Charsets.ISO_8859_1).copyInto(fst, 48)
        val parsed = parseFst(fst)
        assertEquals(setOf("models/hero.bin", "top.bin"), parsed.keys)
        assertEquals(0x1000L, parsed["models/hero.bin"]!!.offset)
        assertEquals(0x2000L, parsed["top.bin"]!!.offset)
    }

    @Test
    fun `parseFst refuses a table that does not fit the bytes read`() {
        val fst = ByteArray(12)
        DiscFixtures.putU32be(fst, 8, 1000)
        assertThrows(DiscReadException::class.java) { parseFst(fst) }
    }

    @Test
    fun `dataEnd covers the apploader, main dol, the table and every file`() {
        assertEquals(DiscFixtures.DATA_END.toLong(), image().dataEnd())
    }

    @Test
    fun `a longer main dol moves dataEnd`() {
        val bytes = DiscFixtures.iso()
        // A second section 0x5000 bytes long at file offset 0x400, pushing past the last file.
        DiscFixtures.putU32be(bytes, DiscFixtures.DOL_OFFSET + 1 * 4, 0x400)
        DiscFixtures.putU32be(bytes, DiscFixtures.DOL_OFFSET + 0x90 + 1 * 4, 0x5000)
        assertEquals(0x3000L + 0x5400, image(bytes).dataEnd())
    }

    @Test
    fun `storedSize of an ISO is the offset itself`() {
        val disc = image()
        assertEquals(disc.dataEnd(), disc.storedSize(disc.dataEnd()))
        assertNull(disc.files["nope"])
    }

    @Test
    fun `dolSize grows with the last section`() {
        val header = ByteArray(0x100)
        DiscFixtures.putU32be(header, 0x00, 0x100) // section 1 at file offset 0x100
        DiscFixtures.putU32be(header, 0x90, 0x100) // 0x100 bytes long -> 0x200
        assertEquals(0x200L, dolSize(header))
        DiscFixtures.putU32be(header, 0x04, 0x200) // section 2 at 0x200, 0x300 long -> 0x500
        DiscFixtures.putU32be(header, 0x94, 0x300)
        assertEquals(0x500L, dolSize(header))
    }

    @Test
    fun `dolSize refuses an implausible section`() {
        val header = ByteArray(0x100)
        DiscFixtures.putU32be(header, 0x90, 0x2000000)
        assertThrows(DiscReadException::class.java) { dolSize(header) }
    }

    @Test
    fun `a CISO reads the same header through its block table`() {
        val iso = DiscFixtures.iso()
        val ciso = DiscFixtures.ciso(iso, blockSize = 0x2000)
        val disc = DiscImage.open(DiscFixtures.memory(ciso))
        assertEquals("GC6E01", disc.gameId)
        assertEquals("Pokemon Colosseum", disc.title)
        assertEquals(DiscFixtures.DATA_END.toLong(), disc.dataEnd())
        assertTrue(disc.compressed)
    }

    @Test
    fun `a CISO read crossing a block boundary returns the same bytes`() {
        val iso = DiscFixtures.iso()
        val ciso = DiscFixtures.ciso(iso, blockSize = 0x1000)
        val disc = DiscImage.open(DiscFixtures.memory(ciso))
        // The FST sits at 0x4000 and is 0x100 bytes; read it from 0x3FF0 to cross the boundary.
        assertArrayEquals(
            iso.copyOfRange(0x3FF0, 0x4100),
            disc.read(0x3FF0, 0x110)
        )
    }

    @Test
    fun `storedSize of a CISO maps to the last stored block`() {
        val iso = DiscFixtures.iso()
        // Four blocks of 0x2000; the last is not stored, so it must not count towards the size.
        val ciso = DiscFixtures.ciso(iso, blockSize = 0x2000, skipped = setOf(3))
        val disc = DiscImage.open(DiscFixtures.memory(ciso))
        val needed = disc.storedSize(disc.dataEnd())
        assertEquals(0xE000L, needed)
        assertEquals(ciso.size.toLong(), needed)
    }

    @Test
    fun `an unstored CISO block reads as zeroes`() {
        val iso = DiscFixtures.iso()
        val ciso = DiscFixtures.ciso(iso, blockSize = 0x2000, skipped = setOf(3))
        val disc = DiscImage.open(DiscFixtures.memory(ciso))
        // 0x6000 is in the skipped block.
        val bytes = disc.read(0x6000, 0x20)
        assertTrue(bytes.all { it.toInt() == 0 })
    }

    @Test
    fun `a missing file is an error with the file named`() {
        val error = assertThrows(DiscReadException::class.java) { image().file("nothere.bin") }
        assertTrue(error.message!!.contains("nothere.bin"))
    }

    @Test
    fun `the banner entry is found at the root`() {
        val banner = image().banner()
        assertEquals(DiscFixtures.BANNER_BYTES, banner!!.size)
        assertEquals("IMET", String(banner, 0, 4, Charsets.ISO_8859_1))
    }
}
