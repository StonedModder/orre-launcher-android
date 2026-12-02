/*
 * Reading a GameCube disc image without unpacking it.
 *
 * Port of the desktop launcher's `src/disc.js`. Everything that touches bytes is a pure function
 * over a [ByteSource], so the format detection, the file system table walk and `dataEnd()` are
 * unit-tested on the JVM; only [DiscReader] itself knows about Android content URIs.
 */

package dev.stonedmodder.colosseum.core.disc

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Thrown when an image cannot be read as far as the caller asked, or is not a disc at all. */
class DiscReadException(message: String) : IOException(message)

/**
 * Random-access byte view of a disc image.
 *
 * Reads are positioned and return exactly the bytes asked for or fail: every parser here treats a
 * short read as a damaged image, which is what the desktop launcher does with `fs.readSync`.
 */
interface ByteSource : Closeable {
    fun size(): Long

    /** Exactly [length] bytes at [offset]. Throws [DiscReadException] when the file ends first. */
    fun read(offset: Long, length: Int): ByteArray

    override fun close() {}
}

/** A [ByteSource] over a file channel. The channel is not closed here: its owner is. */
class ChannelByteSource(private val channel: FileChannel) : ByteSource {

    override fun size(): Long = channel.size()

    override fun read(offset: Long, length: Int): ByteArray {
        require(offset >= 0) { "Negative disc offset: $offset" }
        require(length >= 0) { "Negative read length: $length" }
        if (length == 0) return ByteArray(0)
        val buffer = ByteBuffer.allocate(length)
        var done = 0
        while (buffer.hasRemaining()) {
            val got = channel.read(buffer, offset + done)
            if (got <= 0) break
            done += got
        }
        if (done != length) throw DiscReadException("The game disc file ended early.")
        return buffer.array()
    }
}

/** A [ByteSource] over a plain file. Used for fixture images and for tests. */
class FileByteSource(file: File) : ByteSource {
    private val stream = FileInputStream(file)
    private val channel = stream.channel

    override fun size(): Long = channel.size()

    override fun read(offset: Long, length: Int): ByteArray = ChannelByteSource(channel).read(offset, length)

    override fun close() {
        stream.close()
    }
}

/**
 * A [ByteSource] over a content provider file.
 *
 * The provider descriptor is handed to an [ParcelFileDescriptor.AutoCloseInputStream], so closing
 * the source closes the descriptor exactly once — `openFileDescriptor` returns a descriptor the
 * caller owns and the platform is strict about leaks.
 */
class SafByteSource(pfd: ParcelFileDescriptor) : ByteSource {
    private val stream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
    private val channel = stream.channel

    override fun size(): Long = channel.size()

    override fun read(offset: Long, length: Int): ByteArray = ChannelByteSource(channel).read(offset, length)

    override fun close() {
        stream.close()
    }
}

/** One file in the disc's file system table. */
data class FstEntry(val path: String, val offset: Long, val size: Long) {
    val end: Long get() = offset + size
}

