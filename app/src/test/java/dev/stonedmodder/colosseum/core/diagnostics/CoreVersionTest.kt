package dev.stonedmodder.colosseum.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The shipped core's derived build id, and the file facts it is derived from. */
class CoreVersionTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `the id is size and mtime in hex, prefixed shipped-`() {
        // Matches AppContainer's "%x-%x".format(length, lastModified()).
        assertEquals("shipped-1234-5678", CoreVersion.shippedBuildId(0x1234, 0x5678))
        assertEquals("shipped-a-0", CoreVersion.shippedBuildId(10, 0))
    }

    @Test
    fun `a zero size still formats, so a truncated file is visible`() {
        assertEquals("shipped-0-0", CoreVersion.shippedBuildId(0, 0))
    }

    @Test
    fun `derived ids are recognised and metadata ids are not`() {
        assertTrue(CoreVersion.isDerived("shipped-1f-2a"))
        assertFalse(CoreVersion.isDerived("v0.1.0+gc6e01"))
        assertFalse(CoreVersion.isDerived(null))
    }

    @Test
    fun `a real file reports its size and mtime`() {
        val file = File(temporary.root, "libsms_port.so")
        file.writeBytes(ByteArray(16) { it.toByte() })
        file.setLastModified(1_700_000_000_000)

        val core = CoreFile.of(file)!!

        assertEquals(file.absolutePath, core.path)
        assertEquals(16L, core.sizeBytes)
        assertEquals(1_700_000_000_000L, core.modifiedMillis)
        assertEquals(
            CoreVersion.shippedBuildId(16L, 1_700_000_000_000L),
            core.derivedBuildId
        )
    }

    @Test
    fun `a missing file is null`() {
        assertNull(CoreFile.of(null))
        assertNull(CoreFile.of(File(temporary.root, "absent.so")))
    }

    @Test
    fun `an empty file is null because it cannot identify a build`() {
        val empty = File(temporary.root, "empty.so")
        empty.writeBytes(ByteArray(0))
        assertNull(CoreFile.of(empty))
    }
}
