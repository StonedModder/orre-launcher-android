package dev.stonedmodder.colosseum.core.disc

import dev.stonedmodder.colosseum.core.DiscFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Header sniffing and the verdict the Play screen shows, without Android. */
class DiscDescribeTest {

    private fun describe(bytes: ByteArray) = describeSource(
        source = DiscFixtures.memory(bytes),
        uri = "content://test/disc",
        displayName = "disc.iso",
        checkedAt = 1_700_000_000_000
    )

    @Test
    fun `a plain GameCube image of the right game is supported`() {
        val info = describe(DiscFixtures.iso())
        assertEquals(DiscFormat.ISO, info.format)
        assertEquals("GC6E01", info.gameId)
        assertEquals(0, info.revision)
        assertEquals("Pokemon Colosseum", info.title)
        assertEquals(DiscFixtures.SIZE.toLong(), info.sizeBytes)
        assertEquals(DiscFixtures.DATA_END.toLong(), info.neededBytes)
        assertTrue(info.supported)
        assertNull(info.note)
        assertEquals("content://test/disc", info.uri)
        assertEquals(1_700_000_000_000, info.checkedAt)
    }

    @Test
    fun `a CISO is read through its block table and is supported`() {
        val ciso = DiscFixtures.ciso(DiscFixtures.iso(), blockSize = 0x4000)
        val info = describe(ciso)
        assertEquals(DiscFormat.CISO, info.format)
        assertEquals("GC6E01", info.gameId)
        assertEquals("Pokemon Colosseum", info.title)
        assertTrue(info.supported)
        // Two 0x4000 blocks are stored, so the file must reach into the second one.
        assertEquals(0xF280L, info.neededBytes)
        assertTrue(info.neededBytes!! <= ciso.size)
    }

