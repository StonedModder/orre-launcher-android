/*
 * Writing the report out and handing it to another app.
 *
 * Two things a support conversation needs: text the player can paste anywhere (clipboard), and an
 * `ACTION_SEND` intent so the report can go straight to mail, a chat app or a notes app without the
 * player having to find a paste box. Both come from the same String, so what is copied and what is
 * shared are the same bytes.
 *
 * The file is a side effect, not the delivery mechanism: it lives in the app's own cache directory
 * (no provider, no external storage permission), and it exists so a report survives the process
 * being killed — the case this whole feature is about. Nothing here needs a manifest entry.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One export: the file that was written, the exact text, and an intent primed to share it. */
data class DiagnosticExport(
    val file: File,
    val text: String,
    val intent: Intent,
    val subject: String
)

object DiagnosticsExporter {

    /** Subdirectory of the app cache that holds reports. Cleared by Android when space is short. */
    const val DIRECTORY = "diagnostics"

    /** How many reports to keep. A player who presses Share five times needs only the last one. */
    const val KEEP = 5

    private val FILE_STAMP: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US).withZone(ZoneOffset.UTC)

    /** Writes [report] into the app cache and returns everything needed to share or copy it. */
    fun export(
        context: Context,
        report: String,
        subject: String = DiagnosticsReport.SUBJECT,
        timestamp: Long = System.currentTimeMillis()
    ): DiagnosticExport {
        val file = write(context, report, timestamp)
        return DiagnosticExport(
            file = file,
            text = report,
            intent = shareIntent(report, subject),
            subject = subject
        )
    }

    /** The file, created and flushed. Throws only when the cache dir itself is unusable. */
    fun write(
        context: Context,
        report: String,
        timestamp: Long = System.currentTimeMillis()
    ): File {
        val dir = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        val name = "${DiagnosticsReport.FILE_PREFIX}-${FILE_STAMP.format(Instant.ofEpochMilli(timestamp))}.txt"
        val file = File(dir, name)
        file.writeText(report, Charsets.UTF_8)
        prune(dir)
        return file
    }

    /** `text/plain` with the report in `EXTRA_TEXT` — every share target can accept this. */
    fun shareIntent(report: String, subject: String = DiagnosticsReport.SUBJECT): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, report)
        }

    /** Wraps [intent] in the system chooser, so no app is hard-coded as the destination. */
    fun chooser(intent: Intent, title: String = DiagnosticsReport.SUBJECT): Intent =
        Intent.createChooser(intent, title)

    /** Puts the report on the clipboard. Returns the label the system clipboard shows. */
    fun copyToClipboard(context: Context, report: String, label: String = DiagnosticsReport.SUBJECT): String {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText(label, report))
        return label
    }

    /** Reads a previously written report back, for a preview that outlived the process. */
    fun read(file: File): String? = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()

    /** Keeps the newest [KEEP] files in [dir]; anything older is deleted. */
    private fun prune(dir: File) {
        val reports = dir.listFiles { file -> file.isFile && file.name.startsWith(DiagnosticsReport.FILE_PREFIX) }
            ?: return
        if (reports.size <= KEEP) return
        reports.sortedByDescending { it.lastModified() }
            .drop(KEEP)
            .forEach { runCatching { it.delete() } }
    }
}