package dev.stonedmodder.colosseum.core.saves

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
import java.io.File

/** Backing up the live memory card before a launch, and keeping only the newest few. */
class CardBackupsTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var filesDir: File
    private lateinit var card: File
    private lateinit var backupsDir: File
    private var now = 1_792_900_800_000

    @Before
    fun setUp() {
        filesDir = File(temporary.root, "files")
        filesDir.mkdirs()
        card = File(filesDir, CardBackups.CARD_NAME)
        backupsDir = File(filesDir, "card-backups")
    }

    private fun backups(retention: Int = CardBackups.DEFAULT_RETENTION) =
        CardBackups(card, backupsDir, retention) { now }

    /** A card whose bytes differ per [generation], as a real card's would between sessions. */
    private fun writeCard(generation: Int) {
        card.writeBytes(ByteArray(0x1000) { index -> (index + generation * 31).toByte() })
    }

    @Test
    fun `a launch snapshots the card with its SHA-256`() {
        writeCard(1)
        val snapshot = backups().snapshotBeforeLaunch()

        assertNotNull(snapshot)
        requireNotNull(snapshot)
        val copy = File(backupsDir, snapshot.id)
        assertTrue(copy.isFile)
        assertTrue(copy.readBytes().contentEquals(card.readBytes()))
        assertEquals(sha256Hex(card.readBytes()), snapshot.sha256)
        assertEquals(card.length(), snapshot.bytes)
        assertTrue(snapshot.id.startsWith("card-a-"))
        assertTrue(snapshot.id.endsWith(".mcr"))

        // The sidecar is a `sha256sum` line, so the copy can be checked without this app.
        val sidecar = File(backupsDir, snapshot.id + CardBackups.SIDECAR)
        assertEquals("${snapshot.sha256}  ${snapshot.id}", sidecar.readText(Charsets.UTF_8).trim())
    }

    @Test
    fun `a first run with no card has nothing to snapshot`() {
        assertNull(backups().snapshotBeforeLaunch())
        assertTrue(backups().list().isEmpty())
    }

    @Test
    fun `an unchanged card is not copied twice`() {
        writeCard(1)
        val store = backups()
        val first = store.snapshotBeforeLaunch()!!
        now += 60_000
        val second = store.snapshotBeforeLaunch()

        assertEquals(first.id, second?.id)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `only the newest N snapshots are kept`() {
        val store = backups(retention = 3)
        val ids = ArrayList<String>()
        for (generation in 0 until 5) {
            writeCard(generation)
            ids += store.snapshotBeforeLaunch()!!.id
            now += 60_000
        }

        val kept = store.list()
        assertEquals(3, kept.size)
        assertEquals(ids.drop(2).reversed(), kept.map { it.id })
        assertTrue(kept.first().createdAt > kept.last().createdAt)
        // The two oldest left neither their copy nor their sidecar behind.
        assertFalse(File(backupsDir, ids[0]).exists())
        assertFalse(File(backupsDir, ids[0] + CardBackups.SIDECAR).exists())
        assertFalse(File(backupsDir, ids[1]).exists())
        for (backup in kept) assertTrue(File(backupsDir, backup.id + CardBackups.SIDECAR).isFile)
        assertTrue(backupsDir.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun `a snapshot list is newest first and skips a copy with no sidecar`() {
        writeCard(1)
        val store = backups()
        store.snapshotBeforeLaunch()
        now += 60_000
        writeCard(2)
        val newest = store.snapshotBeforeLaunch()!!

        File(backupsDir, "card-a-20200101T000000Z.mcr").writeBytes(ByteArray(16))
        val listed = store.list()
        assertEquals(newest.id, listed.first().id)
        assertEquals(2, listed.size)
    }

    @Test
    fun `a snapshot is verified against its sidecar`() {
        writeCard(1)
        val store = backups()
        val snapshot = store.snapshotBeforeLaunch()!!
        assertTrue(store.verify(snapshot.id))

        val copy = File(backupsDir, snapshot.id)
        val bytes = copy.readBytes()
        bytes[0] = (bytes[0].toInt() xor 0x01).toByte()
        copy.writeBytes(bytes)
        assertFalse(store.verify(snapshot.id))
    }

    @Test
    fun `restore puts the snapshot back on the card`() {
        writeCard(1)
        val store = backups()
        val snapshot = store.snapshotBeforeLaunch()!!
        val original = card.readBytes()

        writeCard(2)
        store.restore(snapshot.id)

        assertTrue(card.readBytes().contentEquals(original))
        // The card that was replaced was itself snapshotted, so a restore can be undone.
        assertEquals(2, store.list().size)
    }

    @Test
    fun `a damaged snapshot is refused rather than restored`() {
        writeCard(1)
        val store = backups()
        val snapshot = store.snapshotBeforeLaunch()!!
        val original = card.readBytes()
        val copy = File(backupsDir, snapshot.id)
        val bytes = copy.readBytes()
        bytes[0x10] = (bytes[0x10].toInt() xor 0x01).toByte()
        copy.writeBytes(bytes)

        val error = assertThrows(GciException::class.java) { store.restore(snapshot.id) }
        assertTrue(error.message!!.contains("SHA-256"))
        // The card was not touched.
        assertTrue(card.readBytes().contentEquals(original))
    }

    @Test
    fun `restoring a snapshot the card already holds changes nothing`() {
        writeCard(1)
        val store = backups()
        val snapshot = store.snapshotBeforeLaunch()!!
        store.restore(snapshot.id)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `a backup name that is not there says so`() {
        assertThrows(GciException::class.java) { backups().restore("card-a-19990101T000000Z.mcr") }
    }

    @Test
    fun `a retention of zero is clamped to one`() {
        assertEquals(1, backups(retention = 0).keep)
        writeCard(1)
        val store = backups(retention = 0)
        store.snapshotBeforeLaunch()
        now += 60_000
        writeCard(2)
        store.snapshotBeforeLaunch()
        assertEquals(1, store.list().size)
    }
}