/** The disc's header, file table, and the block map needed to read through a CISO. */
class DiscImage private constructor(
    private val source: ByteSource,
    private val blockSize: Int,
    private val blocks: IntArray?,
    /** The 0x440-byte disc header as stored. */
    val header: ByteArray,
    /** Path (lower case, `/`-separated) to entry. Directories are not listed, as upstream. */
    val files: Map<String, FstEntry>
) {

    val gameId: String get() = header.latin1(0, 6)
    val revision: Int get() = header[7].toInt() and 0xFF
    val title: String
        get() {
            val nul = header.indexOfZero(0x20)
            return header.latin1(0x20, if (nul < 0) header.size else nul).trim()
        }

    val compressed: Boolean get() = blocks != null

    /** Bytes at a disc offset, mapped through the CISO block table when there is one. */
    fun read(offset: Long, length: Int): ByteArray =
        readMapped(source, offset, length, blocks, blockSize)

    /** One file from the table. Throws when the image has no such file. */
    fun file(name: String): ByteArray {
        val entry = files[name.lowercase()] ?: throw DiscReadException("The game disc has no $name.")
        if (entry.size > MAX_FILE_BYTES) {
            throw DiscReadException("The game disc's $name is implausibly large.")
        }
        return read(entry.offset, entry.size.toInt())
    }

    /**
     * The disc's opening banner (`opening.bnr`), or null when the image has none.
     *
     * Some rips keep it in a folder; the root copy is preferred, then any file with that name.
     */
    fun banner(): ByteArray? {
        val entry = files["opening.bnr"]
            ?: files.values.firstOrNull { it.path.substringAfterLast('/') == "opening.bnr" }
            ?: return null
        if (entry.size <= 0 || entry.size > MAX_BANNER_BYTES) return null
        return runCatching { read(entry.offset, entry.size.toInt()) }.getOrNull()
    }

    /**
     * The disc offset where the last data the game reads ends: the apploader, `main.dol`, the file
     * table and every file in it. Trimmed-image detection compares this with the file size.
     */
    fun dataEnd(): Long {
        val header = read(0, 0x440)
        val apploader = read(0x2440, 0x20)
        var end = 0x2460 + apploader.u32be(0x14) + apploader.u32be(0x18)
        val dolOffset = header.u32be(0x420)
        end = maxOf(end, dolOffset + dolSize(read(dolOffset, 0x100)))
        end = maxOf(end, header.u32be(0x424) + header.u32be(0x428))
        for (entry in files.values) end = maxOf(end, entry.end)
        return end
    }

    /**
     * How long the image file must be to hold the disc up to [end].
     *
     * A CISO stores its blocks in order, so this is the offset of the last stored block that
     * overlaps [end], not [end] itself. `0x8000` is the block table, which every CISO has.
     */
    fun storedSize(end: Long): Long {
        val table = blocks ?: return end
        if (blockSize <= 0) return end
        var block = minOf((end + blockSize - 1) / blockSize, table.size.toLong()).toInt() - 1
        while (block >= 0) {
            if (table[block] >= 0) {
                val within = end - block.toLong() * blockSize
                return 0x8000L + table[block].toLong() * blockSize + minOf(blockSize.toLong(), within)
            }
            block--
        }
        return 0x8000L
    }

    companion object {
        /** opening.bnr is 0x1960 bytes; anything past this is not a banner. */
        private const val MAX_BANNER_BYTES = 0x20000L

        /** Guards against a corrupt table asking for a multi-gigabyte allocation. */
        private const val MAX_FILE_BYTES = 0x10000000L

        /** CISO block sizes are bounded as upstream bounds them. */
        private const val MIN_CISO_BLOCK = 0x20
        private const val MAX_CISO_BLOCK = 0x200000

        fun open(source: ByteSource): DiscImage {
            val head = source.read(0, 0x20)
            var blockSize = 0
            var blocks: IntArray? = null
            if (head.latin1(0, 4) == "CISO") {
                val declared = head.u32le(4)
                blockSize = declared.toInt()
                if (declared < MIN_CISO_BLOCK || declared > MAX_CISO_BLOCK || head[8].toInt() != 1) {
                    throw DiscReadException("This CISO file's block table cannot be read.")
                }
                val map = source.read(8, CISO_HEADER_BYTES - 8)
                val table = IntArray(map.size) { -1 }
                var stored = 0
                for (i in map.indices) {
                    if (map[i].toInt() != 0) table[i] = stored++
                }
                blocks = table
            }
            val header = readMapped(source, 0, 0x440, blocks, blockSize)
            val fstOffset = header.u32be(0x424)
            val fstSize = header.u32be(0x428)
            if (fstSize <= 0 || fstSize > MAX_FST_BYTES) {
                throw DiscReadException("The game disc's file table appears to be damaged.")
            }
            val fst = readMapped(source, fstOffset, fstSize.toInt(), blocks, blockSize)
            return DiscImage(source, blockSize, blocks, header, parseFst(fst))
        }
    }
}

/** The CISO header, including its block map. */
internal const val CISO_HEADER_BYTES = 0x8000

/** A file table larger than this is damage, not a disc. */
internal const val MAX_FST_BYTES = 0x1000000L

/**
 * Bytes at a disc offset, mapped through a CISO block table when [blocks] is not null.
 *
 * Blocks the CISO did not store read as zeroes, exactly as upstream leaves them: a trimmed CISO
 * still has to answer reads for the parts the game never loads.
 */
internal fun readMapped(
    source: ByteSource,
    offset: Long,
    length: Int,
    blocks: IntArray?,
    blockSize: Int
): ByteArray {
    if (blocks == null) return source.read(offset, length)
    if (blockSize <= 0) throw DiscReadException("This CISO file's block size cannot be read.")
    val out = ByteArray(length)
    var done = 0
    while (done < length) {
        val block = ((offset + done) / blockSize).toInt()
        val within = ((offset + done) % blockSize).toInt()
        val take = minOf(length - done, blockSize - within)
        val stored = if (block in blocks.indices) blocks[block] else -1
        if (stored >= 0) {
            val bytes = source.read(0x8000L + stored.toLong() * blockSize + within, take)
            System.arraycopy(bytes, 0, out, done, take)
        }
        done += take
    }
    return out
}

