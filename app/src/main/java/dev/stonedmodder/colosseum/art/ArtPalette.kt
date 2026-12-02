/*
 * A palette read out of the disc's banner.
 *
 * The banner is 96×32 of RGB5A3 — small, dithered and full of gradients — so asking "what is this
 * image's main colour" needs more than the single most frequent pixel: two neighbouring shades of
 * the same blue would otherwise become the primary and the secondary. The sampler builds a
 * histogram on the same 5-bit-per-channel grid the game itself stores pixels on (so quantisation
 * costs nothing the source has not already lost), merges neighbouring buckets, and falls back to
 * derived tones when the banner is monochrome. Everything here is pure integer maths over an ARGB
 * IntArray, which is what makes it testable without a Bitmap.
 */

package dev.stonedmodder.colosseum.art

/** Colour arithmetic shared by the sampler and the chrome: ARGB in, ARGB out. */
object ArtColours {

    /** ARGB from channels; [alpha] defaults to opaque because these are UI colours. */
    fun argb(red: Int, green: Int, blue: Int, alpha: Int = 0xFF): Int =
        ((alpha and 0xFF) shl 24) or
            ((red.coerceIn(0, 0xFF)) shl 16) or
            ((green.coerceIn(0, 0xFF)) shl 8) or
            blue.coerceIn(0, 0xFF)

    /** `#RRGGBB` in upper case. The alpha channel is deliberately dropped. */
    fun hex(argb: Int): String = "#%02X%02X%02X".format(
        (argb shr 16) and 0xFF,
        (argb shr 8) and 0xFF,
        argb and 0xFF
    )

    /**
     * Parses `#RRGGBB`, `RRGGBB`, `#AARRGGBB` or `AARRGGBB`; null when the text is not a colour.
     *
     * Used for the cached palette and by tests: the cache stores ints, but a settings row that the
     * player can edit will store text, and both must round-trip.
     */
    fun parse(text: String): Int? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6 && digits.length != 8) return null
        if (digits.any { it.digitToIntOrNull(16) == null }) return null
        val value = digits.toLong(16)
        return if (digits.length == 6) {
            (0xFF shl 24) or value.toInt()
        } else {
            value.toInt()
        }
    }

    /** Rec. 709 luma, 0.0 (black) to 1.0 (white). The eye's weighting, not a channel average. */
    fun luma(argb: Int): Double {
        val red = (argb shr 16) and 0xFF
        val green = (argb shr 8) and 0xFF
        val blue = argb and 0xFF
        return (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255.0
    }

    /** How colourful a colour is: the spread between its strongest and weakest channel. */
    fun chroma(argb: Int): Int {
        val red = (argb shr 16) and 0xFF
        val green = (argb shr 8) and 0xFF
        val blue = argb and 0xFF
        return maxOf(red, green, blue) - minOf(red, green, blue)
    }

    /** Straight-line distance in RGB space; 0 for equal colours, at most ~441. */
    fun distance(first: Int, second: Int): Double {
        val red = ((first shr 16) and 0xFF) - ((second shr 16) and 0xFF)
        val green = ((first shr 8) and 0xFF) - ((second shr 8) and 0xFF)
        val blue = (first and 0xFF) - (second and 0xFF)
        return kotlin.math.sqrt((red * red + green * green + blue * blue).toDouble())
    }

    /**
     * [first] moved [amount] of the way to [second] (0 keeps [first], 1 gives [second]).
     *
     * The result is opaque: a derived tone is a UI colour, and "80 % of the way to black" must not
     * also darken the alpha the panel draws with.
     */
    fun mix(first: Int, second: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = (first shr shift) and 0xFF
            val b = (second shr shift) and 0xFF
            return Math.round(a + (b - a) * t)
        }
        return argb(channel(16), channel(8), channel(0))
    }

    /** [argb] with its alpha replaced. */
    fun withAlpha(argb: Int, alpha: Float): Int =
        (argb and 0x00FFFFFF) or (Math.round(alpha.coerceIn(0f, 1f) * 255f) shl 24)
}

/**
 * Turns a decoded banner into [ArtPalette].
 *
 * Thresholds are tuned for a 96×32 banner (3,072 pixels): at that size a colour that covers 20 % of
 * the image is 600 pixels, so a bucket has to win by count rather than by being the only one.
 */
object ArtPaletteSampler {

    /** 5 bits per channel: the grid RGB555 banners are already stored on, so no extra loss. */
    private const val CHANNEL_BITS = 5
    private const val SHIFT = 8 - CHANNEL_BITS
    private const val LEVELS = 1 shl CHANNEL_BITS

    /** Pixels this transparent are the banner's own transparency, not a colour the player sees. */
    private const val MIN_ALPHA = 0x20

