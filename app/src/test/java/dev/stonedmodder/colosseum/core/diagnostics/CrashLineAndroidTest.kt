package dev.stonedmodder.colosseum.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Android fault handler (`host/android_crash.c`) prints a different grammar from the desktop
 * one (`host/crash.c`), and 0.0.4's parser only knew the desktop grammar.
 *
 * Desktop:
 *
 *     crash: signal 11 at 0x7f3a2b10 pc=0x0001a2c4 in colo_gx_draw+0x58
 *
 * Android:
 *
 *     crash: SIGSEGV (bad memory access) at 0x0000007F3A2B10: colo_gx_draw+0x58
 *     crash: pc    0x0000007F12345678  module base 0x0000007F00000000  module+0x12345678
 *     crash: fault 0x0000000000000008  (si_addr)
 *
 * Every real Android crash therefore matched nothing and Diagnostics reported "No native crash in
 * this session's log" — the report said the app had nothing, when the core had printed a full
 * register dump. These are the real line shapes from that file.
 */
class CrashLineAndroidTest {

    private fun line(text: String) = "12-04 02:35:46.776  4321  4321 E Colosseum: $text"

    @Test
    fun `parses the android fault line with a symbol`() {
        val signal = CrashSignal.parse(line("crash: SIGSEGV (bad memory access) at 0x0000007F3A2B10: colo_gx_draw+0x58"))

        assertNotNull(signal)
        assertEquals(11, signal!!.signal)
        assertEquals("SIGSEGV", signal.signalName)
        assertEquals("0x0000007F3A2B10", signal.address)
        assertEquals("colo_gx_draw", signal.symbol)
        assertEquals("0x58", signal.offset)
    }

    @Test
    fun `parses the android fault line when the address has no symbol`() {
        val signal = CrashSignal.parse(line("crash: SIGSEGV (bad memory access) at 0x0000000000000008: NULL"))

        assertNotNull(signal)
        assertEquals(11, signal!!.signal)
        assertEquals("0x0000000000000008", signal.address)
        // No symbol means no symbol: it must not invent one.
        assertTrue(signal.symbol.isEmpty() || signal.symbol == "NULL")
    }

    @Test
    fun `parses the android pc line with a module offset`() {
        val signal = CrashSignal.parse(line("crash: pc    0x0000007F12345678  module base 0x0000007F00000000  module+0x12345678"))

        assertNotNull(signal)
        assertEquals("0x0000007F12345678", signal!!.pc)
        assertEquals("module", signal.symbol)
        assertEquals("0x12345678", signal.offset)
    }

    @Test
    fun `parses the armv7 pc line that names a symbol`() {
        val signal = CrashSignal.parse(line("crash: pc    0x7A123456  colo_gx_draw (module+0x0001234)"))

        assertNotNull(signal)
        assertEquals("0x7A123456", signal!!.pc)
        assertEquals("colo_gx_draw", signal.symbol)
        assertEquals("0x0001234", signal.offset)
    }

    @Test
    fun `parses a game panic line`() {
        val signal = CrashSignal.parse(line("crash: game panic: assert failed  [memcard.c:412]"))

        assertNotNull(signal)
        // A panic is not a signal; it must still be recognised as a crash rather than dropped.
        assertTrue(signal!!.signal == 0 || signal.signal == 6)
        assertTrue(signal.summary.isNotEmpty())
    }

    @Test
    fun `the fault line and its pc line join into one record`() {
        val block = listOf(
            line("crash: SIGSEGV (bad memory access) at 0x0000007F3A2B10: colo_gx_draw+0x58"),
            line("crash: pc    0x0000007F12345678  module base 0x0000007F00000000  module+0x12345678"),
            line("crash: sp    0x0000007FFFFFF000"),
            line("crash: fault 0x0000000000000008  (si_addr)")
        )

        val report = CrashReports.latest(block)

        assertNotNull(report)
        assertEquals(11, report!!.signal.signal)
        assertEquals("0x0000007F12345678", report.signal.pc)
        assertEquals("0x0000000000000008", report.signal.address)
    }

    @Test
    fun `a crash-free log still yields nothing`() {
        assertNull(CrashReports.latest(listOf(line("Launch: window check after 103 ms"), line("game-verified"))))
    }
}