/**
 * The file table: path (lower case, `/`-separated) to entry.
 *
 * Layout: a count, then `count` 12-byte entries, then the names. Entry words are
 * `type << 24 | name offset`, big-endian, followed by the file's disc offset and size; a directory
 * entry stores the index just past its contents in place of the offset. Directories are implicit
 * in the paths, as upstream.
 */
fun parseFst(fst: ByteArray): Map<String, FstEntry> {
    if (fst.size < 12) throw DiscReadException("The game disc's file table appears to be damaged.")
    val count = fst.u32be(8)
    if (count <= 0) return emptyMap()
    if (count * 12 > fst.size) throw DiscReadException("The game disc's file table appears to be damaged.")
    val total = count.toInt()
    val strings = total * 12
    val files = LinkedHashMap<String, FstEntry>()

    fun name(at: Int): String {
        val start = strings + at
        if (start < 0 || start >= fst.size) return ""
        var stop = start
        while (stop < fst.size && fst[stop].toInt() != 0) stop++
        return fst.latin1(start, stop)
    }

    val dirs = ArrayDeque<FstDir>().apply { addLast(FstDir(total, "")) }

    for (i in 1 until total) {
        while (dirs.size > 1 && i >= dirs.last().end) dirs.removeLast()
        val base = i * 12
        val word = fst.u32be(base)
        val isDir = (word ushr 24) == 1L
        val full = dirs.last().prefix + name((word and 0xFFFFFF).toInt())
        if (isDir) {
            // Upstream trusts the end index; clamp so a damaged table cannot pop the root away.
            val declaredEnd = fst.u32be(base + 8)
            val end = declaredEnd.coerceIn((i + 1).toLong(), total.toLong()).toInt()
            dirs.addLast(FstDir(end, "$full/"))
        } else {
            val path = full.lowercase()
            files[path] = FstEntry(path, fst.u32be(base + 4), fst.u32be(base + 8))
        }
    }
    return files
}

/** One open directory while walking the file table: where it ends and the prefix it adds. */
private class FstDir(val end: Int, val prefix: String)

/** How long a DOL is from its 0x100-byte header: up to the end of its last section. */
fun dolSize(header: ByteArray): Long {
    var end = 0x100L
    for (i in 0 until 18) {
        val size = header.u32be(0x90 + i * 4)
        if (size != 0L) end = maxOf(end, header.u32be(i * 4) + size)
    }
    if (end > 0x1000000) throw DiscReadException("The game disc's main.dol appears to be damaged.")
    return end
}

/** North American Pokémon Colosseum, revision 0: the release the port was built from. */
const val COLOSSEUM_GAME_ID = "GC6E01"

/** North American Pokémon XD: Gale of Darkness: the second disc the launcher supports. */
const val XD_GAME_ID = "GXXE01"

/** Other releases of the two supported games, and what to call them. */
private val OTHER_RELEASES = mapOf(
    "GC6P01" to "European Pokémon Colosseum",
    "GC6J01" to "Japanese Pokémon Colosseum",
    "GXXP01" to "European Pokémon XD: Gale of Darkness",
    "GXXJ01" to "Japanese Pokémon XD: Gale of Darkness"
)

private val OWN_DISC = "Choose a copy of your own ${KnownDisc.choices()} disc."

/**
 * Describes an image from its header alone, without Android.
 *
 * [banner] receives the parsed image when it could be opened, so a caller can decode the banner;
 * it is null in tests that only care about the header.
 */
