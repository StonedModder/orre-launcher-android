package dev.stonedmodder.colosseum.core.install

import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.launch.FileSystemNativeCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The install flow, end to end on the JVM: what a header says, what a refusal says, what lands on
 * disk and what survives a rebuild of everything above it.
 */
class NativeCoreInstallerTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val coreDir by lazy { File(temporary.root, "native-core") }

    private fun installer(expectedGameId: String = NativeCoreInstaller.SUPPORTED_GAME_ID) =
        NativeCoreInstaller(coreDir, expectedGameId, clock = { 1_700_000_000_000L })

    private fun locator() = FileSystemNativeCore(
        coreDir = coreDir,
        nativeLibraryDir = null,
        abi = "arm64-v8a"
    )

    // Fixtures ---------------------------------------------------------------

    /**
     * The 20 bytes the launcher reads, plus padding: magic, class, data encoding and `e_machine`.
     * Everything after `e_machine` is irrelevant to the check, so it is left zero.
     */
    private fun elf(machine: Int = ElfAbi.AARCH64, bits: Int = 2, endian: Int = 1): ByteArray {
        val bytes = ByteArray(64)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = bits.toByte()
        bytes[5] = endian.toByte()
        bytes[6] = 1
        bytes[18] = (machine and 0xFF).toByte()
        bytes[19] = ((machine ushr 8) and 0xFF).toByte()
        return bytes
    }

    private fun library(name: String = "libsms_port.so", bytes: ByteArray = elf()): File =
        File(temporary.newFolder(), name).apply { writeBytes(bytes) }

    private fun metadata(gameId: String = "GC6E01", buildId: String = "2026-11-09-abc") =
        """
        {"gameId":"$gameId","buildId":"$buildId","abi":"arm64-v8a","version":"0.7.2"}
        """.trimIndent()

    private fun archive(name: String, entries: Map<String, ByteArray>): File {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((entryName, bytes) in entries) {
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return File(temporary.newFolder(), name).apply { writeBytes(out.toByteArray()) }
    }

    private fun installed(outcome: InstallOutcome): InstalledCore {
        assertTrue("expected an install, got $outcome", outcome is InstallOutcome.Installed)
        return (outcome as InstallOutcome.Installed).core
    }

    private fun refused(outcome: InstallOutcome): InstallOutcome.Refused {
        assertTrue("expected a refusal, got $outcome", outcome is InstallOutcome.Refused)
        return outcome as InstallOutcome.Refused
    }

    // Accept ----------------------------------------------------------------

    @Test
    fun `a valid aarch64 ELF is installed and becomes the active core`() {
        val outcome = installer().install(library())

        val core = installed(outcome)
        assertEquals("arm64-v8a", core.abi)
        assertEquals("GC6E01", core.gameId)
        assertTrue(core.active)
        // No port.json in this bundle: the identity is the library's own hash, not an invented one.
        assertTrue(core.buildId.startsWith("sha256:"))
        assertTrue(File(core.path).isFile)
        assertTrue(core.path.startsWith(coreDir.absolutePath))
        assertTrue(core.path.endsWith("/libsms_port.so"))
    }

    @Test
    fun `an archive's port json supplies the build id and version`() {
        val bundle = archive(
            "sms-port.zip",
            mapOf(
                "sms-port/libsms_port.so" to elf(),
                "sms-port/port.json" to metadata(buildId = "2026-11-09-abc").toByteArray()
            )
        )

        val core = installed(installer().install(bundle))

        assertEquals("2026-11-09-abc", core.buildId)
        assertEquals("0.7.2", core.version)
        assertEquals("GC6E01", core.gameId)
        assertEquals(NativeCore.Installed(core.path, "2026-11-09-abc", "GC6E01"), locator().discover())
    }

    // Refusals --------------------------------------------------------------

    @Test
    fun `an x86_64 ELF is refused and the message names the ABI`() {
        val refusal = refused(installer().install(library(bytes = elf(machine = 0x3E))))

        assertEquals(NativeCoreInstaller.CODE_WRONG_ABI, refusal.code)
        assertTrue(refusal.message.contains("x86_64"))
        assertTrue(refusal.message.contains("AArch64"))
        assertTrue(installer().list().isEmpty())
    }

    @Test
    fun `a non-ELF file is refused`() {
        val refusal = refused(installer().install(library(bytes = "not a library at all".toByteArray())))

        assertEquals(NativeCoreInstaller.CODE_NOT_ELF, refusal.code)
        assertEquals(CoreInstallMessages.NOT_ELF, refusal.message)
        assertTrue(installer().list().isEmpty())
    }

    @Test
    fun `a 32-bit ARM ELF is accepted because the app's own core is 32-bit`() {
        // The app declares armeabi-v7a and the port's structures are ILP32, so EM_ARM/ELFCLASS32
        // is a core this build can load. Refusing it here contradicted the loader.
        val core = installed(installer().install(library(bytes = elf(machine = ElfAbi.ARM32, bits = 1))))

        assertTrue(File(core.path).isFile)
        assertEquals("GC6E01", core.gameId)
    }

    @Test
    fun `an AArch64 header declaring 32-bit class is refused`() {
        val refusal = refused(installer().install(library(bytes = elf(machine = ElfAbi.AARCH64, bits = 1))))

        assertEquals(NativeCoreInstaller.CODE_WRONG_ABI, refusal.code)
        assertEquals(CoreInstallMessages.WRONG_CLASS, refusal.message)
        assertTrue(installer().list().isEmpty())
    }

    @Test
    fun `a zip whose port json names another game is refused`() {
        val bundle = archive(
            "other-game.zip",
            mapOf(
                "libsms_port.so" to elf(),
                "port.json" to metadata(gameId = "GC7E01").toByteArray()
            )
        )

        val refusal = refused(installer().install(bundle))

        assertEquals(NativeCoreInstaller.CODE_WRONG_GAME, refusal.code)
        assertTrue(refusal.message.contains("GC7E01"))
        assertTrue(refusal.message.contains("GC6E01"))
        assertNull(installer().active())
    }

    @Test
    fun `a zip whose port json claims another ABI is refused`() {
        val bundle = archive(
            "wrong-abi.zip",
            mapOf(
                "libsms_port.so" to elf(),
                "port.json" to """{"gameId":"GC6E01","buildId":"b1","abi":"x86_64"}""".toByteArray()
            )
        )

        val refusal = refused(installer().install(bundle))
        assertEquals(NativeCoreInstaller.CODE_WRONG_ABI, refusal.code)
        assertTrue(refusal.message.contains("x86_64"))
    }

    @Test
    fun `a zip without the library is refused`() {
        val bundle = archive(
            "no-library.zip",
            mapOf(
                "README.txt" to "this build has no core".toByteArray(),
                "port.json" to metadata().toByteArray()
            )
        )

        val refusal = refused(installer().install(bundle))

        assertEquals(NativeCoreInstaller.CODE_NO_LIBRARY, refusal.code)
        assertEquals(CoreInstallMessages.NO_LIBRARY, refusal.message)
        assertTrue(installer().list().isEmpty())
    }

    @Test
    fun `an archive with unreadable port json is refused rather than guessed at`() {
        val bundle = archive(
            "bad-json.zip",
            mapOf(
                "libsms_port.so" to elf(),
                "port.json" to "{ buildId: nope".toByteArray()
            )
        )

        val refusal = refused(installer().install(bundle))
        assertEquals(NativeCoreInstaller.CODE_METADATA_UNREADABLE, refusal.code)
    }

    @Test
    fun `a file named zip that is not an archive is refused`() {
        val notReallyAZip = File(temporary.newFolder(), "sms-port.zip")
            .apply { writeText("PK is the closest this gets to an archive") }

        val refusal = refused(installer().install(notReallyAZip))

        assertEquals(NativeCoreInstaller.CODE_UNREADABLE, refusal.code)
        assertEquals(CoreInstallMessages.UNREADABLE_ARCHIVE, refusal.message)
        assertTrue(installer().list().isEmpty())
    }

    @Test
    fun `a file shorter than an ELF header is refused`() {
        val refusal = refused(installer().install(library(bytes = byteArrayOf(0x7F, 'E'.code.toByte()))))

        assertEquals(NativeCoreInstaller.CODE_NOT_ELF, refusal.code)
        assertEquals(CoreInstallMessages.NOT_ELF, refusal.message)
    }

    // Removal and persistence -----------------------------------------------

    @Test
    fun `removing the active core clears the installed state`() {
        val core = installed(installer().install(library()))
        assertTrue(locator().discover() is NativeCore.Installed)

        assertTrue(installer().remove(core.id))

        assertTrue(installer().list().isEmpty())
        assertNull(installer().active())
        assertFalse(File(core.path).exists())
        assertEquals(MissingReason.METADATA_ABSENT, (locator().discover() as NativeCore.Missing).reason)
        assertFalse(installer().remove(core.id))
    }

    @Test
    fun `an installed core survives a rebuild of the installer and the locator`() {
        val core = installed(installer().install(library(bytes = elf())))

        // A fresh process: new installer, new locator, same filesDir.
        val rebuiltInstaller = NativeCoreInstaller(coreDir)
        val rebuiltLocator = FileSystemNativeCore(coreDir, nativeLibraryDir = null, abi = "arm64-v8a")

        assertEquals(core.id, rebuiltInstaller.active()?.id)
        assertEquals(core.buildId, rebuiltInstaller.active()?.buildId)
        val discovered = rebuiltLocator.discover()
        assertTrue(discovered is NativeCore.Installed)
        discovered as NativeCore.Installed
        assertEquals(core.buildId, discovered.buildId)
        assertEquals("GC6E01", discovered.discId)
        assertEquals(core.path, discovered.path)
    }

    @Test
    fun `installing a second core leaves exactly one active`() {
        val first = installed(installer().install(library()))
        val second = installed(
            installer().install(
                library(bytes = elf().also { it[40] = 7 })
            )
        )

        val all = installer().list()
        assertEquals(2, all.size)
        assertEquals(1, all.count { it.active })
        assertEquals(second.id, installer().active()?.id)
        assertEquals(second.buildId, locator().discover().let { (it as NativeCore.Installed).buildId })

        // The older core can be switched back to, and is then the one Play would start.
        assertTrue(installer().setActive(first.id))
        assertEquals(first.id, installer().active()?.id)
        assertEquals(first.buildId, (locator().discover() as NativeCore.Installed).buildId)
    }

    @Test
    fun `installing the same bundle twice replaces its folder instead of duplicating it`() {
        val bundle = archive("sms-port.zip", mapOf("libsms_port.so" to elf(), "port.json" to metadata().toByteArray()))

        val first = installed(installer().install(bundle))
        val again = installed(installer().install(bundle))

        assertEquals(first.id, again.id)
        assertEquals(1, installer().list().size)
        assertNotNull(installer().active())
    }

    @Test
    fun `the installed library is byte-identical to the one in the archive`() {
        val bytes = elf()
        bytes[33] = 0x5A
        val bundle = archive("sms-port.zip", mapOf("libsms_port.so" to bytes))

        val core = installed(installer().install(bundle))

        assertTrue(File(core.path).readBytes().contentEquals(bytes))
        assertEquals(NativeCoreInstaller.sha256(File(core.path)), core.sha256)
    }
}
