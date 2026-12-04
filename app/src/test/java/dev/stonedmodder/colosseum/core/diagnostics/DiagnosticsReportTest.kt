package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.StartPage
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.core.WideScreenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The support report, asserted as text.
 *
 * These tests are the contract with whoever reads a report: every section named here must be
 * present, no absolute path may survive, and the log must arrive in the order it was written.
 */
class DiagnosticsReportTest {

    private val facts = DiagnosticsFacts(
        appName = "Orre Launcher",
        appVersion = "0.0.3-debug",
        versionCode = 3,
        buildType = "debug",
        manufacturer = "AYN",
        model = "Thor",
        androidRelease = "13",
        sdkInt = 33,
        supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        displayWidthPx = 1920,
        displayHeightPx = 1080,
        displayDensityDpi = 420,
        displayRefreshHz = 60f
    )

    private val disc = DiscInfo(
        uri = "content://com.android.providers.media.documents/document/1234",
        displayName = "pokemon-colosseum.iso",
        format = DiscFormat.ISO,
        gameId = "GC6E01",
        revision = 0,
        title = "Pokémon Colosseum",
        sizeBytes = 1_459_978_240,
        neededBytes = 1_459_978_240,
        supported = true
    )

    private val staged = StagedDisc(
        path = "/data/user/0/dev.stonedmodder.colosseum.debug/files/discs/disc.iso",
        bytes = 1_459_978_240,
        gameId = "GC6E01",
        verifiedAt = 1_764_787_100_000
    )

    private val core = NativeCore.Installed(
        path = "/data/app/~~abc/dev.stonedmodder.colosseum.debug-xyz/lib/arm64/libsms_port.so",
        buildId = "v0.1.0+gc6e01",
        discId = "GC6E01"
    )

    private val settings = Settings(
        theme = ThemeMode.LIGHT,
        uiScale = 1.25f,
        secondScreenMode = SecondScreenMode.STATUS,
        wideScreen = WideScreenMode.WIDE,
        lastPage = StartPage.SAVES,
        showLog = true,
        keepAwake = false,
        showAdvanced = true
    )

    private val state = LauncherState(
        disc = disc,
        staged = staged,
        nativeCore = core,
        textures = TextureState(installed = true, version = "2026.11.03", bytes = 1_993_416_270, enabled = true),
        settings = settings,
        appVersion = "0.0.3-debug"
    )

    private val log = listOf(
        LogLine(1_764_787_200_000, LogLevel.INFO, "first: disc staged at /data/user/0/dev.stonedmodder.colosseum.debug/files/discs/disc.iso"),
        LogLine(1_764_787_201_500, LogLevel.DEBUG, "second: startActivity returned"),
        LogLine(1_764_787_209_000, LogLevel.ERROR, "third: no window")
    )

    private val launch = LaunchResult(ok = false, route = "launch-failed", message = "no window")

    private fun report(
        state: LauncherState = this.state,
        crash: CrashReport? = null,
        log: List<LogLine> = this.log,
        lastLaunch: LaunchResult? = launch,
        redact: Boolean = true
    ): String = DiagnosticsReport.build(
        facts = facts,
        state = state,
        lastLaunch = lastLaunch,
        crash = crash,
        log = log,
        generatedAt = 1_764_787_210_000,
        redact = redact
    )

    // -- sections -----------------------------------------------------------------------------

    @Test
    fun `every section appears, in the documented order`() {
        val text = report()
        var cursor = -1
        DiagnosticsReport.SECTIONS.forEach { section ->
            val heading = if (section == "Event log") "== Event log (" else "== $section =="
            val at = text.indexOf(heading)
            assertTrue("missing section: $section\n$text", at >= 0)
            assertTrue("section out of order: $section", at > cursor)
            cursor = at
        }
        // The header explains how to submit before any section starts.
        assertTrue(text.startsWith(DiagnosticsReport.TITLE))
        assertTrue(text.contains("HOW TO SUBMIT"))
        assertTrue(text.indexOf("HOW TO SUBMIT") < text.indexOf("== App =="))
    }

