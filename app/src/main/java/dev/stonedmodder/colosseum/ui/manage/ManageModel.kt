package dev.stonedmodder.colosseum.ui.manage

import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.StorageInfo
import dev.stonedmodder.colosseum.core.install.InstalledCore
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import java.io.File
import java.util.Locale

/**
 * The arithmetic and the wording behind the Manage game screen.
 *
 * Kept out of the composables so a JVM test can hold it to the same numbers the screen draws, and
 * so the destructive dialogs are decided by a value a test can inspect rather than by a lambda
 * buried in composition.
 *
 * Two invariants this file exists to protect:
 *
 *  1. [StorageInfo.appBytes] already excludes textures, saves and backups (`StorageUsage.compute`
 *     subtracts them from `filesDir`), and the staged disc copy lives *inside* it. The breakdown
 *     therefore subtracts the disc from `appBytes` to get "everything else", and never adds the
 *     disc twice. A disc larger than `appBytes` (a stale measurement, mid-copy) clamps at zero
 *     instead of going negative.
 *  2. A confirmation is built from the snapshot the player was looking at, and re-checked against
 *     the snapshot at the moment they accept. A dialog left open while the pack was removed on the
 *     Play screen, or while the second screen forgot the disc, must not fire.
 */

/** One bucket of the app's own storage. */
enum class StorageCategory(val label: String, val freesWith: String? = null) {
    /** The verified copy of the disc the port opens by path. */
    DISC("Disc copy", "Remove the disc copy"),

    /** The unpacked 4× HD texture pack. */
    TEXTURES("HD textures", "Clear the texture pack"),

    /** The memory-card saves the app owns. */
    SAVES("Saves"),

    /** Dated backup zips. */
    BACKUPS("Save backups"),

    /** Settings, the disc record, the staged record, banner art and the log. */
    OTHER("App files")
}

/** One line of the breakdown: a category, its bytes, and what a player would delete to reclaim it. */
data class StorageLine(
    val category: StorageCategory,
    val bytes: Long,
    val note: String
)

/**
 * The storage panel's numbers.
 *
 * [usedBytes] is what the app occupies; [freeBytes] is what the device has left; [totalBytes] is
 * the denominator of the bar (used + free), not the size of the whole device — Android gives a
 * launcher no honest way to name that, and a bar drawn against a guess is worse than no bar.
 */
