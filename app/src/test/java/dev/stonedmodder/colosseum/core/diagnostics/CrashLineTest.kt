package dev.stonedmodder.colosseum.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The `crash:` grammar, including the lines that must not be half-accepted. */
class CrashLineTest {

    @Test
    fun `parses a crash line with a logcat prefix`() {
        val line = "12-01 15:04:22.123  4321  4321 E Colosseum: " +
            "crash: signal 11 at 0x7f3a2b10 pc=0x0001a2c4 in colo_gx_draw+0x58"

        val signal = CrashSignal.parse(line)!!

        assertEquals(11, signal.signal)
        assertEquals("SIGSEGV", signal.signalName)
        assertEquals("0x7f3a2b10", signal.address)
        assertEquals("0x0001a2c4", signal.pc)
        assertEquals("colo_gx_draw", signal.symbol)
        assertEquals("0x58", signal.offset)
        assertEquals("colo_gx_draw+0x58", signal.location)
        assertEquals("SIGSEGV (11) in colo_gx_draw+0x58", signal.summary)
    }

    @Test
    fun `accepts a bare line with no logcat prefix`() {
        val signal = CrashSignal.parse("crash: signal 6 at 0xdeadbeef pc=0x1 in abort+0x10")!!
        assertEquals(6, signal.signal)
        assertEquals("SIGABRT", signal.signalName)
        assertEquals("abort", signal.symbol)
    }

    @Test
    fun `accepts decimal addresses and a decimal offset`() {
        val signal = CrashSignal.parse("crash: signal 7 at 1234567 pc=99 in bus_handler+42")!!
        assertEquals("1234567", signal.address)
        assertEquals("99", signal.pc)
        assertEquals("42", signal.offset)
    }

    @Test
    fun `keeps a C++-qualified symbol intact`() {
        val signal = CrashSignal.parse(
            "crash: signal 11 at 0x10 pc=0x20 in colo::gx::DrawManager::flush+0x4"
        )!!
        assertEquals("colo::gx::DrawManager::flush", signal.symbol)
        assertEquals("0x4", signal.offset)
    }

    @Test
    fun `an unknown signal number still parses`() {
        val signal = CrashSignal.parse("crash: signal 31 at 0x1 pc=0x2 in handler+0x3")!!
        assertEquals(31, signal.signal)
        assertEquals("signal 31", signal.signalName)
    }

    @Test
    fun `a line with no crash marker is not a crash`() {
        assertNull(CrashSignal.parse("I/Colosseum: frame 1200 drawn"))
        assertNull(CrashSignal.parse(""))
    }

    @Test
    fun `a truncated line without a program counter is rejected`() {
        // The address is there but pc= is missing: a record here would name the wrong location.
        assertNull(CrashSignal.parse("crash: signal 11 at 0x7f3a2b10"))
    }

    @Test
    fun `a line without the in-symbol clause is rejected`() {
        assertNull(CrashSignal.parse("crash: signal 11 at 0x7f3a2b10 pc=0x0001a2c4"))
    }

    @Test
    fun `a symbol with no offset is rejected`() {
        assertNull(CrashSignal.parse("crash: signal 11 at 0x10 pc=0x20 in colo_gx_draw"))
    }

    @Test
    fun `a non-numeric signal is rejected`() {
        assertNull(CrashSignal.parse("crash: signal SIGSEGV at 0x10 pc=0x20 in f+0x1"))
    }

    @Test
    fun `text after the offset does not break the parse`() {
        val signal = CrashSignal.parse(
            "crash: signal 11 at 0x10 pc=0x20 in f+0x1 (faulting thread 3)"
        )!!
        assertEquals("0x1", signal.offset)
        assertEquals("f", signal.symbol)
    }
}
