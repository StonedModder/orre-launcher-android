package dev.stonedmodder.colosseum.ui.manage

import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.core.textures.TexturePackSpec
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import dev.stonedmodder.colosseum.ui.main.components.shortHash
import kotlin.math.roundToInt

/**
 * The texture installer's progress, as a value the UI can draw and a test can assert.
 *
 * `TextureInstaller` already reports every phase through `TaskState`: DOWNLOADING with bytes done
 * and total, VERIFYING while it streams the file through SHA-256, EXTRACTING with entry counts.
 * What it cannot report is *which* step failed, because `EventLog.failTask` replaces `detail` with
 * the error and leaves `phase = FAILED`. So this model carries the last running phase the screen
 * observed and, when the screen was not open at the time, reads the step out of the installer's own
 * sentence — never out of a guess about what usually fails.
 */
enum class TextureStep(val label: String, val shortLabel: String) {
    DOWNLOAD("Downloading the pack", "Download"),
    VERIFY("Checking the download's SHA-256", "Verify"),
    UNPACK("Unpacking the textures", "Unpack"),
    INSTALLED("Installed", "Done")
}

/** Whether the pack's digest has been checked, as far as the app can tell. */
enum class HashState { NOT_CHECKED, CHECKING, MATCHED, MISMATCHED, UNKNOWN }

/**
 * One snapshot of the install, ready to render.
 *
 * [resumable] is only ever true for the download step: the installer keeps `pack-<hash>.zip.part`
 * when a download is cancelled or gives up, but it deletes the part file when the hash check fails,
 * so claiming "resumes where it stopped" for a verification failure would be a lie.
 */
