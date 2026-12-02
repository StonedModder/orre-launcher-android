/*
 * Small shared helpers: sizes and dates for the UI, storage accounting, and the changelog parser.
 *
 * The changelog is a port of `src/changelog.js`: the same `changelog.json` the desktop launcher
 * publishes, read defensively, because it arrives as untrusted JSON and is shown to the player.
 */

package dev.stonedmodder.colosseum.core.data

import dev.stonedmodder.colosseum.core.StorageInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Byte counts, dates and durations, in the wording the rest of the app uses. */
object Format {

    private val UNITS = listOf("bytes", "KB", "MB", "GB", "TB")

    /**
     * A file size for people: "512 bytes", "96 KB", "1.9 GB".
     *
     * One decimal place above 100 units, none below, so a list of saves does not jitter and a
     * 2 GB download still reads as a real number.
     */
    fun bytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes ${if (bytes == 1L) "byte" else "bytes"}"
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < UNITS.lastIndex) {
            value /= 1024
            unit++
        }
        val text = if (value >= 100) String.format(Locale.UK, "%.0f", value)
        else String.format(Locale.UK, "%.1f", value)
        return "$text ${UNITS[unit]}"
    }

    /** "1,351 MB" — the unit the desktop launcher uses to describe disc sizes. */
    fun megabytes(bytes: Long): String = "${grouped(Math.round(bytes / 1048576.0))} MB"

    /** "8 Nov 2026" in the device's time zone. */
    fun date(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DATE.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** "8 Nov 2026, 14:05". */
    fun dateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DATE_TIME.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** "just now", "5 minutes ago", "2 days ago" — for when something was last checked. */
    fun since(millis: Long, now: Long = System.currentTimeMillis()): String {
        val seconds = ((now - millis) / 1000).coerceAtLeast(0)
        return when {
            seconds < 45 -> "just now"
            seconds < 90 -> "a minute ago"
            seconds < 3600 -> "${plural(seconds / 60, "minute")} ago"
            seconds < 7200 -> "an hour ago"
            seconds < 86_400 -> "${plural(seconds / 3600, "hour")} ago"
            seconds < 172_800 -> "yesterday"
            else -> "${plural(seconds / 86_400, "day")} ago"
        }
    }

    private fun plural(value: Long, unit: String): String =
        if (value == 1L) "1 $unit" else "$value ${unit}s"

    private fun grouped(value: Long): String =
        value.toString().reversed().chunked(3).joinToString(",").reversed()

    private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
    private val DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.UK)
}

/** How much of the device the app is using, for the storage row in Settings. */
object StorageUsage {

    /**
     * Measures [filesDir] and splits out the three folders that dominate it.
     *
     * The texture pack is 2 GB unpacked, so it is measured separately from "app": the storage screen
     * has to be able to say "remove the HD textures" as the one big win.
     */
    fun compute(
        filesDir: File,
        texturesDir: File,
        savesDir: File,
        backupsDir: File,
        freeBytes: Long
    ): StorageInfo {
        val textures = directoryBytes(texturesDir)
        val saves = directoryBytes(savesDir)
        val backups = directoryBytes(backupsDir)
        val app = (directoryBytes(filesDir) - textures - saves - backups).coerceAtLeast(0)
        return StorageInfo(
            appBytes = app,
            texturesBytes = textures,
            savesBytes = saves,
            backupsBytes = backups,
            freeBytes = freeBytes.coerceAtLeast(0)
        )
    }

    /** Total bytes under [dir], following real subdirectories only. */
    fun directoryBytes(dir: File): Long {
        var total = 0L
        val pending = ArrayDeque<File>()
        pending.addLast(dir)
        while (pending.isNotEmpty()) {
            val children = pending.removeLast().listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) pending.addLast(child) else total += child.length()
            }
        }
        return total
    }
}

/** One launcher release from `changelog.json`, with the game version it pins. */
data class ChangelogRelease(
    val version: String,
    val date: String?,
    val title: String,
    /** A hotfix names the release it fixes, whose notes are shown in full under it. */
    val hotfixFor: String?,
    val launcher: List<String>,
    val game: List<String>
)

/** Beta's hand-written notes: newer than any release, so they are not part of `releases`. */
data class ChangelogNotes(val launcher: List<String>, val game: List<String>)

data class Changelog(
    val releases: List<ChangelogRelease> = emptyList(),
    val beta: ChangelogNotes? = null
) {
    fun release(version: String?): ChangelogRelease? {
        val base = ChangelogParser.baseVersion(version) ?: return null
        return releases.firstOrNull { it.version == base }
    }
}

