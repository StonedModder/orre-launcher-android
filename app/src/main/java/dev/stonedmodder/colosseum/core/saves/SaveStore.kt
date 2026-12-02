/*
 * The save library.
 *
 * The desktop launcher manages the port's live memory card; on Android the card belongs to the
 * emulator, so this app keeps its own copies: an explicit library of `.gci` files, plus dated zip
 * backups of that library. Every file is hashed so a copy can be proved intact before it replaces
 * anything.
 */

package dev.stonedmodder.colosseum.core.saves

import dev.stonedmodder.colosseum.core.SaveSlot
import dev.stonedmodder.colosseum.core.SaveSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** One backup zip in the backups folder. */
data class SaveBackup(
    val id: String,
    val createdAt: Long,
    val reason: String,
    val files: Int,
    val bytes: Long
)

/**
 * Reads and writes the save library.
 *
 * [savesDir] holds one `.gci` per save, named after its GCI header so exports keep the name Dolphin
 * expects. [backupsDir] holds timestamped zips written by [backup]; a zip is only usable when its
 * manifest and every file hash inside it check out.
 *
 * Methods block on file I/O; callers run them on an I/O dispatcher.
 */
class SaveStore(
    private val savesDir: File,
    private val backupsDir: File,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private val lock = Any()

    /** Folder the library lives in. */
    val savesDirectory: File get() = savesDir

    /** Folder the backup zips live in. */
    val backupsDirectory: File get() = backupsDir

    // Reading ----------------------------------------------------------------

    /** Every save in the library, newest first. */
    fun list(): List<SaveSlot> = synchronized(lock) {
        savesDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".gci", ignoreCase = true) }
            .mapNotNull { file -> runCatching { slotOf(file) }.getOrNull() }
            .sortedWith(compareByDescending<SaveSlot> { it.modifiedAt }.thenBy { it.fileName })
    }

    fun slot(id: String): SaveSlot? = synchronized(lock) {
        val file = resolve(id).takeIf { it.isFile } ?: return null
        runCatching { slotOf(file) }.getOrNull()
    }

    /** The bytes of one library save. */
    fun read(id: String): ByteArray = synchronized(lock) {
        val file = resolve(id)
        if (!file.isFile) throw IOException("That save is no longer in the library.")
        file.readBytes()
    }

    fun savesBytes(): Long = sizeOf(savesDir)

    fun backupsBytes(): Long = sizeOf(backupsDir)

    // Writing ----------------------------------------------------------------

    /**
     * Adds [bytes] to the library.
     *
     * The existing copy of the same save is backed up first, so re-importing a save cannot lose
     * the one it replaces and a failed write leaves the library as it was.
     */
    fun import(bytes: ByteArray): SaveSlot = synchronized(lock) {
        val save = GciSave.parse(bytes)
        if (!save.isColosseum) {
            throw GciException("This save is for ${save.gameId}, not Pokémon Colosseum (GC6E01).")
        }
        savesDir.mkdirs()
        val target = File(savesDir, "${safeFileName(save.fileName, GciSave.FILE_NAME)}.gci")
        if (target.isFile) backup("before-import")
        writeAtomicFile(target, bytes)
        slotOf(target)
    }

    /** Writes a library save out to [out] (a SAF stream, usually) and returns its file name. */
    fun export(id: String, out: OutputStream): String = synchronized(lock) {
        val file = resolve(id)
        if (!file.isFile) throw IOException("That save is no longer in the library.")
        val bytes = file.readBytes()
        out.use { it.write(bytes) }
        file.name
    }

    /** Deletes one library save. Returns false when it was already gone. */
    fun delete(id: String): Boolean = synchronized(lock) {
        val file = resolve(id)
        file.isFile && file.delete()
    }

    // Backups ----------------------------------------------------------------

    /**
     * Zips the whole library into [backupsDir].
     *
     * The manifest is written inside the same zip, so a half-written backup can never look
     * complete: [backups] and [restore] both require it. Returns null when there was nothing to
     * back up.
     */
    fun backup(reason: String = "manual"): SaveBackup? = synchronized(lock) {
        val files = savesDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".gci", ignoreCase = true) }
            .sortedBy { it.name }
        if (files.isEmpty()) return null
        backupsDir.mkdirs()
        val created = clock()
        val id = backupId(created)
        val target = File(backupsDir, id)
        val temporary = File(backupsDir, ".$id.part")
        val records = ArrayList<Triple<String, Long, String>>(files.size)
        try {
            ZipOutputStream(FileOutputStream(temporary).buffered()).use { zip ->
                for (file in files) {
                    val bytes = file.readBytes()
                    val hash = sha256Hex(bytes)
                    // The hash is taken from the very bytes written, so the manifest describes the zip.
                    records += Triple(file.name, bytes.size.toLong(), hash)
                    zip.putNextEntry(ZipEntry("files/${file.name}"))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(manifest(created, reason, records).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (error: IOException) {
            temporary.delete()
            throw error
        }
        SaveBackup(
            id = id,
            createdAt = created,
            reason = reason,
            files = records.size,
            bytes = target.length()
        )
    }

    /** Every usable backup, newest first. A zip without a valid manifest is ignored. */
    fun backups(): List<SaveBackup> = synchronized(lock) {
        backupsDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
            .mapNotNull { file ->
                runCatching {
                    ZipFile(file).use { zip ->
                        val manifest = readManifest(zip)
                        SaveBackup(
                            id = file.name,
                            createdAt = manifest.createdAt,
                            reason = manifest.reason,
                            files = manifest.files.size,
                            bytes = file.length()
                        )
                    }
                }.getOrNull()
            }
            .sortedByDescending { it.createdAt }
    }

    /**
     * Puts a backed-up copy of [id] back in the library.
     *
     * The newest copy that differs from what the library holds now wins, so restoring after an
     * import returns the version before it rather than the one already on disk. The current library
     * is backed up first, which makes a restore undoable; every candidate is checked against its
     * manifest hash before anything is written, and a damaged backup is reported rather than
     * silently skipped.
     */
    fun restore(id: String): SaveSlot = synchronized(lock) {
        val target = resolve(id)
        val name = target.name
        val current = if (target.isFile) sha256Hex(target.readBytes()) else null
        val available = backups()
        if (available.isEmpty()) {
            throw GciException(
                "There is no backup of ${name.replace('_', ' ')} to restore. " +
                    "Back up your saves first, then try again."
            )
        }
        val candidate = available.asSequence().mapNotNull { backup ->
            val bytes = backupEntry(backup.id, name) ?: return@mapNotNull null
            if (current != null && sha256Hex(bytes) == current) null else bytes
        }.firstOrNull()
            ?: throw GciException(
                "${name.replace('_', ' ')} already matches every backup, so there is nothing to restore."
            )
        if (list().isNotEmpty()) backup("before-restore")
        savesDir.mkdirs()
        writeAtomicFile(target, candidate)
        slotOf(target)
    }

    // Internals --------------------------------------------------------------

    /** The bytes of [name] inside backup [backupId], after checking them against the manifest. */
    private fun backupEntry(backupId: String, name: String): ByteArray? {
        val file = File(backupsDir, backupId)
        if (!file.isFile) return null
        return runCatching {
            ZipFile(file).use { zip ->
                val manifest = readManifest(zip)
                val record = manifest.files.firstOrNull { it.name == name } ?: return null
                val entry = zip.getEntry("files/$name") ?: return null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                if (bytes.size.toLong() != record.bytes || sha256Hex(bytes) != record.sha256) {
                    throw GciException(
                        "The backup of ${name.replace('_', ' ')} is damaged: its SHA-256 does not match. " +
                            "Choose another backup."
                    )
                }
                bytes
            }
        }.getOrElse { error ->
            if (error is GciException) throw error
            null
        }
    }

    private fun slotOf(file: File): SaveSlot {
        val bytes = file.readBytes()
        val parsed = runCatching { GciSave.parse(bytes) }.getOrNull()
        return SaveSlot(
            id = file.name,
            fileName = file.name,
            bytes = bytes.size.toLong(),
            modifiedAt = parsed?.modifiedAt?.takeIf { it > 0 } ?: file.lastModified(),
            sha256 = sha256Hex(bytes),
            source = SaveSource.LIBRARY,
            gameId = parsed?.gameId,
            summary = parsed?.summary?.line(),
            path = file.absolutePath
        )
    }

    /** One library file name, refusing anything that is not a plain name inside the library. */
    private fun resolve(id: String): File {
        if (id.isBlank() || id.contains('/') || id.contains('\\') || id == "." || id == "..") {
            throw IOException("That is not a save in the library.")
        }
        return File(savesDir, id)
    }

    private fun backupId(created: Long): String {
        val stamp = STAMP.format(Instant.ofEpochMilli(created))
        var candidate = "$stamp.zip"
        var suffix = 2
        while (File(backupsDir, candidate).exists()) {
            candidate = "$stamp-$suffix.zip"
            suffix++
        }
        return candidate
    }

    private class Record(val name: String, val bytes: Long, val sha256: String, val gameId: String)

    private class Manifest(val createdAt: Long, val reason: String, val files: List<Record>)

    private fun manifest(created: Long, reason: String, records: List<Triple<String, Long, String>>): String =
        buildString {
            appendLine("version=1")
            appendLine("created=${STAMP_ISO.format(Instant.ofEpochMilli(created))}")
            appendLine("reason=$reason")
            appendLine("count=${records.size}")
            for ((name, bytes, hash) in records) appendLine("file=$name|$bytes|$hash|${GciSave.GAME_ID}")
        }

    private fun readManifest(zip: ZipFile): Manifest {
        val entry = zip.getEntry(MANIFEST) ?: throw IOException("This backup has no manifest.")
        val lines = zip.getInputStream(entry).use { it.readBytes() }.toString(Charsets.UTF_8).lines()
        var created = 0L
        var reason = ""
        val files = ArrayList<Record>()
        for (line in lines) {
            when {
                line.startsWith("created=") ->
                    created = runCatching { Instant.parse(line.removePrefix("created=")).toEpochMilli() }
                        .getOrDefault(0)
                line.startsWith("reason=") -> reason = line.removePrefix("reason=")
                line.startsWith("file=") -> {
                    val parts = line.removePrefix("file=").split('|')
                    if (parts.size >= 4 && parts[1].toLongOrNull() != null) {
                        files += Record(parts[0], parts[1].toLong(), parts[2], parts[3])
                    }
                }
            }
        }
        if (files.isEmpty()) throw IOException("This backup's manifest lists no saves.")
        return Manifest(created, reason, files)
    }

    private fun sizeOf(dir: File): Long {
        var total = 0L
        val pending = ArrayDeque<File>()
        pending.addLast(dir)
        while (pending.isNotEmpty()) {
            val current = pending.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) pending.addLast(child) else total += child.length()
            }
        }
        return total
    }

    private companion object {
        const val MANIFEST = "manifest.txt"

        /** Backup ids sort by time, so the newest is also the name that sorts last. */
        val STAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

        val STAMP_ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT
    }
}