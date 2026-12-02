package dev.stonedmodder.colosseum.ui.main.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Compact, human byte counts: `1.36 GB`, `512 KB`, `0 B`. */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    if (unit == 0) return "$bytes B"
    val pattern = if (value >= 100) "%.0f %s" else "%.1f %s"
    return String.format(Locale.US, pattern, value, units[unit])
}

/** `42%` for a 0..1 fraction. */
fun formatPercent(fraction: Float): String = "${(fraction.coerceIn(0f, 1f) * 100).roundToInt()}%"

/** Local date and time, English, e.g. `8 Nov 2026, 14:05`. */
fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return "—"
    return SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US).format(Date(millis))
}

/** The first [chars] characters of a hex digest, with an ellipsis when it was cut. */
fun shortHash(hash: String?, chars: Int = 12): String? {
    if (hash.isNullOrBlank()) return null
    return if (hash.length <= chars) hash else hash.take(chars) + "…"
}

/** Wall-clock time for a log line, `14:05:09`. */
fun formatClock(millis: Long): String {
    if (millis <= 0L) return "--:--:--"
    return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(millis))
}

/** Six-byte game id plus a revision marker, e.g. `GC6E01 · rev 0`. */
fun gameIdLine(gameId: String?, revision: Int?): String? = when {
    gameId == null -> null
    revision == null -> gameId
    else -> "$gameId · rev $revision"
}
