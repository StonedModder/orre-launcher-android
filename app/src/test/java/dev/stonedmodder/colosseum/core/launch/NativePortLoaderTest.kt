package dev.stonedmodder.colosseum.core.launch

import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Loading `libsms_port.so`: success is quiet, every failure names ABI and path. */
class NativePortLoaderTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val installed by lazy {
        NativeCore.Installed(path = aarch64Library().absolutePath, buildId = "b1")
    }

    /** A file the loader would accept: the ELF header the check actually reads. */
    private fun aarch64Library(machine: Int = 0xB7): File {
        val bytes = ByteArray(64)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2
        bytes[5] = 1
        bytes[6] = 1
        bytes[18] = (machine and 0xFF).toByte()
        bytes[19] = ((machine ushr 8) and 0xFF).toByte()
        return File(temporary.newFolder(), "libsms_port.so").apply { writeBytes(bytes) }
    }

    @Test
    fun `an installed core loads the port symbol`() {
        var loaded: String? = null
        val boot = NativePortLoader.load(
            core = installed,
            deviceAbi = "arm64-v8a",
            expectedLibraryPath = installed.path,
            load = { loaded = it }
        )
        assertEquals(PortBoot.Running, boot)
        assertEquals("sms_port", loaded)
    }

    @Test
    fun `an x86_64 library is refused before the loader is called`() {
        val foreign = NativeCore.Installed(path = aarch64Library(machine = 0x3E).absolutePath, buildId = "b2")
        var called = false
        val boot = NativePortLoader.load(
            core = foreign,
            deviceAbi = "arm64-v8a",
            expectedLibraryPath = foreign.path,
            load = { called = true }
        )

        assertTrue(boot is PortBoot.Failed)
        boot as PortBoot.Failed
        assertTrue(boot.detail.contains("x86_64"))
        assertTrue(boot.detail.contains("arm64-v8a"))
        assertEquals(false, called)
    }

    @Test
    fun `a file that is not an ELF is refused before the loader is called`() {
        val fake = File(temporary.newFolder(), "libsms_port.so").apply { writeText("not a library") }
        var called = false
        val boot = NativePortLoader.load(
            core = NativeCore.Installed(path = fake.absolutePath, buildId = "b3"),
            deviceAbi = "arm64-v8a",
            expectedLibraryPath = fake.absolutePath,
            load = { called = true }
        )

        assertTrue(boot is PortBoot.Failed)
        assertTrue((boot as PortBoot.Failed).detail.contains("not an ELF"))
        assertEquals(false, called)
    }

    @Test
    fun `a missing library is a diagnostic with ABI and path`() {
        var called = false
        val boot = NativePortLoader.load(
            core = installed,
            deviceAbi = "arm64-v8a",
            expectedLibraryPath = installed.path,
            load = { called = true; throw UnsatisfiedLinkError("dlopen failed") }
        )
        assertTrue(boot is PortBoot.Failed)
        boot as PortBoot.Failed
        assertTrue(boot.detail.contains("arm64-v8a"))
        assertTrue(boot.detail.contains(installed.path))
        assertTrue(boot.detail.contains("libsms_port.so"))
        assertTrue(called)
    }

    @Test
    fun `a missing core never calls the loader and still names the ABI`() {
        var called = false
        val boot = NativePortLoader.load(
            core = NativeCore.Missing(MissingReason.METADATA_ABSENT),
            deviceAbi = "x86_64",
            expectedLibraryPath = "/data/app/lib/x86_64/libsms_port.so",
            load = { called = true }
        )
        assertTrue(boot is PortBoot.Failed)
        boot as PortBoot.Failed
        assertTrue(boot.detail.contains("x86_64"))
        assertTrue(boot.detail.contains("/data/app/lib/x86_64/libsms_port.so"))
        assertEquals(false, called)
    }
}