    @Test
    fun `app, device and display facts are reported`() {
        val text = report()
        assertTrue(text.contains("version: 0.0.3-debug"))
        assertTrue(text.contains("version code: 3"))
        assertTrue(text.contains("build type: debug"))
        assertTrue(text.contains("manufacturer: AYN"))
        assertTrue(text.contains("model: Thor"))
        assertTrue(text.contains("Android 13 (SDK 33)"))
        assertTrue(text.contains("supported ABIs: arm64-v8a, armeabi-v7a"))
        assertTrue(text.contains("size: 1920x1080 px"))
        assertTrue(text.contains("density: 420 dpi"))
        assertTrue(text.contains("refresh: 60.0 Hz"))
    }

    @Test
    fun `disc identity is reported without its document URI`() {
        val text = report()
        assertTrue(text.contains("title: Pokémon Colosseum"))
        assertTrue(text.contains("game id: GC6E01"))
        assertTrue(text.contains("revision: 0"))
        assertTrue(text.contains("format: Disc image"))
        assertTrue(text.contains("size: 1.4 GB"))
        assertTrue(text.contains("supported: yes"))
        assertFalse(text.contains("content://"))
        assertFalse(text.contains("pokemon-colosseum.iso"))
    }

    @Test
    fun `the staged copy reports size and file name, never the directory`() {
        val text = report()
        assertTrue(text.contains("file name: disc.iso"))
        assertTrue(text.contains("game id: GC6E01"))
        assertTrue(text.contains("verified at: "))
        // The copy is not on the test machine's filesystem, so the honest answer is "missing" —
        // what matters is that the answer is stated rather than guessed.
        assertTrue(text.contains("file intact: no — the copy is missing"))
    }

    @Test
    fun `the native core reports build id, abi and library name`() {
        val text = report()
        assertTrue(text.contains("state: installed"))
        assertTrue(text.contains("build id: v0.1.0+gc6e01"))
        assertTrue(text.contains("built for disc: GC6E01"))
        assertTrue(text.contains("library: libsms_port.so"))
        assertTrue(text.contains("accepts chosen disc: yes (GC6E01)"))
    }

    @Test
    fun `settings are snapshotted in full`() {
        val text = report()
        assertTrue(text.contains("theme: LIGHT"))
        assertTrue(text.contains("ui scale: 1.25"))
        assertTrue(text.contains("second screen: STATUS"))
        assertTrue(text.contains("wide screen: WIDE"))
        assertTrue(text.contains("start page: SAVES"))
        assertTrue(text.contains("log console: shown"))
        assertTrue(text.contains("advanced settings: shown"))
        assertTrue(text.contains("keep awake: no"))
        assertTrue(text.contains("HD textures: 2026.11.03"))
    }

    @Test
    fun `the last launch route and message are reported`() {
        val text = report()
        assertTrue(text.contains("route: launch-failed"))
        assertTrue(text.contains("result: refused"))
        assertTrue(text.contains("message: no window"))
    }

    @Test
    fun `a session with no launch says so instead of leaving the section blank`() {
        val text = report(lastLaunch = null)
        assertTrue(text.contains("Play has not been pressed in this session."))
    }

    // -- crash --------------------------------------------------------------------------------

    @Test
    fun `no crash renders cleanly and is not an error`() {
        val text = report(crash = null)
        assertTrue(text.contains("No native crash in logcat or the on-device crash cache."))
        assertFalse(text.contains("SIGSEGV"))
        assertFalse(text.contains("program counter"))
    }

    @Test
    fun `a crash is reported with its signal, location and raw log context`() {
        val raw = "12-03 19:20:00.123  4321  4321 I Colosseum: crash: signal 11 at 0x7f3a2b10 " +
            "pc=0x0001a2c4 in colo_gx_draw+0x58"
        val crash = CrashReports.latest(
            listOf(
                "12-03 19:19:59.000  4321  4321 I Colosseum: entering gx init",
                raw,
                "12-03 19:20:01.000  4321  4321 I Colosseum: backtrace unavailable"
            ),
            tag = "Colosseum",
            now = 1_764_787_205_000
        )
        val text = report(crash = crash)
        assertTrue(text.contains("signal: SIGSEGV (11)"))
        assertTrue(text.contains("location: colo_gx_draw+0x58"))
        assertTrue(text.contains("fault address: 0x7f3a2b10"))
        assertTrue(text.contains("program counter: 0x0001a2c4"))
        assertTrue(text.contains("backtrace unavailable"))
    }

    // -- log ----------------------------------------------------------------------------------

