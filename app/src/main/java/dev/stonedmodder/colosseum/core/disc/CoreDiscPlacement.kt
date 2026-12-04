/*
 * Put the staged disc where the native core actually opens it.
 *
 * The stager writes `files/discs/<original-name>.iso`. The core's Android entry point
 * (`host/android_main.c` → `colo_android_disc()`) opens exactly one path:
 *
 *     <SDL_AndroidGetInternalStoragePath()>/disc.iso
 *
 * which is `context.filesDir/disc.iso`. Until 0.0.4 those two never met on a fresh install:
 * the launcher reported the staged copy as ready, started SdlGameActivity, SDL_main ran,
 * fopen failed, colo_boot returned, SDL called finish(), and the watchdog (wrongly) said
 * "verified" because it had seen onResume before onDestroy. Samsung SM-S948U and Retroid
 * Pocket Duo both reproduced that in the field; the Thor hid it because a development push
 * had left a real `files/disc.iso` behind.
 *
 * This object is the placement step. Prefer a hard link (same bytes, no 1.4 GB copy); fall
 * back to a byte copy when the filesystem refuses the link. Pure java.io so the JVM tests
 * exercise the real code.
 */

package dev.stonedmodder.colosseum.core.disc

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Placement could not produce a readable `disc.iso`. Message is for the player. */
class CoreDiscPlacementException(message: String, cause: Throwable? = null) : IOException(message, cause)

object CoreDiscPlacement {

    /** The single file name `colo_android_disc()` appends to the internal storage path. */
    const val NAME = "disc.iso"

    /**
     * Makes [filesDir]/[NAME] hold the same bytes as [staged].
     *
     * @return the placed file (always `File(filesDir, NAME)` when it succeeds).
     */
    fun ensure(staged: File, filesDir: File): File {
        if (!staged.isFile) {
            throw CoreDiscPlacementException(
                "The app's copy of the disc is missing, so the game has nothing to open."
            )
        }
        if (!filesDir.isDirectory && !filesDir.mkdirs()) {
            throw CoreDiscPlacementException(
                "App storage is full or unavailable, so the disc cannot be prepared for the game."
            )
        }
        val target = File(filesDir, NAME)
        // Already the right file (a development push, or a previous ensure that used this path).
        if (target.absoluteFile == staged.absoluteFile) {
            return target
        }
        // Same inode already (hard-linked earlier): nothing to do, and do not delete the source.
        if (target.isFile && sameFile(staged, target)) {
            return target
        }
        val temporary = File(filesDir, "$NAME.part")
        temporary.delete()
        try {
            linkOrCopy(staged, temporary)
            // Publish atomically so a crash mid-copy never leaves a half-written disc.iso.
            if (target.exists() && !target.delete()) {
                throw CoreDiscPlacementException(
                    "Could not replace the previous disc.iso. Free some space and try again."
                )
            }
            if (!temporary.renameTo(target)) {
                // renameTo can fail across filesystems; fall back to a move via NIO.
                try {
                    Files.move(
                        temporary.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (error: IOException) {
                    throw CoreDiscPlacementException(
                        "The disc could not be prepared for the game: ${error.message ?: "move failed"}.",
                        error
                    )
                }
            }
            if (!target.isFile || target.length() != staged.length()) {
                target.delete()
                throw CoreDiscPlacementException(
                    "The disc prepared for the game is the wrong size and was discarded. Try again."
                )
            }
            return target
        } catch (error: CoreDiscPlacementException) {
            temporary.delete()
            throw error
        } catch (error: IOException) {
            temporary.delete()
            throw CoreDiscPlacementException(
                "The disc could not be prepared for the game: ${error.message ?: "I/O error"}.",
                error
            )
        }
    }

    /** Hard link when the filesystem allows it; otherwise a full byte copy. */
    private fun linkOrCopy(source: File, destination: File) {
        try {
            Files.createLink(destination.toPath(), source.toPath())
            if (destination.isFile && destination.length() == source.length()) return
            destination.delete()
        } catch (_: IOException) {
            destination.delete()
        } catch (_: UnsupportedOperationException) {
            destination.delete()
        }
        source.inputStream().use { input ->
            destination.outputStream().use { output ->
                input.copyTo(output)
                // Force the bytes onto stable storage before we rename over disc.iso.
                output.fd.sync()
            }
        }
    }

    private fun sameFile(a: File, b: File): Boolean = try {
        Files.isSameFile(a.toPath(), b.toPath())
    } catch (_: IOException) {
        false
    }
}

// Local alias so the catch above compiles without a fully-qualified name in every branch.
private typealias AtomicMoveNotSupportedException = java.nio.file.AtomicMoveNotSupportedException
