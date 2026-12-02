/*
 * The disc's opening banner.
 *
 * `opening.bnr` starts with a 0x60-byte header (magic, then string offsets) followed by a 96×32
 * RGB5A3 image. The desktop launcher never needed it; on a phone the banner is the only art the
 * launcher can show without shipping game assets, so it is decoded into a PNG the UI can load.
 */

package dev.stonedmodder.colosseum.core.disc

import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** A decoded banner, as ARGB_8888 pixels. */
internal class BannerImage(val width: Int, val height: Int, val argb: IntArray)

internal object Banner {
    /** Disc banners ("IMET"); memory-card banners use "BNR1"/"BNR2" with the same image layout. */
    private val MAGIC = setOf("IMET", "BNR1", "BNR2")

    /** Magic, three string offsets, then padding up to the image. */
    const val HEADER_BYTES = 0x60

    const val WIDTH = 96
    const val HEIGHT = 32

    /** 96×32 pixels of 16-bit RGB5A3. */
    const val PIXEL_BYTES = WIDTH * HEIGHT * 2

    /** The image is stored as 4x4 pixel tiles, not rows. */
    const val TILE = 4

    /** The banner image, or null when the file is not a banner or is too short. */
    fun decode(bytes: ByteArray): BannerImage? {
        if (bytes.size < HEADER_BYTES) return null
        if (bytes.latin1(0, 4) !in MAGIC) return null
        if (bytes.size < HEADER_BYTES + PIXEL_BYTES) return null
        return BannerImage(WIDTH, HEIGHT, decodeRgb5a3(bytes, HEADER_BYTES, WIDTH, HEIGHT))
    }

    /**
     * RGB5A3, the GameCube's 16-bit texture format, stored in 4x4 tiles.
     *
     * The top bit of each word picks the layout: set means opaque RGB555, clear means RGB4A3 with a
     * 3-bit alpha. Words are big-endian.
     *
     * The pixels are NOT in row order. Reading them row by row produced exactly the artefact the
     * Thor showed — horizontal colour bands with no logo — because a 96-wide banner is laid out as
     * 24 tiles across and 8 down, each tile 4x4 pixels, and the tiles are what run in order. Decoding
     * the same bytes through this tiling gives a clean "Pokemon COLOSSEUM" wordmark, which is how
     * the layout was identified (the disc's opening.bnr carries the tile order, not a flag).
     */
    fun decodeRgb5a3(bytes: ByteArray, offset: Int, width: Int, height: Int): IntArray {
        val out = IntArray(width * height)
        val tilesAcross = width / TILE
        for (tileY in 0 until height / TILE) {
            for (tileX in 0 until tilesAcross) {
                val base = offset + ((tileY * tilesAcross + tileX) * TILE * TILE) * 2
                for (y in 0 until TILE) {
                    for (x in 0 until TILE) {
                        val at = base + (y * TILE + x) * 2
                        val word = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
                        out[(tileY * TILE + y) * width + tileX * TILE + x] = pixel(word)
                    }
                }
            }
        }
        return out
    }

    private fun pixel(word: Int): Int = if (word and 0x8000 != 0) {
        val r = (word shr 10) and 0x1F
        val g = (word shr 5) and 0x1F
        val b = word and 0x1F
        (0xFF shl 24) or (expand5(r) shl 16) or (expand5(g) shl 8) or expand5(b)
    } else {
        val a = (word shr 12) and 0x7
        val r = (word shr 8) and 0xF
        val g = (word shr 4) and 0xF
        val b = word and 0xF
        (expand3(a) shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
    }

    private fun expand5(value: Int): Int = (value shl 3) or (value shr 2)

    private fun expand3(value: Int): Int = (value shl 5) or (value shl 2) or (value shr 1)
}

/**
 * Writes decoded banners as PNGs named after their contents.
 *
 * Content-named files make the write idempotent: the same disc never re-encodes, and a replaced
 * image leaves the old file for the next install to overwrite rather than mixing art.
 */
internal object BannerPng {

    /** Returns the absolute path of the PNG, or null when the banner could not be decoded. */
    fun write(bannerBytes: ByteArray, dir: File): String? {
        val image = Banner.decode(bannerBytes) ?: return null
        if (!dir.isDirectory && !dir.mkdirs()) return null
        val target = File(dir, "${digest(bannerBytes)}.png")
        if (target.isFile && target.length() > 0) return target.absolutePath
        return try {
            val bitmap = Bitmap.createBitmap(image.argb, image.width, image.height, Bitmap.Config.ARGB_8888)
            try {
                val temporary = File(dir, "${target.name}.part")
                FileOutputStream(temporary).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        temporary.delete()
                        return null
                    }
                }
                if (!temporary.renameTo(target)) {
                    temporary.delete()
                    return null
                }
            } finally {
                bitmap.recycle()
            }
            target.absolutePath
        } catch (_: java.io.IOException) {
            null
        }
    }

    private fun digest(bytes: ByteArray): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = StringBuilder(24)
        for (i in 0 until 12) {
            val value = hash[i].toInt() and 0xFF
            out.append("0123456789abcdef"[value ushr 4]).append("0123456789abcdef"[value and 0x0F])
        }
        return out.toString()
    }
}
