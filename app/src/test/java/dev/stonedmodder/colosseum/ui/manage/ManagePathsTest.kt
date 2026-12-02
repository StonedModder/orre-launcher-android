package dev.stonedmodder.colosseum.ui.manage

import dev.stonedmodder.colosseum.core.SaveSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The "setup folder" the Manage screen names.
 *
 * The screen may not hold a `Context`, so the path is derived from the paths the snapshot already
 * carries. The rule is two levels up from any file the app owns (`<files>/discs/<name>`,
 * `<files>/textures/<pack>`, `<files>/saves/<name>`), and the caller's own `filesDir` wins when it
 * has one.
 */
class ManagePathsTest {

    private val files = "/data/user/0/dev.stonedmodder.colosseum/files"

    @Test
    fun `the staged disc names the folder two levels up`() {
        val state = ManageFixtures.ready()

        assertEquals(files, ManagePaths.dataFolder(state))
    }

    @Test
    fun `an explicit filesDir wins over anything derived`() {
        val state = ManageFixtures.ready()

        assertEquals("/data/user/0/other/files", ManagePaths.dataFolder(state, "/data/user/0/other/files"))
    }

    @Test
    fun `a blank override is ignored`() {
        assertEquals(files, ManagePaths.dataFolder(ManageFixtures.ready(), "   "))
    }

    @Test
    fun `the texture path is used when there is no disc copy`() {
        val state = ManageFixtures.ready(staged = null)

        assertEquals(files, ManagePaths.dataFolder(state))
    }

    @Test
    fun `a save path is the last resort`() {
        val state = ManageFixtures.ready(staged = null).copy(
            textures = ManageFixtures.textures(installed = false, bytes = 0, path = null),
            saves = listOf(
                SaveSlot(
                    id = "s1",
                    fileName = "01-GC6E-pokemon_colosseum.gci",
                    bytes = 65_536,
                    modifiedAt = 0,
                    path = "$files/saves/01-GC6E-pokemon_colosseum.gci"
                )
            )
        )

        assertEquals(files, ManagePaths.dataFolder(state))
    }

    @Test
    fun `nothing known means no path rather than a guess`() {
        val state = ManageFixtures.ready(staged = null).copy(
            textures = ManageFixtures.textures(installed = false, bytes = 0, path = null),
            saves = emptyList()
        )

        assertNull(ManagePaths.dataFolder(state))
    }
}
