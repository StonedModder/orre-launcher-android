package dev.stonedmodder.colosseum.ui.companion.components

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formatting for the companion panel.
 *
 * Kept here rather than in `core` because it is player-facing presentation: sizes are rounded the
 * way the panel prints them, dates use a fixed short form that fits one line on a 3.92" screen, and
 * hashes are truncated so a save row never wraps.
 */

private val ShortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

private val units = listOf("B", "KB", "MB", "GB", "TB")

/** e.g. `65536` → "64 KB", `2147483648` → "2.0 GB". Base 1024, one decimal from MB up. */
internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    if (bytes < 1024) return "$bytes B"
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    // Whole numbers read better without a trailing ".0" below a megabyte.
    return if (index <= 1) {
        String.format(Locale.UK, "%.0f %s", value, units[index])
    } else {
        String.format(Locale.UK, "%.1f %s", value, units[index])
    }
}

/** `1710000000000` → "12 Mar 2024". Zero means "never", which is printed as a dash. */
internal fun formatDate(epochMillis: Long): String {
    if (epochMillis <= 0) return "—"
    return runCatching {
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().format(ShortDate)
    }.getOrDefault("—")
}

/** `"a1b2c3d4e5f6..."` → "a1b2c3d4e5f6…": enough to compare two saves by eye. */
internal fun formatHashPrefix(sha: String?, length: Int = 12): String {
    if (sha.isNullOrBlank()) return "—"
    return if (sha.length <= length) sha else sha.take(length) + "…"
}
