package dev.stonedmodder.colosseum.core.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading and writing the `.gci` format, including the game's scrambled save slots. */
class GciSaveTest {

    @Test
    fun `a real save parses with its identity intact`() {
        val save = GciSave.parse(SaveFixtures.gci())
        assertEquals(GciSave.TOTAL, save.bytes.size)
        assertEquals("GC6E01", save.gameId)
        assertEquals("pokemon_colosseum", save.fileName)
        assertEquals(48, save.blockCount)
        assertTrue(save.isColosseum)
        assertEquals("Pokémon Colosseum", save.displayName)
        assertEquals(GciSave.SIZE, save.body().size)
    }

    @Test
    fun `the header time survives a round trip`() {
        val modified = 1_792_900_800_000
        val save = GciSave.parse(SaveFixtures.gci(modified = modified))
        assertEquals(modified, save.modifiedAt)
    }

    @Test
    fun `create writes a header a GCI reader accepts`() {
        val body = SaveFixtures.body()
        val save = GciSave.create(body, modifiedMillis = 1_792_900_800_000)
        assertEquals(GciSave.TOTAL, save.bytes.size)
        assertEquals("GC6E01", save.gameId)
        assertEquals("pokemon_colosseum", save.fileName)
        assertEquals(48, save.blockCount)
        assertEquals("GC6E01", save.bytes.copyOfRange(0, 6).toString(Charsets.ISO_8859_1))
        assertEquals(0x1C, save.bytes[0x34].toInt() and 0xFF) // public, no copy, no move
        assertEquals(5, save.bytes.u16be(0x36)) // first block on an empty card
        assertEquals(body.size, save.body().size)
    }

    @Test
    fun `the trainer and party are decoded from the newest slot`() {
        val save = GciSave.parse(
            SaveFixtures.gci(
                SaveFixtures.body(listOf(SaveFixtures.SlotSpec(7, "CHASE", listOf("ESPEON", "UMBREON"))))
            )
        )
        val summary = save.summary
        assertNotNull(summary)
        assertEquals("CHASE", summary!!.trainer)
        assertEquals(listOf("ESPEON", "UMBREON"), summary.party)
        assertEquals(7, summary.saveCount)
        assertEquals("Trainer CHASE with ESPEON, UMBREON", summary.line())
    }

    @Test
    fun `the slot with the highest save count is the one shown`() {
        val body = SaveFixtures.body(
            listOf(
                SaveFixtures.SlotSpec(3, "OLD", listOf("RAIKOU")),
                SaveFixtures.SlotSpec(9, "NEW", listOf("SUICUNE")),
                SaveFixtures.SlotSpec(5, "MIDDLE", listOf("ENTEI"))
            )
        )
        val save = GciSave.parse(SaveFixtures.gci(body))
        assertEquals("NEW", save.summary!!.trainer)
        assertEquals(9, save.summary!!.saveCount)
    }

    @Test
    fun `a slot whose hash does not hold falls back to the next newest`() {
        val body = SaveFixtures.body(
            listOf(
                SaveFixtures.SlotSpec(9, "TORN", listOf("ESPEON"), validHash = false),
                SaveFixtures.SlotSpec(4, "GOOD", listOf("UMBREON"))
            )
        )
        val save = GciSave.parse(SaveFixtures.gci(body))
        assertEquals("GOOD", save.summary!!.trainer)
    }

    @Test
    fun `a save with no progress parses with no summary`() {
        val body = SaveFixtures.body(listOf(SaveFixtures.SlotSpec(0)))
        val save = GciSave.parse(SaveFixtures.gci(body))
        assertNull(save.summary)
    }

    @Test
    fun `a wrong-sized file is refused with the expected size named`() {
        val dump = ByteArray(0x20000)
        val error = assertThrows(GciException::class.java) { GciSave.parse(dump) }
        assertTrue(error.message!!.contains("save blocks"))
    }

    @Test
    fun `another game's export is named, not merely refused`() {
        val gci = SaveFixtures.gci(gameId = "GLME01", fileName = "luigis_mansion")
        val error = assertThrows(GciException::class.java) { GciSave.parse(gci) }
        assertTrue(error.message!!.contains("not a Pokémon Colosseum save"))
    }

    @Test
    fun `another region's Colosseum save is refused with the region named`() {
        val gci = SaveFixtures.gci(gameId = "GC6P01")
        val error = assertThrows(GciException::class.java) { GciSave.parse(gci) }
        assertTrue(error.message!!.contains("another region"))
        assertTrue(error.message!!.contains("GC6P01"))
    }

    @Test
    fun `a block count that disagrees with the file is refused`() {
        val gci = SaveFixtures.gci(blocks = 47)
        val error = assertThrows(GciException::class.java) { GciSave.parse(gci) }
        assertTrue(error.message!!.contains("block count"))
    }

    @Test
    fun `a save the game would refuse is refused here too`() {
        val gci = SaveFixtures.gci()
        // Corrupt the first slot's header word, which the game checks before anything else.
        val at = GciSave.HEADER + SaveFixtures.SLOT_START
        gci[at + 8] = 0x7F
        val error = assertThrows(GciException::class.java) { GciSave.parse(gci) }
        assertTrue(error.message!!.contains("damaged"))
        assertTrue(error.message!!.contains("memory card"))
    }

    @Test
    fun `a corrupted save body keeps the file but loses the summary`() {
        val gci = SaveFixtures.gci()
        gci[GciSave.HEADER + SaveFixtures.SLOT_START + 0x1000] =
            (gci[GciSave.HEADER + SaveFixtures.SLOT_START + 0x1000].toInt() xor 0xFF).toByte()
        val save = GciSave.parse(gci)
        assertNull(save.summary)
        assertEquals("GC6E01", save.gameId)
    }

    @Test
    fun `looksLikeGci checks the size and the game code prefix`() {
        assertTrue(GciSave.looksLikeGci(SaveFixtures.gci()))
        assertFalse(GciSave.looksLikeGci(ByteArray(0x20000)))
        assertFalse(GciSave.looksLikeGci(ByteArray(4)))
    }

    @Test
    fun `sha256 identifies the file and matches a fresh digest`() {
        val bytes = SaveFixtures.gci()
        val hash = sha256Hex(bytes)
        assertEquals(64, hash.length)
        assertTrue(hash.all { it in "0123456789abcdef" })
        assertEquals(hash, sha256Hex(bytes.copyOf()))
        assertTrue(hash != sha256Hex(SaveFixtures.gci(modified = 1_700_000_000_000)))
    }

    @Test
    fun `create insists on a whole save body`() {
        assertThrows(GciException::class.java) {
            GciSave.create(ByteArray(GciSave.SIZE - 1), modifiedMillis = 0)
        }
    }
}
