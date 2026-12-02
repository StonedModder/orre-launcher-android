package dev.stonedmodder.colosseum.core.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Staging a save for another app to read, and the file names that survive the trip. */
class SaveFilesTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var shared: File
    private lateinit var save: File

    @Before
    fun setUp() {
        shared = File(temporary.root, "cache/shared")
        save = File(temporary.root, "files/pokemon_colosseum.gci")
        save.parentFile!!.mkdirs()
        save.writeBytes(SaveFixtures.gci())
    }

    @Test
    fun `a staged save is a byte-for-byte copy`() {
        val staged = SaveFiles.stage(save, shared)
        assertEquals("pokemon_colosseum.gci", staged.name)
        assertTrue(staged.readBytes().contentEquals(save.readBytes()))
    }

    @Test
    fun `staging again replaces the previous share`() {
        SaveFiles.stage(save, shared)
        val other = File(save.parentFile, "other.gci").apply { writeBytes(ByteArray(16)) }
        SaveFiles.stage(other, shared)

        assertEquals(listOf("other.gci"), shared.listFiles()!!.map { it.name })
    }

    @Test
    fun `staging the same bytes twice keeps one copy`() {
        val first = SaveFiles.stage(save, shared)
        val second = SaveFiles.stage(save, shared)
        assertEquals(first.absolutePath, second.absolutePath)
        assertEquals(1, shared.listFiles()!!.size)
    }

    @Test
    fun `a missing file is reported with a sentence`() {
        val error = assertThrows(GciException::class.java) {
            SaveFiles.stage(File(temporary.root, "gone.gci"), shared)
        }
        assertTrue(error.message!!.contains("no longer"))
    }

    @Test
    fun `a name with a path in it cannot leave the share folder`() {
        val staged = SaveFiles.stage(save, shared, "../../escape.gci")
        assertEquals(shared.absolutePath, staged.parentFile!!.absolutePath)
        assertFalse(File(temporary.root, "escape.gci").exists())
    }

    @Test
    fun `a name that cleans away completely falls back`() {
        val staged = SaveFiles.stage(save, shared, "../..")
        assertEquals("save.bin", staged.name)
        assertEquals("card_a.mcr", SaveFiles.stage(save, shared, "card:a.mcr").name)
    }

    @Test
    fun `clearing drops every staged copy`() {
        SaveFiles.stage(save, shared)
        SaveFiles.clearStaged(shared)
        assertTrue(shared.listFiles()!!.isEmpty())
    }
}
