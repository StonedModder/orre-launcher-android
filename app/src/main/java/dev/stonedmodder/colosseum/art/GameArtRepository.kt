/*
 * The extracted art, cached on disk and keyed by the disc it came from.
 *
 * Extraction costs a WebView start and a full species-table read, so it happens once per disc and
 * the result is written to `filesDir/art/` beside its PNGs. Caching the *paths* rather than the
 * bitmaps means the panel pays nothing until it draws, and a process death costs nothing at all.
 *
 * The disc URI is the cache key: a remembered URI is the only way a player can change which disc is
 * current, so when it changes the old art is wrong rather than stale, and [load] returns null until
 * the new disc has been read.
 */

package dev.stonedmodder.colosseum.art

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * Reads and writes the art cache in one directory.
 *
 * Not thread-safe by design: extraction and loading happen on one coroutine at a time (the screen
 * that owns the repository), and a synchronised cache would only hide a caller that runs two
 * extractions at once.
 */
class GameArtRepository(
    /** The cache directory, normally `filesDir/art`. Created on the first write. */
    private val dir: File,
    /** The disc the app currently holds, or null when none is chosen. */
    private val discUri: () -> String? = { null },
    private val log: (String) -> Unit = {}
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val metadata = File(dir, METADATA)

    /** The cached art for the app's current disc, or null when there is none for it. */
    fun load(): GameArt? = cachedFor(discUri())

    /**
     * The cached art for [uri], or null.
     *
     * Files that have since disappeared are dropped rather than handed out: a path the panel cannot
     * decode is worse than no art, because it turns "no disc yet" into a frame of broken image.
     */
    fun cachedFor(uri: String?): GameArt? {
        if (uri.isNullOrBlank()) return null
        val cached = read() ?: return null
        if (cached.discUri != uri) return null
        val art = cached.art
        val banner = art.bannerPath?.takeIf { File(it).isFile }
        val sprites = GameArt.capped(art.sprites.filter { File(it.path).isFile })
        if (banner == null && sprites.isEmpty() && art.palette == null) return null
        return art.copy(bannerPath = banner, sprites = sprites)
    }

    /** Writes [art] as the cache for [uri], replacing whatever was there. */
    fun store(uri: String, art: GameArt) {
        if (uri.isBlank()) return
        if (!dir.isDirectory && !dir.mkdirs()) {
            log("Art: the art folder could not be created.")
            return
        }
        val body = json.encodeToString(CachedArt.serializer(), CachedArt(discUri = uri, art = art))
        val temporary = File(dir, "$METADATA.part")
        try {
            temporary.writeText(body)
            if (!temporary.renameTo(metadata)) {
                temporary.delete()
                log("Art: the art cache could not be replaced.")
            }
        } catch (error: IOException) {
            temporary.delete()
            log("Art: the art cache could not be written (${error.message}).")
        }
    }

    /**
     * Forgets everything, PNGs included.
     *
     * The folder belongs to this repository alone, so the blunt delete is the honest one: a
     * leftover sprite from an older disc must never appear in a new disc's strip even if a future
     * version stops naming them by index.
     */
    fun invalidate() {
        metadata.delete()
        dir.listFiles()?.forEach { file -> if (file.name.endsWith(".png")) file.delete() }
    }

    /** The directory the PNGs live in; the extractor writes here. */
    fun directory(): File = dir

    private fun read(): CachedArt? {
        if (!metadata.isFile) return null
        return try {
            json.decodeFromString(CachedArt.serializer(), metadata.readText()).takeIf {
                it.version == CACHE_VERSION
            } ?: run {
                metadata.delete()
                null
            }
        } catch (error: Exception) {
            // A half-written or hand-edited cache is not worth failing over: drop it and re-extract.
            log("Art: the art cache could not be read (${error.message}); it will be extracted again.")
            metadata.delete()
            null
        }
    }

    private companion object {
        const val METADATA = "art.json"

        /**
         * Bumped when the cache layout changes; an older file is discarded rather than misread.
         *
         * 2: sprites are records (path, name, dex number), not bare paths.
         */
        const val CACHE_VERSION = 2
    }
}

/**
 * The on-disk shape of the cache: the art plus the disc it belongs to.
 *
 * [version] exists so a later layout can be recognised and discarded instead of misread; nothing
 * depends on it yet.
 */
@Serializable
private data class CachedArt(
    val version: Int = 2,
    val discUri: String,
    val art: GameArt
)
