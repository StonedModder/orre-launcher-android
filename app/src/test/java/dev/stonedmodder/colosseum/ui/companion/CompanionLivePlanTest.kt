package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.art.SpriteArt
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.core.companion.CompanionState
import dev.stonedmodder.colosseum.core.companion.PartyMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live face's decisions, without a screen.
 *
 * A second screen that draws a greyed-out guess for an empty slot, or a bar with an invented
 * denominator, is the failure this file exists to prevent. Everything the panel paints is decided
 * here and asserted with plain values.
 */
class CompanionLivePlanTest {

    private fun member(
        species: Int = 196,
        nickname: String? = null,
        level: Int = 5,
        hp: Int = 19,
        maxHp: Int = 21,
        status: Int = 0
    ) = PartyMember(species, nickname, level, hp, maxHp, status)

    private fun live(vararg party: PartyMember, money: Long? = 3000, map: String? = "The Under") =
        CompanionLive.Live(CompanionState(party.toList(), money, map), updatedAt = 1_000)

    private fun sprite(species: Int, name: String? = null) =
        SpriteArt(path = "/art/$species.png", name = name, national = species)

    @Test
    fun `a live party fills six slots and leaves the rest empty`() {
        val plan = planCompanionLive(live(member(), member(species = 197)), sprites = emptyList())

        assertEquals(6, plan.rows.size)
        assertTrue(plan.hasRows)
        assertFalse(plan.rows[0].empty)
        assertFalse(plan.rows[1].empty)
        assertTrue(plan.rows[2].empty)
        assertTrue(plan.rows[5].empty)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), plan.rows.map { it.slot })
    }

    @Test
    fun `empty slots carry no name, level or HP`() {
        val row = planCompanionLive(live(member()), sprites = emptyList()).rows[1]

        assertTrue(row.empty)
        assertNull(row.name)
        assertNull(row.level)
        assertNull(row.hp)
        assertNull(row.hpFraction)
        assertNull(row.status)
        assertEquals("Slot 2, empty", row.contentDescription)
    }

    @Test
    fun `a member uses the disc's sprite and the disc's name`() {
        val plan = planCompanionLive(
            live(member(species = 196)),
            sprites = listOf(sprite(196, "Umbreon"), sprite(197, "Espeon"))
        )
        val row = plan.rows.single { !it.empty }

        assertEquals("/art/196.png", row.spritePath)
        assertEquals("Umbreon", row.name)
    }

    @Test
    fun `a nickname wins over the disc's species name`() {
        val row = planCompanionLive(
            live(member(nickname = "Shade")),
            sprites = listOf(sprite(196, "Umbreon"))
        ).rows.first()

        assertEquals("Shade", row.name)
    }

    @Test
    fun `an unnamed species without a sprite is labelled by its dex number`() {
        val row = planCompanionLive(live(member(species = 196)), sprites = emptyList()).rows.first()

        assertNull(row.spritePath)
        assertEquals("Species 196", row.name)
    }

    @Test
    fun `a sprite with no file is not offered as a picture`() {
        val row = planCompanionLive(
            live(member(species = 196)),
            sprites = listOf(SpriteArt("", "Umbreon", 196))
        ).rows.first()

        assertNull(row.spritePath)
        assertEquals("Umbreon", row.name)
    }

    @Test
    fun `the level is drawn only when the port sent one`() {
        assertEquals("Lv 5", planCompanionLive(live(member(level = 5))).rows.first().level)
        assertNull(planCompanionLive(live(member(level = 0))).rows.first().level)
    }

    @Test
    fun `HP is a real ratio and the numbers are the port's`() {
        val row = planCompanionLive(live(member(hp = 19, maxHp = 21))).rows.first()

        assertEquals("19 / 21", row.hp)
        assertEquals(19f / 21f, row.hpFraction!!, 0.0001f)
        assertFalse(row.fainted)
    }

    @Test
    fun `a fainted member is zero and labelled as such`() {
        val row = planCompanionLive(live(member(hp = 0, maxHp = 21))).rows.first()

        assertEquals("0 / 21", row.hp)
        assertEquals(0f, row.hpFraction)
        assertTrue(row.fainted)
    }

    @Test
    fun `HP without a maximum is words, not an invented bar`() {
        val row = planCompanionLive(live(member(hp = 19, maxHp = 0))).rows.first()

        assertNull(row.hpFraction)
        assertEquals("19 HP", row.hp)
    }

    @Test
    fun `no HP at all stays blank`() {
        val row = planCompanionLive(live(member(hp = 0, maxHp = 0))).rows.first()

        assertNull(row.hp)
        assertNull(row.hpFraction)
    }

    @Test
    fun `status is a chip only when the member is not healthy`() {
        assertNull(planCompanionLive(live(member(status = 0))).rows.first().status)
        assertEquals("SLP", planCompanionLive(live(member(status = 1))).rows.first().status)
        assertEquals("PSN", planCompanionLive(live(member(status = 2))).rows.first().status)
        assertEquals("BRN", planCompanionLive(live(member(status = 4))).rows.first().status)
        assertEquals("FRZ", planCompanionLive(live(member(status = 8))).rows.first().status)
        assertEquals("PAR", planCompanionLive(live(member(status = 16))).rows.first().status)
        assertEquals("STATUS", planCompanionLive(live(member(status = 6))).rows.first().status)
    }

    @Test
    fun `money and map reach the header with the port's own values`() {
        val plan = planCompanionLive(live(member(), money = 3000, map = "The Under"))

        assertEquals("3,000", plan.money)
        assertEquals("The Under", plan.map)
        assertEquals("Money 3,000 · Map: The Under", plan.headerLine)
    }

    @Test
    fun `zero money is a real value, not an absence`() {
        assertEquals("Money 0", planCompanionLive(live(member(), money = 0, map = null)).headerLine)
        assertNull(planCompanionLive(live(member(), money = null, map = null)).headerLine)
    }

    @Test
    fun `an empty party is six empty slots, not six guesses`() {
        val plan = planCompanionLive(CompanionLive.Live(CompanionState()))

        assertEquals(6, plan.rows.size)
        assertTrue(plan.rows.all { it.empty })
        assertFalse(plan.hasRows)
        assertTrue(plan.detail.contains("empty"))
    }

    @Test
    fun `the capacity is clamped to the party screen`() {
        val members = (0 until 6).map { member(species = it + 1) }

        assertEquals(1, planCompanionLive(live(*members.toTypedArray()), capacity = 0).rows.size)
        assertEquals(3, planCompanionLive(live(*members.toTypedArray()), capacity = 3).rows.size)
        assertEquals(6, planCompanionLive(live(*members.toTypedArray()), capacity = 99).rows.size)
    }

    @Test
    fun `every no-data state says why, and has no rows`() {
        val states = listOf(
            CompanionLive.Idle,
            CompanionLive.Absent,
            CompanionLive.Unreadable,
            CompanionLive.Stale
        )

        states.forEach { state ->
            val plan = planCompanionLive(state)
            assertTrue("$state has a headline", plan.headline.isNotBlank())
            assertTrue("$state has an explanation", plan.detail.isNotBlank())
            assertTrue("$state draws no party", plan.rows.isEmpty())
            assertNull("$state invents no money", plan.money)
            assertNull("$state invents no map", plan.map)
            assertNull("$state invents no header", plan.headerLine)
        }
    }

    @Test
    fun `the no-data messages are distinct`() {
        val headlines = listOf(
            CompanionLive.Idle,
            CompanionLive.Absent,
            CompanionLive.Unreadable,
            CompanionLive.Stale
        ).map { planCompanionLive(it).headline }

        assertEquals(headlines.size, headlines.toSet().size)
    }

    @Test
    fun `the header line is null unless the last poll was live`() {
        assertNull(companionHeaderLine(CompanionLive.Idle))
        assertNull(companionHeaderLine(CompanionLive.Absent))
        assertNull(companionHeaderLine(CompanionLive.Unreadable))
        assertNull(companionHeaderLine(CompanionLive.Stale))
        assertEquals(
            "Money 3,000",
            companionHeaderLine(CompanionLive.Live(CompanionState(money = 3_000)))
        )
    }

    // Tabs --------------------------------------------------------------------

    @Test
    fun `the live tabs exist only while the game runs`() {
        assertEquals(
            listOf(
                CompanionTab.PARTY,
                CompanionTab.MAP,
                CompanionTab.ITEMS,
                CompanionTab.SESSION,
                CompanionTab.CONTROLS,
                CompanionTab.ART,
                CompanionTab.STATUS,
                CompanionTab.SAVES,
                CompanionTab.LOG
            ),
            visibleCompanionTabs(gameRunning = true)
        )
        assertEquals(
            listOf(
                CompanionTab.ART,
                CompanionTab.STATUS,
                CompanionTab.SAVES,
                CompanionTab.LOG
            ),
            visibleCompanionTabs(gameRunning = false)
        )
    }

    @Test
    fun `a running game opens on the map, whatever art exists`() {
        val art = GameArt(sprites = listOf(sprite(196, "Umbreon")))

        assertEquals(CompanionTab.MAP, initialCompanionTab(art, gameRunning = true))
        assertEquals(CompanionTab.MAP, initialCompanionTab(null, gameRunning = true))
        assertEquals(CompanionTab.ART, initialCompanionTab(art, gameRunning = false))
        assertEquals(CompanionTab.STATUS, initialCompanionTab(null, gameRunning = false))
    }
}
