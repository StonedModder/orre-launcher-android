/*
 * The two seams between the art pipeline and the platform.
 *
 * Extraction is the only part of this package that needs Android: a content URI to open, a WebView
 * to run the disc's own parsers in, and a PNG decoder to read pixels back. Everything downstream —
 * capping the gallery, keying the cache, sampling the palette — is plain Kotlin over files, so it
 * can be tested on the JVM with these two interfaces faked. Keeping them this small is deliberate:
 * the wider the seam, the more of the pipeline a fake cannot exercise.
 */

package dev.stonedmodder.colosseum.art

/**
 * One sprite as the disc page sent it: PNG bytes plus the identity the page decoded alongside them.
 *
 * This is an intermediate, not a cache type: [DiscArtRepository] writes the PNG and converts it to
 * [SpriteArt]. A plain class rather than a data class because [png] is a byte array, and value
 * equality over an array would compare references and mislead every caller that tried to use it.
 */
class SpriteImage(
    val png: ByteArray,
    /** The species name from the disc's table, or null when the page did not name it. */
    val name: String? = null,
    /** The national dex number, or 0 when the page did not say. */
    val national: Int = 0
)

/**
 * Where art comes from for one disc.
 *
 * Both methods take the disc URI rather than holding one so the interface stays stateless: the
 * caller decides which disc is "current", and a stale extraction can never be attributed to the
 * wrong disc.
 */
interface ArtSource {

    /** The disc's `opening.bnr`, re-encoded as PNG bytes, or null when it has none readable. */
    suspend fun bannerPng(discUri: String): ByteArray?

    /**
     * Up to [limit] species sprites, in the disc's dex order.
     *
     * Fewer than [limit] is a normal answer: a disc with three readable sprites is a partial
     * success, not a failure. Implementations return an empty list rather than throwing when the
     * page cannot start, because the panel must still open.
     */
    suspend fun sprites(discUri: String, limit: Int): List<SpriteImage>
}

/**
 * Decodes an image file to ARGB pixels.
 *
 * `BitmapFactory` is the only reason this exists as an interface: it does not exist on the JVM, and
 * everything interesting about the palette is arithmetic over the pixels it returns.
 */
fun interface ArtPixels {
    /** ARGB_8888 pixels, row by row, or null when the file cannot be decoded. */
    fun read(path: String): IntArray?
}
