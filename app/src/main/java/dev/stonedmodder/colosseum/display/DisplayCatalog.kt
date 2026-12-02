package dev.stonedmodder.colosseum.display

import android.hardware.display.DeviceProductInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display

/**
 * The only place that reads `DisplayManager` and turns real displays into [DisplaySpec]s.
 *
 * Nothing here decides anything: it enumerates every display the app can see, flattens each one
 * into primitives, and hands them to [SecondScreenPolicy]. The mapping is defensive on purpose —
 * a single odd display (0 dpi before its first frame, a mode that is mid-change, a product-info
 * call missing on an old platform) must not stop the others from being enumerated or logged.
 */
object DisplayCatalog {

    /**
     * Every display the process can see, in `getDisplays()` order.
     *
     * [hostDisplayId] marks which one owns the main window, so the policy never puts the companion
     * on the same screen as the launcher/game.
     */
    fun specs(manager: DisplayManager?, hostDisplayId: Int): List<DisplaySpec> {
        val displays = runCatching { manager?.displays }.getOrNull() ?: return emptyList()
        return displays.map { display ->
            runCatching { specOf(display, hostDisplayId) }.getOrElse { error ->
                // Keep the display in the list and in the log: "id 7 could not be read" is exactly
                // the evidence needed to explain a missing panel.
                Log.w(DisplayReport.TAG, "display read failed: ${error.javaClass.simpleName}: ${error.message}")
                DisplaySpec(
                    id = runCatching { display.displayId }.getOrDefault(SecondScreenPolicy.NO_DISPLAY),
                    name = runCatching { display.name }.getOrNull().orEmpty(),
                    widthPx = 0,
                    heightPx = 0,
                    densityDpi = 0,
                    isDefault = false,
                    isPresentationCapable = false,
                    isPrivate = false,
                    stateOn = false,
                    kind = DisplayKind.UNKNOWN,
                    flags = 0
                )
            }
        }
    }

    /** Display ids the platform itself lists as presentation-capable, for the startup diagnostic. */
    fun presentationDisplayIds(manager: DisplayManager?): List<Int> = runCatching {
        manager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            ?.map { it.displayId }
            .orEmpty()
    }.getOrDefault(emptyList())

    /**
     * Write the whole topology to logcat under [DisplayReport.TAG] (`colo`).
     *
     * Called at startup and on every display hot-plug, so the next device run proves what the Thor
     * actually exposes rather than what a research note claimed.
     */
    fun logTopology(manager: DisplayManager?, hostDisplayId: Int, note: String = "startup") {
        val specs = specs(manager, hostDisplayId)
        Log.i(
            DisplayReport.TAG,
            "[$note] " + DisplayReport.header(specs, hostDisplayId, presentationDisplayIds(manager))
        )
        DisplayReport.lines(specs, hostDisplayId).forEach { Log.i(DisplayReport.TAG, it) }
        Log.i(DisplayReport.TAG, "[$note] " + DisplayReport.choice(SecondScreenPolicy.choose(specs)))
    }

    private fun specOf(display: Display, hostDisplayId: Int): DisplaySpec {
        val (widthPx, heightPx, densityDpi) = measure(display)
        val flags = runCatching { display.flags }.getOrDefault(0)
        val product = productInfo(display)
        var builtInSink = false
        var externalSink = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val connection = product?.connectionToSinkType
                ?: DeviceProductInfo.CONNECTION_TO_SINK_UNKNOWN
            builtInSink = connection == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN
            externalSink = connection == DeviceProductInfo.CONNECTION_TO_SINK_DIRECT ||
                connection == DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE
        }
        val name = runCatching { display.name }.getOrNull().orEmpty()
        val private = (flags and DisplayFlags.PRIVATE) != 0
        val presentation = (flags and DisplayFlags.PRESENTATION) != 0
        return DisplaySpec(
            id = display.displayId,
            name = name,
            widthPx = widthPx,
            heightPx = heightPx,
            densityDpi = densityDpi,
            isDefault = display.displayId == hostDisplayId,
            // A public display (no FLAG_PRIVATE) accepts app windows in practice even without the
            // presentation flag, which is what the Thor's touch-enabled lower panel reports on some
            // firmware. The measured unit carries FLAG_PRESENTATION outright.
            isPresentationCapable = presentation || !private,
            isPrivate = private,
            stateOn = runCatching { display.state != Display.STATE_OFF }.getOrDefault(false),
            kind = SecondScreenPolicy.classify(name, flags, builtInSink, externalSink),
            flags = flags
        )
    }

    /**
     * Real pixel size and density.
     *
     * `getRealMetrics` is the primary source because it reflects the display's current override
     * (the Thor's lower panel reports 1080×1240 native, overridden to 1240×1080) and works on
     * displays the app does not own. `Display.Mode` is the fallback when metrics have not been
     * populated yet; its size is the native panel size and may be portrait on a landscape panel,
     * so it is never preferred.
     */
    @Suppress("DEPRECATION") // getRealMetrics is the only size source that also covers overlays
    private fun measure(display: Display): Triple<Int, Int, Int> {
        val metrics = DisplayMetrics()
        val metricsOk = runCatching { display.getRealMetrics(metrics) }.isSuccess
        if (metricsOk && metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            return Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
        }
        val mode = runCatching { display.mode }.getOrNull()
        if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
            return Triple(mode.physicalWidth, mode.physicalHeight, if (metricsOk) metrics.densityDpi else 0)
        }
        return Triple(
            if (metricsOk) metrics.widthPixels else 0,
            if (metricsOk) metrics.heightPixels else 0,
            if (metricsOk) metrics.densityDpi else 0
        )
    }

    private fun productInfo(display: Display): DeviceProductInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { display.deviceProductInfo }.getOrNull()
        } else {
            null
        }
}
