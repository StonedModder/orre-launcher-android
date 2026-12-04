/*
 * The one block of text a player pastes into a support thread.
 *
 * A launch failure on this app has no dialog and no crash file: the port is a native library, the
 * activity either appears or it does not, and everything the launcher knew about the attempt is in
 * the in-memory event log. That log is lost the moment the process dies, which is exactly what
 * happens after a bad launch — so the report has to be assembled while the app is still up, from
 * the snapshot the UI already holds.
 *
 * This file is deliberately pure Kotlin: it takes the launcher snapshot, a small [DiagnosticsFacts]
 * of device readings, the last launch result and the log lines, and returns a String. No Android
 * imports, no filesystem, no clock beyond the one passed in — so every section and every redaction
 * rule is pinned by a JVM test (DiagnosticsReportTest).
 *
 * Redaction: absolute filesystem paths are everywhere in a launcher's log ("Staging
 * /data/user/0/…/disc.iso", "core at /data/app/…/lib/arm64/libsms_port.so") and they carry the
 * device's storage layout and the account's package directory. Every path in the finished report is
 * cut down to its file name; the ABI, build id and sizes that a maintainer needs survive as their
 * own fields.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.install.InstalledCore
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The device readings the report needs, gathered outside the pure builder.
 *
 * Every field is already a primitive or a string, so the report can be built and asserted on a JVM
 * with no `android.os.Build` in sight. [DiagnosticsDevice.facts] is the one place that fills this in
 * from `Build`, the `Context` and the display.
 */
data class DiagnosticsFacts(
    val appName: String = "Orre Launcher",
    /** `BuildConfig.VERSION_NAME`, e.g. `0.0.3-debug`. */
    val appVersion: String = "",
    /** `BuildConfig.VERSION_CODE`. Null when the caller could not read it. */
    val versionCode: Long? = null,
    /** `BuildConfig.BUILD_TYPE`, e.g. `debug`. */
    val buildType: String? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    /** `Build.VERSION.RELEASE`, e.g. `13`. */
    val androidRelease: String? = null,
    /** `Build.VERSION.SDK_INT`. */
    val sdkInt: Int? = null,
    /** `Build.SUPPORTED_ABIS`, most preferred first. */
    val supportedAbis: List<String> = emptyList(),
    val displayWidthPx: Int? = null,
    val displayHeightPx: Int? = null,
    val displayDensityDpi: Int? = null,
    val displayRefreshHz: Float? = null
)

/**
 * Assembles the support report.
 *
 * One entry point, [build], so the screen, the share sheet and the tests all produce byte-identical
 * text for the same snapshot. [redact] exists only so a test can prove the difference; the app
 * always uses the default.
 */
object DiagnosticsReport {

    /** The share subject. Spelled once so the intent and the screen cannot drift apart. */
    const val SUBJECT = "Orre Launcher diagnostics"

    /** The file name the exporter writes into the cache dir. */
    const val FILE_PREFIX = "orre-diagnostics"

    /** Every `== Section ==` heading [build] writes, in order. */
    val SECTIONS = listOf(
        "App",
        "Device",
        "Display",
        "Disc",
        "Staged copy",
        "Native core",
        "Settings",
        "Last launch",
        "Last native crash",
        "Event log"
    )

    /** The line that opens the report. Kept as a constant so a reader recognises the paste. */
    const val TITLE = "Orre Launcher diagnostics"

    private val HEADER = """
        $TITLE
        ============================

        HOW TO SUBMIT
        Send this whole text wherever a maintainer asked you for it: a bug report, an issue, a
        support thread. It holds the app and core versions, the disc's identity, the settings that
        affect a launch, and this session's log.

        Before you share: start the game once, let it fail (or play it), then come back here — the
        log below is the only record of what the launcher did, and it dies with the process.

        Absolute file paths are cut down to file names. Storage layout, account folder and
        anything else that identifies you is not in this text.
    """.trimIndent()

