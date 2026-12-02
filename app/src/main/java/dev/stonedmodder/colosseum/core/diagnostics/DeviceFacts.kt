/*
 * The device facts the About screen needs, in one place.
 *
 * Kept apart from [AboutInfo] (which is pure and tested) so the Android calls — the ABI list and
 * the APK's native library directory — live where they can be seen and audited, not buried in a
 * composable.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import android.content.Context
import android.os.Build
import java.io.File

object DeviceFacts {

    /** The ABI this install actually runs, or `unknown` when the platform reports none. */
    fun abi(): String = Build.SUPPORTED_ABIS.firstOrNull()?.takeIf { it.isNotBlank() } ?: "unknown"

    /** The `libsms_port.so` that shipped inside this APK, as the filesystem reports it. */
    fun shippedCore(context: Context): CoreFile? {
        val dir = context.applicationInfo.nativeLibraryDir ?: return null
        return CoreFile.of(File(dir, "libsms_port.so"))
    }
}
