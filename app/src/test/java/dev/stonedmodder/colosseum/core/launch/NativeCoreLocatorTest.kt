package dev.stonedmodder.colosseum.core.launch

import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The native core is found in exactly two places, and its absence is a named state. */
class NativeCoreLocatorTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private fun locator(library: Boolean, metadata: String?): FileSystemNativeCore {
        val coreDir = File(temporary.root, "native-core").apply { mkdirs() }
        val libDir = File(temporary.root, "lib").apply { mkdirs() }
        if (library) File(libDir, FileSystemNativeCore.LIBRARY_NAME).writeText("not a real shared object")
        metadata?.let { File(coreDir, FileSystemNativeCore.METADATA_NAME).writeText(it) }
        return FileSystemNativeCore(coreDir, libDir, "arm64-v8a")
    }

    @Test
    fun `a library and its metadata are an installed core`() {
        val libDir = File(temporary.root, "lib")
        val core = locator(
            library = true,
            metadata = """{"buildId":"2026-11-01-abcd","discId":"GC6E01"}"""
        ).discover()

        assertTrue(core is NativeCore.Installed)
        core as NativeCore.Installed
        assertEquals("2026-11-01-abcd", core.buildId)
        assertEquals("GC6E01", core.discId)
        assertEquals(File(libDir, FileSystemNativeCore.LIBRARY_NAME).absolutePath, core.path)
    }

    @Test
    fun `a core without a disc id is still installed`() {
        val core = locator(library = true, metadata = """{"buildId":"b1"}""").discover()
        assertTrue(core is NativeCore.Installed)
        assertEquals(null, (core as NativeCore.Installed).discId)
    }

    @Test
    fun `missing metadata is missing, even when the library is there`() {
        val core = locator(library = true, metadata = null).discover()
        assertEquals(
            NativeCore.Missing(MissingReason.METADATA_ABSENT, File(temporary.root, "native-core/port.json").absolutePath),
            core
        )
    }

    @Test
    fun `metadata without a build id cannot claim an installed core`() {
        val core = locator(library = true, metadata = """{"discId":"GC6E01"}""").discover()
        assertTrue(core is NativeCore.Missing)
        assertEquals(MissingReason.BUILD_ID_ABSENT, (core as NativeCore.Missing).reason)
    }

    @Test
    fun `metadata without its library is missing`() {
        val core = locator(library = false, metadata = """{"buildId":"b1"}""").discover()
        assertTrue(core is NativeCore.Missing)
        assertEquals(MissingReason.LIBRARY_ABSENT, (core as NativeCore.Missing).reason)
    }

    @Test
    fun `unreadable metadata is reported, not thrown`() {
        val core = locator(library = true, metadata = "{ not json").discover()
        assertTrue(core is NativeCore.Missing)
        assertEquals(MissingReason.METADATA_UNREADABLE, (core as NativeCore.Missing).reason)
    }
}