internal fun describeSource(
    source: ByteSource,
    uri: String,
    displayName: String,
    checkedAt: Long,
    banner: ((DiscImage) -> String?)? = null
): DiscInfo {
    val size = source.size()
    val blank = DiscInfo(
        uri = uri,
        displayName = displayName,
        format = DiscFormat.UNKNOWN,
        sizeBytes = size,
        checkedAt = checkedAt
    )

    val firstHead = try {
        readAtMost(source, 0, 0x440)
    } catch (error: IOException) {
        return blank.copy(note = "This disc image could not be read. Choose it again.")
    }

    var head = firstHead
    var ciso = false
    if (head.size >= 9 && head.latin1(0, 4) == "CISO") {
        val blockSize = head.u32le(4)
        if (blockSize < 0x20 || blockSize > 0x200000 || head[8].toInt() != 1) {
            return blank.copy(
                format = DiscFormat.DAMAGED_CISO,
                note = "This CISO file is damaged: its block table cannot be read. " +
                    "Convert the disc again to a plain ISO and choose the new file."
            )
        }
        ciso = true
        head = readAtMost(source, CISO_HEADER_BYTES.toLong(), 0x440)
        if (head.size < 0x440) {
            return blank.copy(
                format = DiscFormat.CISO,
                note = "This CISO file ends before the game's header. It is incomplete; " +
                    "copy it from your disc again and choose the new file."
            )
        }
    }

    otherFormat(head)?.let { format ->
        return blank.copy(format = format, note = noteFor(format))
    }

    if (head.size >= 0x20 && head.u32be(0x18) == WII_MAGIC) {
        return blank.copy(format = DiscFormat.WII, note = noteFor(DiscFormat.WII))
    }
    if (head.size < 0x20 || head.u32be(0x1C) != GAMECUBE_MAGIC) {
        return blank.copy(format = DiscFormat.UNKNOWN, note = noteFor(DiscFormat.UNKNOWN))
    }

    val gameId = head.latin1(0, 6)
    val revision = head[7].toInt() and 0xFF
    val nul = head.indexOfZero(0x20)
    val headerTitle = head.latin1(0x20, if (nul < 0) head.size else nul).trim()
    // The disc's own title wins; a rip with a blank title still gets the game's name.
    val known = KnownDisc.of(gameId)
    val title = headerTitle.ifEmpty { known?.displayName.orEmpty() }

    var needed: Long? = null
    var bannerPath: String? = null
    try {
        val image = DiscImage.open(source)
        bannerPath = banner?.invoke(image)
        needed = image.storedSize(image.dataEnd())
    } catch (_: IOException) {
        // The file stops before its file table, or the table or main.dol is damaged; the notes below say so.
    } catch (_: RuntimeException) {
        // A corrupt table can index out of bounds. Same outcome: the image cannot be measured.
    }

    val format = if (ciso) DiscFormat.CISO else DiscFormat.ISO
    val described = blank.copy(
        format = format,
        gameId = gameId,
        revision = revision,
        title = title,
        neededBytes = needed,
        bannerPath = bannerPath
    )

    val otherRelease = OTHER_RELEASES[gameId]
    val note = when {
        otherRelease != null ->
            "This is the $otherRelease disc ($gameId). $OWN_DISC"
        known == null ->
            "This is ${if (title.isNotEmpty()) "\"$title\" ($gameId)" else "another game ($gameId)"}, " +
                "which this launcher does not support. $OWN_DISC"
        revision != 0 ->
            "This is revision $revision of ${known.displayName}. The launcher needs the original " +
                "release (revision 0). $OWN_DISC"
        needed == null ->
            "This disc image's file table could not be read, so it is incomplete or damaged. " +
                "Copy it from your disc again, and choose the new file."
        size < needed ->
            "This disc image is incomplete: it is ${megabytes(size)}, but the game needs " +
                "${megabytes(needed)}. It may not have finished copying; copy it again and " +
                "choose the new file."
        else -> null
    }
    return described.copy(supported = note == null, note = note)
}

/** "1,351 MB" — the unit the desktop launcher uses to describe image sizes. */
internal fun megabytes(bytes: Long): String {
    val value = Math.round(bytes / 1048576.0)
    val digits = value.toString()
    val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
    return "$grouped MB"
}

private const val GAMECUBE_MAGIC = 0xC2339F3DL
private const val WII_MAGIC = 0x5D1C9EA3L

/** Formats the game cannot read, recognised by their first bytes. */
private fun otherFormat(head: ByteArray): DiscFormat? {
    if (head.size < 4) return null
    return when {
        head.latin1(0, 4) == "RVZ\u0001" -> DiscFormat.RVZ
        head.latin1(0, 4) == "WIA\u0001" -> DiscFormat.WIA
        head.u32le(0) == 0xB10BC001L -> DiscFormat.GCZ
        head.latin1(0, 4) == "WBFS" -> DiscFormat.WBFS
        head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 0x03.toByte() && head[3] == 0x04.toByte() -> DiscFormat.ZIP
        head.size >= 6 && head[0] == 0x37.toByte() && head[1] == 0x7A.toByte() &&
            head[2] == 0xBC.toByte() && head[3] == 0xAF.toByte() &&
            head[4] == 0x27.toByte() && head[5] == 0x1C.toByte() -> DiscFormat.SEVEN_Z
        head.latin1(0, 4) == "Rar!" -> DiscFormat.RAR
        else -> null
    }
}