    /** More than this and a gradient banner offers a dozen "dominant" colours that all look alike. */
    private const val MAX_CLUSTERS = 12

    /** Two buckets closer than this are one colour to the eye; ~48 is under a sixth of the cube. */
    private const val MERGE_DISTANCE = 48.0

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** The palette, or null when every pixel was transparent. */
    fun sample(argb: IntArray): ArtPalette? {
        val clusters = merge(histogram(argb)) ?: return null
        val ordered = clusters.sortedByDescending { it.count }
        val primary = ordered.first().colour()

        val secondary = ordered.drop(1)
            .map { it.colour() }
            .firstOrNull { ArtColours.distance(it, primary) > MERGE_DISTANCE }
            ?: ArtColours.mix(primary, WHITE, 0.32f)

        // The accent has to be a third colour, not a lighter primary: a highlight that matches the
        // primary reads as a rendering mistake at 2 dp wide.
        val accent = ordered.map { it.colour() }
            .filter { candidate ->
                ArtColours.distance(candidate, primary) > MERGE_DISTANCE &&
                    ArtColours.distance(candidate, secondary) > MERGE_DISTANCE
            }
            .maxByOrNull(ArtColours::chroma)
            ?: ArtColours.mix(primary, WHITE, 0.45f)

        val darkest = ordered.minByOrNull { ArtColours.luma(it.colour()) }?.colour()
        val ink = if (darkest != null &&
            ArtColours.luma(darkest) <= 0.30 &&
            ArtColours.distance(darkest, secondary) > MERGE_DISTANCE / 2
        ) {
            darkest
        } else {
            // A bright banner has no ink of its own; blackened primary keeps the tone in the art.
            ArtColours.mix(primary, BLACK, 0.80f)
        }

        return ArtPalette(primary, distinct(secondary, primary), accent, ink)
    }

    /** Counts and channel sums per 5-bit bucket. Sparse: a banner fills only a few hundred. */
    private fun histogram(argb: IntArray): Collection<Bucket> {
        val buckets = HashMap<Int, IntArray>(256)
        for (pixel in argb) {
            if ((pixel ushr 24) < MIN_ALPHA) continue
            val red = (pixel shr 16) and 0xFF
            val green = (pixel shr 8) and 0xFF
            val blue = pixel and 0xFF
            val key = ((red shr SHIFT) shl (CHANNEL_BITS * 2)) or
                ((green shr SHIFT) shl CHANNEL_BITS) or
                (blue shr SHIFT)
            val slot = buckets[key]
            if (slot == null) {
                buckets[key] = intArrayOf(1, red, green, blue)
            } else {
                slot[0]++
                slot[1] += red
                slot[2] += green
                slot[3] += blue
            }
        }
        return buckets.values.map { Bucket(it[0], it[1].toLong(), it[2].toLong(), it[3].toLong()) }
    }

    /**
     * Folds neighbouring buckets into one cluster each, most common first.
     *
     * Merging into the *first* close cluster (the more common one) keeps the winner's identity:
     * averaging two clusters on the same footing would drift the colour towards the dither.
     */
    private fun merge(buckets: Collection<Bucket>): List<Cluster>? {
        if (buckets.isEmpty()) return null
        val clusters = ArrayList<Cluster>(MAX_CLUSTERS)
        for (bucket in buckets.sortedByDescending { it.count }) {
            val colour = bucket.colour()
            val near = clusters.firstOrNull { ArtColours.distance(it.colour(), colour) <= MERGE_DISTANCE }
            if (near != null) {
                near.count += bucket.count
                near.red += bucket.red
                near.green += bucket.green
                near.blue += bucket.blue
            } else if (clusters.size < MAX_CLUSTERS) {
                clusters.add(Cluster(bucket.count, bucket.red, bucket.green, bucket.blue))
            }
        }
        return clusters
    }

    /** [colour] unless it is indistinguishable from [taken]; then a lighter step away from it. */
    private fun distinct(colour: Int, taken: Int): Int {
        if (ArtColours.distance(colour, taken) > MERGE_DISTANCE / 2) return colour
        return ArtColours.mix(colour, WHITE, 0.25f)
    }

    private class Bucket(val count: Int, val red: Long, val green: Long, val blue: Long) {
        fun colour(): Int = ArtColours.argb(
            (red / count).toInt(),
            (green / count).toInt(),
            (blue / count).toInt()
        )
    }

    private class Cluster(var count: Int, var red: Long, var green: Long, var blue: Long) {
        fun colour(): Int = ArtColours.argb(
            (red / count).toInt(),
            (green / count).toInt(),
            (blue / count).toInt()
        )
    }
}
