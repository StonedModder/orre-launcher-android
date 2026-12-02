/*
 * Version identity for the About screen.
 *
 * Two numbers matter for support: the launcher's own version (from BuildConfig, carried on
 * LauncherState.appVersion) and the native core's build id. A core installed through Settings
 * carries its own `buildId` in `port.json`. The core that *ships inside the APK* carries no
 * metadata at all, so — exactly as AppContainer does when it seeds `port.json` — its id is derived
 * from the library that actually shipped: its size and its last-modified time. That derivation is
 * the only id this app ever computes, it matches the value written to the seeded metadata, and it
 * is never an invented version string.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import java.io.File

/** The shipped library as the filesystem reports it. */
data class CoreFile(
    val path: String,
    val sizeBytes: Long,
    val modifiedMillis: Long
) {
    /** `shipped-<hex size>-<hex mtime>` — the id AppContainer writes into `port.json`. */
    val derivedBuildId: String get() = CoreVersion.shippedBuildId(sizeBytes, modifiedMillis)

    companion object {
        /** [file] as a [CoreFile], or null when it is absent or unreadable. */
        fun of(file: File?): CoreFile? {
            if (file == null || !file.isFile) return null
            val size = file.length()
            val modified = file.lastModified()
            if (size <= 0 || modified <= 0) return null
            return CoreFile(file.absolutePath, size, modified)
        }
    }
}

/** The single derivation both the seeded metadata and the About screen use. */
object CoreVersion {

    /**
     * The shipped core's build id, derived from the library's size and timestamp.
     *
     * Format matches `AppContainer`'s seeding line exactly (`"%x-%x"`), so a core shown here and a
     * core recorded in `port.json` are the same string — not two ways of naming one build.
     */
    fun shippedBuildId(sizeBytes: Long, modifiedMillis: Long): String =
        "shipped-%x-%x".format(sizeBytes, modifiedMillis)

    /** True when [buildId] is one this app derived rather than one a core's metadata reported. */
    fun isDerived(buildId: String?): Boolean = buildId?.startsWith("shipped-") == true
}