    @Test
    fun `the log ring buffer is included in order with level and time`() {
        val text = report()
        assertTrue(text.contains("== Event log (3 lines) =="))
        val first = text.indexOf("first: disc staged")
        val second = text.indexOf("second: startActivity returned")
        val third = text.indexOf("third: no window")
        assertTrue("log order preserved", first in 0 until second)
        assertTrue("log order preserved", second in 0 until third)
        assertTrue(text.contains("INFO  first: disc staged"))
        assertTrue(text.contains("DEBUG second: startActivity returned"))
        assertTrue(text.contains("ERROR third: no window"))
        // Time of day from the line's own timestamp, UTC.
        assertTrue(text.contains("18:40:01.500"))
    }

    @Test
    fun `an empty log says it is empty rather than showing nothing`() {
        val text = report(log = emptyList())
        assertTrue(text.contains("== Event log (0 lines) =="))
        assertTrue(text.contains("(empty"))
    }

    // -- redaction ----------------------------------------------------------------------------

    @Test
    fun `no absolute path survives into the report`() {
        val text = report()
        assertFalse("an absolute path leaked:\n$text", text.contains("/data/"))
        assertFalse("a home path leaked", text.contains("/storage/"))
        assertFalse("an account folder leaked", text.contains("dev.stonedmodder.colosseum.debug/files"))
        // The absolute-path grammar, applied to the finished text, finds nothing.
        val absolute = Regex("""(?<![\w:/.\-])/(?:[\w.@+~%\-]+/)*[\w.@+~%\-]+""")
        assertFalse("absolute path found: ${absolute.find(text)?.value}", absolute.containsMatchIn(text))
    }

    @Test
    fun `paths inside log lines are redacted too`() {
        val noisy = listOf(
            LogLine(1_764_787_200_000, LogLevel.INFO, "Staging /data/user/0/dev.stonedmodder.colosseum.debug/files/discs/disc.iso"),
            LogLine(1_764_787_201_000, LogLevel.WARN, "core at /data/app/~~abc/pkg-xyz/lib/arm64/libsms_port.so is for GXXE01")
        )
        val text = report(log = noisy)
        assertFalse(text.contains("/data/"))
        assertTrue(text.contains("Staging disc.iso"))
        assertTrue(text.contains("core at libsms_port.so is for GXXE01"))
    }

    @Test
    fun `redaction removes paths but keeps basenames and trailing punctuation`() {
        assertEquals("disc.iso", DiagnosticsReport.redactPath("/data/user/0/app/files/discs/disc.iso"))
        assertEquals("libsms_port.so", DiagnosticsReport.redactPath("/data/app/x/lib/arm64/libsms_port.so"))
        assertEquals("plain.name", DiagnosticsReport.redactPath("plain.name"))
        assertNull(DiagnosticsReport.redactPath(null))
        assertNull(DiagnosticsReport.redactPath("   "))

        assertEquals("at libsms_port.so.", DiagnosticsReport.redactPaths("at /data/app/x/libsms_port.so."))
        assertEquals("(see disc.iso)", DiagnosticsReport.redactPaths("(see /a/b/disc.iso)"))
        // A URI is not a filesystem path and is left alone.
        assertEquals("content://disc/1", DiagnosticsReport.redactPaths("content://disc/1"))
        assertEquals("https://example.com/a/b", DiagnosticsReport.redactPaths("https://example.com/a/b"))
        // A relative fragment in prose is not an absolute path either.
        assertEquals("and/or", DiagnosticsReport.redactPaths("and/or"))
    }

    @Test
    fun `the unredacted report proves the redaction was doing the work`() {
        val raw = report(redact = false)
        assertTrue(raw.contains("/data/user/0/"))
        assertNotEquals(raw, report(redact = true))
    }

    // -- edge cases ---------------------------------------------------------------------------

    @Test
    fun `a launcher with nothing chosen still produces a complete report`() {
        val text = report(state = LauncherState(appVersion = "0.0.3-debug"), lastLaunch = null, log = emptyList())
        assertTrue(text.contains("No disc chosen."))
        assertTrue(text.contains("No verified copy"))
        assertTrue(text.contains("state: missing"))
        // Every section is still there: a report with holes is not a report.
        DiagnosticsReport.SECTIONS.forEach { section ->
            assertTrue("missing $section", text.contains("== $section"))
        }
    }

    @Test
    fun `the report is deterministic for a fixed snapshot and timestamp`() {
        assertEquals(report(), report())
        assertTrue(report().contains("Generated: 2025-12-03 18:40:10 UTC"))
    }
}