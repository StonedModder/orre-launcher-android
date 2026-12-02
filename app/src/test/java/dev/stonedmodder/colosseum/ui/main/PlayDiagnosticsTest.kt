package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.TextureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two diagnostics a player actually reads: why the disc was refused, and why the core cannot
 * start. Both are pure functions, so every branch is pinned here.
 */
class PlayDiagnosticsTest {

    private fun disc(
        format: DiscFormat = DiscFormat.ISO,
        gameId: String? = "GC6E01",
        revision: Int? = 0,
        title: String? = "Pokémon Colosseum",
        size: Long = 1_459_978_240,
        needed: Long? = 1_459_978_240,
        supported: Boolean = true,
        note: String? = null
    ) = DiscInfo(
        uri = "content://disc/1",
        displayName = "pokemon-colosseum.iso",
        format = format,
        gameId = gameId,
        revision = revision,
        title = title,
        sizeBytes = size,
        neededBytes = needed,
        supported = supported,
        note = note
    )

    @Test
    fun `an accepted disc has no problem and shows all four facts`() {
        val verdict = discVerdict(disc())
        assertEquals(DiscProblem.NONE, verdict.problem)
        assertTrue(verdict.accepted)
        assertEquals("", verdict.fix)
        val labels = verdict.facts.map { it.label }
        assertEquals(listOf("Title", "Game id", "Revision", "Size", "Format", "File"), labels)
        assertEquals("GC6E01", verdict.facts.first { it.label == "Game id" }.value)
        assertEquals("0", verdict.facts.first { it.label == "Revision" }.value)
        assertEquals("1.4 GB", verdict.facts.first { it.label == "Size" }.value)
    }

    @Test
    fun `a Wii disc is named as a Wii disc`() {
        val verdict = discVerdict(disc(format = DiscFormat.WII, gameId = null, revision = null, needed = null, supported = false))
        assertEquals(DiscProblem.WII_DISC, verdict.problem)
        assertEquals("This is a Wii disc", verdict.headline)
        assertTrue(verdict.fix.contains("GameCube disc image"))
        // Never an emulator: there is none in this app's path.
        assertFalse(verdict.fix.lowercase().contains("emulator"))
    }

    @Test
    fun `each compressed container is a compressed image, with the conversion named`() {
        listOf(DiscFormat.RVZ, DiscFormat.GCZ, DiscFormat.WIA, DiscFormat.WBFS).forEach { format ->
            val verdict = discVerdict(
                disc(format = format, gameId = null, revision = null, needed = null, supported = false)
            )
            assertEquals("format $format", DiscProblem.COMPRESSED_IMAGE, verdict.problem)
            assertTrue("format $format", verdict.fix.contains("ISO"))
        }
    }

    @Test
    fun `a damaged CISO is its own problem, not a generic refusal`() {
        val verdict = discVerdict(
            disc(format = DiscFormat.DAMAGED_CISO, gameId = null, revision = null, needed = null, supported = false)
        )
        assertEquals(DiscProblem.DAMAGED_COMPRESSED, verdict.problem)
        assertTrue(verdict.fix.contains("ISO"))
    }

    @Test
    fun `an archive is told to be extracted`() {
        val verdict = discVerdict(
            disc(format = DiscFormat.ZIP, gameId = null, revision = null, needed = null, supported = false)
        )
        assertEquals(DiscProblem.ARCHIVE, verdict.problem)
        assertTrue(verdict.fix.contains("Extract"))
    }

    @Test
    fun `a trimmed image reports the exact shortfall`() {
        val short = disc(
            size = 1_200_000_000,
            needed = 1_459_978_240,
            supported = false,
            note = null
        )
        val verdict = discVerdict(short)
        assertEquals(DiscProblem.TRIMMED, verdict.problem)
        assertTrue(verdict.reason.contains("short by"))
        assertTrue(verdict.reason.contains("MB") || verdict.reason.contains("GB"))
        assertTrue(verdict.fix.contains("Copy the image from your disc again"))
    }

    @Test
    fun `another game and another revision are different problems with different fixes`() {
        val otherGame = discVerdict(
            disc(gameId = "GXXE01", title = "Pokémon XD", supported = false)
        )
        assertEquals(DiscProblem.WRONG_GAME, otherGame.problem)
        assertTrue(otherGame.reason.contains("GXXE01"))
        assertTrue(otherGame.fix.contains("GC6E01"))

        val otherRevision = discVerdict(disc(revision = 1, supported = false))
        assertEquals(DiscProblem.WRONG_REVISION, otherRevision.problem)
        assertTrue(otherRevision.fix.contains("revision 0"))
    }

    @Test
    fun `a file with no GameCube magic is not a disc image`() {
        val verdict = discVerdict(
            disc(format = DiscFormat.UNKNOWN, gameId = null, revision = null, needed = null, size = 2048, supported = false)
        )
        assertEquals(DiscProblem.NOT_A_GAMECUBE_IMAGE, verdict.problem)
        assertTrue(verdict.fix.contains(".iso"))
    }

