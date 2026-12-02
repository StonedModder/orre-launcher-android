package dev.stonedmodder.colosseum.core.disc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two supported games, as one table.
 *
 * These are the values the rest of the app reads instead of comparing against a literal, so they are
 * asserted directly: a typo in a disc id or a card path would otherwise only show up on a device.
 */
class KnownDiscTest {

    @Test
    fun `both games are known by their disc id`() {
        assertEquals(setOf("GC6E01", "GXXE01"), KnownDisc.ids)
        assertSame(KnownDisc.COLOSSEUM, KnownDisc.of("GC6E01"))
        assertSame(KnownDisc.XD, KnownDisc.of("GXXE01"))
    }

    @Test
    fun `each game has its own card and texture folder`() {
        assertEquals("colo-port/card-a", KnownDisc.COLOSSEUM.savePath)
        assertEquals("colo-port/xd/card-a", KnownDisc.XD.savePath)
        assertFalse(
            "the two games must never share a memory card",
            KnownDisc.COLOSSEUM.savePath == KnownDisc.XD.savePath
        )
        assertEquals("colo-upscale-4x", KnownDisc.COLOSSEUM.textureFolder)
        assertEquals("xd-upscale-4x", KnownDisc.XD.textureFolder)
    }

    @Test
    fun `a card path is resolved under the app's files directory`() {
        val files = File("/data/user/0/dev.stonedmodder.colosseum/files")
        assertEquals(
            File(files, "colo-port/xd/card-a"),
            KnownDisc.XD.saveDirectory(files)
        )
    }

    @Test
    fun `an unsupported id is not a known disc`() {
        assertNull(KnownDisc.of("GLME01"))
        assertNull(KnownDisc.of(null))
    }

    @Test
    fun `the refusal names both games and their ids`() {
        val choices = KnownDisc.choices()
        assertTrue(choices, choices.contains("Pokémon Colosseum (GC6E01)"))
        assertTrue(choices, choices.contains("Pokémon XD: Gale of Darkness (GXXE01)"))
    }
}
