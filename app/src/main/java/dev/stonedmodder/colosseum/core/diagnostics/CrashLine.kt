/*
 * The one line — or block of lines — the native port writes when it dies.
 *
 * Desktop (`host/crash.c`) prints one self-contained line:
 *
 *     crash: signal 11 at 0x7f3a2b10 pc=0x0001a2c4 in colo_gx_draw+0x58
 *
 * Android (`host/android_crash.c`) prints a different grammar under the same tag
 * `Colosseum`:
 *
 *     crash: SIGSEGV (bad memory access) at 0x0000007F3A2B10: colo_gx_draw+0x58
 *     crash: pc    0x0000007F12345678  module base 0x0000007F00000000  module+0x12345678
 *     crash: fault 0x0000000000000008  (si_addr)
 *     crash: game panic: assert failed  [memcard.c:412]
 *
 * 0.0.4 only knew the desktop grammar. Every real Android crash therefore matched
 * nothing, and Diagnostics reported "No native crash in this session's log" while
 * logcat held a full register dump. This file accepts both.
 *
 * Pure Kotlin — no Android, no logcat — so the grammar is tested on the JVM against
 * real and malformed lines alike.
 */

package dev.stonedmodder.colosseum.core.diagnostics

/** A parsed crash. Addresses keep the exact hex spelling the core printed. */
data class CrashSignal(
    /** POSIX signal number, e.g. 11 for SIGSEGV. 0 means "not a signal" (game panic). */
    val signal: Int,
    /** Faulting address as printed, e.g. `0x7f3a2b10`. Empty when the line has none. */
    val address: String,
    /** Program counter as printed, e.g. `0x0001a2c4`. Empty when the line has none. */
    val pc: String,
    /** Nearest symbol, e.g. `colo_gx_draw`. Empty when the line has none. */
    val symbol: String,
    /** Byte offset inside [symbol], e.g. `0x58`. Empty when the line has none. */
    val offset: String,
    /** Free-form reason when the line is a panic or an unparsed signal name. */
    val reason: String = ""
) {
    /** The signal's usual name, or `signal N` when it is not one this table knows. */
    val signalName: String
        get() = when {
            signal == 0 && reason.isNotEmpty() -> "panic"
            else -> SIGNALS[signal] ?: if (signal == 0) "crash" else "signal $signal"
        }

    /** The sentence a player can act on. */
    val summary: String
        get() = when {
            location.isNotEmpty() && signal != 0 -> "$signalName ($signal) in $location"
            location.isNotEmpty() -> "$signalName in $location"
            reason.isNotEmpty() && signal != 0 -> "$signalName ($signal): $reason"
            reason.isNotEmpty() -> reason
            signal != 0 -> "$signalName ($signal)"
            else -> "crash"
        }

    /** `colo_gx_draw+0x58`, or empty when neither half is known. */
    val location: String
        get() = when {
            symbol.isNotEmpty() && offset.isNotEmpty() -> "$symbol+$offset"
            symbol.isNotEmpty() -> symbol
            else -> ""
        }

    companion object {
        /**
         * Desktop: `crash: signal <n> at <addr> pc=<pc> in <symbol>+<offset>`.
         *
         * Anchored at `crash:` rather than at the start of the line, because logcat prefixes every
         * line with a date, a pid and the tag.
         */
        private val DESKTOP = Regex(
            """crash:\s*signal\s+(\d{1,3})\s+at\s+(0x[0-9a-fA-F]+|\d+)\s+""" +
                """pc=(0x[0-9a-fA-F]+|\d+)\s+in\s+([^\s+]+)\+(\S+)"""
        )

        /**
         * Android fault line:
         *   `crash: SIGSEGV (bad memory access) at 0xADDR: description`
         *   `crash: SIGSEGV (bad memory access) at 0xADDR`
         * Description may be `symbol+offset`, a free-form phrase, or absent.
         */
        private val ANDROID_FAULT = Regex(
            """crash:\s*(SIG[A-Z]+|\w+)\s*(?:\(([^)]*)\))?\s+at\s+(0x[0-9a-fA-F]+|\d+)""" +
                """(?:\s*:\s*(.+))?$"""
        )

        /**
         * Android pc line (arm64):
         *   `crash: pc    0xPC  module base 0xBASE  module+0xOFF`
         * armv7:
         *   `crash: pc    0xPC  symbol (module+0xOFF)`
         *   `crash: pc    0xPC  symbol`
         */
        private val ANDROID_PC = Regex(
            """crash:\s*pc\s+(0x[0-9a-fA-F]+|\d+)(?:\s+(.+))?$"""
        )

        /** Android fault address alone: `crash: fault 0xADDR  (si_addr)`. */
        private val ANDROID_FAULT_ONLY = Regex(
            """crash:\s*fault\s+(0x[0-9a-fA-F]+|\d+)"""
        )

        /** Game panic: `crash: game panic: message  [file:line]`. */
        private val ANDROID_PANIC = Regex(
            """crash:\s*game panic:\s*(.+)"""
        )

        /** Generic `crash: <anything>` — accepted so a free-form message still surfaces. */
        private val ANDROID_ANY = Regex("""crash:\s+(.+)""")

        private val SYMBOL_OFFSET = Regex("""^([^\s+]+)\+(0x[0-9a-fA-F]+|\d+)$""")
        private val MODULE_OFFSET = Regex("""module\+(0x[0-9a-fA-F]+|\d+)""")
        private val ARMV7_PC_TAIL = Regex("""^(\S+)\s+\(module\+(0x[0-9a-fA-F]+|\d+)\)""")

        /**
         * Parses one logcat line, or returns null when it is not a crash line.
         *
         * A line that starts `crash:` but is truncated in a way that cannot be acted on
         * (desktop grammar missing pc/symbol) is *not* half-accepted for the desktop form.
         * Android lines are looser because the real handler spreads the facts across several
         * lines — [CrashReports.latest] joins them.
         */
        fun parse(line: String): CrashSignal? {
            DESKTOP.find(line)?.let { match ->
                val signal = match.groupValues[1].toIntOrNull() ?: return null
                val address = match.groupValues[2]
                val pc = match.groupValues[3]
                val symbol = match.groupValues[4]
                val offset = match.groupValues[5]
                if (symbol.isEmpty() || offset.isEmpty()) return null
                return CrashSignal(signal, address, pc, symbol, offset)
            }

            ANDROID_PANIC.find(line)?.let { match ->
                return CrashSignal(
                    signal = 0,
                    address = "",
                    pc = "",
                    symbol = "",
                    offset = "",
                    reason = match.groupValues[1].trim()
                )
            }

            ANDROID_FAULT.find(line)?.let { match ->
                val name = match.groupValues[1]
                // Skip lines that are register dumps (`crash: pc …`, `crash: x0 …`) — those are
                // handled below or ignored as context.
                if (name.equals("pc", ignoreCase = true) ||
                    name.equals("sp", ignoreCase = true) ||
                    name.equals("lr", ignoreCase = true) ||
                    name.equals("fault", ignoreCase = true) ||
                    name.matches(Regex("""x\d+|r\d+""", RegexOption.IGNORE_CASE))
                ) {
                    // fall through
                } else {
                    val detail = match.groupValues[2]
                    val address = match.groupValues[3]
                    val tail = match.groupValues[4].trim()
                    val (symbol, offset) = splitSymbolOffset(tail)
                    val reason = when {
                        detail.isNotEmpty() && symbol.isEmpty() && tail.isNotEmpty() ->
                            "$detail: $tail"
                        detail.isNotEmpty() -> detail
                        symbol.isEmpty() && tail.isNotEmpty() -> tail
                        else -> ""
                    }
                    return CrashSignal(
                        signal = signalNumber(name),
                        address = address,
                        pc = "",
                        symbol = if (symbol == "NULL") "" else symbol,
                        offset = offset,
                        reason = reason
                    )
                }
            }

            ANDROID_PC.find(line)?.let { match ->
                val pc = match.groupValues[1]
                val tail = match.groupValues[2].trim()
                val armv7 = ARMV7_PC_TAIL.find(tail)
                if (armv7 != null) {
                    return CrashSignal(
                        signal = 0,
                        address = "",
                        pc = pc,
                        symbol = armv7.groupValues[1],
                        offset = armv7.groupValues[2]
                    )
                }
                val moduleOff = MODULE_OFFSET.find(tail)?.groupValues?.get(1).orEmpty()
                if (moduleOff.isNotEmpty()) {
                    return CrashSignal(
                        signal = 0,
                        address = "",
                        pc = pc,
                        symbol = "module",
                        offset = moduleOff
                    )
                }
                if (tail.isNotEmpty()) {
                    val (symbol, offset) = splitSymbolOffset(tail)
                    return CrashSignal(0, "", pc, symbol, offset, reason = if (symbol.isEmpty()) tail else "")
                }
                return CrashSignal(0, "", pc, "", "")
            }

            ANDROID_FAULT_ONLY.find(line)?.let { match ->
                return CrashSignal(0, match.groupValues[1], "", "", "")
            }

            // Last resort: any `crash: …` line is still a crash marker so CrashReports can
            // keep the surrounding block — but not a half-formed desktop line. Those stay null
            // so a truncated `crash: signal 11 at 0x…` is never half-accepted as a free-form
            // message (CrashLineTest locks that contract).
            ANDROID_ANY.find(line)?.let { match ->
                val body = match.groupValues[1].trim()
                if (body.isEmpty()) return null
                if (body.startsWith("signal ")) return null
                // Register dump lines (`crash: x0  0x…`) are context, not the head of a report.
                if (body.matches(Regex("""(?:x\d+|r\d+|sp|lr|cpsr)\b.*""", RegexOption.IGNORE_CASE))) {
                    return null
                }
                return CrashSignal(0, "", "", "", "", reason = body)
            }

            return null
        }

        /**
         * Merges facts from several Android crash lines into one record.
         *
         * The Android handler prints the fault, then pc/sp/lr/regs as separate `crash:` lines.
         * A report that only kept the first would lose the PC; a report that only kept the last
         * would lose the signal. This is the join.
         */
        fun merge(parts: List<CrashSignal>): CrashSignal? {
            if (parts.isEmpty()) return null
            var signal = 0
            var address = ""
            var pc = ""
            var symbol = ""
            var offset = ""
            var reason = ""
            for (p in parts) {
                if (p.signal != 0 && signal == 0) signal = p.signal
                if (p.address.isNotEmpty()) address = p.address
                if (p.pc.isNotEmpty()) pc = p.pc
                if (p.symbol.isNotEmpty() && p.symbol != "module") {
                    symbol = p.symbol
                    if (p.offset.isNotEmpty()) offset = p.offset
                } else if (p.symbol == "module" && symbol.isEmpty()) {
                    symbol = p.symbol
                    if (p.offset.isNotEmpty()) offset = p.offset
                } else if (p.offset.isNotEmpty() && offset.isEmpty()) {
                    offset = p.offset
                }
                if (p.reason.isNotEmpty() && reason.isEmpty()) reason = p.reason
            }
            return CrashSignal(signal, address, pc, symbol, offset, reason)
        }

        private fun splitSymbolOffset(tail: String): Pair<String, String> {
            if (tail.isEmpty()) return "" to ""
            SYMBOL_OFFSET.find(tail.trim())?.let {
                return it.groupValues[1] to it.groupValues[2]
            }
            return "" to ""
        }

        private fun signalNumber(name: String): Int = when (name.uppercase()) {
            "SIGILL" -> 4
            "SIGTRAP" -> 5
            "SIGABRT", "ABORT" -> 6
            "SIGBUS" -> 7
            "SIGFPE" -> 8
            "SIGKILL" -> 9
            "SIGSEGV" -> 11
            "SIGTERM" -> 15
            else -> name.toIntOrNull() ?: 0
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