    @Test
    fun `the reader's own sentence wins when it has one`() {
        val note = "This disc image is incomplete: it is 1,145 MB, but the game needs 1,392 MB."
        val verdict = discVerdict(disc(size = 1_200_000_000, needed = 1_459_978_240, supported = false, note = note))
        assertEquals(note, verdict.reason)
    }

    // Core ------------------------------------------------------------------------------------

    private val missingLibrary = NativeCore.Missing(
        reason = MissingReason.LIBRARY_ABSENT,
        detail = "/data/app/dev.stonedmodder.colosseum/lib/armeabi-v7a/libsms_port.so"
    )

    @Test
    fun `a missing library names the file, the ABI and the path`() {
        val diagnostic = coreDiagnostic(
            core = missingLibrary,
            deviceAbi = "armeabi-v7a",
            libraryPath = "/data/app/dev.stonedmodder.colosseum/lib/armeabi-v7a/libsms_port.so",
            metadataPath = "/data/user/0/dev.stonedmodder.colosseum/files/native-core/port.json",
            chosenGameId = "GC6E01"
        )
        assertEquals("The native port is not installed", diagnostic.title)
        assertTrue(diagnostic.sentence.contains("libsms_port.so"))
        assertEquals("armeabi-v7a", diagnostic.deviceAbi)
        assertEquals("armeabi-v7a", diagnostic.expectedAbi)
        assertTrue(diagnostic.expectedLibrary.endsWith("libsms_port.so"))
        assertTrue(diagnostic.expectedMetadata.endsWith("port.json"))
        assertTrue(diagnostic.steps.isNotEmpty())
        diagnostic.steps.forEach { step ->
            assertFalse("step must not mention an emulator: $step", step.lowercase().contains("emulator"))
        }
    }

    @Test
    fun `each missing reason has its own steps`() {
        val reasons = MissingReason.values()
        val texts = reasons.map { reason ->
            coreDiagnostic(
                core = NativeCore.Missing(reason),
                deviceAbi = "armeabi-v7a",
                libraryPath = null,
                metadataPath = null,
                chosenGameId = null
            ).steps.joinToString(" ")
        }
        // No two reasons share the same advice: a generic paragraph would defeat the point.
        assertEquals(reasons.size, texts.toSet().size)
    }

    @Test
    fun `a core built for another disc is a mismatch with both ids named`() {
        val installed = NativeCore.Installed(
            path = "/data/app/lib/armeabi-v7a/libsms_port.so",
            buildId = "build-42",
            discId = "GXXE01"
        )
        val diagnostic = coreDiagnostic(installed, "armeabi-v7a", null, null, "GC6E01")
        assertEquals("This core was built for another disc", diagnostic.title)
        assertTrue(diagnostic.sentence.contains("GXXE01"))
        assertTrue(diagnostic.sentence.contains("GC6E01"))
    }

    // Readiness -------------------------------------------------------------------------------

    @Test
    fun `an empty launcher is blocked on the disc and says so`() {
        val rows = readinessRows(LauncherState())
        assertEquals("Disc", rows.first().label)
        assertEquals(ReadinessState.BLOCKED, rows.first().state)
        assertTrue(rows.first { it.label == "Native port" }.state == ReadinessState.BLOCKED)
        // Textures and models never block Play.
        assertFalse(rows.first { it.label == "HD textures" }.required)
        assertFalse(rows.first { it.label == "HD models" }.required)
    }

    @Test
    fun `a fully set up launcher has nothing blocked and reports the pack and models`() {
        val state = LauncherState(
            disc = disc(),
            staged = StagedDisc("/x/disc.iso", 1_459_978_240, "GC6E01", 1_760_000_000_000),
            nativeCore = NativeCore.Installed("/x/libsms_port.so", "build-42", "GC6E01"),
            textures = TextureState(
                installed = true,
                version = "2026.11.03",
                enabled = true,
                bytes = 1_993_416_270,
                verified = true
            )
        )
        val rows = readinessRows(state)
        assertEquals(0, rows.count { it.state == ReadinessState.BLOCKED })
        assertTrue(rows.first { it.label == "HD textures" }.value.contains("2026.11.03"))
        assertTrue(rows.first { it.label == "HD models" }.value.contains("On"))
    }

    @Test
    fun `an installed but switched-off texture pack is optional, not missing`() {
        val state = LauncherState(
            textures = TextureState(installed = true, enabled = false, bytes = 1_993_416_270)
        )
        val row = readinessRows(state).first { it.label == "HD textures" }
        assertEquals(ReadinessState.OPTIONAL, row.state)
        assertTrue(row.value.contains("switched off"))
    }

    @Test
    fun `a core built for another disc blocks the port row`() {
        val state = LauncherState(
            disc = disc(),
            staged = StagedDisc("/x/disc.iso", 1_459_978_240, "GC6E01", 0),
            nativeCore = NativeCore.Installed("/x/libsms_port.so", "build-42", "GXXE01")
        )
        val row = readinessRows(state).first { it.label == "Native port" }
        assertEquals(ReadinessState.BLOCKED, row.state)
        assertTrue(row.value.contains("GXXE01"))
    }
}
