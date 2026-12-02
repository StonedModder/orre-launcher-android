package dev.stonedmodder.colosseum.core.textures

import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.saves.sha256Hex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The 2 GB install, shrunk to a few kilobytes: resume, verify, unpack, cancel. */
class TextureInstallerTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val folder = TexturePackSpec.COLOSSEUM_4X.folder
    private val prefix = "mods/textures/$folder/"

    private val pack: ByteArray = zip(
        linkedMapOf(
            "${prefix}tex1_64x64_a.png" to ByteArray(512) { 1 },
            "${prefix}tex1_32x32_b.png" to ByteArray(128) { 2 },
            "${prefix}tex1_16x16_c.dds" to ByteArray(64) { 3 },
            // Not part of the pack: must not be unpacked.
            "mods/textures/other-pack/tex1_64x64_x.png" to ByteArray(32) { 9 },
            "README.txt" to "not a texture".toByteArray()
        )
    )

    private fun spec(zipBytes: ByteArray = pack) = TexturePackSpec(
        version = "2026.11.03",
        folder = folder,
        url = "https://example.invalid/pack.zip",
        sha256 = sha256Hex(zipBytes),
        size = zipBytes.size.toLong(),
        unpacked = 0
    )

    @Test
    fun `a fresh install downloads, verifies and unpacks only the pack's files`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val http = FakeHttp(pack)
        val log = RecordingLog()
        val installer = TextureInstaller(textures, http, log, spec(), Dispatchers.Unconfined)

        installer.install()

        val state = installer.state()
        assertTrue(state.installed)
        assertTrue(state.verified)
        assertEquals("2026.11.03", state.version)
        assertEquals(folder, state.folder)
        assertEquals(installer.packDirectory().absolutePath, state.path)
        val files = installer.packDirectory().listFiles()!!.map { it.name }.toSet()
        assertEquals(setOf("tex1_64x64_a.png", "tex1_32x32_b.png", "tex1_16x16_c.dds", ".release"), files)
        assertTrue(File(textures, "pack-${spec().sha256.take(12)}.zip.part").exists().not())
        assertEquals(TaskPhase.DONE, log.task.value.phase)
        assertEquals(1, http.requests)
        assertEquals(Phase(TaskPhase.DOWNLOADING, 0), log.phases.first { it.phase == TaskPhase.DOWNLOADING })
        assertTrue(log.phases.any { it.phase == TaskPhase.VERIFYING })
        assertTrue(log.phases.any { it.phase == TaskPhase.EXTRACTING })
    }

    @Test
    fun `a partial download resumes from where it stopped`() = runBlocking {
        val textures = File(temporary.root, "textures")
        textures.mkdirs()
        val part = File(textures, "pack-${spec().sha256.take(12)}.zip.part")
        val cut = pack.size / 3
        part.writeBytes(pack.copyOfRange(0, cut))

        val http = FakeHttp(pack)
        val installer = TextureInstaller(textures, http, RecordingLog(), spec(), Dispatchers.Unconfined)
        installer.install()

        assertTrue(installer.state().installed)
        assertTrue(http.requestedFrom.contains(cut.toLong()))
        assertTrue(http.statuses.contains(206))
        assertFalse(part.exists())
    }

    @Test
    fun `a server that ignores the range restarts the download`() = runBlocking {
        val textures = File(temporary.root, "textures")
        textures.mkdirs()
        val part = File(textures, "pack-${spec().sha256.take(12)}.zip.part")
        part.writeBytes(ByteArray(pack.size / 2) { 7 }) // a prefix of something else

        val http = FakeHttp(pack, ignoreRange = true)
        val installer = TextureInstaller(textures, http, RecordingLog(), spec(), Dispatchers.Unconfined)
        installer.install()

        assertTrue(installer.state().installed)
        assertEquals(200, http.statuses.first())
        assertFalse(part.exists())
    }

    @Test
    fun `a bad hash discards the download and says why`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val log = RecordingLog()
        val wrong = spec().copy(sha256 = "0".repeat(64))
        val installer = TextureInstaller(textures, FakeHttp(pack), log, wrong, Dispatchers.Unconfined)

        val error = runCatching { installer.install() }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("SHA-256"))
        assertFalse(installer.state().installed)
        assertFalse(File(textures, "pack-${wrong.sha256.take(12)}.zip.part").exists())
        assertEquals(TaskPhase.FAILED, log.task.value.phase)
        assertNotNull(log.task.value.error)
    }

    @Test
    fun `cancelling keeps the partial file so the next run resumes`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val gate = CountDownLatch(1)
        // A payload larger than one buffer, delivered through a stream that waits for the test.
        val payload = ByteArray(2 shl 20) { (it % 251).toByte() }
        val http = FakeHttp(payload, gate = gate)
        val log = RecordingLog()
        val installer = TextureInstaller(textures, http, log, spec(payload), Dispatchers.Unconfined)
        val part = File(textures, "pack-${spec(payload).sha256.take(12)}.zip.part")

        val job = launch(Dispatchers.IO) { installer.install() }
        withTimeout(10_000) {
            while (!part.exists()) delay(5)
        }
        job.cancel()
        gate.countDown()
        job.join()

        assertEquals(TaskPhase.CANCELLED, log.task.value.phase)
        assertTrue(part.isFile)
        assertFalse(installer.state().installed)
        assertFalse(job.isActive)
    }

    @Test
    fun `an installed pack is not downloaded again`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val http = FakeHttp(pack)
        val installer = TextureInstaller(textures, http, RecordingLog(), spec(), Dispatchers.Unconfined)
        installer.install()
        assertEquals(1, http.requests)

        installer.install()
        assertEquals(1, http.requests)

        val second = RecordingLog()
        TextureInstaller(textures, http, second, spec(), Dispatchers.Unconfined).install()
        assertEquals(1, http.requests)
        assertEquals(TaskPhase.DONE, second.task.value.phase)
    }

    @Test
    fun `a missing pack is reported without a retry storm`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val http = FakeHttp(pack, status = 404)
        val log = RecordingLog()
        val installer = TextureInstaller(
            textures, http, log, spec(), Dispatchers.Unconfined, attemptDelay = { 0 }
        )
        val error = runCatching { installer.install() }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(1, http.requests)
        assertEquals(TaskPhase.FAILED, log.task.value.phase)
    }

    @Test
    fun `removing the pack deletes the folder and the partial download`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val installer = TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)
        installer.install()
        val part = File(textures, "pack-${spec().sha256.take(12)}.zip.part").also { it.writeBytes(ByteArray(10)) }

        installer.remove()

        assertFalse(installer.packDirectory().exists())
        assertFalse(part.exists())
        assertFalse(installer.state().installed)
    }

    @Test
    fun `turning the HD textures off writes the switch the core boots with`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val installer = TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)
        installer.install()

        installer.setEnabled(false)

        // The settings channel the core reads at boot, not a marker nothing looks at.
        val channel = HdTexturesSetting.inAppFiles(temporary.root)
        assertTrue(channel.file.isFile)
        assertFalse(channel.enabled())
        // "0" is the string the core reads as "no packs": the switch now changes what it loads.
        assertEquals("0", channel.environment()["SMS_TEXTURE_PACKS"])
        // The pack is still on disk: 2 GB is not re-downloaded because a session wants it off.
        assertTrue(installer.packDirectory().isDirectory)
        assertFalse("the marker that nothing read must not come back", File(textures, ".off").exists())
        assertTrue(installer.state().installed)
        assertFalse(installer.state().enabled)
    }

    @Test
    fun `the enabled state reads back from the settings file, not from memory`() = runBlocking {
        val textures = File(temporary.root, "textures")
        TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)
            .apply { install() }
            .setEnabled(false)

        // A fresh installer, as after a restart: it must agree with the file on disk.
        val restarted = TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)
        assertFalse(restarted.state().enabled)

        restarted.setEnabled(true)

        val again = TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)
        assertTrue(again.state().enabled)
        val channel = HdTexturesSetting.inAppFiles(temporary.root)
        assertTrue(channel.enabled())
        assertEquals(
            File(temporary.root, "textures").absolutePath,
            channel.environment()["SMS_TEXTURE_PACKS"]
        )
    }

    @Test
    fun `a pack with no setting written is enabled by default`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val installer = TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)

        installer.install()

        assertTrue(installer.state().enabled)
        assertFalse(File(temporary.root, "game-settings.json").exists())
    }

    @Test
    fun `the old off marker becomes the settings switch once`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val installer = TextureInstaller(textures, FakeHttp(pack), RecordingLog(), spec(), Dispatchers.Unconfined)
        installer.install()
        // What an older build left behind when the player turned the textures off.
        File(textures, ".off").writeText("2026.11.03")

        assertFalse(installer.state().enabled)
        assertFalse(File(textures, ".off").exists())
        val channel = HdTexturesSetting.inAppFiles(temporary.root)
        assertTrue(channel.file.isFile)
        assertFalse(channel.enabled())
        assertEquals("0", channel.environment()["SMS_TEXTURE_PACKS"])
    }

    @Test
    fun `a zip without the pack's folder is a clear failure`() = runBlocking {
        val textures = File(temporary.root, "textures")
        val empty = zip(linkedMapOf("something/else.txt" to ByteArray(4)))
        val log = RecordingLog()
        val installer = TextureInstaller(textures, FakeHttp(empty), log, spec(empty), Dispatchers.Unconfined)
        val error = runCatching { installer.install() }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("no textures"))
        assertEquals(TaskPhase.FAILED, log.task.value.phase)
    }

    // Helpers ----------------------------------------------------------------

    private data class Phase(val phase: TaskPhase, val from: Long)

    private class RecordingLog : PhaseLog {
        private val mutableLines = MutableStateFlow<List<LogLine>>(emptyList())
        private val mutableTask = MutableStateFlow(TaskState())
        val phases = mutableListOf<Phase>()

        override val lines: StateFlow<List<LogLine>> = mutableLines
        override val task: StateFlow<TaskState> = mutableTask

        override fun log(level: LogLevel, text: String) {
            mutableLines.value = mutableLines.value + LogLine(0, level, text)
        }

        override fun startTask(title: String, detail: String, total: Long) {
            mutableTask.value = TaskState(TaskPhase.PREPARING, title, detail, 0, total)
        }

        override fun updateTask(detail: String, done: Long, total: Long) {
            val current = mutableTask.value
            mutableTask.value = current.copy(
                detail = detail.ifBlank { current.detail },
                done = if (done >= 0) done else current.done
            )
        }

        override fun setPhase(phase: TaskPhase, detail: String, done: Long, total: Long) {
            val current = mutableTask.value
            phases += Phase(phase, done)
            mutableTask.value = current.copy(
                phase = phase,
                detail = detail.ifBlank { current.detail },
                done = if (done >= 0) done else current.done,
                total = if (total >= 0) total else current.total
            )
        }

        override fun finishTask(detail: String) {
            mutableTask.value = mutableTask.value.copy(phase = TaskPhase.DONE, detail = detail)
        }

        override fun failTask(error: String) {
            mutableTask.value = mutableTask.value.copy(phase = TaskPhase.FAILED, error = error)
        }

        override fun cancelTask() {
            mutableTask.value = mutableTask.value.copy(phase = TaskPhase.CANCELLED)
        }

        override fun clear() {
            mutableLines.value = emptyList()
        }
    }

    private class FakeHttp(
        private val payload: ByteArray,
        private val status: Int? = null,
        private val ignoreRange: Boolean = false,
        private val gate: CountDownLatch? = null
    ) : HttpRangeSource {
        var requests = 0
        val requestedFrom = mutableListOf<Long>()
        val statuses = mutableListOf<Int>()

        override fun open(url: String, fromByte: Long): HttpRangeResponse {
            requests++
            requestedFrom += fromByte
            val forced = status
            if (forced != null) {
                statuses += forced
                return response(forced, ByteArray(0))
            }
            val start = if (ignoreRange || fromByte <= 0) 0 else fromByte.toInt()
            if (start > payload.size) {
                statuses += 416
                return response(416, ByteArray(0))
            }
            val code = if (start == 0) 200 else 206
            statuses += code
            val body = payload.copyOfRange(start, payload.size)
            return response(code, body, gate)
        }

        private fun response(code: Int, body: ByteArray, gate: CountDownLatch? = null) =
            object : HttpRangeResponse {
                override val statusCode: Int = code
                override val contentLength: Long = body.size.toLong()
                override fun stream(): InputStream = if (gate == null) ByteArrayInputStream(body) else gated(body, gate)
                override fun close() = Unit
            }

        /** Hands out the first buffer only after [gate] opens, so a test can cancel mid-download. */
        private fun gated(body: ByteArray, gate: CountDownLatch): InputStream = object : InputStream() {
            private var at = 0
            private var waited = false

            override fun read(): Int = if (at < body.size) body[at++].toInt() and 0xFF else -1

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (!waited) {
                    waited = true
                    gate.await(10, TimeUnit.SECONDS)
                }
                if (at >= body.size) return -1
                val count = minOf(len, body.size - at)
                System.arraycopy(body, at, b, off, count)
                at += count
                return count
            }
        }
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
