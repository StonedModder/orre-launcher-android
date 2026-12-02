/*
 * Everything the About screen shows, resolved once from the launcher snapshot and the device.
 *
 * Keeping this out of the composable means the exact values a support conversation depends on —
 * launcher version, core build id, the core's path, the disc's identity, the device ABI — can be
 * asserted in a JVM test without a screen or a device.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore

/**
 * The About screen's fields.
 *
 * [coreBuildId] is the id a core reported ([NativeCore.Installed.buildId]) or, for the core that
 * ships in the APK with no metadata, the id derived from that library ([CoreVersion]). It is null
 * only when there is no core to identify. [coreDerived] is true in the second case so the screen
 * can say the id came from the shipped library rather than the core's own metadata.
 */
data class AboutInfo(
    val launcherVersion: String,
    val coreBuildId: String?,
    val corePath: String?,
    val coreInstalled: Boolean,
    val coreDerived: Boolean,
    val gameId: String?,
    val discTitle: String?,
    val discRevision: Int?,
    val discFormat: String?,
    val discSizeBytes: Long,
    val discStaged: Boolean,
    val deviceAbi: String
) {
    /** True when a build id can be shown at all. */
    val hasCoreId: Boolean get() = !coreBuildId.isNullOrBlank()

    companion object {
        /**
         * Resolves [state] into the fields About draws.
         *
         * [shippedCore] is the APK's own `libsms_port.so` as the filesystem reports it, or null
         * when it cannot be read. An installed core always wins over the shipped library, because
         * that is the one Play starts.
         */
        fun of(
            state: LauncherState,
            deviceAbi: String,
            shippedCore: CoreFile?
        ): AboutInfo {
            val installed = state.nativeCore as? NativeCore.Installed
            val disc = state.disc
            return AboutInfo(
                launcherVersion = state.appVersion,
                coreBuildId = installed?.buildId ?: shippedCore?.derivedBuildId,
                corePath = installed?.path ?: shippedCore?.path,
                coreInstalled = installed != null,
                coreDerived = installed == null && shippedCore != null,
                gameId = disc?.gameId,
                discTitle = disc?.title,
                discRevision = disc?.revision,
                discFormat = disc?.format?.label,
                discSizeBytes = disc?.sizeBytes ?: 0,
                discStaged = state.staged != null,
                deviceAbi = deviceAbi
            )
        }
    }
}
