/*
 * Collecting the last native crash and handing it to the player.
 *
 * A native crash on Android leaves no file for the app to read: the kernel writes a tombstone the
 * app cannot open, and the crash's own words go to logcat. So "crash reports" here means: read the
 * crash buffer, find the newest `crash:` line the core printed, keep the lines around it as
 * context, and let the player copy or share that as one block of text. No file is invented, and a
 * report is only ever what logcat actually held.
 *
 * [CrashReports.latest] over a list of lines is pure and unit-tested; [LogcatCrashSource] is the
 * one part that touches the device.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import java.util.concurrent.TimeUnit

/** The newest crash the core logged, with enough surrounding output to be useful on its own. */
data class CrashReport(
    val signal: CrashSignal,
    /** The exact `crash:` line, so a reader can see nothing was paraphrased. */
    val rawLine: String,
    /** Lines around the crash marker: a few before, the backtrace after. */
    val context: List<String>,
    /** Which logcat buffer this came from, for the header. */
    val buffer: String = "crash",
    val capturedAt: Long = 0
) {
    /**
     * The text a player shares.
     *
     * Plain, copy-pasteable and self-describing: what it is, the parsed signal line, then the raw
     * log around it. It deliberately carries no device identifiers beyond what logcat itself
     * printed, because a support paste should not leak more than the crash.
     */
    fun shareText(launcherVersion: String? = null): String = buildString {
        appendLine("Colosseum launcher crash report")
        if (!launcherVersion.isNullOrBlank()) appendLine("Launcher: $launcherVersion")
        appendLine("Signal: ${signal.summary}")
        appendLine("Address: ${signal.address}  PC: ${signal.pc}")
        appendLine("Location: ${signal.location}")
        appendLine()
        appendLine("--- logcat (${buffer}) ---")
        context.forEach { appendLine(it) }
    }
}

/** Where a crash log comes from. Injected so the selection logic can be tested without a device. */
interface CrashLogSource {
    /** The buffer's lines, oldest first. Never throws; a failure is an empty list. */
    fun dump(): List<String>
}

/** The device's own logcat, read once per call. */
class LogcatCrashSource(
    private val tag: String = DEFAULT_TAG,
    private val maxLines: Int = DEFAULT_MAX_LINES
) : CrashLogSource {

    override fun dump(): List<String> = try {
        val process = ProcessBuilder(
            "logcat", "-d", "-b", "crash", "-b", "main", "-t", maxLines.toString()
        ).redirectErrorStream(true).start()
        val lines = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
        process.waitFor(2, TimeUnit.SECONDS)
        process.destroy()
        lines
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        const val DEFAULT_TAG = "Colosseum"
        const val DEFAULT_MAX_LINES = 600
    }
}

/** Finds the newest crash in a log dump. */
object CrashReports {

    private const val CONTEXT_BEFORE = 4
    private const val CONTEXT_AFTER = 40

    /**
     * The newest `crash:` line from [source] for [tag], or null when there is none.
     *
     * [tag] filters the buffer to the core's own output; an empty tag accepts any line, which is
     * what the crash buffer needs on a device that drops the tag column.
     */
    fun latest(source: CrashLogSource, tag: String = LogcatCrashSource.DEFAULT_TAG): CrashReport? =
        latest(source.dump(), tag)

    /** Pure overload: selects from [lines] without touching the device. */
    fun latest(
        lines: List<String>,
        tag: String = LogcatCrashSource.DEFAULT_TAG,
        now: Long = System.currentTimeMillis()
    ): CrashReport? {
        val index = (lines.indices).reversed().firstOrNull { i ->
            val line = lines[i]
            (tag.isEmpty() || line.contains(tag)) && CrashSignal.parse(line) != null
        } ?: return null
        val signal = CrashSignal.parse(lines[index]) ?: return null
        val start = (index - CONTEXT_BEFORE).coerceAtLeast(0)
        val end = (index + CONTEXT_AFTER + 1).coerceAtMost(lines.size)
        return CrashReport(
            signal = signal,
            rawLine = lines[index].trim(),
            context = lines.subList(start, end).map { it.trimEnd() },
            capturedAt = now
        )
    }
}