data class TextureProgress(
    val step: TextureStep,
    val title: String,
    val detail: String,
    val fraction: Float?,
    val done: Long,
    val total: Long,
    val bytesLine: String?,
    val countsLine: String?,
    val percent: Int?,
    val resumable: Boolean,
    val resumeLine: String?,
    val failedStep: TextureStep?,
    val error: String?,
    val hashState: HashState,
    val hashLine: String,
    val finished: Boolean,
    /** True for a task worth drawing at all (running, failed, cancelled or just finished). */
    val visible: Boolean
) {
    /** "Failed while checking the download's SHA-256" — the line above the raw error. */
    val failedWhileLine: String?
        get() = failedStep?.let { "Failed while ${it.label.lowercase()}." }

    companion object {

        val HIDDEN = TextureProgress(
            step = TextureStep.DOWNLOAD,
            title = "",
            detail = "",
            fraction = null,
            done = 0,
            total = 0,
            bytesLine = null,
            countsLine = null,
            percent = null,
            resumable = false,
            resumeLine = null,
            failedStep = null,
            error = null,
            hashState = HashState.NOT_CHECKED,
            hashLine = "",
            finished = false,
            visible = false
        )

        /** The pack the app installs; the digest shown is the one the installer checks against. */
        val spec: TexturePackSpec = TexturePackSpec.COLOSSEUM_4X

        /**
         * @param lastRunningPhase the last phase the screen saw while the task was running, so a
         *   failure that already happened can still name its step when the error text is silent.
         */
        fun of(
            task: TaskState,
            textures: TextureState? = null,
            lastRunningPhase: TaskPhase? = null
        ): TextureProgress {
            val step = stepFor(task, lastRunningPhase)
            val failedStep = if (task.phase == TaskPhase.FAILED) step else null
            // Both the download and the hash pass count bytes; the unpack counts entries.
            val byteStep = step == TextureStep.DOWNLOAD || step == TextureStep.VERIFY
            val fraction = when {
                task.phase == TaskPhase.DONE -> 1f
                task.phase == TaskPhase.IDLE -> null
                else -> task.fraction
            }
            val bytesLine = when {
                !byteStep -> null
                task.total > 0 -> "${formatBytes(task.done)} of ${formatBytes(task.total)}"
                task.done > 0 -> "${formatBytes(task.done)} downloaded"
                else -> null
            }
            val countsLine = if (step == TextureStep.UNPACK && task.total > 0) {
                "${exactBytes(task.done)} of ${exactBytes(task.total)} files"
            } else {
                null
            }
            val resumable = step == TextureStep.DOWNLOAD && task.done > 0L &&
                task.phase != TaskPhase.DONE
            val resumeLine = when {
                !resumable -> null
                task.phase == TaskPhase.CANCELLED || task.phase == TaskPhase.FAILED ->
                    "${formatBytes(task.done)} of ${formatBytes(task.total)} are already on disk. " +
                        "Install continues from there instead of starting again."

                else -> "Cancelling keeps what has arrived, so the next attempt continues from " +
                    "${formatBytes(task.done)}."
            }
            val hashState = when {
                task.phase == TaskPhase.VERIFYING -> HashState.CHECKING
                failedStep == TextureStep.VERIFY -> HashState.MISMATCHED
                task.phase == TaskPhase.DONE && (textures?.verified == true || task.detail.startsWith("Installed")) ->
                    HashState.MATCHED

                task.phase == TaskPhase.DONE -> HashState.UNKNOWN
                else -> HashState.NOT_CHECKED
            }
            val digest = shortHash(spec.sha256, 16) ?: ""
            val hashLine = when (hashState) {
                HashState.CHECKING -> "Checking the downloaded file against the published SHA-256 ($digest…)."
                HashState.MATCHED -> "The unpacked pack matches the published SHA-256 ($digest…)."
                HashState.MISMATCHED -> "The download did not match the published SHA-256 ($digest…), " +
                    "so it was deleted rather than unpacked."

                HashState.UNKNOWN -> "The download was checked before it was unpacked; press Refresh " +
                    "to re-read the pack's marker."

                HashState.NOT_CHECKED -> "The download is verified against the published SHA-256 " +
                    "($digest…) before anything is unpacked."
            }
            return TextureProgress(
                step = step,
                title = task.title.ifBlank { "HD texture pack" },
                detail = task.detail,
                fraction = fraction,
                done = task.done,
                total = task.total,
                bytesLine = bytesLine,
                countsLine = countsLine,
                percent = fraction?.let { (it * 100).roundToInt().coerceIn(0, 100) },
                resumable = resumable,
                resumeLine = resumeLine,
                failedStep = failedStep,
                error = task.error,
                hashState = hashState,
                hashLine = hashLine,
                finished = task.phase == TaskPhase.DONE,
                visible = task.phase != TaskPhase.IDLE
            )
        }

        /** The step a task is on (or failed on), most specific evidence first. */
        fun stepFor(task: TaskState, lastRunningPhase: TaskPhase?): TextureStep = when (task.phase) {
            TaskPhase.DONE -> TextureStep.INSTALLED
            TaskPhase.VERIFYING -> TextureStep.VERIFY
            TaskPhase.EXTRACTING -> TextureStep.UNPACK
            TaskPhase.DOWNLOADING -> TextureStep.DOWNLOAD
            TaskPhase.FAILED -> lastRunningPhase?.let(::stepOfPhase) ?: stepForError(task.error)
            TaskPhase.CANCELLED -> lastRunningPhase?.let(::stepOfPhase) ?: TextureStep.DOWNLOAD
            TaskPhase.IDLE -> TextureStep.DOWNLOAD
            TaskPhase.PREPARING, TaskPhase.WORKING -> TextureStep.DOWNLOAD
        }

        private fun stepOfPhase(phase: TaskPhase): TextureStep = when (phase) {
            TaskPhase.VERIFYING -> TextureStep.VERIFY
            TaskPhase.EXTRACTING -> TextureStep.UNPACK
            TaskPhase.DONE -> TextureStep.INSTALLED
            else -> TextureStep.DOWNLOAD
        }

        /**
         * Reads the step out of the installer's own failure sentences.
         *
         * The order matters: the hash failure says "download" *and* "SHA-256", and the zip failure
         * says "download" *and* "zip"; both happen after the download finished.
         */
        fun stepForError(error: String?): TextureStep {
            val text = error?.lowercase().orEmpty()
            return when {
                text.contains("sha-256") || text.contains("sha256") -> TextureStep.VERIFY
                text.contains("unpack") ||
                    text.contains("zip") ||
                    text.contains("holds no textures") ||
                    text.contains("old hd textures") -> TextureStep.UNPACK

                text.contains("download") -> TextureStep.DOWNLOAD
                else -> TextureStep.DOWNLOAD
            }
        }
    }
}