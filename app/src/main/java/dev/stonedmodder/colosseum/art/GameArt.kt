/*
 * The disc's own art, as the launcher holds it.
 *
 * The companion panel is a second look at the same game, so it should look like the game: the
 * banner the player sees in the disc's menu, a palette taken from that banner, and the sprites the
 * disc already carries. None of it is shipped with the launcher — this model only ever describes
 * files extracted from a disc the player owns, which is why every field is nullable or empty: a
 * disc that cannot be read must degrade to the plain theme, not to a broken image.
 */

package dev.stonedmodder.colosseum.art

import kotlinx.serialization.Serializable

/**
 * Four colours sampled from the disc's banner, in ARGB.
 *
 * They are UI colours rather than a copy of the image: alpha is always opaque, because the banner's
 * own alpha means transparency and an accent line drawn at 40 % should not inherit it.
 *
 * @property primary the most common colour in the banner — the panel's accent surface.
 * @property secondary the next distinctly different colour, for the second tone in a gradient.
 * @property accent a saturated colour that is neither of the above, for hairlines and highlights.
 * @property ink a dark tone from the art, for outlines and text on a light banner.
 */
@Serializable
data class ArtPalette(
    val primary: Int,
    val secondary: Int,
    val accent: Int,
    val ink: Int
) {
    /** The four colours in the order the swatch row draws them. */
    fun colours(): List<Int> = listOf(primary, secondary, accent, ink)

    /** The same colours as `#RRGGBB`, for a settings row that shows the palette as text. */
    fun hex(): List<String> = colours().map(ArtColours::hex)
}

/**
 * One species sprite read from the disc: where its PNG was written, and what the disc calls it.
 *
 * The name and dex number travel with the file because they are the only things that turn a strip of
 * sprites into information the player can read — a second screen that shows eight pictures and no
 * names is decoration, and the panel already has enough of that. Both are optional: a page that only
 * managed to decode pixels still leaves a usable tile.
 *
 * @property path absolute path under `filesDir/art/`, or empty when the write failed.
 * @property name the species name from the disc's own table ("Umbreon"), or null.
 * @property national the national dex number, or 0 when the page did not say.
 */
@Serializable
data class SpriteArt(
    val path: String,
    val name: String? = null,
    val national: Int = 0
) {
    /** True when this record can actually be drawn. */
    val hasFile: Boolean get() = path.isNotBlank()
}

/**
 * Everything the app knows about one disc's art.
 *
 * Paths are absolute files under `filesDir/art/`, and they are kept as paths rather than bitmaps so
 * this object can be cached as JSON and survive a process death. Loading a PNG is the UI's job, on
 * its own dispatcher, at the moment it is drawn.
 *
 * @property bannerPath the decoded `opening.bnr` as a PNG, or null when the disc has no banner.
 * @property palette colours sampled from [bannerPath], or null when there was nothing to sample.
 * @property sprites species sprites, in the order the disc page posted them.
 * @property extractedAt when the extraction ran, for "refresh the art" prompts.
 */
@Serializable
data class GameArt(
    val bannerPath: String? = null,
    val palette: ArtPalette? = null,
    val sprites: List<SpriteArt> = emptyList(),
    val extractedAt: Long = 0L
) {
    /** True when there is at least one thing to draw. */
    val hasArt: Boolean
        get() = bannerPath != null || palette != null || sprites.any { it.hasFile }

    companion object {
        /**
         * The most sprites the extractor keeps.
         *
         * Eight is what the panel's gallery can draw without a scroll at 538 dp, and a frame's
         * worth of PNGs is quick to decode when the face is opened.
         */
        const val MAX_SPRITES = 8

        /** [sprites] without blank paths, capped at [MAX_SPRITES]. The one place the cap is applied. */
        fun capped(sprites: List<SpriteArt>): List<SpriteArt> =
            sprites.filter { it.hasFile }.take(MAX_SPRITES)
    }
}
