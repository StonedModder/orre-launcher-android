package dev.stonedmodder.colosseum.ui.manage

import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the texture progress panel is allowed to claim.
 *
 * The installer's phases are the only source of truth here: bytes come from `TaskState.done/total`,
 * the failing step comes from the phase the screen saw or from the installer's own sentence, and
 * "resumes where it stopped" is only said for a download — a failed SHA-256 check deletes the part
 * file, so promising a resume there would be false.
 */
class TextureProgressModelTest {

    private val total = TextureProgress.spec.size

    @Test
    fun `downloading reports bytes done, bytes total and a fraction`() {
        val task = TaskState(phase = TaskPhase.DOWNLOADING, title = "HD texture pack", done = 500_000_000L, total = total)

        val progress = TextureProgress.of(task)

        assertEquals(TextureStep.DOWNLOAD, progress.step)
        assertEquals("${formatBytes(500_000_000L)} of ${formatBytes(total)}", progress.bytesLine)
        assertEquals(500_000_000f / total.toFloat(), progress.fraction!!, 1e-6f)
        assertEquals(25, progress.percent!!)
        assertTrue(progress.visible)
        assertFalse(progress.finished)
    }

    @Test
    fun `verifying says the hash is being checked, not that it passed`() {
        val task = TaskState(phase = TaskPhase.VERIFYING, done = 900_000_000L, total = total)

        val progress = TextureProgress.of(task)

        assertEquals(TextureStep.VERIFY, progress.step)
        assertEquals(HashState.CHECKING, progress.hashState)
        assertTrue(progress.hashLine.startsWith("Checking"))
        // The hash pass reads bytes too, so the bar keeps a real byte count instead of a spinner.
        assertEquals("${formatBytes(900_000_000L)} of ${formatBytes(total)}", progress.bytesLine)
        assertFalse(progress.resumable)
    }

    @Test
    fun `unpacking reports entry counts, not bytes`() {
        val task = TaskState(phase = TaskPhase.EXTRACTING, done = 128L, total = 7_498L)

        val progress = TextureProgress.of(task)

        assertEquals(TextureStep.UNPACK, progress.step)
        assertEquals("128 of 7,498 files", progress.countsLine)
        assertNull(progress.bytesLine)
    }

    @Test
    fun `a sha mismatch names the verify step and is not resumable`() {
        val error = "The HD texture download failed its SHA-256 check, so it was discarded. Try again."
        val task = TaskState(phase = TaskPhase.FAILED, done = total, total = total, error = error)

        val progress = TextureProgress.of(task)

        assertEquals(TextureStep.VERIFY, progress.failedStep)
        assertEquals(HashState.MISMATCHED, progress.hashState)
        assertFalse(progress.resumable)
        assertNull(progress.resumeLine)
        assertEquals("Failed while checking the download's sha-256.", progress.failedWhileLine)
    }

    @Test
    fun `a zip failure names the unpack step even though the sentence says download`() {
        val task = TaskState(
            phase = TaskPhase.FAILED,
            error = "The HD texture download is not a readable zip file. Try again."
        )

        assertEquals(TextureStep.UNPACK, TextureProgress.of(task).failedStep)
    }

    @Test
    fun `a full disk names the unpack step`() {
        val task = TaskState(
            phase = TaskPhase.FAILED,
            error = "The HD textures could not be unpacked: app storage is full or unavailable."
        )

        assertEquals(TextureStep.UNPACK, TextureProgress.of(task).failedStep)
    }

    @Test
    fun `an incomplete download names the download step and says what is kept`() {
        val error = "The HD texture download is incomplete (900000000 of 1995371172 bytes). " +
            "Check your connection and try again: it continues where it stopped."
        val task = TaskState(phase = TaskPhase.FAILED, done = 900_000_000L, total = total, error = error)

        val progress = TextureProgress.of(task)

        assertEquals(TextureStep.DOWNLOAD, progress.failedStep)
        assertTrue(progress.resumable)
        assertTrue(progress.resumeLine!!.contains(formatBytes(900_000_000L)))
        assertTrue(progress.resumeLine!!.contains("already on disk"))
    }

    @Test
    fun `the last running phase wins over a vague error sentence`() {
        val task = TaskState(phase = TaskPhase.FAILED, error = "The HD texture install failed.")

        assertEquals(
            TextureStep.UNPACK,
            TextureProgress.of(task, lastRunningPhase = TaskPhase.EXTRACTING).failedStep
        )
        assertEquals(
            TextureStep.VERIFY,
            TextureProgress.of(task, lastRunningPhase = TaskPhase.VERIFYING).failedStep
        )
    }

    @Test
    fun `a cancelled download keeps what arrived`() {
        val task = TaskState(phase = TaskPhase.CANCELLED, done = 400_000_000L, total = total)

        val progress = TextureProgress.of(task)

        assertEquals(TextureStep.DOWNLOAD, progress.step)
        assertTrue(progress.resumable)
        assertTrue(progress.resumeLine!!.contains("Install continues from there"))
        assertNull(progress.failedStep)
    }

    @Test
    fun `a cancelled install with nothing downloaded promises no resume`() {
        val task = TaskState(phase = TaskPhase.CANCELLED, done = 0L, total = total)

        val progress = TextureProgress.of(task)

        assertFalse(progress.resumable)
        assertNull(progress.resumeLine)
    }

    @Test
    fun `a finished install is complete and matched`() {
        val task = TaskState(phase = TaskPhase.DONE, detail = "Installed 7498 HD textures (version 2026.11.03).")
        val textures = ManageFixtures.textures(installed = true)

        val progress = TextureProgress.of(task, textures)

        assertEquals(TextureStep.INSTALLED, progress.step)
        assertEquals(1f, progress.fraction!!, 0f)
        assertEquals(HashState.MATCHED, progress.hashState)
        assertTrue(progress.finished)
        assertTrue(progress.visible)
    }

    @Test
    fun `an idle task draws nothing`() {
        val progress = TextureProgress.of(TaskState())

        assertFalse(progress.visible)
        assertNull(progress.fraction)
        assertEquals(HashState.NOT_CHECKED, progress.hashState)
    }

    @Test
    fun `the hash line always names the digest the installer checks`() {
        val digest = TextureProgress.spec.sha256.take(16)

        assertTrue(TextureProgress.of(TaskState()).hashLine.contains(digest))
        assertTrue(TextureProgress.of(TaskState(phase = TaskPhase.VERIFYING)).hashLine.contains(digest))
    }
}