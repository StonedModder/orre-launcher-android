package dev.stonedmodder.colosseum.pokedex

import dev.stonedmodder.colosseum.core.DiscBridge

/**
 * The byte arithmetic behind one `ColoHost.read` call, with no Android types in it.
 *
 * `DiscFileBridge.read` is three steps: turn `(offset, length)` into a [Plan] that cannot leave the
 * file, pull those bytes from a [ByteSource], and base64 the result with the platform encoder.
 * All three live here so JVM tests can drive them with a fake source: the clamping rules
 * ([DiscBridge.MAX_READ], end of file, negative input) and the "keep reading until the request is
 * satisfied" loop are exactly the parts that are painful to test through a WebView.
 */
object DiscReadWindow {

    /** The most bytes one bridge call may return; `DiscBridge.MAX_READ`. */
    const val MAX_READ: Int = DiscBridge.MAX_READ

    /**
     * One read, already clamped: [offset] is inside the file (or the read is empty), and [length]
     * is at most [MAX_READ] and never runs past the end.
     */
    data class Plan(val offset: Long, val length: Int) {
        val isEmpty: Boolean get() = length == 0
        val endExclusive: Long get() = offset + length

        override fun toString(): String = "bytes $offset..$endExclusive ($length)"
    }

    /**
     * Clamp a caller's request against the real file.
     *
     * Negative offsets and lengths are treated as an empty read rather than an error: the caller is
     * a JavaScript shim, and a page that gets an exception across the bridge only sees
     * "java.lang.IllegalArgumentException" with no context. An empty string is the documented
     * answer at end of file, and an out-of-range offset is the same situation.
     */
    fun plan(fileSize: Long, offset: Long, requested: Int): Plan {
        if (fileSize <= 0L || requested <= 0 || offset < 0L || offset >= fileSize) return Plan(0L, 0)
        val length = minOf(requested, MAX_READ, (fileSize - offset).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        return Plan(offset, length)
    }

    /** `min(requested, MAX_READ)`, floored at zero: what the contract promises a caller. */
    fun clampLength(requested: Int): Int = requested.coerceIn(0, MAX_READ)

    /**
     * Read the whole plan, looping while the source returns short reads.
     *
     * A `FileChannel` may return fewer bytes than asked for; a broken provider may return 0 before
     * the end. Both are normal here, so the loop stops on a zero or negative reply and returns what
     * it got — the same contract as `fs.readSync`, which the page turns into its own error when a
     * header comes up short.
     *
     * @throws java.io.IOException if the source itself fails.
     */
    fun readFully(plan: Plan, source: ByteSource): ByteArray {
        if (plan.isEmpty) return ByteArray(0)
        val buffer = ByteArray(plan.length)
        var done = 0
        while (done < plan.length) {
            val read = source.readAt(plan.offset + done, buffer, done, plan.length - done)
            if (read <= 0) break
            done += read
        }
        return if (done == buffer.size) buffer else buffer.copyOf(done)
    }

    /** Base64 for the wire, through whichever encoder the platform provides. */
    fun encode(bytes: ByteArray, encoder: Base64Encoder): String = if (bytes.isEmpty()) "" else encoder.encode(bytes)

    /**
     * How long [byteCount] bytes are once base64-encoded, padding included — the length
     * `android.util.Base64.encodeToString(bytes, NO_WRAP)` returns, and what the bridge's string
     * costs in the WebView.
     */
    fun base64Length(byteCount: Int): Int = ((byteCount + 2) / 3) * 4
}

/** A random-access byte range, e.g. a `FileChannel` positioned at an offset. */
fun interface ByteSource {
    /** Bytes `[offset, offset + length)` into `into[at..at+length)`. Returns the count, 0 at EOF, -1 on error. */
    fun readAt(offset: Long, into: ByteArray, at: Int, length: Int): Int
}

/** `android.util.Base64.encodeToString(bytes, Base64.NO_WRAP)` on device; a fake in tests. */
fun interface Base64Encoder {
    fun encode(bytes: ByteArray): String
}
