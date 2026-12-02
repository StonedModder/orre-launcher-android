/*
 * Staging the disc the native port will open.
 *
 * A SAF URI is not a path: the port calls fopen(), so the chosen image has to become a real file
 * in app storage first. This class does that copy — once, verified, atomically — and leaves the
 * previous copy untouched until the new one is known good.
 */

package dev.stonedmodder.colosseum.core.disc

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.StagedDisc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Where the bytes behind a disc URI come from. A fake supplies them in tests. */
interface DiscStreamSource {
    /** Opens [uri] for reading; the caller closes the stream. */
    fun open(uri: String): InputStream

    /** Length the provider declares, or -1 when it does not know. */
    fun size(uri: String): Long

    /** The provider's display name for [uri], or null when it has none. */
    fun displayName(uri: String): String?
}

/** [DiscStreamSource] over a SAF content URI. */
class ContentResolverDiscSource(private val resolver: ContentResolver) : DiscStreamSource {

    override fun open(uri: String): InputStream = try {
        resolver.openInputStream(Uri.parse(uri))
            ?: throw IOException("The disc image could not be opened for copying.")
    } catch (refused: SecurityException) {
        throw IOException(
            "The launcher no longer has permission to read this disc image. Choose it again.",
            refused
        )
    }

    override fun size(uri: String): Long = runCatching {
        resolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { it.length } ?: -1L
    }.getOrDefault(-1L)

