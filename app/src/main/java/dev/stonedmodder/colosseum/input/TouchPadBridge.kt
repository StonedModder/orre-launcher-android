package dev.stonedmodder.colosseum.input

import java.io.File
import java.util.Locale
import kotlin.math.round

/**
 * The one seam between the overlay and whatever consumes the pad.
 *
 * The native port will read a file (see [JsonLineTouchPadBridge] and `docs/TOUCH-PAD.md`), but the
 * overlay only ever calls [push]. A test double, a JNI writer or a socket can be swapped in without
 * touching the composable.
 */
interface TouchPadBridge {
    /** Publishes the latest complete pad state. Must be cheap; the overlay calls it per change. */
    fun push(state: PadState)
}

/**
 * The wire format: one compact JSON object per line, three decimals, buttons as a bitmask.
 *
 * ```json
 * {"v":1,"x":0.000,"y":0.000,"btn":0,"t":1731180000000}
 * ```
 *
 * `btn` is a decimal integer bitmask (see the table in `docs/TOUCH-PAD.md`); decimal rather than
 * hex so the native reader is a plain integer parse, not a string decode.
 *
 * Kept separate from the file writer so the exact bytes can be asserted in a JVM test. The reader
 * on the native side only has to keep the last newline-terminated line; nothing here is
 * pretty-printed and nothing is locale-dependent ([Locale.ROOT]), so a device set to a
 * comma-decimal language writes the same bytes as every other.
 */
object PadWire {
    const val VERSION = 1

    fun line(state: PadState, timestampMs: Long): String = buildString {
        append("{\"v\":").append(VERSION)
        append(",\"x\":").append(wireAxis(state.stickX))
        append(",\"y\":").append(wireAxis(state.stickY))
        append(",\"btn\":").append(state.buttons and 0xFFF)
        append(",\"t\":").append(timestampMs)
        append('}')
    }
}

/**
 * Writes [PadWire.line] to [file], replacing it on every push.
 *
 * Why a whole-file replace rather than appending: the reader wants the *current* state, not a
 * history — a stale button must not survive a crash. The write goes to a sibling `.tmp` and is then
 * renamed onto the target, so a reader polling the file never opens a half-written line (rename is
 * atomic within one filesystem). If the rename is refused for any reason the direct write is still
 * a complete one-line file, just without that guarantee.
 */
class JsonLineTouchPadBridge(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis
) : TouchPadBridge {

    override fun push(state: PadState) {
        val line = PadWire.line(state, clock()) + "\n"
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, file.name + ".tmp")
        try {
            tmp.writeText(line)
            if (tmp.renameTo(file)) return
        } catch (_: Exception) {
            // Fall through to the direct write: a pad event must never throw into composition.
        }
        runCatching { file.writeText(line) }
        runCatching { if (tmp.exists()) tmp.delete() }
    }
}
