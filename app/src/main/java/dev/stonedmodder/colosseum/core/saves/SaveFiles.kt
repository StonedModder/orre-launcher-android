/*
 * Small file helpers shared by the save library, the card backups and the slots.
 *
 * Every write here is atomic: a reader (or the game, or a crash) sees the file as it was or as it
 * became, never half-written. A memory card is the one file in this app that must never be left
 * torn, and the same rule makes a backup usable the moment it appears.
 */

package dev.stonedmodder.colosseum.core.saves

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Writes [bytes] to [target] so a reader sees the old file or the new one, never half of either. */
internal fun writeAtomicFile(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val temporary = File(target.parentFile, ".${target.name}.part")
    try {
        FileOutputStream(temporary).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
        )
    } finally {
        temporary.delete()
    }
}

/** Copies [source] over [target] with the same guarantee as [writeAtomicFile]. */
internal fun copyAtomicFile(source: File, target: File) {
    writeAtomicFile(target, source.readBytes())
}

/**
 * A file name that stays inside one folder.
 *
 * Anything that is not a letter, digit, dot, dash or underscore becomes an underscore, so a name
 * read out of a save header can never escape the directory it is written into.
 */
internal fun safeFileName(name: String, fallback: String): String {
    val cleaned = name.map { if (it.isLetterOrDigit() || it == '_' || it == '-' || it == '.') it else '_' }
        .joinToString("")
        .trim('.', ' ')
        .take(96)
    // A name of only dots and underscores ("..", "../..") is no name at all.
    return if (cleaned.any { it.isLetterOrDigit() }) cleaned else fallback
}

/**
 * Files handed to other apps.
 *
 * The save library lives in the app's private storage, which no file manager can open, so a save or
 * a backup is copied into a cache folder first and shared from there through the app's
 * [androidx.core.content.FileProvider]. [stage] is the part that can be reasoned about without
 * Android: it is a copy, under a name another app can keep, that never leaves a partial file.
 */
object SaveFiles {

    /** Folder the shared copies live in, under the app's cache. */
    const val SHARED_DIR = "shared"

    /**
     * Copies [source] into [sharedDir] as [name], replacing whatever was staged before it.
     *
     * The folder is the app's own cache, so anything else in it is a previous share that the app is
     * free to drop: keeping one copy per share keeps a 483 KiB card from piling up.
     */
    fun stage(source: File, sharedDir: File, name: String = source.name): File {
        if (!source.isFile) throw GciException("That save is no longer on this device.")
        sharedDir.mkdirs()
        val target = File(sharedDir, safeFileName(name, "save.bin"))
        val bytes = source.readBytes()
        // A share of the same bytes again is already staged; leave it in place.
        if (target.isFile && target.length() == bytes.size.toLong() && target.readBytes().contentEquals(bytes)) {
            clearStaged(sharedDir, keep = target)
            return target
        }
        writeAtomicFile(target, bytes)
        clearStaged(sharedDir, keep = target)
        return target
    }

    /** Deletes every staged copy except [keep]. */
    fun clearStaged(sharedDir: File, keep: File? = null) {
        val children = sharedDir.listFiles() ?: return
        for (child in children) {
            if (child.isFile && child.absolutePath != keep?.absolutePath) child.delete()
        }
    }
}