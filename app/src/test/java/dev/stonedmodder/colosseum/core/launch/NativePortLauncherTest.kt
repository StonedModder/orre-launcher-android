package dev.stonedmodder.colosseum.core.launch

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.StagedDisc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Starting the native port: the outcomes the product must get right.
 *
 * The port opens a path, so every playable case has a real staged file behind it; the staged
 * checks are the same ones the repository persists.
 */
class NativePortLauncherTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val disc = DiscInfo(
        uri = "content://com.android.providers.downloads.documents/document/1234",
        displayName = "pokemon-colosseum.iso",
        format = DiscFormat.ISO,
        gameId = "GC6E01",
        revision = 0,
        title = "Pokémon Colosseum",
        sizeBytes = 1_459_978_240,
        neededBytes = 1_459_978_240,
        supported = true,
        checkedAt = 0
    )

    /** A staged copy that exists and matches its record, which is what the launch path checks. */
    private fun staged(bytes: Int = 0x8000): StagedDisc {
        val file = temporary.newFile("pokemon-colosseum.iso")
        file.writeBytes(ByteArray(bytes))
        return StagedDisc(
            path = file.absolutePath,
            bytes = file.length(),
            gameId = "GC6E01",
            verifiedAt = 1_760_000_000_000
        )
    }

    private class Recorder {
        var core: NativeCore.Installed? = null
        var path: String? = null
        var calls = 0
    }

    private fun launcher(recorder: Recorder, failure: PortLaunchException? = null) =
        NativePortLauncher { core, path ->
            recorder.calls++
            if (failure != null) throw failure
            recorder.core = core
            recorder.path = path
        }

    @Test
    fun `an installed core starts for the disc it accepts`() {
        val recorder = Recorder()
        val core = NativeCore.Installed(
            path = "/data/app/dev.stonedmodder.colosseum/lib/arm64/libsms_port.so",
            buildId = "2026-11-01-abcd",
            discId = "GC6E01"
        )
        val copy = staged()

        val result = launcher(recorder).launch(disc, copy, core)

        assertTrue(result.ok)
        assertEquals("native-core", result.route)
        assertEquals("Starting the native port (build 2026-11-01-abcd).", result.message)
        assertEquals(core, recorder.core)
        // The port gets the file it can fopen, never the content URI the player picked.
        assertEquals(copy.path, recorder.path)
        assertFalse(recorder.path!!.startsWith("content://"))
    }

    @Test
    fun `a disc that has not been copied into the app is refused before anything starts`() {
        val recorder = Recorder()

        val result = launcher(recorder).launch(
            disc,
            null,
            NativeCore.Installed("/data/app/lib/arm64/libsms_port.so", "b1")
        )

        assertFalse(result.ok)
        assertEquals("disc-not-staged", result.route)
        assertTrue(result.message!!.contains("has not been copied"))
        assertFalse(result.message!!.contains("emulator", ignoreCase = true))
        assertEquals(0, recorder.calls)
    }

    @Test
    fun `a staged record whose file is gone is refused`() {
        val recorder = Recorder()
        val copy = staged()
        File(copy.path).delete()

        val result = launcher(recorder).launch(
            disc,
            copy,
            NativeCore.Installed("/data/app/lib/arm64/libsms_port.so", "b1")
        )

        assertFalse(result.ok)
        assertEquals("staged-missing", result.route)
        assertEquals(0, recorder.calls)
    }

    @Test
    fun `a missing core gives the specific message and never starts anything`() {
        val recorder = Recorder()
        val core = NativeCore.Missing(MissingReason.LIBRARY_ABSENT)

        val result = launcher(recorder).launch(disc, staged(), core)

        assertFalse(result.ok)
        assertEquals("core-missing", result.route)
        assertEquals(NativeCoreMessages.LIBRARY_ABSENT, result.message)
        assertTrue(result.message!!.contains("libsms_port.so"))
        assertFalse(result.message!!.contains("emulator", ignoreCase = true))
        assertEquals(0, recorder.calls)
    }

    @Test
    fun `a core built for another disc is refused before it starts`() {
        val recorder = Recorder()
        val core = NativeCore.Installed(
            path = "/data/app/dev.stonedmodder.colosseum/lib/arm64/libsms_port.so",
            buildId = "2026-11-01-abcd",
            discId = "GC7E01"
        )

        val result = launcher(recorder).launch(disc, staged(), core)

        assertFalse(result.ok)
        assertEquals("core-mismatch", result.route)
        assertEquals(
            "This core was built for disc GC7E01, but the disc you chose is GC6E01. " +
                "Choose the disc it was built for, or install a core built for this disc.",
            result.message
        )
        assertEquals(0, recorder.calls)
        assertNull(recorder.core)
    }

    @Test
    fun `a core with no disc id accepts the supported release`() {
        val recorder = Recorder()
        val result = launcher(recorder).launch(
            disc,
            staged(),
            NativeCore.Installed("/data/app/lib/arm64/libsms_port.so", "b1")
        )
        assertTrue(result.ok)
        assertEquals(1, recorder.calls)
    }

    @Test
    fun `a disc that is not supported is refused with its own reason`() {
        val recorder = Recorder()
        val result = launcher(recorder).launch(
            disc.copy(supported = false, note = "This is not the release this app supports."),
            staged(),
            NativeCore.Installed("/data/app/lib/arm64/libsms_port.so", "b1")
        )
        assertFalse(result.ok)
        assertEquals("disc-unsupported", result.route)
        assertEquals("This is not the release this app supports.", result.message)
        assertEquals(0, recorder.calls)
    }

    @Test
    fun `a start that throws becomes a message, not a crash`() {
        val result = launcher(Recorder(), PortLaunchException("no activity")).launch(
            disc,
            staged(),
            NativeCore.Installed("/data/app/lib/arm64/libsms_port.so", "b1")
        )
        assertFalse(result.ok)
        assertEquals("launch-failed", result.route)
        assertTrue(result.message!!.contains("could not be started"))
    }
}
