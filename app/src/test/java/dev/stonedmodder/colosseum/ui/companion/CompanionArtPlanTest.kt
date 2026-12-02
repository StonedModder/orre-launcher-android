package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.art.SpriteArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The art face's decisions, without a screen.
 *
 * These are the rules the panel depends on: a second screen that opens on an empty frame, or that
 * labels a sprite with a name the disc never gave it, is the failure this file exists to prevent.
 */
class CompanionArtPlanTest {

    private val disc = "Pokémon Colosseum"

    private fun sprite(index: Int, name: String? = "Species $index", national: Int = index * 10) =
        SpriteArt(path = "/art/sprite-$index.png", name = name, national = national)

    private fun art(vararg sprites: SpriteArt) = GameArt(sprites = sprites.toList())

    @Test
    fun `no art plans a face that explains where art comes from`() {
        val plan = planCompanionArt(null, null)

        assertEquals(CompanionArtState.NONE, plan.state)
        assertFalse(plan.hasTiles)
        assertTrue("the face still has a headline", plan.headline.isNotBlank())
        assertTrue("the empty face says what to do", plan.detail.contains("Choose"))
        assertTrue(plan.detail.contains("nothing is shipped", ignoreCase = true))
    }

    @Test
    fun `a disc title names the art's source`() {
        val plan = planCompanionArt(art(sprite(1), sprite(2)), disc)

        assertEquals(CompanionArtState.SPRITES, plan.state)
        assertTrue(plan.detail.contains("Pokémon Colosseum"))
    }

    @Test
    fun `a missing title falls back to your disc, not to a blank`() {
        val plan = planCompanionArt(art(sprite(1)), "  ")

        assertTrue(plan.detail.contains("your disc"))
    }

    @Test
    fun `a banner without sprites is its own state with an honest explanation`() {
        val plan = planCompanionArt(GameArt(bannerPath = "/art/banner.png"), disc)

        assertEquals(CompanionArtState.BANNER_ONLY, plan.state)
        assertFalse(plan.hasTiles)
        assertTrue(plan.detail.contains("title art", ignoreCase = true))
        assertTrue("it says how to retry", plan.footnote?.contains("again") == true)
    }

    @Test
    fun `four of eight sprites are taken from across the list, endpoints included`() {
        val art = art(*(0 until 8).map { sprite(it) }.toTypedArray())
        val plan = planCompanionArt(art, disc)

        assertEquals(4, plan.tiles.size)
        assertEquals(0, plan.tiles[0].path.substringAfterLast('-').substringBefore(".png").toInt())
        assertEquals(7, plan.tiles[3].path.substringAfterLast('-').substringBefore(".png").toInt())
        assertTrue("it is a sample, and says so", plan.footnote != null)
    }

    @Test
    fun `fewer sprites than the panel holds are all shown, without a sampling footnote`() {
        val plan = planCompanionArt(art(sprite(1), sprite(2)), disc)

        assertEquals(2, plan.tiles.size)
        assertNull(plan.footnote)
        assertEquals("2 species sprites read from Pokémon Colosseum.", plan.detail)
    }

    @Test
    fun `a single sprite reads as one, not as a fraction`() {
        val plan = planCompanionArt(art(sprite(1)), disc)

        assertEquals("The one species sprite read from Pokémon Colosseum.", plan.detail)
    }

    @Test
    fun `a named sprite shows the disc's name and dex number`() {
        val plan = planCompanionArt(art(sprite(3, name = "Umbreon", national = 197)), disc)
        val tile = plan.tiles.single()

        assertEquals("Umbreon", tile.name)
        assertEquals("#197", tile.dexNumber)
        assertEquals("Umbreon, number 197", tile.contentDescription)
        assertEquals("/art/sprite-3.png", tile.path)
    }

    @Test
    fun `an unnamed sprite is labelled by its dex number, never by a made-up species`() {
        val tile = planCompanionArt(art(sprite(2, name = null, national = 196)), disc).tiles.single()

        assertEquals("Species 196", tile.name)
        assertEquals("#196", tile.dexNumber)
    }

    @Test
    fun `an unnamed sprite with no number is labelled by position`() {
        val tiles = planCompanionArt(
            art(sprite(0, name = " ", national = 0), sprite(1, name = null, national = 0)),
            disc
        ).tiles

        assertEquals(listOf("Sprite 1", "Sprite 2"), tiles.map { it.name })
        assertEquals(listOf(null, null), tiles.map { it.dexNumber })
    }

    @Test
    fun `a name from the page is trimmed`() {
        val tile = planCompanionArt(art(sprite(1, name = "  Espeon  ", national = 196)), disc).tiles.single()
        assertEquals("Espeon", tile.name)
    }

    @Test
    fun `sprites with no file are not tiles`() {
        val plan = planCompanionArt(
            GameArt(sprites = listOf(SpriteArt("", "Umbreon", 197), SpriteArt(" ", "Espeon", 196))),
            disc
        )

        assertFalse(plan.hasTiles)
        assertEquals(CompanionArtState.NONE, plan.state)
    }

    @Test
    fun `the limit is clamped to what the panel can hold`() {
        val art = art(*(0 until 8).map { sprite(it) }.toTypedArray())

        assertEquals(MAX_ART_TILES, planCompanionArt(art, disc, limit = 99).tiles.size)
        assertEquals(1, planCompanionArt(art, disc, limit = 0).tiles.size)
        assertEquals(2, planCompanionArt(art, disc, limit = 2).tiles.size)
    }

    @Test
    fun `a panel with art opens on the art face, one without opens on status`() {
        assertEquals(CompanionTab.ART, initialCompanionTab(art(sprite(1))))
        assertEquals(CompanionTab.ART, initialCompanionTab(GameArt(bannerPath = "/art/banner.png")))
        assertEquals(CompanionTab.STATUS, initialCompanionTab(null))
        assertEquals(CompanionTab.STATUS, initialCompanionTab(GameArt()))
    }
}
