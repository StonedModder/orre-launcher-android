package dev.stonedmodder.colosseum.core.disc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The native core opens exactly one path on Android: `files/disc.iso`
 * (`host/android_main.c` → `colo_android_disc()`). The stager writes the verified copy under
 * `files/discs/<original-name>.iso`. Without a placement step those two never meet, and a fresh
 * install launches a game that exits in ~100 ms because fopen finds nothing.
 *
 * 0.0.4 field reports (Samsung SM-S948U, Retroid Pocket Duo): staged path was
 * `Pokemon Colosseum USA.iso`, core still looked for `disc.iso`, watchdog falsely said verified.
 */
class CoreDiscPlacementTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private fun stagedCopy(name: String = "Pokemon Colosseum USA.iso", bytes: ByteArray = byteArrayOf(1, 2, 3, 4)): File {
        val discs = temporary.newFolder("discs")
        val file = File(discs, name)
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun `placement puts the staged bytes at files slash disc dot iso`() {
        val filesDir = temporary.newFolder("files")
        val staged = stagedCopy(bytes = byteArrayOf(0x47, 0x43, 0x36, 0x45, 0x30, 0x31))

        val placed = CoreDiscPlacement.ensure(staged, filesDir)

        assertEquals(File(filesDir, CoreDiscPlacement.NAME).absolutePath, placed.absolutePath)
        assertTrue(placed.isFile)
        assertEquals(staged.length(), placed.length())
        assertEquals(staged.readBytes().toList(), placed.readBytes().toList())
    }

    @Test
    fun `placement replaces a stale disc dot iso left from a previous session`() {
        val filesDir = temporary.newFolder("files")
        val stale = File(filesDir, CoreDiscPlacement.NAME)
        stale.writeBytes(byteArrayOf(9, 9, 9))
        val staged = stagedCopy(bytes = byteArrayOf(1, 1, 1, 1, 1))

        val placed = CoreDiscPlacement.ensure(staged, filesDir)

        assertEquals(staged.length(), placed.length())
        assertEquals(staged.readBytes().toList(), placed.readBytes().toList())
        assertFalse(placed.readBytes().contentEquals(byteArrayOf(9, 9, 9)))
    }

    @Test
    fun `placement is a no-op when the staged file is already disc dot iso in filesDir`() {
        val filesDir = temporary.newFolder("files")
        val already = File(filesDir, CoreDiscPlacement.NAME)
        already.writeBytes(byteArrayOf(7, 7, 7, 7))

        val placed = CoreDiscPlacement.ensure(already, filesDir)

        assertEquals(already.absolutePath, placed.absolutePath)
        assertEquals(4, placed.length())
    }

    @Test(expected = CoreDiscPlacementException::class)
    fun `placement refuses a missing staged file`() {
        val filesDir = temporary.newFolder("files")
        CoreDiscPlacement.ensure(File(filesDir, "missing.iso"), filesDir)
    }
}