/**
 * Reads, merges and filters `changelog.json`.
 *
 * Everything is normalised before use: a changelog is published JSON that may be stale, truncated
 * by a proxy, or edited by hand, and none of that may crash the About screen.
 */
object ChangelogParser {

    private val VERSION = Regex("^\\d+\\.\\d+\\.\\d+$")
    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val COMMIT = Regex("^[a-f0-9]{40}$")
    private val BETA = Regex("^\\d+\\.\\d+\\.\\d+-beta\\.")

    private const val MAX_TEXT = 400
    private const val MAX_ITEMS = 60
    private const val MAX_TITLE = 120
    private const val MAX_GAME_VERSION = 40

    /** Parses untrusted JSON. Unreadable input yields an empty changelog, never an exception. */
    fun parse(text: String): Changelog {
        val root = try {
            Json.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            return Changelog()
        }
        val seen = mutableSetOf<String>()
        val releases = ArrayList<ChangelogRelease>()
        for (element in root.array("releases")) {
            val release = normalizeRelease(element as? JsonObject ?: continue)
            if (release == null || !seen.add(release.version)) continue
            releases += release
        }
        releases.sortWith { a, b -> compareVersions(b.version, a.version) }
        return Changelog(releases = releases, beta = normalizeBeta(root["beta"] as? JsonObject))
    }

    /**
     * Published notes win for each version they carry, so a correction reaches players; versions
     * only the bundled copy has (a newer preview) stay. Beta's notes always come from the
     * published file, because they follow the main branch.
     */
    fun merge(published: Changelog, bundled: Changelog): Changelog {
        val versions = published.releases.map { it.version }.toSet()
        val releases = (published.releases + bundled.releases.filter { it.version !in versions })
            .sortedWith { a, b -> compareVersions(b.version, a.version) }
        return Changelog(releases = releases, beta = published.beta ?: bundled.beta)
    }

    /** "0.1.55-beta.25" -> "0.1.55": previews share the notes of the version they build on. */
    fun baseVersion(version: String?): String? {
        val base = version?.split('-', '+')?.firstOrNull() ?: return null
        return if (VERSION.matches(base)) base else null
    }

    fun isBeta(version: String?): Boolean = BETA.containsMatchIn(version.orEmpty())

    fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until 3) {
            val difference = (left.getOrNull(i) ?: 0) - (right.getOrNull(i) ?: 0)
            if (difference != 0) return if (difference > 0) 1 else -1
        }
        return 0
    }

    /**
     * Releases to show once after an update: newer than the last version the player saw, up to the
     * running one. A new install has nothing to catch up on.
     */
    fun unseen(
        changelog: Changelog,
        seen: String?,
        current: String,
        returning: Boolean
    ): List<ChangelogRelease> {
        val running = baseVersion(current) ?: return emptyList()
        val lastSeen = baseVersion(seen)
            ?: return if (returning) changelog.releases.filter { it.version == running } else emptyList()
        return changelog.releases.filter {
            compareVersions(it.version, lastSeen) > 0 && compareVersions(it.version, running) <= 0
        }
    }

    private fun normalizeRelease(entry: JsonObject): ChangelogRelease? {
        val version = entry.string("version") ?: return null
        if (!VERSION.matches(version)) return null
        val game = entry["game"] as? JsonObject
        val gameChanges = game?.let { changes(it["changes"]) }.orEmpty()
        val launcher = changes(entry["launcher"])
        if (launcher.isEmpty() && gameChanges.isEmpty()) return null
        return ChangelogRelease(
            version = version,
            date = entry.string("date")?.takeIf { DATE.matches(it) },
            title = entry.string("title")?.trim()?.take(MAX_TITLE).orEmpty(),
            hotfixFor = entry.string("hotfixFor")?.takeIf { VERSION.matches(it) },
            launcher = launcher,
            game = gameChanges
        )
    }

    private fun normalizeBeta(beta: JsonObject?): ChangelogNotes? {
        beta ?: return null
        val notes = ChangelogNotes(changes(beta["launcher"]), changes(beta["game"]))
        return if (notes.launcher.isEmpty() && notes.game.isEmpty()) null else notes
    }

    private fun changes(element: kotlinx.serialization.json.JsonElement?): List<String> =
        (element as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_ITEMS)
            .map { it.take(MAX_TEXT) }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.array(key: String): List<kotlinx.serialization.json.JsonElement> =
        (this[key] as? JsonArray) ?: emptyList()
}