    /**
     * The finished report.
     *
     * @param facts device readings, already gathered.
     * @param state the launcher snapshot the screen is drawing from.
     * @param lastLaunch the last [LaunchResult] this session produced, or null when Play was never
     *   pressed — which is itself the answer to "why did nothing happen".
     * @param crash the newest native crash, or null when the log holds none.
     * @param log the event log's ring buffer, oldest first.
     */
    fun build(
        facts: DiagnosticsFacts,
        state: LauncherState,
        lastLaunch: LaunchResult?,
        crash: CrashReport?,
        log: List<LogLine>,
        generatedAt: Long = System.currentTimeMillis(),
        redact: Boolean = true
    ): String {
        val text = buildString {
            appendLine(HEADER)
            appendLine("Generated: ${stamp(generatedAt)}")
            appendLine()

            appendSection("App") {
                field("name", facts.appName)
                field("version", facts.appVersion)
                field("version code", facts.versionCode?.toString())
                field("build type", facts.buildType)
            }

            appendSection("Device") {
                field("manufacturer", facts.manufacturer)
                field("model", facts.model)
                field("Android", androidLine(facts))
                field(
                    "supported ABIs",
                    facts.supportedAbis.joinToString(", ").ifBlank { null }
                )
            }

            appendSection("Display") {
                field("size", displaySize(facts))
                field("density", facts.displayDensityDpi?.let { "$it dpi" })
                field("refresh", facts.displayRefreshHz?.let { "%.1f Hz".format(Locale.US, it) })
            }

            appendSection("Disc") {
                val disc = state.disc
                if (disc == null) {
                    appendLine("No disc chosen.")
                } else {
                    field("title", disc.title)
                    field("game id", disc.gameId)
                    field("revision", disc.revision?.toString())
                    field("format", disc.format.label)
                    field("size", bytes(disc.sizeBytes))
                    field("supported", if (disc.supported) "yes" else "no")
                    field("note", disc.note)
                }
            }

            appendSection("Staged copy") {
                appendStaged(state)
            }

            appendSection("Native core") {
                appendCore(state)
            }

            appendSection("Settings") {
                appendSettings(state)
            }

            appendSection("Last launch") {
                if (lastLaunch == null) {
                    appendLine("Play has not been pressed in this session.")
                } else {
                    field("route", lastLaunch.route)
                    field("result", if (lastLaunch.ok) "started" else "refused")
                    field("message", lastLaunch.message)
                }
                val task = state.task
                if (task.phase != TaskPhase.IDLE) {
                    field("task", taskLine(task))
                }
            }

            appendSection("Last native crash") {
                appendCrash(crash)
            }

            appendLine("== Event log (${log.size} line${if (log.size == 1) "" else "s"}) ==")
            if (log.isEmpty()) {
                // An empty buffer is a fact worth stating: it means the log was cleared, or the
                // process was restarted, and no earlier attempt can be inspected.
                appendLine("(empty — nothing has been logged since the app started)")
                appendLine("(a native crash ends the process; any lines from before the crash die with it)")
            } else {
                log.forEach { appendLine(logLine(it)) }
            }
        }
        return if (redact) redactPaths(text) else text
    }

    // -- sections ------------------------------------------------------------------------------

    private fun StringBuilder.appendSection(name: String, body: StringBuilder.() -> Unit) {
        appendLine("== $name ==")
        body()
        appendLine()
    }

    private fun StringBuilder.appendStaged(state: LauncherState) {
        val staged = state.staged
        if (staged == null) {
            val copying = state.disc?.supported == true && state.task.running
            appendLine(
                if (copying) "No verified copy yet — the disc is being copied."
                else "No verified copy. The native port opens a file, not a document URI."
            )
            return
        }
        field("bytes", bytes(staged.bytes))
        field("game id", staged.gameId)
        field("verified at", stamp(staged.verifiedAt))
        // The path itself is not printed: it is the account's private storage. Whether the file is
        // still the size the copy was verified at is the part a maintainer needs.
        field("file name", redactPath(staged.path))
        field(
            "file intact",
            when {
                staged.intact() -> "yes — still ${bytes(staged.bytes)}"
                !staged.file.exists() -> "no — the copy is missing"
                else -> "no — the file is now ${bytes(staged.file.length())}"
            }
        )
    }

    private fun StringBuilder.appendCore(state: LauncherState) {
        when (val core = state.nativeCore) {
            is NativeCore.Installed -> {
                val installed = state.installedCores.firstOrNull { it.path == core.path }
                field("state", "installed")
                field("build id", core.buildId)
                field("built for disc", core.discId ?: "any disc")
                field("ABI", installed?.abi)
                field("library", redactPath(core.path))
                field("accepts chosen disc", accepts(core, state))
                if (state.installedCores.isNotEmpty()) {
                    field("installed cores", coreList(state.installedCores))
                }
            }

            is NativeCore.Missing -> {
                field("state", "missing")
                field("reason", core.reason.name)
                field("detail", core.detail)
                if (state.installedCores.isNotEmpty()) {
                    field("installed cores", coreList(state.installedCores))
                }
            }
        }
    }

    private fun StringBuilder.appendSettings(state: LauncherState) {
        val settings = state.settings
        field("theme", settings.theme.name)
        field("ui scale", "%.2f".format(Locale.US, settings.uiScale))
        field("second screen", settings.secondScreenMode.name)
        field("wide screen", settings.wideScreen.name)
        field("start page", settings.lastPage.name)
        field("log console", if (settings.showLog) "shown" else "hidden")
        field("advanced settings", if (settings.showAdvanced) "shown" else "hidden")
        field("keep awake", if (settings.keepAwake) "yes" else "no")
        field("changelog seen", settings.changelogSeen)
        val textures = state.textures
        field(
            "HD textures",
            when {
                !textures.installed -> "not installed"
                textures.enabled -> "${textures.version ?: "installed"} · ${bytes(textures.bytes)}"
                else -> "installed but switched off"
            }
        )
        field("game running", if (state.gameRunning) "yes" else "no")
    }

