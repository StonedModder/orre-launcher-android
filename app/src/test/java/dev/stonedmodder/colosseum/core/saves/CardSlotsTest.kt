package dev.stonedmodder.colosseum.core.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Save slots: which card is on the live file, switching, keeping and duplicating cards. */
class CardSlotsTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var live: File
    private lateinit var slotsDir: File
    private var now = 1_792_900_800_000

    @Before
    fun setUp() {
        live = File(temporary.root, "files/${CardBackups.CARD_NAME}")
        live.parentFile!!.mkdirs()
        slotsDir = File(temporary.root, "files/cards")
    }

    private fun slots() = CardSlots(live, slotsDir) { now }

    /** A card image whose bytes differ per [generation]. */
    private fun cardBytes(generation: Int): ByteArray =
        ByteArray(0x2000) { index -> (index + generation * 47).toByte() }

    private fun putSlot(id: String, generation: Int): File {
        slotsDir.mkdirs()
        return File(slotsDir, id).apply { writeBytes(cardBytes(generation)) }
    }

    @Test
    fun `the slot the live card holds is the active one`() {
        putSlot("first.mcr", 1)
        putSlot("second.mcr", 2)
        live.writeBytes(cardBytes(2))

        val listed = slots().list()
        assertEquals(2, listed.size)
        assertEquals("second.mcr", listed.first().id)
        assertTrue(listed.first().active)
        assertFalse(listed.first { it.id == "first.mcr" }.active)
        assertEquals("second", listed.first().name)
    }

    @Test
    fun `a card with progress no slot has has no active slot`() {
        putSlot("first.mcr", 1)
        live.writeBytes(cardBytes(9))
        assertNull(slots().active())
        assertTrue(slots().list().none { it.active })
    }

    @Test
    fun `select puts a slot on the live card`() {
        putSlot("first.mcr", 1)
        putSlot("second.mcr", 2)
        live.writeBytes(cardBytes(2))

        val selected = slots().select("first.mcr")
        assertEquals("first.mcr", selected.id)
        assertTrue(selected.active)
        assertTrue(live.readBytes().contentEquals(cardBytes(1)))
        assertEquals("first.mcr", slots().active()?.id)
    }

    @Test
    fun `select keeps progress that only the live card had`() {
        putSlot("first.mcr", 1)
        live.writeBytes(cardBytes(7)) // a session the player never saved into a slot

        slots().select("first.mcr")

        assertTrue(live.readBytes().contentEquals(cardBytes(1)))
        val preserved = slots().list().firstOrNull { it.name.startsWith("unsaved-") }
        assertNotNull(preserved)
        requireNotNull(preserved)
        assertTrue(File(slotsDir, preserved.id).readBytes().contentEquals(cardBytes(7)))
    }

    @Test
    fun `select can drop the live card when asked`() {
        putSlot("first.mcr", 1)
        live.writeBytes(cardBytes(7))
        slots().select("first.mcr", preserveCurrent = false)
        assertTrue(slots().list().none { it.name.startsWith("unsaved-") })
    }

    @Test
    fun `selecting the slot already on the card writes nothing`() {
        val slot = putSlot("first.mcr", 1)
        live.writeBytes(cardBytes(1))
        val before = slot.lastModified()
        now += 10_000
        slots().select("first.mcr")
        assertEquals(before, slot.lastModified())
        assertTrue(slots().list().none { it.name.startsWith("unsaved-") })
    }

    @Test
    fun `saving the current card makes it a slot`() {
        live.writeBytes(cardBytes(3))
        val saved = slots().saveCurrent("after-ardos")
        assertEquals("after-ardos.mcr", saved.id)
        assertTrue(saved.active)
        assertTrue(File(slotsDir, saved.id).readBytes().contentEquals(cardBytes(3)))
    }

    @Test
    fun `saving a card that is already a slot returns that slot`() {
        putSlot("first.mcr", 1)
        live.writeBytes(cardBytes(1))
        val saved = slots().saveCurrent()
        assertEquals("first.mcr", saved.id)
        assertEquals(1, slots().list().size)
    }

    @Test
    fun `saving with no card says so`() {
        assertThrows(GciException::class.java) { slots().saveCurrent() }
    }

    @Test
    fun `duplicate copies a slot under a new name`() {
        putSlot("first.mcr", 1)
        val copy = slots().duplicate("first.mcr", "backup-of-first")
        assertEquals("backup-of-first.mcr", copy.id)
        assertTrue(File(slotsDir, copy.id).readBytes().contentEquals(cardBytes(1)))
        assertFalse(copy.active) // the live card is not that card
    }

    @Test
    fun `duplicate without a name uses the slot's own name`() {
        putSlot("first.mcr", 1)
        val copy = slots().duplicate("first.mcr")
        assertEquals("first-copy.mcr", copy.id)
        // A second duplicate does not overwrite the first.
        assertEquals("first-copy-2.mcr", slots().duplicate("first.mcr").id)
    }

    @Test
    fun `a name with a path in it stays inside the slot folder`() {
        live.writeBytes(cardBytes(1))
        val saved = slots().saveCurrent("../../escape")
        assertFalse(saved.id.contains('/'))
        assertTrue(File(slotsDir, saved.id).isFile)
        assertFalse(File(temporary.root, "escape.mcr").exists())
    }

    @Test
    fun `delete removes one slot and says when there was nothing`() {
        putSlot("first.mcr", 1)
        assertTrue(slots().delete("first.mcr"))
        assertFalse(File(slotsDir, "first.mcr").exists())
        assertFalse(slots().delete("first.mcr"))
    }

    @Test
    fun `a slot name that would escape the folder is refused`() {
        assertThrows(IOException::class.java) { slots().slot("../card.mcr") }
        assertThrows(IOException::class.java) { slots().delete("..") }
    }

    @Test
    fun `a missing slot is reported, not invented`() {
        assertNull(slots().slot("nope.mcr"))
        assertThrows(GciException::class.java) { slots().select("nope.mcr") }
    }
}
