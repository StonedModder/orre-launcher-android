package dev.stonedmodder.colosseum.art

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * The extraction run, with both platform seams faked: everything between "here are the bytes" and
 * "here is the cached art" is exercised, including the two failure paths a real disc takes.
 */
class DiscArtRepositoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val disc = "content://disc/colosseum"

    /** A banner-shaped image: two thirds red, one third blue, at the fixture's pixel count. */
    private val twoColours = IntArray(3072) { index ->
        if (index < 2000) ArtColours.argb(200, 40, 60) else ArtColours.argb(20, 60, 200)
    }

    private fun repository(
        source: ArtSource,
        pixels: ArtPixels = ArtPixels { twoColours },
        clock: () -> Long = { 99L }
    ): DiscArtRepository {
        val cache = GameArtRepository(temp.root, { disc })
        return DiscArtRepository(source, pixels, cache, io = Dispatchers.Unconfined, clock = clock)
    }

    @Test
    fun `refresh extracts the banner, samples the palette and saves the sprites`() = runTest {
        val source = FakeSource(sprites = List(12) { sprite(it) })
        val art = repository(source).refresh(disc)!!

        assertEquals(1, source.spriteCalls)
        assertEquals(GameArt.MAX_SPRITES, art.sprites.size)
        assertEquals(99L, art.extractedAt)
        assertNotNull(art.bannerPath)
        assertTrue("the banner PNG should exist", File(art.bannerPath!!).isFile)
        assertTrue("every sprite should exist", art.sprites.all { File(it.path).isFile })
        assertEquals(8, art.sprites.map { File(it.path).name }.toSet().size)

        val palette = art.palette!!
        assertEquals(ArtColours.argb(200, 40, 60), palette.primary)
        assertEquals(ArtColours.argb(20, 60, 200), palette.secondary)
    }

    @Test
    fun `each sprite keeps the name and dex number the page sent`() = runTest {
        val art = repository(
            FakeSource(
                sprites = listOf(
                    SpriteImage(byteArrayOf(0x89.toByte(), 0x50), name = "  Umbreon  ", national = 197),
                    SpriteImage(byteArrayOf(0x89.toByte(), 0x51), name = null, national = 0)
                )
            )
        ).refresh(disc)!!

        assertEquals(listOf("Umbreon", null), art.sprites.map { it.name })
        assertEquals(listOf(197, 0), art.sprites.map { it.national })
    }

    @Test
    fun `a page with no names still yields drawable sprites`() = runTest {
        val art = repository(FakeSource(sprites = List(3) { SpriteImage(byteArrayOf(0x89.toByte(), it.toByte())) }))
            .refresh(disc)!!

        assertEquals(3, art.sprites.size)
        assertTrue(art.sprites.all { it.name == null && it.path.isNotBlank() })
    }

    @Test
    fun `a second refresh for the same disc uses the cache`() = runTest {
        val source = FakeSource()
        val repository = repository(source)
        val first = repository.refresh(disc)!!
        val second = repository.refresh(disc)!!

        assertEquals(1, source.bannerCalls)
        assertEquals(1, source.spriteCalls)
        assertEquals(first, second)
    }

    @Test
    fun `force reads the disc again`() = runTest {
        val source = FakeSource()
        val repository = repository(source)
        repository.refresh(disc)
        repository.refresh(disc, force = true)

        assertEquals(2, source.bannerCalls)
        assertEquals(2, source.spriteCalls)
    }

    @Test
    fun `a sprite failure keeps the banner and its palette`() = runTest {
        val art = repository(FakeSource(spritesFail = true)).refresh(disc)!!

        assertNotNull(art.bannerPath)
        assertNotNull(art.palette)
        assertTrue(art.sprites.isEmpty())
    }

    @Test
    fun `a banner failure keeps the sprites`() = runTest {
        val art = repository(FakeSource(bannerFails = true)).refresh(disc)!!

        assertNull(art.bannerPath)
        assertNull(art.palette)
        assertEquals(3, art.sprites.size)
    }

    @Test
    fun `a disc with nothing readable yields no art and no cache entry`() = runTest {
        val repository = repository(FakeSource(bannerFails = true, spritesFail = true))
        assertNull(repository.refresh(disc))
        assertNull(repository.load())
    }

    @Test
    fun `no disc reads nothing`() = runTest {
        val source = FakeSource()
        val repository = repository(source)

        assertNull(repository.refresh(null))
        assertNull(repository.refresh(""))
        assertEquals(0, source.bannerCalls)
        assertEquals(0, source.spriteCalls)
        assertNull(repository.load())
    }

    @Test
    fun `progress is reported once per stage, in order`() = runTest {
        val lines = ArrayList<String>()
        repository(FakeSource()).refresh(disc) { lines.add(it) }

        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("banner"))
        assertTrue(lines[1].contains("colour"))
        assertTrue(lines[2].contains("sprites") || lines[2].contains("Pokémon"))
    }

    @Test
    fun `an unreadable palette leaves the banner and the sprites`() = runTest {
        val art = repository(FakeSource(), pixels = ArtPixels { null }).refresh(disc)!!

        assertNotNull(art.bannerPath)
        assertNull(art.palette)
        assertEquals(3, art.sprites.size)
    }
}

/** A source that answers from memory, so the repository's own behaviour is what is under test. */
private class FakeSource(
    private val banner: ByteArray? = PNG,
    private val sprites: List<SpriteImage> = List(3) {
        SpriteImage(byteArrayOf(0x89.toByte(), it.toByte(), 0x50), name = "Species $it", national = it + 1)
    },
    private val bannerFails: Boolean = false,
    private val spritesFail: Boolean = false
) : ArtSource {

    var bannerCalls = 0
        private set

    var spriteCalls = 0
        private set

    override suspend fun bannerPng(discUri: String): ByteArray? {
        bannerCalls++
        if (bannerFails) throw IOException("this disc has no banner")
        return banner
    }

    override suspend fun sprites(discUri: String, limit: Int): List<SpriteImage> {
        spriteCalls++
        if (spritesFail) throw IllegalStateException("this disc's sprites cannot be decoded")
        // Deliberately ignores `limit`: the cap under test is the repository's, not the source's.
        return sprites
    }

    private companion object {
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    }
}

/** A sprite with a distinct payload; [index] only has to be stable, not meaningful. */
private fun sprite(index: Int): SpriteImage =
    SpriteImage(
        png = byteArrayOf(0x89.toByte(), index.toByte()),
        name = "Species $index",
        national = index + 1
    )
