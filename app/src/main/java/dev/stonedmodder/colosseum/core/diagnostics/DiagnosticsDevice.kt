/*
 * The only part of the report that touches the device.
 *
 * `android.os.Build` and `Resources.displayMetrics` are stubs in a JVM unit test, so they are read
 * here once and turned into the plain [DiagnosticsFacts] the pure builder consumes. Every read is
 * guarded: a diagnostics screen that throws while gathering diagnostics is worse than one that says
 * "unknown".
 */

package dev.stonedmodder.colosseum.core.diagnostics

import android.content.Context
import android.os.Build
import android.view.Display
import dev.stonedmodder.colosseum.BuildConfig

object DiagnosticsDevice {

    /** Gathers the app, device and display facts for the report. */
    fun facts(context: Context, appName: String = "Orre Launcher"): DiagnosticsFacts {
        val metrics = runCatching { context.resources.displayMetrics }.getOrNull()
        val refresh = runCatching {
            val manager = context.getSystemService(android.hardware.display.DisplayManager::class.java)
            manager?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
        }.getOrNull()

        return DiagnosticsFacts(
            appName = appName,
            appVersion = runCatching { BuildConfig.VERSION_NAME }.getOrDefault(""),
            versionCode = runCatching { BuildConfig.VERSION_CODE.toLong() }.getOrNull(),
            buildType = runCatching { BuildConfig.BUILD_TYPE }.getOrNull(),
            manufacturer = runCatching { Build.MANUFACTURER }.getOrNull(),
            model = runCatching { Build.MODEL }.getOrNull(),
            androidRelease = runCatching { Build.VERSION.RELEASE }.getOrNull(),
            sdkInt = runCatching { Build.VERSION.SDK_INT }.getOrNull(),
            supportedAbis = runCatching { Build.SUPPORTED_ABIS?.toList().orEmpty() }.getOrDefault(emptyList()),
            displayWidthPx = metrics?.widthPixels?.takeIf { it > 0 },
            displayHeightPx = metrics?.heightPixels?.takeIf { it > 0 },
            displayDensityDpi = metrics?.densityDpi?.takeIf { it > 0 },
            displayRefreshHz = refresh?.takeIf { it > 0f }
        )
    }
}