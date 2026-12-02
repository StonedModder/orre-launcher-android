package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.StagedDisc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the About screen resolves the version block from a launcher snapshot. */
class AboutInfoTest {

    private val disc = DiscInfo(
        uri = "content://disc",
        displayName = "colosseum.iso",
        format = DiscFormat.ISO,
        gameId = "GC6E01",
        revision = 0,
        title = "Pokemon Colosseum",
        sizeBytes = 1_351_000_000L,
        supported = true
    )

    private val staged = StagedDisc(
        path = "/data/user/0/app/files/disc.iso",
        bytes = 1_351_000_000L,
        gameId = "GC6E01",
        verifiedAt = 1
    )

    private val shipped = CoreFile("/apk/lib/arm/libsms_port.so", 0x2000, 0x3000)

    @Test
    fun `an installed core reports its own id and path`() {
        val state = LauncherState(
            nativeCore = NativeCore.Installed("/files/cores/a/libsms_port.so", "v0.1.0+gc6e01", "GC6E01"),
            appVersion = "0.2.0"
        )

        val info = AboutInfo.of(state, deviceAbi = "armeabi-v7a", shippedCore = shipped)

        assertEquals("0.2.0", info.launcherVersion)
        assertEquals("v0.1.0+gc6e01", info.coreBuildId)
        assertEquals("/files/cores/a/libsms_port.so", info.corePath)
        assertTrue(info.coreInstalled)
        assertFalse(info.coreDerived)
        assertEquals("armeabi-v7a", info.deviceAbi)
    }

    @Test
    fun `with no installed core the shipped library supplies a derived id`() {
        val state = LauncherState(nativeCore = NativeCore.Missing(MissingReason.METADATA_ABSENT))

        val info = AboutInfo.of(state, deviceAbi = "armeabi-v7a", shippedCore = shipped)

        assertEquals(CoreVersion.shippedBuildId(0x2000, 0x3000), info.coreBuildId)
        assertEquals("/apk/lib/arm/libsms_port.so", info.corePath)
        assertFalse(info.coreInstalled)
        assertTrue(info.coreDerived)
        assertTrue(info.hasCoreId)
    }

    @Test
    fun `no core and no shipped library leaves the id unset`() {
        val state = LauncherState(nativeCore = NativeCore.Missing(MissingReason.LIBRARY_ABSENT))

        val info = AboutInfo.of(state, deviceAbi = "unknown", shippedCore = null)

        assertNull(info.coreBuildId)
        assertNull(info.corePath)
        assertFalse(info.coreInstalled)
        assertFalse(info.coreDerived)
        assertFalse(info.hasCoreId)
    }

    @Test
    fun `disc identity, size and staged state are carried through`() {
        val state = LauncherState(disc = disc, staged = staged, appVersion = "0.2.0")

        val info = AboutInfo.of(state, deviceAbi = "armeabi-v7a", shippedCore = null)

        assertEquals("GC6E01", info.gameId)
        assertEquals("Pokemon Colosseum", info.discTitle)
        assertEquals(0, info.discRevision)
        assertEquals("Disc image", info.discFormat)
        assertEquals(1_351_000_000L, info.discSizeBytes)
        assertTrue(info.discStaged)
    }

    @Test
    fun `a chosen disc that was not copied is reported as not staged`() {
        val state = LauncherState(disc = disc, staged = null)

        val info = AboutInfo.of(state, deviceAbi = "armeabi-v7a", shippedCore = null)

        assertEquals("GC6E01", info.gameId)
        assertFalse(info.discStaged)
    }

    @Test
    fun `an empty snapshot has no game and no core`() {
        val info = AboutInfo.of(LauncherState(), deviceAbi = "unknown", shippedCore = null)

        assertEquals("", info.launcherVersion)
        assertNull(info.gameId)
        assertNull(info.discTitle)
        assertEquals(0L, info.discSizeBytes)
        assertFalse(info.discStaged)
    }
}
