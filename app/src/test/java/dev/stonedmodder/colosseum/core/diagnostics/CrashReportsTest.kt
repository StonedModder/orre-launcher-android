package dev.stonedmodder.colosseum.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Choosing the newest crash out of a log dump, and the text a player shares. */
class CrashReportsTest {

    private val crashA = "12-01 15:00:00.000  100  100 E Colosseum: " +
        "crash: signal 11 at 0x1000 pc=0x2000 in first_frame+0x10"
    private val crashB = "12-01 15:10:00.000  100  100 E Colosseum: " +
        "crash: signal 6 at 0x3000 pc=0x4000 in second_frame+0x20"

    @Test
    fun `the newest crash wins`() {
        val lines = listOf("I/Colosseum: start", crashA, "I/Colosseum: running", crashB, "backtrace 0")
        val report = CrashReports.latest(lines, now = 42)!!
        assertEquals("second_frame", report.signal.symbol)
        assertEquals(6, report.signal.signal)
        assertEquals(42L, report.capturedAt)
    }

    @Test
    fun `an empty or crash-free log yields no report`() {
        assertNull(CrashReports.latest(emptyList<String>()))
        assertNull(CrashReports.latest(listOf("I/Colosseum: all good", "I/Other: hi")))
    }

    @Test
    fun `lines from another tag are ignored`() {
        val foreign = "12-01 15:10:00.000  100  100 E SomethingElse: " +
            "crash: signal 11 at 0x1 pc=0x2 in other+0x3"
        assertNull(CrashReports.latest(listOf(foreign), tag = "Colosseum"))
        // With no tag filter it is still a crash line.
        assertNotNull(CrashReports.latest(listOf(foreign), tag = ""))
    }

    @Test
    fun `context spans a few lines before and the backtrace after`() {
        val before = (1..10).map { "before $it" }
        val after = (1..100).map { "after $it" }
        val lines = before + crashA + after
        val report = CrashReports.latest(lines)!!

        // Four lines before, up to forty after, plus the marker itself.
        assertEquals(45, report.context.size)
        assertTrue(report.context.contains("before 10"))
        assertTrue(report.context.contains("before 7"))
        assertTrue(report.context.contains(crashA))
        assertTrue(report.context.contains("after 40"))
        assertTrue(!report.context.contains("after 41"))
    }

    @Test
    fun `context is clamped at the start of the buffer`() {
        val lines = listOf(crashA)
        val report = CrashReports.latest(lines)!!
        assertEquals(1, report.context.size)
        assertEquals(crashA, report.context.single())
    }

    @Test
    fun `the raw line is preserved exactly`() {
        val report = CrashReports.latest(listOf(crashA))!!
        assertEquals(crashA, report.rawLine)
    }

    @Test
    fun `share text names the signal, address and location`() {
        val report = CrashReports.latest(listOf(crashA))!!
        val text = report.shareText(launcherVersion = "0.2.0")
        assertTrue(text.contains("Colosseum launcher crash report"))
        assertTrue(text.contains("Launcher: 0.2.0"))
        assertTrue(text.contains("SIGSEGV (11) in first_frame+0x10"))
        assertTrue(text.contains("0x1000"))
        assertTrue(text.contains("0x2000"))
        assertTrue(text.contains(crashA))
    }

    @Test
    fun `a source is read once and its dump is used`() {
        var calls = 0
        val source = object : CrashLogSource {
            override fun dump(): List<String> {
                calls++
                return listOf(crashB)
            }
        }
        val report = CrashReports.latest(source)!!
        assertEquals(1, calls)
        assertEquals("second_frame", report.signal.symbol)
    }
}
