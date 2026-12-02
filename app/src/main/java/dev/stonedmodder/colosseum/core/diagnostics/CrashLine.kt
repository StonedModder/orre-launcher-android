/*
 * The one line the native port writes when it dies.
 *
 * The core's fault handler prints, under logcat tag `Colosseum`:
 *
 *     crash: signal 11 at 0x7f3a2b10 pc=0x0001a2c4 in colo_gx_draw+0x58
 *
 * That line is the whole crash report: signal number, faulting data address, program counter,
 * and the symbol plus byte offset the PC falls in. This file turns it into a record. It is pure
 * Kotlin — no Android, no logcat — so the grammar can be tested on the JVM against real and
 * malformed lines alike.
 */

package dev.stonedmodder.colosseum.core.diagnostics

/** A parsed `crash:` line. [address] and [pc] keep the exact hex spelling the core printed. */
data class CrashSignal(
    /** POSIX signal number, e.g. 11 for SIGSEGV. */
    val signal: Int,
    /** Faulting address as printed, e.g. `0x7f3a2b10`. */
    val address: String,
    /** Program counter as printed, e.g. `0x0001a2c4`. */
    val pc: String,
    /** Nearest symbol, e.g. `colo_gx_draw`. */
    val symbol: String,
    /** Byte offset inside [symbol], e.g. `0x58`. */
    val offset: String
) {
    /** The signal's usual name, or `signal N` when it is not one this table knows. */
    val signalName: String get() = SIGNALS[signal] ?: "signal $signal"

    /** `SIGSEGV (11) in colo_gx_draw+0x58` — the sentence a player can act on. */
    val summary: String get() = "$signalName ($signal) in $symbol+$offset"

    /** `colo_gx_draw+0x58` — the location string on its own. */
    val location: String get() = "$symbol+$offset"

    companion object {
        /**
         * `crash: signal <n> at <addr> pc=<pc> in <symbol>+<offset>`.
         *
         * Anchored at `crash:` rather than at the start of the line, because logcat prefixes every
         * line with a date, a pid and the tag. Addresses are accepted as `0x…` hex or bare decimal;
         * the offset is whatever follows `+` with no whitespace, because a symbol can contain `::`
         * and `.` but never a space.
         */
        private val GRAMMAR = Regex(
            """crash:\s*signal\s+(\d{1,3})\s+at\s+(0x[0-9a-fA-F]+|\d+)\s+""" +
                """pc=(0x[0-9a-fA-F]+|\d+)\s+in\s+([^\s+]+)\+(\S+)"""
        )

        /**
         * Parses one logcat line, or returns null when it is not a crash line.
         *
         * A line that starts `crash:` but is truncated (`crash: signal 11 at 0x1234` with no pc,
         * or `in` with no `+offset`) is *not* half-accepted: a partial record would put a wrong
         * symbol in front of the player. Null means "this line is not a crash record".
         */
        fun parse(line: String): CrashSignal? {
            val match = GRAMMAR.find(line) ?: return null
            val signal = match.groupValues[1].toIntOrNull() ?: return null
            val address = match.groupValues[2]
            val pc = match.groupValues[3]
            val symbol = match.groupValues[4]
            val offset = match.groupValues[5]
            if (symbol.isEmpty() || offset.isEmpty()) return null
            return CrashSignal(signal, address, pc, symbol, offset)
        }

        private val SIGNALS = mapOf(
            4 to "SIGILL",
            5 to "SIGTRAP",
            6 to "SIGABRT",
            7 to "SIGBUS",
            8 to "SIGFPE",
            9 to "SIGKILL",
            11 to "SIGSEGV",
            15 to "SIGTERM"
        )
    }
}
