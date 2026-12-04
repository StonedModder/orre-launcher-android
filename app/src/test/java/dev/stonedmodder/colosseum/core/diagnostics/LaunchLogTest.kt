package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.NativeCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The launch vocabulary.
 *
 * The wording is the product here: a player who presses Play and gets nothing back opens the log
 * (or pastes it into a report), and these are the sentences they read. Each one names the stage it
 * belongs to, so "which step stopped" is answerable from the text alone.
 */
class LaunchLogTest {

    private val core = NativeCore.Installed(
        path = "/data/app/~~abc/pkg/lib/arm64/libsms_port.so",
        buildId = "v0.1.0+gc6e01",
        discId = "GC6E01"
    )

    @Test
    fun `requesting a core names the build, the disc and the abi`() {
        val line = LaunchMessages.requestingCore("GC6E01", "v0.1.0+gc6e01", "arm64-v8a")
        assertTrue(line.startsWith("Launch: requesting native-core build v0.1.0+gc6e01"))
        assertTrue(line.contains("disc GC6E01"))
        assertTrue(line.contains("arm64-v8a"))
    }

    @Test
    fun `requesting a core from an installed core still names the build`() {
        val line = LaunchMessages.requestingCore("GC6E01", core)
        assertTrue(line.contains("v0.1.0+gc6e01"))
        assertTrue(line.contains("GC6E01"))
        assertTrue(line.contains("libsms_port.so"))
    }

    @Test
    fun `an unreadable disc is named as such, not left blank`() {
        val line = LaunchMessages.requestingCore(null, "build-1", null)
        assertTrue(line.contains("an unreadable disc"))
        assertTrue(line.contains("unknown ABI"))
    }

    @Test
    fun `the missing-window line carries the wait and the two likely reasons`() {
        val line = LaunchMessages.noWindow(8_000)
        assertTrue(line.startsWith("Launch: no game window appeared within 8 s."))
        assertTrue(line.contains("refused to load") || line.contains("finished before it drew"))
    }

    @Test
    fun `seconds are rounded to a tenth`() {
        assertEquals("0 s", LaunchMessages.seconds(0))
        assertEquals("8 s", LaunchMessages.seconds(8_000))
        assertEquals("1.5 s", LaunchMessages.seconds(1_500))
        assertEquals("12.3 s", LaunchMessages.seconds(12_345))
    }

    @Test
    fun `a refusal names its route and repeats the repository's sentence`() {
        val line = LaunchMessages.refused(
            LaunchResult(ok = false, route = "core-missing", message = "No native core is installed.")
        )
        assertTrue(line.contains("route: core-missing"))
        assertTrue(line.contains("No native core is installed."))

        val bare = LaunchMessages.refused(LaunchResult(ok = false, route = "no-disc"))
        assertTrue(bare.contains("route: no-disc"))
        assertTrue(bare.endsWith(")."))
    }

    @Test
    fun `a trace writes every stage, at the level that matches it`() {
        val written = mutableListOf<Pair<LogLevel, String>>()
        val trace = LaunchTrace { level, text -> written += level to text }

        trace.coreRequested("GC6E01", core, "arm64-v8a")
        trace.activityStarting("GC6E01")
        trace.activityReturned()
        trace.windowMissing(8_000)
        trace.running()

        assertEquals(
            listOf(LogLevel.INFO, LogLevel.INFO, LogLevel.DEBUG, LogLevel.ERROR, LogLevel.INFO),
            written.map { it.first }
        )
        assertTrue(written[0].second.contains("requesting native-core build"))
        assertTrue(written[1].second.contains("startActivity sent"))
        assertTrue(written[2].second.contains("startActivity returned"))
        assertTrue(written[3].second.contains("no game window appeared"))
        assertTrue(written[4].second.contains("control panel"))
    }

    @Test
    fun `a core built for another disc is a warning, not a silent start`() {
        val other = core.copy(discId = "GXXE01")
        val written = mutableListOf<Pair<LogLevel, String>>()
        LaunchTrace { level, text -> written += level to text }
            .coreRequested("GC6E01", other, "arm64-v8a")

        assertEquals(LogLevel.WARN, written.single().first)
        assertTrue(written.single().second.contains("built for GXXE01"))
    }

    @Test
    fun `result routes a successful launch to running and a failed one to refused`() {
        val written = mutableListOf<Pair<LogLevel, String>>()
        val trace = LaunchTrace { level, text -> written += level to text }

        trace.result(LaunchResult(ok = true, route = "native-core"))
        trace.result(LaunchResult(ok = false, route = "launch-failed", message = "no window"))

        assertEquals(2, written.size)
        assertTrue(written[0].second.contains("control panel"))
        assertEquals(LogLevel.WARN, written[1].first)
        assertTrue(written[1].second.contains("launch-failed"))
    }
}