data class StorageBreakdown(
    val lines: List<StorageLine>,
    val freeBytes: Long
) {

    val usedBytes: Long get() = lines.sumOf { it.bytes }

    val totalBytes: Long get() = usedBytes + freeBytes

    fun bytes(category: StorageCategory): Long =
        lines.firstOrNull { it.category == category }?.bytes ?: 0L

    /** Fraction of the drawn bar (used + free), for the stacked bar. Zero when nothing is known. */
    fun shareOfTotal(category: StorageCategory): Float = fraction(bytes(category), totalBytes)

    /** Fraction of what the app itself occupies, for the per-category percentage. */
    fun shareOfUsed(category: StorageCategory): Float = fraction(bytes(category), usedBytes)

    /** What the "clear texture pack" action would free right now. */
    val texturesFreeableBytes: Long get() = bytes(StorageCategory.TEXTURES)

    /** What the "remove the disc copy" action would free right now. */
    val discFreeableBytes: Long get() = bytes(StorageCategory.DISC)

    companion object {

        val EMPTY = of(StorageInfo(), stagedDiscBytes = 0)

        fun of(state: LauncherState): StorageBreakdown =
            of(state.storage, state.staged?.bytes ?: 0L)

        /**
         * Splits [storage] into the five buckets, given the staged copy's size.
         *
         * Every input is clamped at zero: a measurement taken while a copy was being written can
         * report a disc bigger than `appBytes`, and a negative "other" would render as a bar segment
         * that grows when space is freed.
         */
        fun of(storage: StorageInfo, stagedDiscBytes: Long): StorageBreakdown {
            val disc = stagedDiscBytes.coerceAtLeast(0L)
            val textures = storage.texturesBytes.coerceAtLeast(0L)
            val saves = storage.savesBytes.coerceAtLeast(0L)
            val backups = storage.backupsBytes.coerceAtLeast(0L)
            val app = storage.appBytes.coerceAtLeast(0L)
            val other = (app - disc).coerceAtLeast(0L)
            return StorageBreakdown(
                lines = listOf(
                    StorageLine(StorageCategory.DISC, disc, "The verified copy the native port opens."),
                    StorageLine(StorageCategory.TEXTURES, textures, "4× upscaled pack, unpacked in app storage."),
                    StorageLine(StorageCategory.SAVES, saves, "Memory-card saves this app owns."),
                    StorageLine(StorageCategory.BACKUPS, backups, "Dated backup zips."),
                    StorageLine(StorageCategory.OTHER, other, "Settings, disc record, banner art, log.")
                ),
                freeBytes = storage.freeBytes.coerceAtLeast(0L)
            )
        }

        private fun fraction(part: Long, whole: Long): Float =
            if (whole <= 0L) 0f else (part.toDouble() / whole.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * Where the app keeps its own files.
 *
 * Android gives the launcher one private folder and the port reads from it, so "the setup folder"
 * is a real, nameable location rather than a build directory. The path is derived from the paths
 * the snapshot already carries (`<files>/discs/<name>`, `<files>/textures/<pack>`,
 * `<files>/saves/<name>`), so no screen has to reach for a `Context`. [override] lets the app pass
 * `filesDir.absolutePath` directly when it has one.
 */
object ManagePaths {

    const val DISCS = "discs"
    const val TEXTURES = "textures"
    const val SAVES = "saves"
    const val BACKUPS = "backups"
    const val CORES = "native-core"

    /** Folder names under [dataFolder], in the order the app creates them. */
    val folders: List<String> = listOf(DISCS, TEXTURES, SAVES, BACKUPS, CORES)

    fun dataFolder(state: LauncherState, override: String? = null): String? {
        override?.takeIf { it.isNotBlank() }?.let { return it }
        state.staged?.path?.let { parentOfParent(it) }?.let { return it }
        state.textures.path?.let { parentOfParent(it) }?.let { return it }
        state.saves.firstNotNullOfOrNull { slot -> slot.path?.let { parentOfParent(it) } }?.let { return it }
        return null
    }

    /** `<files>/discs/x.iso` → `<files>`; anything shallower than two segments gives null. */
    private fun parentOfParent(path: String): String? {
        if (path.isBlank()) return null
        return File(path).parentFile?.parentFile?.absolutePath
    }
}

/** What a destructive confirmation will do if the player accepts it. */
enum class ManageConfirmKind { CLEAR_TEXTURES, REMOVE_DISC_COPY, FORGET_DISC, REMOVE_CORE }

/**
 * A prepared confirmation.
 *
 * [token] identifies the exact state the dialog was built from; [isStillValid] re-derives it from
 * the current snapshot. [freesBytes] is non-null only when the action really reclaims space, so the
 * dialog can name the number instead of saying "some files".
 */
data class ManageConfirm(
    val kind: ManageConfirmKind,
    val title: String,
    val message: String,
    val confirmLabel: String,
    val freesBytes: Long? = null,
    val coreId: String? = null,
    val token: String
) {

    /** True when the state still matches what the player was shown. */
    fun isStillValid(state: LauncherState): Boolean = when (kind) {
        ManageConfirmKind.CLEAR_TEXTURES ->
            state.textures.installed &&
                state.textures.bytes > 0L &&
                token == ManageTokens.textures(state)

        ManageConfirmKind.REMOVE_DISC_COPY -> {
            val staged = state.staged
            staged != null && token == ManageTokens.disc(staged.path, staged.bytes)
        }

        ManageConfirmKind.FORGET_DISC -> {
            val disc = state.disc
            disc != null && token == ManageTokens.forget(disc.uri, state.staged?.path)
        }

        ManageConfirmKind.REMOVE_CORE -> {
            val id = coreId
            id != null && state.installedCores.any { it.id == id } && token == ManageTokens.core(id)
        }
    }

    /**
     * Runs [action] only when the request still describes the current state.
     *
     * Returns true when it ran. The dialog is closed either way by the caller; a refusal is not an
     * error, it is the app declining to delete something the player is no longer looking at.
     */
    fun runIfStillValid(state: LauncherState, action: () -> Unit): Boolean {
        if (!isStillValid(state)) return false
        action()
        return true
    }
}

/**
 * The identity strings a [ManageConfirm] is built from and re-checked against.
 *
 * One place, so a builder and the gate can never drift: a token that names bytes as well as a path
 * is what makes "the pack was already removed" or "the copy was re-made at a different size" fail
 * the check instead of deleting the wrong thing.
 */
internal object ManageTokens {
    fun textures(state: LauncherState): String =
        "textures:${state.textures.bytes}:${state.textures.version.orEmpty()}"

    fun disc(path: String, bytes: Long): String = "disc:$path:$bytes"

    fun forget(uri: String, stagedPath: String?): String = "forget:$uri:${stagedPath.orEmpty()}"

    fun core(id: String): String = "core:$id"
}

/**
 * Builders for every destructive action on this screen.
 *
 * Each returns null when the action would be a no-op, which is how the UI avoids offering a button
 * that frees 0 bytes or deletes a file that is already gone. Every message names the exact size it
 * frees and what it leaves alone, because that is the difference between a confirmation and a
 * shrug.
 */
object ManageConfirms {

    fun clearTextures(state: LauncherState): ManageConfirm? {
        val textures = state.textures
        val bytes = textures.bytes
        if (!textures.installed || bytes <= 0L) return null
        return ManageConfirm(
            kind = ManageConfirmKind.CLEAR_TEXTURES,
            title = "Clear the HD texture pack?",
            message = "This deletes the unpacked pack (version ${textures.version ?: "unknown"}) from app " +
                "storage and frees ${sizePhrase(bytes)}. Your disc copy, your saves and your save " +
                "backups are not touched. The pack can be downloaded again from the Play screen.",
            confirmLabel = "Clear ${formatBytes(bytes)}",
            freesBytes = bytes,
            token = ManageTokens.textures(state)
        )
    }

    fun removeDiscCopy(state: LauncherState): ManageConfirm? {
        val staged = state.staged ?: return null
        return ManageConfirm(
            kind = ManageConfirmKind.REMOVE_DISC_COPY,
            title = "Remove the disc copy?",
            message = "This deletes the verified copy of your disc from app storage and frees " +
                "${sizePhrase(staged.bytes)}. The disc image you chose stays where it is, so you can " +
                "copy it again at any time. Saves and textures are not touched.",
            confirmLabel = "Remove ${formatBytes(staged.bytes)}",
            freesBytes = staged.bytes,
            token = ManageTokens.disc(staged.path, staged.bytes)
        )
    }

    fun forgetDisc(state: LauncherState): ManageConfirm? {
        val disc = state.disc ?: return null
        val staged = state.staged
        val freed = if (staged != null) " The app's copy of the disc (${sizePhrase(staged.bytes)}) is " +
            "deleted with it." else ""
        return ManageConfirm(
            kind = ManageConfirmKind.FORGET_DISC,
            title = "Forget this disc?",
            message = "The launcher stops remembering ${disc.displayName} and drops its read permission." +
                freed + " The file itself is not deleted, and your saves and textures are not touched.",
            confirmLabel = "Forget disc",
            freesBytes = staged?.bytes,
            token = ManageTokens.forget(disc.uri, staged?.path)
        )
    }

    fun removeCore(state: LauncherState, id: String): ManageConfirm? {
        val core = state.installedCores.firstOrNull { it.id == id } ?: return null
        return ManageConfirm(
            kind = ManageConfirmKind.REMOVE_CORE,
            title = "Remove this native core?",
            message = "This deletes build ${core.buildId} from this app. Your disc, saves and textures " +
                "are not touched, and you can install the core again from the same file.",
            confirmLabel = "Remove core",
            coreId = core.id,
            token = ManageTokens.core(core.id)
        )
    }
}

/**
 * The line under the disc card: which file, how big, and whether it is the copy the port opens.
 *
 * A disc that was checked but never copied is the state the Play screen reports as "not copied
 * yet", so this says the same thing in one sentence rather than leaving the player to work it out.
 */
fun discStatusLine(state: LauncherState): String {
    val disc = state.disc ?: return "No disc image chosen."
    val staged = state.staged
    return when {
        !disc.supported -> "Not playable: ${disc.note ?: "this image is not the release this app supports."}"
        staged == null -> "${disc.displayName} · checked, not copied yet"
        else -> "${disc.displayName} · copy verified, ${formatBytes(staged.bytes)}"
    }
}

/** Which core Play will start, in one line. */
fun activeCoreLine(state: LauncherState): String = when (val core = state.nativeCore) {
    is NativeCore.Installed -> "Build ${core.buildId}${core.discId?.let { " · built for $it" }.orEmpty()}"
    is NativeCore.Missing -> "No core installed"
}

/** Installed cores, active first — the order the list is drawn in. */
fun coreList(state: LauncherState): List<InstalledCore> =
    state.installedCores.sortedWith(compareByDescending<InstalledCore> { it.active }.thenBy { it.buildId })

/** `1.9 GB (2,000,000,000 bytes)` — a size a player can compare with what Android reports. */
fun sizePhrase(bytes: Long): String = "${formatBytes(bytes)} (${exactBytes(bytes)} bytes)"

/** `2,000,000,000` — grouped the way the rest of the app groups numbers. */
fun exactBytes(bytes: Long): String = String.format(Locale.US, "%,d", bytes.coerceAtLeast(0L))