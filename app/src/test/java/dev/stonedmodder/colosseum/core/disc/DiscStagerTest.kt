package dev.stonedmodder.colosseum.core.disc

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream

/**
 * Staging the disc: a SAF URI becomes a verified file, or nothing at all.
 *
 * Every case checks the folder as well as the return value, because the promise is that the port
 * never sees a half-written image — a `.part` file left behind is a failure even when the call
 * threw the right exception.
 */
class DiscStagerTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var discs: File

    @Before
    fun setUp() {
        discs = temporary.newFolder("discs")
    }

    private fun stager(source: DiscStreamSource, dispatcher: CoroutineDispatcher = Dispatchers.Unconfined) =
        DiscStager(
            discsDir = discs,
            input = source,
            io = dispatcher,
            clock = { VERIFIED_AT }
        )

    /** Every file in the staging folder, part files included. */
    private fun stagedNames(): List<String> = discs.listFiles().orEmpty().filter { it.isFile }.map { it.name }

    @Test
    fun `a supported disc is copied, verified and handed over as a path`() = runTest {
        val bytes = DiscFixtures.iso()
        val progress = mutableListOf<Pair<Long, Long>>()

        val staged = stager(FakeSource(bytes)).stage(URI, "pokemon-colosseum.iso") { done, total ->
            progress += done to total
        }

        assertEquals(File(discs, "pokemon-colosseum.iso").absolutePath, staged.path)
        assertEquals(bytes.size.toLong(), staged.bytes)
        assertEquals("GC6E01", staged.gameId)
        assertEquals(VERIFIED_AT, staged.verifiedAt)
        assertTrue(staged.intact())
        assertTrue("the bytes on disk are the bytes that were read", File(staged.path).readBytes().contentEquals(bytes))
        // Progress starts at zero, ends at the whole file and never goes backwards.
        assertEquals(0L, progress.first().first)
        assertEquals(bytes.size.toLong(), progress.last().first)
        assertEquals(bytes.size.toLong(), progress.last().second)
        assertEquals(progress.map { it.first }, progress.map { it.first }.sorted())
        assertEquals(listOf("pokemon-colosseum.iso"), stagedNames())
    }

    @Test
    fun `an XD disc is staged like Colosseum, with its own game id`() = runTest {
        val bytes = DiscFixtures.iso(gameId = "GXXE01", title = "Pokemon XD - Gale of Darkness")

        val staged = stager(FakeSource(bytes)).stage(URI, "pokemon-xd.iso")

        assertEquals(File(discs, "pokemon-xd.iso").absolutePath, staged.path)
        assertEquals("GXXE01", staged.gameId)
        assertTrue(staged.intact())
        assertEquals(listOf("pokemon-xd.iso"), stagedNames())
    }

    @Test
    fun `a disc for another game is refused and nothing is published`() = runTest {
        val message = refusal(FakeSource(DiscFixtures.iso(gameId = "GC7E01")), "other-game.iso")

        assertTrue(message, message.contains("GC7E01"))
        assertTrue(message, message.contains("GC6E01"))
        assertEquals(emptyList<String>(), stagedNames())
    }

    @Test
    fun `a different revision is refused`() = runTest {
        val message = refusal(FakeSource(DiscFixtures.iso(revision = 1)), "revision-1.iso")

        assertTrue(message, message.contains("revision 1"))
        assertEquals(emptyList<String>(), stagedNames())
    }

    @Test
    fun `a file without the GameCube magic is refused`() = runTest {
        val notADisc = DiscFixtures.iso().also { it[0x1C] = 0 }
        val message = refusal(FakeSource(notADisc), "not-a-disc.iso")

        assertTrue(message, message.contains("not a GameCube disc image"))
        assertEquals(emptyList<String>(), stagedNames())
    }

    @Test
    fun `a copy that ends before the declared size is refused and its part file removed`() = runTest {
        val full = DiscFixtures.iso()
        val cut = full.copyOf(0x2000)
        val message = refusal(FakeSource(cut, declared = full.size.toLong()), "short.iso")

        assertTrue(message, message.contains("stopped early"))
        assertEquals(emptyList<String>(), stagedNames())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun `cancelling leaves no partial file and no published copy`() = runTest {
        val bytes = DiscFixtures.iso()
        var job: Job? = null
        val source = FakeSource(bytes, chunkBytes = 1024) { job?.cancel() }
        val stager = stager(source, StandardTestDispatcher(testScheduler))

        val running = launch { stager.stage(URI, "pokemon-colosseum.iso") }
        job = running
        advanceUntilIdle()

        assertTrue("the copy coroutine ended cancelled", running.isCancelled)
        assertEquals(emptyList<String>(), stagedNames())
    }

    @Test
    fun `staging another disc replaces the copy that was there`() = runTest {
        val first = stager(FakeSource(DiscFixtures.iso(title = "First"))).stage(URI, "first-disc.iso")
        assertTrue(File(first.path).isFile)

        val second = stager(FakeSource(DiscFixtures.iso(title = "Second"))).stage(URI, "second-disc.iso")

        assertFalse("the old copy is gone", File(first.path).exists())
        assertEquals(listOf("second-disc.iso"), stagedNames())
        assertEquals(second.path, File(second.path).absolutePath)
    }

    @Test
    fun `staging the same name again replaces the bytes in place`() = runTest {
        stager(FakeSource(DiscFixtures.iso(title = "Old"))).stage(URI, "pokemon-colosseum.iso")
        val bytes = DiscFixtures.iso(title = "New")
        bytes[0x100] = 0x42

        val staged = stager(FakeSource(bytes)).stage(URI, "pokemon-colosseum.iso")

        assertEquals(listOf("pokemon-colosseum.iso"), stagedNames())
        assertTrue(File(staged.path).readBytes().contentEquals(bytes))
        assertEquals(bytes.size.toLong(), staged.bytes)
    }

    @Test
    fun `discard removes the copy and any part file`() = runTest {
        val staged = stager(FakeSource(DiscFixtures.iso())).stage(URI, "pokemon-colosseum.iso")
        File(discs, "leftover.part").writeBytes(ByteArray(16))

        assertTrue(stager(FakeSource(ByteArray(0))).discard())

        assertFalse(File(staged.path).exists())
        assertEquals(emptyList<String>(), stagedNames())
        assertFalse("nothing left to discard", stager(FakeSource(ByteArray(0))).discard())
    }

    @Test
    fun `a provider name cannot climb out of the staging folder`() = runTest {
        val staged = stager(FakeSource(DiscFixtures.iso())).stage(URI, "../../evil.iso")

        assertEquals(discs.absolutePath, File(staged.path).parentFile?.absolutePath)
        assertEquals(listOf("evil.iso"), stagedNames())
    }

    // Helpers ----------------------------------------------------------------

    /** Runs a copy that must be refused and returns the player-facing line. */
    private suspend fun refusal(source: DiscStreamSource, name: String): String {
        try {
            stager(source).stage(URI, name)
        } catch (error: DiscStagingException) {
            return error.message.orEmpty()
        }
        fail("The copy should have been refused.")
        error("unreachable")
    }

    /** A disc provider with no Android behind it. */
    private class FakeSource(
        private val bytes: ByteArray,
        private val declared: Long = bytes.size.toLong(),
        private val displayName: String? = "pokemon-colosseum.iso",
        private val chunkBytes: Int = 4096,
        private val onChunk: () -> Unit = {}
    ) : DiscStreamSource {

        override fun open(uri: String): InputStream = object : InputStream() {
            private var at = 0

            override fun read(): Int =
                if (at < bytes.size) bytes[at++].toInt() and 0xFF else -1

            override fun read(target: ByteArray, offset: Int, length: Int): Int {
                if (at >= bytes.size) return -1
                if (length == 0) return 0
                val count = minOf(length, chunkBytes, bytes.size - at)
                bytes.copyInto(target, offset, at, at + count)
                at += count
                onChunk()
                return count
            }
        }

        override fun size(uri: String): Long = declared

        override fun displayName(uri: String): String? = displayName
    }

    private companion object {
        const val URI = "content://com.android.providers.downloads.documents/document/4242"
        const val VERIFIED_AT = 1_760_000_000_000L
    }
}
