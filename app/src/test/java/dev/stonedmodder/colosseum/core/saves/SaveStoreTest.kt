package dev.stonedmodder.colosseum.core.saves

import dev.stonedmodder.colosseum.core.SaveSource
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** The save library: import, hash, backup, restore, export, delete. */
class SaveStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var savesDir: File
    private lateinit var backupsDir: File
    private lateinit var store: SaveStore
    private var now = 1_792_900_800_000

    @Before
    fun setUp() {
        savesDir = File(temporary.root, "saves")
        backupsDir = File(temporary.root, "backups")
        store = SaveStore(savesDir, backupsDir) { now }
    }

    @Test
    fun `an imported save lands in the library with its hash`() {
        val bytes = SaveFixtures.gci()
        val slot = store.import(bytes)
        assertEquals("pokemon_colosseum.gci", slot.id)
        assertEquals(bytes.size.toLong(), slot.bytes)
        assertEquals(sha256Hex(bytes), slot.sha256)
        assertEquals("GC6E01", slot.gameId)
        assertEquals(SaveSource.LIBRARY, slot.source)
        assertEquals("Trainer CHASE with ESPEON, UMBREON", slot.summary)
        assertTrue(File(savesDir, slot.id).isFile)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `another game's save is refused with a clear message`() {
        val gci = SaveFixtures.gci(gameId = "GLME01", fileName = "luigis_mansion")
        val error = assertThrows(GciException::class.java) { store.import(gci) }
        assertTrue(error.message!!.contains("Pokémon Colosseum"))
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `a backup zips the library and lists its manifest`() {
        store.import(SaveFixtures.gci())
        val backup = store.backup("manual")
        assertNotNull(backup)
        requireNotNull(backup)
        assertEquals(1, backup.files)
        assertEquals("manual", backup.reason)
        val file = File(backupsDir, backup.id)
        assertTrue(file.isFile)
        ZipFile(file).use { zip ->
            assertNotNull(zip.getEntry("files/pokemon_colosseum.gci"))
            val manifest = zip.getInputStream(zip.getEntry("manifest.txt")).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            assertTrue(manifest.contains("reason=manual"))
            assertTrue(manifest.contains("|GC6E01"))
            assertTrue(manifest.contains(sha256Hex(SaveFixtures.gci())))
        }
        assertEquals(1, store.backups().size)
        assertEquals(backup.id, store.backups().first().id)
    }

    @Test
    fun `an empty library has nothing to back up`() {
        assertNull(store.backup("manual"))
        assertTrue(store.backups().isEmpty())
    }

    @Test
    fun `a backup id sorts by time and later backups do not clash`() {
        store.import(SaveFixtures.gci())
        val first = store.backup("manual")!!
        now += 60_000
        val second = store.backup("manual")!!
        assertTrue(second.id > first.id)
        assertEquals(2, store.backups().size)
        assertTrue(store.backups().first().createdAt >= store.backups().last().createdAt)
    }

    @Test
    fun `restore puts a deleted save back byte for byte`() {
        val bytes = SaveFixtures.gci()
        store.import(bytes)
        store.backup("manual")
        store.delete("pokemon_colosseum.gci")
        assertTrue(store.list().isEmpty())

        val restored = store.restore("pokemon_colosseum.gci")
        assertEquals(sha256Hex(bytes), restored.sha256)
        assertTrue(store.read("pokemon_colosseum.gci").contentEquals(bytes))
    }

    @Test
    fun `restore without a backup explains what to do`() {
        store.import(SaveFixtures.gci())
        val error = assertThrows(GciException::class.java) { store.restore("pokemon_colosseum.gci") }
        assertTrue(error.message!!.contains("no backup"))
        assertTrue(error.message!!.contains("Back up"))
    }

    @Test
    fun `a restore backs up the library it replaces`() {
        store.import(SaveFixtures.gci())
        store.backup("manual")
        now += 1000
        val newer = SaveFixtures.gci(modified = 1_792_987_200_000)
        store.import(newer)
        store.restore("pokemon_colosseum.gci")
        // before-import and before-restore backups, plus the manual one.
        assertEquals(3, store.backups().size)
        assertTrue(store.backups().any { it.reason == "before-restore" })
        assertTrue(store.read("pokemon_colosseum.gci").contentEquals(SaveFixtures.gci()))
    }

    @Test
    fun `a damaged backup is refused rather than restored`() {
        store.import(SaveFixtures.gci())
        val backup = store.backup("manual")!!
        // Rewrite the zip with one changed byte in the save, keeping the manifest hash.
        val file = File(backupsDir, backup.id)
        val entries = LinkedHashMap<String, ByteArray>()
        ZipFile(file).use { zip ->
            for (entry in zip.entries()) {
                entries[entry.name] = zip.getInputStream(entry).use { it.readBytes() }
            }
        }
        val body = entries["files/pokemon_colosseum.gci"]!!
        body[GciSave.HEADER + 0x100] = (body[GciSave.HEADER + 0x100].toInt() xor 0x01).toByte()
        file.delete()
        java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val error = assertThrows(GciException::class.java) { store.restore("pokemon_colosseum.gci") }
        assertTrue(error.message!!.contains("SHA-256"))
    }

    @Test
    fun `delete removes one file and says when there was nothing`() {
        store.import(SaveFixtures.gci())
        assertTrue(store.delete("pokemon_colosseum.gci"))
        assertFalse(File(savesDir, "pokemon_colosseum.gci").exists())
        assertFalse(store.delete("pokemon_colosseum.gci"))
    }

    @Test
    fun `export writes the exact bytes to the chosen stream`() {
        val bytes = SaveFixtures.gci()
        store.import(bytes)
        val out = ByteArrayOutputStream()
        val name = store.export("pokemon_colosseum.gci", out)
        assertEquals("pokemon_colosseum.gci", name)
        assertTrue(out.toByteArray().contentEquals(bytes))
    }

    @Test
    fun `the library lists the newest save first`() {
        val older = SaveFixtures.gci(modified = 1_600_000_000_000)
        val newer = SaveFixtures.gci(modified = 1_700_000_000_000)
        savesDir.mkdirs()
        File(savesDir, "old.gci").writeBytes(older)
        File(savesDir, "new.gci").writeBytes(newer)
        val slots = store.list()
        assertEquals(listOf("new.gci", "old.gci"), slots.map { it.id })
        assertEquals(1_700_000_000_000, slots.first().modifiedAt)
    }

    @Test
    fun `a name that would escape the library is refused`() {
        assertThrows(IOException::class.java) { store.read("../disc.json") }
        assertThrows(IOException::class.java) { store.delete("..") }
    }

    @Test
    fun `a file that is not a save is listed without pretending to know it`() {
        savesDir.mkdirs()
        File(savesDir, "broken.gci").writeBytes(ByteArray(64))
        val slots = store.list()
        assertEquals(1, slots.size)
        assertNull(slots.first().gameId)
        assertNull(slots.first().summary)
        assertEquals(64L, slots.first().bytes)
    }

    @Test
    fun `storage totals add up across the library and backups`() {
        store.import(SaveFixtures.gci())
        assertEquals(GciSave.TOTAL.toLong(), store.savesBytes())
        store.backup("manual")
        assertTrue(store.backupsBytes() > 0)
    }
}
