package dev.stonedmodder.colosseum.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The native port the launcher starts.
 *
 * This app is not an emulator front-end: the upstream desktop launcher runs a decompilation-based
 * PC port, and the Android build runs the same port as an APK native library (`libsms_port.so`)
 * behind [dev.stonedmodder.colosseum.GameActivity]. A core is either present and identifiable, or
 * it is not — and "not" is a normal, testable state with a reason, never a nullable string the UI
 * has to guess about.
 */
@Serializable
sealed interface NativeCore {

    /**
     * A core this build can start.
     *
     * [path] is the absolute path of the installed library, [buildId] is the identifier the core's
     * own metadata reports (never invented here), and [discId] is the disc the core was built for
     * when its metadata names one. A core without a disc id is not tied to a particular release.
     */
    @Serializable
    @SerialName("installed")
    data class Installed(
        val path: String,
        val buildId: String,
        val discId: String? = null
    ) : NativeCore {

        /** True when this core may run [discGameId] (a core with no disc id accepts any disc). */
        fun accepts(discGameId: String?): Boolean =
            discId == null || discId.equals(discGameId, ignoreCase = true)
    }

    /** No core this build can start. [detail] is the path or parse problem, when one is known. */
    @Serializable
    @SerialName("missing")
    data class Missing(
        val reason: MissingReason,
        val detail: String? = null
    ) : NativeCore

    companion object {
        /** A snapshot that has not looked at the filesystem yet. */
        val unprobed: NativeCore = Missing(MissingReason.NOT_PROBED)
    }
}

/** Why no native core is available. Each maps to one player-facing sentence. */
@Serializable
enum class MissingReason {
    /** `libsms_port.so` is not in the APK's native library directory or the app's core folder. */
    LIBRARY_ABSENT,

    /** The library may be there, but `files/native-core/port.json` is not, so it cannot be identified. */
    METADATA_ABSENT,

    /** The metadata file exists but is not readable JSON. */
    METADATA_UNREADABLE,

    /** The metadata file parsed but does not name a build. */
    BUILD_ID_ABSENT,

    /** [dev.stonedmodder.colosseum.core.LauncherState] has not been refreshed yet. */
    NOT_PROBED
}

/**
 * The exact sentences the app shows for a missing or mismatched core.
 *
 * Kept in one object so the Play screen, the companion panel, the log and the unit tests all quote
 * the same words. They say what is missing and what to install; none of them suggests installing an
 * emulator, because no emulator is involved.
 */
object NativeCoreMessages {

    const val LIBRARY_ABSENT: String =
        "The native port is not installed: libsms_port.so is missing from this build. " +
            "Install a Colosseum build that includes the port, then press Play again."

    const val METADATA_ABSENT: String =
        "The native port is not installed: files/native-core/port.json is missing, so the launcher " +
            "cannot identify the core. Install the port files, then press Play again."

    const val METADATA_UNREADABLE: String =
        "The native port's metadata (files/native-core/port.json) could not be read. " +
            "Reinstall the port files, then press Play again."

    const val BUILD_ID_ABSENT: String =
        "The native port's metadata has no build id. Install a complete port build, then press Play again."

    const val NOT_PROBED: String =
        "The launcher has not checked for the native port yet. Press Refresh, then try again."

    /** The sentence for [core], or null when the core is installed. */
    fun missing(core: NativeCore): String? = when (core) {
        is NativeCore.Installed -> null
        is NativeCore.Missing -> when (core.reason) {
            MissingReason.LIBRARY_ABSENT -> LIBRARY_ABSENT
            MissingReason.METADATA_ABSENT -> METADATA_ABSENT
            MissingReason.METADATA_UNREADABLE -> METADATA_UNREADABLE
            MissingReason.BUILD_ID_ABSENT -> BUILD_ID_ABSENT
            MissingReason.NOT_PROBED -> NOT_PROBED
        }
    }

    /** The refusal shown when a core was built for a different disc than the one chosen. */
    fun mismatch(core: NativeCore.Installed, discGameId: String?): String {
        val builtFor = core.discId ?: "an unspecified disc"
        val chosen = discGameId?.takeIf { it.isNotBlank() } ?: "an unreadable disc"
        return "This core was built for disc $builtFor, but the disc you chose is $chosen. " +
            "Choose the disc it was built for, or install a core built for this disc."
    }
}
