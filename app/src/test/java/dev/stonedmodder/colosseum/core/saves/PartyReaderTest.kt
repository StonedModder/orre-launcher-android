package dev.stonedmodder.colosseum.core.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading the party out of a save.
 *
 * The bytes come from [SaveFixtures], which writes real slots and scrambles them the way the game
 * does, so the parser is tested against the format rather than against a buffer the parser itself
 * could have produced.
 */
class PartyReaderTest {

    private fun save(vararg slots: SaveFixtures.SlotSpec): ByteArray =
        SaveFixtures.gci(SaveFixtures.body(slots.toList()))

    @Test
    fun `the party is read with its level, HP and status`() {
        val bytes = save(
            SaveFixtures.SlotSpec(
                count = 7,
                trainer = "CHASE",
                party = listOf("ESPEON", "UMBREON"),
                stats = listOf(
                    SaveFixtures.PartyStats(level = 42, hp = 118, maxHp = 130),
                    SaveFixtures.PartyStats(level = 39, hp = 0, maxHp = 141, status = 5)
                )
            )
        )

        val party = PartyReader.read(bytes)
        assertEquals(2, party.size)

        val espeon = party[0]
        assertEquals(0, espeon.slot)
        assertEquals(1, espeon.species)
        assertEquals("ESPEON", espeon.nickname)
        assertEquals(42, espeon.level)
        assertEquals(118, espeon.hp)
        assertEquals(130, espeon.maxHp)
        assertEquals(0, espeon.status)
        assertTrue(espeon.hasHpBar)
        assertFalse(espeon.fainted)
        assertEquals("OK", espeon.statusName)

        val umbreon = party[1]
        assertEquals(1, umbreon.slot)
        assertEquals("UMBREON", umbreon.nickname)
        assertEquals(39, umbreon.level)
        assertEquals(0, umbreon.hp)
        assertEquals(141, umbreon.maxHp)
        assertEquals(5, umbreon.status)
        assertEquals("Paralyzed", umbreon.statusName)
        assertTrue(umbreon.fainted)
        assertEquals(0f, umbreon.hpFraction!!, 0.0001f)
    }

    @Test
    fun `empty party slots are not rows`() {
        val party = PartyReader.read(save(SaveFixtures.SlotSpec(3, "CHASE", listOf("RUI"))))
        assertEquals(1, party.size)
        assertEquals("RUI", party.first().nickname)
    }

    @Test
    fun `the newest copy of the save is the one read`() {
        val bytes = save(
            SaveFixtures.SlotSpec(3, "OLD", listOf("RAIKOU")),
            SaveFixtures.SlotSpec(9, "NEW", listOf("SUICUNE", "ENTEI")),
            SaveFixtures.SlotSpec(5, "MIDDLE", listOf("SUDOWOODO"))
        )
        val party = PartyReader.read(bytes)
        assertEquals(listOf("SUICUNE", "ENTEI"), party.map { it.nickname })
    }

    @Test
    fun `a torn newest copy falls back to the next one the game would load`() {
        val bytes = save(
            SaveFixtures.SlotSpec(9, "TORN", listOf("WRONG"), validHash = false),
            SaveFixtures.SlotSpec(4, "GOOD", listOf("RIGHT"))
        )
        assertEquals(listOf("RIGHT"), PartyReader.read(bytes).map { it.nickname })
    }

    @Test
    fun `bytes that are not a save have no party`() {
        assertTrue(PartyReader.read(ByteArray(64)).isEmpty())
        assertTrue(PartyReader.read(ByteArray(GciSave.SIZE)).isEmpty())
    }

    @Test
    fun `a slot with no stats has no HP bar rather than an empty one`() {
        val bytes = save(
            SaveFixtures.SlotSpec(
                count = 2,
                trainer = "CHASE",
                party = listOf("ESPEON"),
                stats = listOf(SaveFixtures.PartyStats(level = 5, hp = 0, maxHp = 0))
            )
        )
        val espeon = PartyReader.read(bytes).single()
        assertFalse(espeon.hasHpBar)
        assertNull(espeon.hpFraction)
        assertFalse(espeon.fainted)
    }

    @Test
    fun `a nickname the save does not hold is null, not blank`() {
        val bytes = save(SaveFixtures.SlotSpec(2, "CHASE", listOf("")))
        val only = PartyReader.read(bytes).single()
        assertNull(only.nickname)
    }

    @Test
    fun `the parser reads the offsets the save file documents`() {
        // The fixture writes its numbers at the documented offsets; reading the same plain slot back
        // proves the parser and the layout agree, without asking the parser what it wrote.
        val spec = SaveFixtures.SlotSpec(
            count = 4,
            trainer = "CHASE",
            party = listOf("ESPEON"),
            stats = listOf(SaveFixtures.PartyStats(level = 77, hp = 200, maxHp = 210, status = 6))
        )
        val plain = SaveFixtures.plainSlot(spec)
        val at = PartyReader.PARTY

        assertEquals(77, plain[at + PartyReader.LEVEL].toInt() and 0xFF)
        assertEquals(200, be16(plain, at + PartyReader.HP))
        assertEquals(210, be16(plain, at + PartyReader.MAX_HP))
        assertEquals(6, plain[at + PartyReader.STATUS].toInt() and 0xFF)

        val espeon = PartyReader.readSlot(plain).single()
        assertEquals("ESPEON", espeon.nickname)
        assertEquals(77, espeon.level)
        assertEquals(200, espeon.hp)
        assertEquals(210, espeon.maxHp)
        assertEquals(6, espeon.status)
        assertEquals("Burned", espeon.statusName)
    }

    private fun be16(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
}