private fun noteFor(format: DiscFormat): String = when (format) {
    DiscFormat.RVZ, DiscFormat.GCZ, DiscFormat.WIA ->
        "This is a ${format.label} image, which the launcher cannot read as it is. " +
            "Convert it back to a plain ISO, then choose the .iso it makes."
    DiscFormat.ZIP -> "This is a ZIP archive. Extract the disc image inside it first, and choose that."
    DiscFormat.SEVEN_Z -> "This is a 7-Zip archive. Extract the disc image inside it first, and choose that."
    DiscFormat.RAR -> "This is a RAR archive. Extract the disc image inside it first, and choose that."
    DiscFormat.WBFS, DiscFormat.WII ->
        "This is a Wii disc file, not a GameCube one. $OWN_DISC"
    DiscFormat.DAMAGED_CISO ->
        "This CISO file is damaged. Convert it again to a plain ISO and choose the new file."
    else -> "This is not a GameCube disc image. $OWN_DISC"
}

private fun readAtMost(source: ByteSource, offset: Long, length: Int): ByteArray {
    val available = (source.size() - offset).coerceAtMost(length.toLong()).toInt()
    if (available <= 0) return ByteArray(0)
    return source.read(offset, available)
}

internal fun ByteArray.u16be(offset: Int): Int =
    ((this[offset].toInt() and 0xFF) shl 8) or (this[offset + 1].toInt() and 0xFF)

internal fun ByteArray.u32be(offset: Int): Long =
    ((this[offset].toLong() and 0xFF) shl 24) or
        ((this[offset + 1].toLong() and 0xFF) shl 16) or
        ((this[offset + 2].toLong() and 0xFF) shl 8) or
        (this[offset + 3].toLong() and 0xFF)

internal fun ByteArray.u32le(offset: Int): Long =
    (this[offset].toLong() and 0xFF) or
        ((this[offset + 1].toLong() and 0xFF) shl 8) or
        ((this[offset + 2].toLong() and 0xFF) shl 16) or
        ((this[offset + 3].toLong() and 0xFF) shl 24)

/** Latin-1 text, one byte to one char, as upstream reads names and titles. */
internal fun ByteArray.latin1(start: Int, end: Int): String {
    if (end <= start) return ""
    return String(this, start, end - start, Charsets.ISO_8859_1)
}

/** Index of the first zero byte at or after [from], or -1. */
internal fun ByteArray.indexOfZero(from: Int): Int {
    var at = from
    while (at < size) {
        if (this[at].toInt() == 0) return at
        at++
    }
    return -1
}

/**
 * Reads a disc image behind a content URI.
 *
 * `describe` is the whole public surface: the UI never needs the file table, only the verdict and
 * the banner. Reads are positioned, so a 1.35 GB image costs a handful of small reads rather than
 * a 1.35 GB buffer.
 */
class DiscReader(
    private val resolver: ContentResolver,
    /** Where decoded banners are kept; null disables banner decoding (tests, companion processes). */
    private val bannerDir: File? = null
) {

    /** Inspects [uri]; the caller must already hold a read grant. */
    suspend fun describe(uri: String, displayName: String? = null): DiscInfo = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        val name = displayName ?: displayNameOf(parsed) ?: parsed.lastPathSegment ?: "Disc image"
        val file = resolver.openFileDescriptor(parsed, "r")
            ?: throw DiscReadException("The disc image could not be opened.")
        SafByteSource(file).use { source ->
            describeSource(source, uri, name, System.currentTimeMillis(), bannerWriter())
        }
    }

    private fun bannerWriter(): ((DiscImage) -> String?)? {
        val dir = bannerDir ?: return null
        return { image -> image.banner()?.let { BannerPng.write(it, dir) } }
    }

    /**
     * Inspects a disc image the app already holds, by path.
     *
     * The launcher normally only knows discs the user picked through SAF. A disc can also be put in
     * place directly — by `adb` during development, or by a copy left from an earlier session — at
     * the same path the native core opens. Reading it here is what lets the app show that disc's own
     * art and start it, instead of reporting "no disc" while the game boots that very file.
     */
    suspend fun describeFile(file: File): DiscInfo = withContext(Dispatchers.IO) {
        FileInputStream(file).channel.use { channel ->
            describeSource(
                ChannelByteSource(channel),
                file.toURI().toString(),
                file.name,
                System.currentTimeMillis(),
                bannerWriter()
            )
        }
    }

    private fun displayNameOf(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
