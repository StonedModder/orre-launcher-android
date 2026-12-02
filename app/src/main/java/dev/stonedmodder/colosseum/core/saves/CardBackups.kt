/*
 * The live memory card's own backups.
 *
 * The app's save library (SaveStore) holds `.gci` copies the player chose to keep. This is the other
 * half of the promise: the card the game actually writes — `files/card-a.mcr` — is snapshotted before
 * every launch, so a session that corrupts it (a torn write, a bad import, a crash mid-save) costs
 * one play, not the save. The desktop launcher does the same thing (saves.js: a copy beside the card
 * before play); the Android port's card layer only writes `card-a.mcr.bak` when it mounts, which is
 * too late — by then the game has already opened the card.
 *
 * Each snapshot is a whole dated copy plus a `sha256sum`-format sidecar, so a backup can be proved
 * intact before it is allowed to replace the card, and can be checked from a shell without this app.
 * Only the newest [retention] are kept: a card is ~483 KiB, and a folder that grows forever is a
 * storage warning waiting to happen.
 */

package dev.stonedmodder.colosseum.core.saves

import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * One dated copy of the live memory card.
 *
 * @property id the file name inside the backups folder, e.g. `card-a-20261201T120000Z.mcr`; it sorts
 *   by time, so the newest backup is also the name that sorts last.
 * @property createdAt when the snapshot was taken, from the name (a copied file's mtime is not the
 *   time it was taken).
 * @property bytes size of the copy.
 * @property sha256 SHA-256 of the copy, as its sidecar records it.
 * @property path absolute path, for a share intent.
 */
data class CardBackup(
    val id: String,
    val createdAt: Long,
    val bytes: Long,
    val sha256: String,
    val path: String
)

/**
 * Dated snapshots of the live card.
 *
 * [cardFile] is the card the game writes (`files/card-a.mcr`); [backupsDir] is where the copies go.
 * [retention] is how many are kept, newest first; it is clamped to at least 1, because a backup
 * setting of zero would silently turn the safety net off.
 *
 * Methods block on file I/O; callers run them on an I/O dispatcher.
 */
