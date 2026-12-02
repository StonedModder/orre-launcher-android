package dev.stonedmodder.colosseum.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The cache: keyed by disc, honest about files that have gone, and cheap to forget. */
class GameArtRepositoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun repository(disc: String?): GameArtRepository =
        GameArtRepository(temp.root, { disc })

    private fun png(name: String): File =
        temp.newFile(name).apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50)) }

    private fun sprite(file: File, name: String? = "Umbreon", national: Int = 197) =
        SpriteArt(path = file.absolutePath, name = name, national = national)

    private fun art(
        sprites: List<SpriteArt> = emptyList(),
        banner: File? = null,
        palette: ArtPalette? = ArtPalette(1, 2, 3, 4)
    ) = GameArt(banner?.absolutePath, palette, sprites, extractedAt = 42L)

    @Test
    fun `art stored for the current disc loads back`() {
        val banner = png("banner.png")
        val sprite = png("sprite-0.png")
        val stored = art(sprites = listOf(sprite(sprite)), banner = banner)
        repository("content://disc/a").store("content://disc/a", stored)

        assertEquals(stored, repository("content://disc/a").load())
    }

    @Test
    fun `a sprite keeps the name and number the disc gave it`() {
        val file = png("sprite-0.png")
        repository("content://disc/a").store(
            "content://disc/a",
            art(sprites = listOf(sprite(file, name = "Umbreon", national = 197)))
        )

        val loaded = repository("content://disc/a").load()!!.sprites.single()
        assertEquals("Umbreon", loaded.name)
        assertEquals(197, loaded.national)
        assertEquals(file.absolutePath, loaded.path)
    }

    @Test
    fun `another disc's cache is not returned`() {
        repository("content://disc/a").store("content://disc/a", art(banner = png("banner.png")))
        assertNull(repository("content://disc/b").load())
        assertNull(repository(null).load())
    }

    @Test
    fun `invalidate forgets the metadata and the images`() {
        val banner = png("banner.png")
        val file = png("sprite-0.png")
        val cache = repository("content://disc/a")
        cache.store("content://disc/a", art(sprites = listOf(sprite(file)), banner = banner))
        cache.invalidate()

        assertNull(cache.load())
        assertTrue("the banner should be deleted", !banner.exists())
        assertTrue("the sprite should be deleted", !file.exists())
    }

    @Test
    fun `sprites whose files have gone are dropped, not handed out`() {
        val kept = png("sprite-0.png")
        val gone = File(temp.root, "sprite-1.png")
        repository("content://disc/a").store(
            "content://disc/a",
            art(sprites = listOf(sprite(kept), sprite(gone, name = "Espeon", national = 196)))
        )

        val loaded = repository("content://disc/a").load()!!.sprites
        assertEquals(listOf(kept.absolutePath), loaded.map { it.path })
    }

    @Test
    fun `a missing banner becomes null without losing the rest`() {
        val file = png("sprite-0.png")
        repository("content://disc/a").store(
            "content://disc/a",
            art(sprites = listOf(sprite(file)), banner = File(temp.root, "banner.png"))
        )

        val loaded = repository("content://disc/a").load()!!
        assertNull(loaded.bannerPath)
        assertEquals(1, loaded.sprites.size)
    }

    @Test
    fun `the cached gallery is capped at eight sprites`() {
        val sprites = List(12) { sprite(png("sprite-$it.png"), name = "Species $it", national = it) }
        repository("content://disc/a").store("content://disc/a", art(sprites = sprites))

        val loaded = repository("content://disc/a").load()!!
        assertEquals(GameArt.MAX_SPRITES, loaded.sprites.size)
        assertEquals((0 until GameArt.MAX_SPRITES).toList(), loaded.sprites.map { it.national })
    }

    @Test
    fun `a corrupt cache is discarded rather than thrown`() {
        val cache = repository("content://disc/a")
        temp.newFile("art.json").writeText("{not json")
        assertNull(cache.load())
        assertTrue("a corrupt cache should be removed", !File(temp.root, "art.json").exists())
    }

    @Test
    fun `a cache from the old layout is discarded instead of misread`() {
        // Version 1 stored sprites as bare path strings; reading those into records would fail
        // every field, and pretending they were empty art would hide the disc's art until the
        // cache was cleared by hand.
        val cache = repository("content://disc/a")
        temp.newFile("art.json").writeText(
            """{"version":1,"discUri":"content://disc/a","art":{"bannerPath":null,"palette":null,""" +
                """"sprites":["/tmp/sprite-0.png"],"extractedAt":1}}"""
        )

        assertNull(cache.load())
        assertTrue("a stale cache should be removed", !File(temp.root, "art.json").exists())
    }

    @Test
    fun `an empty cache file is not art`() {
        repository("content://disc/a").store("content://disc/a", GameArt())
        assertNull(repository("content://disc/a").load())
    }
}
