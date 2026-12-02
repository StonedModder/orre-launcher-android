package dev.stonedmodder.colosseum.pokedex

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Log
import android.webkit.JavascriptInterface
import dev.stonedmodder.colosseum.core.DiscBridge
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * BRIDGE.md's `ColoHost`, as a Java object the Pokédex WebView can call.
 *
 * The page's `fs-shim.js` needs synchronous byte access to the disc image, and that is all this
 * class gives it: no paths, no listing, no writes. The only file it can open is whatever the app
 * says the current disc is, through the [discUri] provider — so changing the disc in Settings is
 * visible to the next page load with no state to keep in sync here.
 *
 * Everything is read through a [ParcelFileDescriptor] obtained from the content resolver, so SAF
 * grants (including persisted ones) work and no storage permission is needed. Reads are positional
 * and capped at [DiscBridge.MAX_READ] bytes per call; the page loops.
 *
 * The class also carries the one member `DiscBridge` does not declare: `event(json)`, which
 * BRIDGE.md requires (`ready` / `progress` / `error`). [PokedexStage] relies on that, and
 * [ColoHostJs] is the interface both sides agree on.
 */
class DiscFileBridge(
    private val resolver: ContentResolver,
    private val discUri: () -> String?,
    private val logLine: (String) -> Unit = {}
) : ColoHostJs {

    private val handles = DiscHandleTable<OpenDisc>(MAX_HANDLES)
    private val encoder = Base64Encoder { Base64.encodeToString(it, Base64.NO_WRAP) }

    /** Set by the WebView host; receives every `event(json)` the page posts, in page order. */
    @Volatile
    var onEvent: ((String) -> Unit)? = null

    /** The URI of the disc this bridge would open right now, or null. Used to key the WebView. */
    fun discIdentity(): String? = discUri()

    // --- ColoHost ---------------------------------------------------------------------------

    @JavascriptInterface
    override fun openDisc(): Int {
        val uri = discUri()
        if (uri.isNullOrBlank()) {
            log("Pokedex: no disc image is chosen.")
            return 0
        }
        val parsed = runCatching { Uri.parse(uri) }.getOrNull()
        if (parsed == null) {
            log("Pokedex: the saved disc location ($uri) is not a usable URI.")
            return 0
        }
        val descriptor = try {
            resolver.openFileDescriptor(parsed, "r")
        } catch (error: SecurityException) {
            log("Pokedex: the disc image can't be read any more (the grant was lost). Choose it again.")
            null
        } catch (error: IOException) {
            log("Pokedex: the disc image can't be opened: ${error.message}")
            null
        } catch (error: IllegalArgumentException) {
            log("Pokedex: the disc image's location is not a file this app can open.")
            null
        }
        if (descriptor == null) return 0

        val opened = try { OpenDisc.open(descriptor, parsed.toString()) }
        catch (error: Exception) {
            descriptor.closeQuietly()
            log("Pokedex: the disc image can't be read: ${error.message}")
            return 0
        }

        val (handle, evicted) = handles.put(opened)
        evicted?.close()
        if (evicted != null) log("Pokedex: closed an old disc handle to stay under $MAX_HANDLES open files.")
        log("Pokedex: opened the disc (${opened.size} bytes, handle $handle).")
        return handle
    }

    @JavascriptInterface
    override fun size(handle: Int): Long = handles.get(handle)?.size ?: -1L

    @JavascriptInterface
    override fun read(handle: Int, offset: Long, length: Int): String {
        val disc = handles.get(handle)
        if (disc == null) {
            log("Pokedex: read on handle $handle, which is not open.")
            return ""
        }
        val plan = DiscReadWindow.plan(disc.size, offset, length)
        if (plan.isEmpty) return ""
        // Each read crosses the JS bridge synchronously, so an unexpectedly large one is the thing
        // that turns a model load into an apparent hang. Say so in the log instead of going quiet.
        if (plan.length > LARGE_READ) {
            log("Pokedex: large read at ${plan.offset} (${plan.length} bytes) — the page is asking for a big range.")
        }
        val bytes = try {
            DiscReadWindow.readFully(plan) { at, into, from, count -> disc.readAt(at, into, from, count) }
        } catch (error: IOException) {
            // A provider that fails mid-read must not take the page down: report nothing here and
            // let the parser's own "file ended early" message reach the player.
            log("Pokedex: read failed at ${plan.offset}: ${error.message}")
            return ""
        }
        return DiscReadWindow.encode(bytes, encoder)
    }

    @JavascriptInterface
    override fun close(handle: Int) {
        handles.remove(handle)?.close()
    }

    @JavascriptInterface
    override fun log(text: String) {
        logLine(text)
        Log.i(TAG, text)
    }

    /** BRIDGE.md's `event`; not part of `core.DiscBridge`, which is why [ColoHostJs] exists. */
    @JavascriptInterface
    override fun event(json: String) {
        Log.d(TAG, "event: $json")
        onEvent?.invoke(json)
    }

    /** Close every handle, e.g. when the WebView goes away. Idempotent. */
    fun release() {
        handles.drain().forEach { it.close() }
    }

    private fun ParcelFileDescriptor.closeQuietly() {
        runCatching { close() }
    }

    companion object {
        private const val TAG = "PokedexBridge"

        /** The page keeps at most two handles open (list + model); eight is slack for a mistake. */
        const val MAX_HANDLES = 8

        /** Reads above this are worth a log line: each one crosses the JS bridge synchronously. */
        const val LARGE_READ = 1_048_576

    }
}