class CardBackups(
    private val cardFile: File,
    private val backupsDir: File,
    private val retention: Int = DEFAULT_RETENTION,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private val lock = Any()

    /** How many snapshots are kept. */
    val keep: Int = retention.coerceAtLeast(1)

    /** The card being backed up. */
    val card: File get() = cardFile

    /** Folder the snapshots live in. */
    val directory: File get() = backupsDir

    // Taking ----------------------------------------------------------------

    /**
     * Snapshots the card before a launch.
     *
     * Returns null when there is no card yet (a first run has nothing to protect). Identical bytes
     * are not copied twice: if the newest snapshot already holds exactly what the card holds, that
     * snapshot is returned and no file is written, so ten launches without playing leave one backup
     * rather than ten copies of the same card.
     */
    fun snapshotBeforeLaunch(): CardBackup? = snapshot()

    /** [snapshotBeforeLaunch], under the name the rest of this class uses. */
    fun snapshot(): CardBackup? = synchronized(lock) {
        if (!cardFile.isFile) return null
        val bytes = cardFile.readBytes()
        if (bytes.isEmpty()) return null
        val hash = sha256Hex(bytes)
        val newest = list().firstOrNull()
        if (newest != null && newest.sha256 == hash) {
            prune()
            return newest
        }
        backupsDir.mkdirs()
        val created = clock()
        val id = idFor(created)
        val target = File(backupsDir, id)
        writeAtomicFile(target, bytes)
        // The sidecar is written last: a snapshot without one is not listed, so a crash between the
        // two writes leaves an ignored file rather than a backup that claims a hash it does not have.
        writeAtomicFile(sidecar(id), "$hash  $id\n".toByteArray(Charsets.UTF_8))
        prune()
        CardBackup(id, created, bytes.size.toLong(), hash, target.absolutePath)
    }

    // Reading ---------------------------------------------------------------

    /** Every snapshot, newest first. A copy without a valid sidecar is ignored. */
    fun list(): List<CardBackup> = synchronized(lock) {
        backupsDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(EXTENSION, ignoreCase = true) }
            .mapNotNull { file ->
                val hash = readSidecar(file.name) ?: return@mapNotNull null
                val created = stampOf(file.name) ?: file.lastModified()
                CardBackup(file.name, created, file.length(), hash, file.absolutePath)
            }
            .sortedWith(compareByDescending<CardBackup> { it.createdAt }.thenByDescending { it.id })
    }

    /** The newest snapshot, or null when none was taken yet. */
    fun newest(): CardBackup? = list().firstOrNull()

    /** True when [id]'s bytes still hash to what its sidecar says. */
    fun verify(id: String): Boolean = synchronized(lock) {
        val file = File(backupsDir, id)
        val expected = readSidecar(id) ?: return false
        file.isFile && sha256Hex(file.readBytes()) == expected
    }

    // Restoring -------------------------------------------------------------

    /**
     * Puts snapshot [id] back on the card.
     *
     * The copy is checked against its sidecar before anything is written, and whatever the card
     * holds now is snapshotted first, so a restore can itself be undone. A damaged backup is
     * reported rather than applied.
     */
    fun restore(id: String): CardBackup = synchronized(lock) {
        val file = File(backupsDir, id)
        if (!file.isFile) throw GciException("That backup is no longer on this device.")
        val record = list().firstOrNull { it.id == id }
            ?: throw GciException("That backup has no SHA-256 beside it, so it cannot be checked. Choose another.")
        val bytes = file.readBytes()
        val actual = sha256Hex(bytes)
        if (actual != record.sha256) {
            throw GciException(
                "The backup of the memory card is damaged: its SHA-256 does not match. Choose another backup."
            )
        }
        val current = if (cardFile.isFile) sha256Hex(cardFile.readBytes()) else null
        if (current == actual) return record
        // Snapshot before replacing: the card may hold progress the player has not saved anywhere else.
        if (current != null) snapshot()
        writeAtomicFile(cardFile, bytes)
        record
    }

    // Internals -------------------------------------------------------------

    /**
     * Drops everything past the newest [keep].
     *
     * The copy is deleted before its sidecar, so a snapshot is either listed-and-checkable or gone;
     * a leftover sidecar with no card is never listed.
     */
    private fun prune() {
        val all = list()
        for (old in all.drop(keep)) {
            File(backupsDir, old.id).delete()
            sidecar(old.id).delete()
        }
    }

    /** The prefix every snapshot shares: the card's own name without its extension. */
    private val prefix: String get() = cardFile.nameWithoutExtension + "-"

    private fun sidecar(id: String): File = File(backupsDir, "$id$SIDECAR")

    /** The hash a sidecar records, or null when it is missing or not a SHA-256 line. */
    private fun readSidecar(id: String): String? {
        val file = sidecar(id)
        if (!file.isFile) return null
        val line = runCatching { file.readText(Charsets.UTF_8).lineSequence().firstOrNull() }.getOrNull()
            ?: return null
        val hash = line.trim().split(' ', '\t').firstOrNull() ?: return null
        return hash.takeIf { it.length == 64 && it.all { char -> char in '0'..'9' || char in 'a'..'f' } }
    }

    /** The time a snapshot's name carries, or null when the name is not one this class wrote. */
    private fun stampOf(id: String): Long? {
        val stamp = id.removePrefix(prefix).substringBefore('.').substringBefore('-')
        if (stamp.length != 16) return null
        return try {
            LocalDateTime.parse(stamp, STAMP).toInstant(ZoneOffset.UTC).toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** A name no earlier snapshot holds; a second snapshot in the same second gets `-2`. */
    private fun idFor(created: Long): String {
        val text = stamp(created)
        var candidate = "$prefix$text$EXTENSION"
        var suffix = 2
        while (File(backupsDir, candidate).exists() || sidecar(candidate).exists()) {
            candidate = "$prefix$text-$suffix$EXTENSION"
            suffix++
        }
        return candidate
    }

    /** The UTC wall clock a backup's name carries. */
    private fun stamp(at: Long): String =
        STAMP.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneOffset.UTC))

    companion object {

        /** How many snapshots are kept when the caller does not say. */
        const val DEFAULT_RETENTION = 10

        /** The card the native card layer opens. */
        const val CARD_NAME = "card-a.mcr"

        /** Backups keep the card's extension so they can be copied back by hand. */
        const val EXTENSION = ".mcr"

        /** `sha256sum` reads this file as it is, so a backup can be checked without this app. */
        const val SIDECAR = ".sha256"

        private val STAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    }
}
