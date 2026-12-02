/*
 * The extraction run: banner, palette, sprites, one disc.
 *
 * This is the only class the screen needs to call. It sequences the two platform routes behind
 * [ArtSource], samples the palette from the decoded banner, and writes everything into the cache so
 * the panel can open instantly next time. Nothing here is allowed to throw at the caller: a disc
 * whose banner is damaged, whose sprites cannot be decoded, or whose provider disconnects mid-read
 * still yields whatever was read before the failure, because art is decoration and the panel has to
 * work without it.
 */

package dev.stonedmodder.colosseum.art

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Extracts and caches one disc's art.
 *
 * [refresh] is the entry point and is idempotent: called again for the same disc it returns the
 * cached result without reading anything, which is what makes it safe to call from every screen
 * that shows art.
 */
class DiscArtRepository(
    private val source: ArtSource,
    private val pixels: ArtPixels,
    private val cache: GameArtRepository,
    private val log: (String) -> Unit = {},
    /** Where PNG writes and palette sampling run; tests pass a direct dispatcher. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis
) {

    /** The art already extracted for the app's current disc, or null. */
    fun load(): GameArt? = cache.load()

    /**
     * Extracts [discUri]'s art, or returns what was already extracted for it.
     *
     * [onProgress] is called on the caller's coroutine, once per stage, with a line the screen can
     * show ("Reading the disc's banner"); it is never called from a background thread, so it may
     * touch UI state directly.
     *
     * The result is cached under [discUri], which is also what [load] checks: pass the same disc to
     * both (the supplier given to [create] is the app's current one), or the cache will look empty
     * to the screen that reads it.
     *
     * @param force re-read the disc even when the cache matches.
     * @return the art, or null when no disc is chosen or nothing at all could be read.
     */
    suspend fun refresh(
        discUri: String?,
        force: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): GameArt? {
        if (discUri.isNullOrBlank()) {
            log("Art: no disc image is chosen, so there is no art to read.")
            return null
        }
        if (!force) cache.cachedFor(discUri)?.let { return it }

        onProgress("Reading the disc's banner")
        val banner = attempt("banner") { extractBanner(discUri) }

        val palette = if (banner == null) {
            null
        } else {
            onProgress("Matching the banner's colours")
            attempt("palette") { samplePalette(banner) }
        }

        onProgress("Reading Pokémon sprites")
        val sprites = attempt("sprites") { extractSprites(discUri) } ?: emptyList()

        val art = GameArt(
            bannerPath = banner,
            palette = palette,
            sprites = GameArt.capped(sprites),
            extractedAt = clock()
        )
        if (!art.hasArt) {
            log("Art: nothing could be read from the disc, so the panel keeps its plain look.")
            return null
        }
        attempt("cache") { cache.store(discUri, art) }
        return art
    }

    /**
     * Runs one extraction step, turning any failure into a log line and a null.
     *
     * `Throwable` rather than `Exception` is deliberate: a WebView failure surfaces as an `Error`
     * on some devices, and a decoration step bringing the panel down would be indefensible.
     * Cancellation is not a failure and must propagate.
     */
    private inline fun <T> attempt(step: String, block: () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        log("Art: could not read the $step (${error.message ?: error.javaClass.simpleName}).")
        null
    }

    private suspend fun extractBanner(discUri: String): String? {
        val png = source.bannerPng(discUri)
        if (png == null || png.isEmpty()) {
            log("Art: the disc has no banner this launcher can decode.")
            return null
        }
        return write(png, BANNER)
    }

    private suspend fun samplePalette(bannerPath: String): ArtPalette? {
        val argb = withContext(io) { pixels.read(bannerPath) }
        if (argb == null || argb.isEmpty()) {
            log("Art: the banner's pixels could not be decoded, so there is no palette.")
            return null
        }
        return ArtPaletteSampler.sample(argb)
    }

    private suspend fun extractSprites(discUri: String): List<SpriteArt> {
        val decoded = source.sprites(discUri, GameArt.MAX_SPRITES)
        val sprites = ArrayList<SpriteArt>(GameArt.MAX_SPRITES)
        for ((index, sprite) in decoded.take(GameArt.MAX_SPRITES).withIndex()) {
            if (sprite.png.isEmpty()) continue
            // Indexed by source position, not by how many have been saved: a write that fails must
            // not shift later sprites onto another sprite's file name.
            val path = write(sprite.png, "sprite-$index.png") ?: continue
            sprites += SpriteArt(
                path = path,
                name = sprite.name?.trim()?.ifBlank { null },
                national = sprite.national.coerceAtLeast(0)
            )
        }
        if (sprites.isEmpty()) log("Art: no sprites could be decoded from the disc.")
        return sprites
    }

    /**
     * Writes [bytes] as [name] under the cache directory and returns its path.
     *
     * Written to a `.part` file first: the panel may load the cache while an extraction is running,
     * and a half-written PNG would decode to a torn image.
     */
    private suspend fun write(bytes: ByteArray, name: String): String? = withContext(io) {
        val dir = cache.directory()
        if (!dir.isDirectory && !dir.mkdirs()) {
            log("Art: the art folder could not be created.")
            return@withContext null
        }
        val target = File(dir, name)
        val temporary = File(dir, "$name.part")
        try {
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(target)) {
                temporary.delete()
                log("Art: $name could not be saved.")
                return@withContext null
            }
            target.absolutePath
        } catch (error: IOException) {
            temporary.delete()
            log("Art: $name could not be saved (${error.message}).")
            null
        }
    }

    companion object {
        private const val BANNER = "banner.png"

        /**
         * The app's extractor: the disc's banner through the disc reader, its sprites through the
         * Pokédex stage. One call, so wiring a screen is a single expression.
         *
         * @param discUri the app's current disc, read on every call — the same shape as
         *   [dev.stonedmodder.colosseum.pokedex.DiscFileBridge], so both can share one supplier.
         */
        fun create(
            context: Context,
            discUri: () -> String?,
            log: (String) -> Unit = {}
        ): DiscArtRepository {
            val directory = File(context.filesDir, "art")
            return DiscArtRepository(
                source = StageArtSource(context.applicationContext, context.contentResolver, log),
                pixels = BitmapPixels(),
                cache = GameArtRepository(directory, discUri, log),
                log = log
            )
        }
    }
}