/**
 * The object injected as `ColoHost`: BRIDGE.md's six methods.
 *
 * `core.DiscBridge` covers five of them. `event` is the sixth, so the app's contract file and the
 * bridge doc disagree by one method; adding it here keeps `core/Contracts.kt` untouched and keeps
 * the page's contract exact.
 */
interface ColoHostJs : DiscBridge {
    fun event(json: String)
}

/**
 * One open disc image: a [ParcelFileDescriptor] plus whichever way of reading it works.
 *
 * Most providers hand out a seekable file, and then reads are a positioned [FileChannel] read. A
 * few (pipes behind a cloud provider, some device storages) do not seek; those fall back to a
 * forward-scanning stream, which is slow but correct for the sequential-ish access the parsers
 * make. A backwards seek on such a file is the one thing that cannot work, and it fails with a
 * message a player can act on.
 */
internal class OpenDisc private constructor(
    private val descriptor: ParcelFileDescriptor,
    val size: Long,
    private val channel: FileChannel?,
    private val stream: java.io.InputStream?,
    private val path: String
) : AutoCloseable {

    private var position = 0L

    fun readAt(offset: Long, into: ByteArray, at: Int, length: Int): Int {
        val seekable = channel
        if (seekable != null) {
            // FileChannel.read(ByteBuffer, position) does not move the channel's own position and
            // is safe to call from the one JavaBridge thread that asks.
            return seekable.read(ByteBuffer.wrap(into, at, length), offset)
        }
        return readStreaming(offset, into, at, length)
    }

    @Synchronized
    private fun readStreaming(offset: Long, into: ByteArray, at: Int, length: Int): Int {
        val input = stream ?: return -1
        if (offset < position) {
            throw IOException("$path can only be read forwards; copy it into app storage and choose it again.")
        }
        while (position < offset) {
            val skipped = input.skip(offset - position)
            if (skipped <= 0) return 0
            position += skipped
        }
        val read = input.read(into, at, length)
        if (read > 0) position += read
        return read
    }

    override fun close() {
        runCatching { channel?.close() }
        runCatching { stream?.close() }
        runCatching { descriptor.close() }
    }

    companion object {
        /**
         * Wrap a descriptor, choosing the read strategy by asking it.
         *
         * The stream takes ownership of the descriptor, so [OpenDisc.close] closes it exactly once.
         */
        fun open(descriptor: ParcelFileDescriptor, path: String): OpenDisc {
            val stream = ParcelFileDescriptor.AutoCloseInputStream(descriptor)
            val channel = stream.channel
            val seekable = runCatching { channel.position(0L) }.isSuccess
            val size = descriptor.statSize.takeIf { it > 0 }
                ?: runCatching { channel.size() }.getOrDefault(-1L)
            if (size <= 0L) {
                stream.close()
                throw IOException("the disc image's size could not be read; copy it into app storage and choose it again.")
            }
            return if (seekable) OpenDisc(descriptor, size, channel, null, path)
            else OpenDisc(descriptor, size, null, stream, path)
        }
    }
}

/**
 * The open-handle table behind [DiscFileBridge].
 *
 * Handles are never reused, so a read that arrives after its handle was closed finds nothing
 * instead of a different disc. [put] evicts the oldest handle when the table is full and returns
 * it, so the caller can close the descriptor it displaces.
 */
internal class DiscHandleTable<T : Any>(private val limit: Int) {

    private val entries = LinkedHashMap<Int, T>()
    private var next = 1

    @Synchronized
    fun put(value: T): Pair<Int, T?> {
        val evicted = if (entries.size >= limit) entries.keys.first().let { entries.remove(it) } else null
        val handle = next++
        entries[handle] = value
        return handle to evicted
    }

    @Synchronized
    fun get(handle: Int): T? = entries[handle]

    @Synchronized
    fun remove(handle: Int): T? = entries.remove(handle)

    @Synchronized
    fun drain(): List<T> {
        val all = entries.values.toList()
        entries.clear()
        return all
    }

    val count: Int
        @Synchronized get() = entries.size
}