    @Test
    fun `a CISO with an impossible block size is reported as damaged`() {
        val ciso = DiscFixtures.ciso(DiscFixtures.iso(), blockSize = 0x4000)
        DiscFixtures.putU32le(ciso, 4, 0x10) // below the smallest block a CISO may use
        val info = describe(ciso)
        assertEquals(DiscFormat.DAMAGED_CISO, info.format)
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("block table"))
        assertNull(info.gameId)
    }

    @Test
    fun `a CISO whose blocks are not zlib is reported as damaged`() {
        val ciso = DiscFixtures.ciso(DiscFixtures.iso(), blockSize = 0x4000)
        ciso[8] = 0 // compression type 0: a format the game cannot read
        val info = describe(ciso)
        assertEquals(DiscFormat.DAMAGED_CISO, info.format)
        assertFalse(info.supported)
    }

    @Test
    fun `an RVZ image is named, with the conversion step`() {
        val head = ByteArray(0x30)
        "RVZ\u0001".toByteArray(Charsets.ISO_8859_1).copyInto(head)
        val info = describe(head)
        assertEquals(DiscFormat.RVZ, info.format)
        assertFalse(info.supported)
        val note = assertNotNull(info.note).let { info.note!! }
        assertTrue(note.contains("Convert"))
        assertTrue(note.contains("plain ISO"))
    }

    @Test
    fun `a GCZ image is detected by its little-endian magic`() {
        val head = ByteArray(0x30)
        DiscFixtures.putU32le(head, 0, 0xB10BC001L)
        assertEquals(DiscFormat.GCZ, describe(head).format)
    }

    @Test
    fun `archives are named as archives`() {
        val zip = ByteArray(0x30).also { it[0] = 'P'.code.toByte(); it[1] = 'K'.code.toByte(); it[2] = 3; it[3] = 4 }
        val sevenZip = ByteArray(0x30).also {
            byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C).copyInto(it)
        }
        val rar = ByteArray(0x30).also { "Rar!".toByteArray(Charsets.ISO_8859_1).copyInto(it) }
        assertEquals(DiscFormat.ZIP, describe(zip).format)
        assertTrue(describe(zip).note!!.contains("Extract"))
        assertEquals(DiscFormat.SEVEN_Z, describe(sevenZip).format)
        assertEquals(DiscFormat.RAR, describe(rar).format)
    }

    @Test
    fun `a Wii disc is recognised by its magic at 0x18`() {
        val head = ByteArray(0x50)
        DiscFixtures.putLatin1(head, 0, "GC6E01")
        DiscFixtures.putU32be(head, 0x18, 0x5D1C9EA3L)
        val info = describe(head)
        assertEquals(DiscFormat.WII, info.format)
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("Wii"))
    }

    @Test
    fun `an unrelated file is unknown rather than damaged`() {
        val info = describe(ByteArray(0x100) { 0x42 })
        assertEquals(DiscFormat.UNKNOWN, info.format)
        assertFalse(info.supported)
        assertNotNull(info.note)
    }

    @Test
    fun `a file too short to hold a header is unknown, not a crash`() {
        val info = describe(ByteArray(8))
        assertEquals(DiscFormat.UNKNOWN, info.format)
        assertFalse(info.supported)
        assertEquals(8L, info.sizeBytes)
    }

    @Test
    fun `an XD disc is the second supported game, with its own name and card`() {
        val info = describe(DiscFixtures.iso(gameId = "GXXE01", title = "Pokemon XD - Gale of Darkness"))
        assertEquals(DiscFormat.ISO, info.format)
        assertEquals("GXXE01", info.gameId)
        assertEquals(0, info.revision)
        assertEquals("Pokemon XD - Gale of Darkness", info.title)
        assertTrue(info.supported)
        assertNull(info.note)
        assertEquals("Pokémon XD: Gale of Darkness", KnownDisc.of("GXXE01")!!.displayName)
        assertEquals("colo-port/xd/card-a", KnownDisc.of("GXXE01")!!.savePath)
    }

    @Test
    fun `an XD disc with a blank title still gets the game's name`() {
        val info = describe(DiscFixtures.iso(gameId = "GXXE01", title = ""))
        assertTrue(info.supported)
        assertEquals("Pokémon XD: Gale of Darkness", info.title)
    }

    @Test
    fun `an XD disc that is a CISO is read and accepted`() {
        val ciso = DiscFixtures.ciso(
            DiscFixtures.iso(gameId = "GXXE01", title = "Pokemon XD - Gale of Darkness"),
            blockSize = 0x4000
        )
        val info = describe(ciso)
        assertEquals(DiscFormat.CISO, info.format)
        assertEquals("GXXE01", info.gameId)
        assertTrue(info.supported)
    }

    @Test
    fun `a disc that is neither game is refused and names both that are`() {
        val info = describe(DiscFixtures.iso(gameId = "GLME01", title = "Luigi's Mansion"))
        assertFalse(info.supported)
        val note = assertNotNull(info.note).let { info.note!! }
        assertTrue(note, note.contains("Luigi's Mansion"))
        assertTrue(note, note.contains("GLME01"))
        assertTrue(note, note.contains("does not support"))
        // The player is told what would work, not just that this does not.
        assertTrue(note, note.contains("GC6E01"))
        assertTrue(note, note.contains("GXXE01"))
        assertTrue(note, note.contains("Pokémon Colosseum"))
        assertTrue(note, note.contains("Pokémon XD: Gale of Darkness"))
    }

    @Test
    fun `an XD revision other than zero is refused with that game's name`() {
        val info = describe(DiscFixtures.iso(gameId = "GXXE01", revision = 1))
        assertFalse(info.supported)
        assertTrue(info.note!!, info.note!!.contains("revision 1 of Pokémon XD: Gale of Darkness"))
    }

    @Test
    fun `another game is named in the note`() {
        val info = describe(DiscFixtures.iso(gameId = "GLME01", title = "Luigi's Mansion"))
        assertEquals(DiscFormat.ISO, info.format)
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("Luigi's Mansion"))
        assertTrue(info.note!!.contains("GLME01"))
    }

    @Test
    fun `another region of the same game says which region`() {
        val info = describe(DiscFixtures.iso(gameId = "GC6P01"))
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("European"))
    }

    @Test
    fun `a revision other than zero is refused with the revision named`() {
        val info = describe(DiscFixtures.iso(revision = 2))
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("revision 2"))
    }

    @Test
    fun `a trimmed image is refused with both sizes`() {
        val trimmed = DiscFixtures.iso(size = 0x7000)
        val info = describe(trimmed)
        assertEquals(DiscFormat.ISO, info.format)
        assertEquals("GC6E01", info.gameId)
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("incomplete"))
        assertEquals(0x7000L, info.sizeBytes)
        assertTrue(info.neededBytes!! > info.sizeBytes)
    }

    @Test
    fun `an image whose file table is unreadable says so`() {
        val broken = DiscFixtures.iso()
        // Point the file table past the end of the file.
        DiscFixtures.putU32be(broken, 0x424, 0x7_0000)
        val info = describe(broken)
        assertNull(info.neededBytes)
        assertFalse(info.supported)
        assertTrue(info.note!!.contains("file table"))
    }
}