    private fun StringBuilder.appendCrash(crash: CrashReport?) {
        if (crash == null) {
            // Clean, not an error: most reports arrive from a launch that refused before the core
            // ever loaded. When a crash *did* happen, host/android_crash.c prints under tag
            // Colosseum; if this line still shows, logcat no longer holds that block and no
            // durable cache was written either.
            appendLine("No native crash in logcat or the on-device crash cache.")
            appendLine("(If the game died mid-save, open Diagnostics once immediately after relaunch so the crash block can be cached before logcat rotates.)")
            return
        }
        val signal = crash.signal
        field("signal", "${signal.signalName} (${signal.signal})")
        field("location", signal.location)
        field("fault address", signal.address)
        field("program counter", signal.pc)
        if (crash.capturedAt > 0) field("captured", stamp(crash.capturedAt))
        appendLine("logcat around the crash:")
        crash.context.forEach { appendLine("  ${it.trimEnd()}") }
    }

    // -- helpers -------------------------------------------------------------------------------

    private fun StringBuilder.field(label: String, value: String?) {
        val shown = value?.takeIf { it.isNotBlank() } ?: "—"
        appendLine("$label: $shown")
    }

    private fun androidLine(facts: DiagnosticsFacts): String? {
        val release = facts.androidRelease?.takeIf { it.isNotBlank() }
        val sdk = facts.sdkInt
        return when {
            release != null && sdk != null -> "Android $release (SDK $sdk)"
            release != null -> "Android $release"
            sdk != null -> "Android SDK $sdk"
            else -> null
        }
    }

    private fun displaySize(facts: DiagnosticsFacts): String? {
        val width = facts.displayWidthPx
        val height = facts.displayHeightPx
        return if (width != null && height != null) "${width}x${height} px" else null
    }

    private fun accepts(core: NativeCore.Installed, state: LauncherState): String {
        val gameId = state.disc?.gameId ?: return "no disc to compare"
        return if (core.accepts(gameId)) "yes ($gameId)" else "no — core is for ${core.discId}"
    }

    private fun coreList(cores: List<InstalledCore>): String =
        cores.joinToString("; ") { core ->
            buildString {
                append(core.buildId.ifBlank { core.id })
                append(" (").append(core.abi)
                core.gameId?.let { append(", ").append(it) }
                if (core.active) append(", active")
                append(")")
            }
        }

    private fun taskLine(task: TaskState): String = buildString {
        append(task.phase.name)
        if (task.title.isNotBlank()) append(" — ").append(task.title)
        if (task.total > 0) append(" (").append(task.done).append('/').append(task.total).append(')')
        task.error?.let { append(": ").append(it) }
    }

    private fun logLine(line: LogLine): String =
        "${clock(line.at)} ${line.level.name.padEnd(5)} ${line.text}"

    private val STAMP: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US).withZone(ZoneOffset.UTC)

    private val CLOCK: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US).withZone(ZoneOffset.UTC)

    /** `2026-12-03 19:20:00 UTC`, always UTC so two reports compare without a timezone guess. */
    fun stamp(millis: Long): String =
        if (millis <= 0) "—" else STAMP.format(Instant.ofEpochMilli(millis)) + " UTC"

    /** The log's leading timestamp: time of day only, because the report's header has the date. */
    fun clock(millis: Long): String =
        if (millis <= 0) "--:--:--.---" else CLOCK.format(Instant.ofEpochMilli(millis))

    /** `1.4 GB`, or `0 B`. Local to the report so it does not depend on any UI file. */
    fun bytes(count: Long): String {
        if (count <= 0) return "0 B"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var value = count.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        if (unit == 0) return "$count B"
        val pattern = if (value >= 100) "%.0f %s" else "%.1f %s"
        return String.format(Locale.US, pattern, value, units[unit])
    }

    /** The level as the console draws it, for callers that want the same word. */
    fun levelLabel(level: LogLevel): String = level.name

    // -- redaction -----------------------------------------------------------------------------

    /**
     * An absolute POSIX path, anchored so it cannot start inside a word or a URI.
     *
     * The lookbehind rejects a slash that follows a letter, digit, `:` or another slash, which is
     * what keeps `content://disc/1`, `https://…` and `a/b` out of it.
     */
    private val PATH = Regex("""(?<![\w:/.\-])/(?:[\w.@+~%\-]+/)*[\w.@+~%\-]+""")

    /** Punctuation a sentence may put straight after a path: `…/disc.iso.`, `…/x.iso)`. */
    private val TRAILING = Regex("""[.,;:)\]}>!?'"]+$""")

    /**
     * Every absolute path in [text] cut down to its file name.
     *
     * Applied to the whole finished report, not just the fields this file writes, because log lines
     * are prose written by the launch path and can carry a path anywhere in the sentence.
     */
    fun redactPaths(text: String): String = PATH.replace(text) { match ->
        val raw = match.value
        val trailing = TRAILING.find(raw)?.value ?: ""
        val path = if (trailing.isEmpty()) raw else raw.dropLast(trailing.length)
        path.substringAfterLast('/') + trailing
    }

    /** One path's file name. Empty input stays empty; a bare name is returned unchanged. */
    fun redactPath(path: String?): String? {
        val value = path?.trim().orEmpty()
        if (value.isEmpty()) return null
        return value.trimEnd('/').substringAfterLast('/').ifBlank { value }
    }
}
