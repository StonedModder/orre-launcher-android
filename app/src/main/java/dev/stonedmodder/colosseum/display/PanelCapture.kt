package dev.stonedmodder.colosseum.display

import java.io.File
import java.util.Locale

/**
 * Naming and result reporting for a `PixelCopy` capture of the companion panel.
 *
 * **Why PixelCopy at all.** The Thor's lower panel carries `FLAG_SECURE`, so
 * `adb shell screencap -d 4` returns a **0-byte** file and `screenrecord --display-id` is the only
 * shell-side route. A capture from inside the app is the only way a script can prove what the panel
 * actually rendered — tab, scroll position, live party and all. `PixelCopy` photographs the panel's
 * own window surface, which is allowed for the owning process even when the display is secure.
 *
 * The mechanics live in the two hosts ([SecondScreenController.capturePanelTo] and
 * [CompanionActivity.capturePanelTo]); everything that can be *wrong* about the result — a bad name, an
 * unreadable code — is decided here and unit-tested, so a device run reports "why" instead of a bare
 * boolean.
 */
object PanelCapture {

    /** `PixelCopy.SUCCESS`. */
    const val SUCCESS: Int = 0

    /** `PixelCopy.ERROR_UNKNOWN`. */
    const val ERROR_UNKNOWN: Int = 1

    /** `PixelCopy.ERROR_TIMEOUT`. */
    const val ERROR_TIMEOUT: Int = 2

    /** `PixelCopy.ERROR_SOURCE_INVALID`. */
    const val ERROR_SOURCE_INVALID: Int = 3

    /** `PixelCopy.ERROR_DESTINATION_INVALID`. */
    const val ERROR_DESTINATION_INVALID: Int = 4

    /** `PixelCopy.ERROR_SOURCE_NO_DATA`. */
    const val ERROR_SOURCE_NO_DATA: Int = 5

    /** `PixelCopy.ERROR_SOURCE_INCOMPLETE`. */
    const val ERROR_SOURCE_INCOMPLETE: Int = 6

    /** Prefix for every capture, so a pull can glob `panel-*.png`. */
    const val PREFIX: String = "panel-"

    /**
     * `panel-<epoch-millis>.png`.
     *
     * The timestamp is in the name rather than a fixed one so two captures in a session are both
     * kept: the interesting comparison is "before the tap" against "after the tap", and a fixed name
     * silently destroys the first.
     */
    fun fileName(nowMillis: Long): String =
        PREFIX + String.format(Locale.ROOT, "%013d", nowMillis.coerceAtLeast(0L)) + ".png"

    /** [fileName] inside [dir], creating nothing (the writer creates the directory). */
    fun fileIn(dir: File, nowMillis: Long): File = File(dir, fileName(nowMillis))

    /** Player- and log-facing text for a `PixelCopy` result code. */
    fun resultText(code: Int): String = when (code) {
        SUCCESS -> "copied"
        ERROR_UNKNOWN -> "the copy failed for an unknown reason"
        ERROR_TIMEOUT -> "the copy timed out before a frame was available"
        ERROR_SOURCE_INVALID -> "the panel window is not a valid copy source"
        ERROR_DESTINATION_INVALID -> "the destination bitmap was rejected"
        ERROR_SOURCE_NO_DATA -> "the panel has not drawn a frame yet"
        ERROR_SOURCE_INCOMPLETE -> "the panel frame was incomplete"
        else -> "pixel copy failed (code $code)"
    }
}
