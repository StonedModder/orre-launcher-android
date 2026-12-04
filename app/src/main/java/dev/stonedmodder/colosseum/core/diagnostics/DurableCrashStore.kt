/*
 * Keep the last native crash across process death.
 *
 * A native crash ends the process (`_exit` in host/android_crash.c). The in-memory EventLog dies
 * with it, and logcat can rotate before the player opens Diagnostics. Writing the crash block the
 * moment we can still read it means the next cold start still has something to show.
 *
 * The file is plain logcat lines — the same shape [CrashReports.latest] already consumes — so there
 * is no second grammar to keep in sync.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import java.io.File

/** On-disk cache of the last crash block pulled out of logcat. */
class DurableCrashStore(
    private val directory: File,
    private val fileName: String = FILE_NAME
) {
    private val file: File get() = File(directory, fileName)

    /** Persist the raw context lines of a crash report. Overwrites any previous crash. */
    fun save(report: CrashReport) {
        if (!directory.isDirectory && !directory.mkdirs()) return
        val body = buildString {
            appendLine("# Orre last-native-crash")
            appendLine("# capturedAt=${report.capturedAt}")
            appendLine("# raw=${report.rawLine}")
            report.context.forEach { appendLine(it) }
        }
        runCatching {
            val part = File(directory, "$fileName.part")
            part.writeText(body)
            if (file.exists()) file.delete()
            if (!part.renameTo(file)) {
                file.writeText(body)
                part.delete()
            }
        }
    }

    /** A [CrashLogSource] that reads the cached file, or empty when none has been saved. */
    fun asSource(): CrashLogSource = CrashLogSource {
        if (!file.isFile) emptyList()
        else runCatching { file.readLines() }.getOrDefault(emptyList())
    }

    /** True when a cache file exists (used by diagnostics wording, not by the parser). */
    fun hasCache(): Boolean = file.isFile && file.length() > 0L

    companion object {
        const val FILE_NAME = "last-native-crash.logcat.txt"
    }
}

/** Convenience: a source is just a dump function. */
fun CrashLogSource(dump: () -> List<String>): CrashLogSource = object : CrashLogSource {
    override fun dump(): List<String> = dump()
}