    override fun displayName(uri: String): String? = runCatching {
        resolver.query(Uri.parse(uri), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}

/** A staging attempt that produced no copy. The message is written for the player. */
class DiscStagingException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Copies a chosen disc into app storage and proves the copy before it is published.
 *
 * The copy is written to `<name>.part` in [discsDir], flushed to the filesystem, read back and
 * checked (magic, game id, revision, file table and the length the provider declared), and only
 * then renamed over `<name>.iso`. A cancellation or a failed check deletes the part file, so a
 * half-copied disc never carries the name the port opens.
 *
 * The published name keeps the verified format's extension: a plain ISO becomes `.iso`, and a CISO
 * stays `.ciso` rather than being relabelled as something it is not.
 */
class DiscStager(
    /** Where staged copies live; `filesDir/discs` in the app. */
    private val discsDir: File,
    private val input: DiscStreamSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val bufferBytes: Int = BUFFER_BYTES,
    private val progressBytes: Long = PROGRESS_BYTES,
    private val progressMillis: Long = PROGRESS_MILLIS
) {

    /**
     * Copies [uri] into [discsDir] and returns the verified copy.
     *
     * [acceptedGameIds] is the set of discs the port accepts — both supported games by default;
     * anything else is refused with the reason the disc reader would give. [progress] receives bytes
     * written and the declared total (0 when the provider did not say), at most every
     * [progressBytes] or [progressMillis].
     *
     * Throws [CancellationException] when the coroutine is cancelled and [DiscStagingException]
     * with a player-facing message when the copy could not be verified.
     */
    suspend fun stage(
        uri: String,
        displayName: String? = null,
        acceptedGameIds: Set<String> = KnownDisc.ids,
        progress: (done: Long, total: Long) -> Unit = { _, _ -> }
    ): StagedDisc = withContext(io) {
        if (!discsDir.isDirectory && !discsDir.mkdirs()) {
            throw DiscStagingException(
                "The disc image cannot be copied: app storage is full or unavailable."
            )
        }
        val declared = input.size(uri)
        val base = fileName(displayName ?: input.displayName(uri))
        // A part file left by an earlier crash is not a prefix we can trust: start clean.
        val part = File(discsDir, "$base.part")
        part.delete()
        try {
            val free = discsDir.usableSpace
            if (declared > 0 && free in 1 until declared) {
                throw DiscStagingException(
                    "There is not enough free space to copy this disc: it needs " +
                        "${megabytes(declared)} and this device has ${megabytes(free)}."
                )
            }
            progress(0, declared.coerceAtLeast(0))
            val copied = copy(uri, part, declared, progress)
            val info = verify(part, uri, base, acceptedGameIds, declared, copied)
            val gameId = info.gameId ?: throw DiscStagingException(
                "The copied disc has no readable game id, so it was discarded."
            )
            val target = File(discsDir, "$base${extensionFor(info.format)}")
            publish(part, target)
            prune(keep = target)
            StagedDisc(
                path = target.absolutePath,
                bytes = target.length(),
                // The id read back from the copy, not the one the caller hoped for.
                gameId = gameId,
                verifiedAt = clock()
            )
        } catch (cancelled: CancellationException) {
            part.delete()
            throw cancelled
        } catch (error: IOException) {
            part.delete()
            throw error
        }
    }

    /**
     * Removes every staged copy and part file.
     *
     * Returns true when something was there. Only files this class names are touched, so the folder
     * can never be used to delete anything else.
     */
    fun discard(): Boolean {
        val children = discsDir.listFiles() ?: return false
        var removed = false
        for (child in children) {
            if (child.isFile && isStagedName(child.name)) {
                removed = child.delete() || removed
            }
        }
        return removed
    }

    // Copy -------------------------------------------------------------------

    /** Streams [uri] into [part], reporting progress and honouring cancellation. */
    private suspend fun copy(
        uri: String,
        part: File,
        declared: Long,
        progress: (done: Long, total: Long) -> Unit
    ): Long {
        val stream = try {
            input.open(uri)
        } catch (error: IOException) {
            throw DiscStagingException(
                "The disc image could not be opened to copy it. Choose it again.", error
            )
        }
        var done = 0L
        var lastAt = clock()
        var lastBytes = 0L
        val buffer = ByteArray(bufferBytes)
        stream.use { source ->
            FileOutputStream(part).use { out ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = try {
                        source.read(buffer)
                    } catch (error: IOException) {
                        throw DiscStagingException(
                            "The disc copy stopped after ${megabytes(done)}: the file could not be read. " +
                                "Check that it is still on the device, then choose it again.",
                            error
                        )
                    }
                    if (read < 0) break
                    if (read == 0) continue
                    out.write(buffer, 0, read)
                    done += read
                    if (declared > 0 && done > declared) {
                        throw DiscStagingException(
                            "The disc image is larger than the size it declared. " +
                                "Copy it from your disc again and choose the new file."
                        )
                    }
                    val now = clock()
                    if (done - lastBytes >= progressBytes || now - lastAt >= progressMillis) {
                        lastAt = now
                        lastBytes = done
                        progress(done, declared.coerceAtLeast(0))
                    }
                }
                out.flush()
                // The rename is only worth anything if the bytes are on disk before it happens.
                out.fd.sync()
            }
        }
        progress(done, if (declared > 0) declared else done)
        return done
    }

    // Verify -----------------------------------------------------------------

    /**
     * Reads the copy back and refuses anything the port could not open.
     *
     * The length is compared with what was written and with what the provider declared, then the
     * header is parsed with the same reader the picker uses — magic, game id, revision, file table
     * and completeness — so the copy is checked as an image, not as a byte count.
     */
    private fun verify(
        part: File,
        uri: String,
        name: String,
        acceptedGameIds: Set<String>,
        declared: Long,
        copied: Long
    ): DiscInfo {
        val onDisk = part.length()
        if (onDisk != copied || (declared > 0 && onDisk != declared)) {
            throw DiscStagingException(
                "The disc copy stopped early: ${megabytes(onDisk)} of " +
                    "${megabytes(if (declared > 0) declared else copied)} were written. " +
                    "Check that the file is still on the device and choose it again."
            )
        }
        val info = try {
            describeSource(FileByteSource(part), uri, name, clock())
        } catch (error: IOException) {
            throw DiscStagingException(
                "The disc copy could not be read back, so it was discarded. Choose the disc again.",
                error
            )
        }
        if (info.format != DiscFormat.ISO && info.format != DiscFormat.CISO) {
            throw DiscStagingException(
                info.note ?: "The copied file is not a GameCube disc image, so it was discarded."
            )
        }
        val gameId = info.gameId
        if (gameId == null || gameId !in acceptedGameIds) {
            throw DiscStagingException(
                "The copied disc is ${gameId ?: "unreadable"}, not one of the discs this " +
                    "launcher supports. Choose your own ${KnownDisc.choices()} disc."
            )
        }
        if (info.revision != 0) {
            throw DiscStagingException(
                "The copied disc is revision ${info.revision}, and the port needs revision 0. " +
                    "Choose the original release."
            )
        }
        if (!info.supported) {
            throw DiscStagingException(
                info.note ?: "The copied disc image is incomplete. Copy it from your disc again."
            )
        }
        return info
    }

    // Publish ----------------------------------------------------------------

    /**
     * Renames the verified part file over the target in one step.
     *
     * Same directory, same filesystem, so `ATOMIC_MOVE` is a single rename: a reader either sees the
     * old file or the new one, never a half-written one. Where the platform refuses the atomic flag
     * the move is retried with a plain replace, which is still a rename on Android's filesystems.
     */
    private fun publish(part: File, target: File) {
        try {
            Files.move(
                part.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (error: IOException) {
            throw DiscStagingException(
                "The verified disc copy could not be put in place. App storage may be full.", error
            )
        }
        if (target.length() <= 0) {
            target.delete()
            throw DiscStagingException("The disc copy was empty after it was written, so it was discarded.")
        }
    }

    /** Drops older copies so one disc has one staged file. */
    private fun prune(keep: File) {
        val children = discsDir.listFiles() ?: return
        for (child in children) {
            if (child.isFile && child.name != keep.name && isStagedName(child.name)) {
                child.delete()
            }
        }
    }

    /** True for the names this class writes: a staged image or its part file. */
    private fun isStagedName(name: String): Boolean =
        name.endsWith(".part") || STAGED_EXTENSIONS.any { name.endsWith(it) }

    /** The extension the verified format should be published with. */
    private fun extensionFor(format: DiscFormat): String =
        if (format == DiscFormat.CISO) ".ciso" else ".iso"

    /**
     * A file name the port can open: the provider's base name, nothing that could climb out of
     * [discsDir]. The extension is chosen after verification, from the image's own format.
     */
    private fun fileName(displayName: String?): String {
        val base = displayName.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBeforeLast('.')
            .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == ' ' || it == '.' }
            .trim()
            .trim('.')
            .take(MAX_NAME_CHARS)
            .ifBlank { "disc" }
        return base
    }

    private companion object {
        const val BUFFER_BYTES = 1 shl 20
        const val PROGRESS_BYTES = 16L * 1024 * 1024
        const val PROGRESS_MILLIS = 250L
        const val MAX_NAME_CHARS = 80

        /** Extensions a staged copy or its part file may carry. */
        val STAGED_EXTENSIONS = listOf(".iso", ".ciso")
    }
}
