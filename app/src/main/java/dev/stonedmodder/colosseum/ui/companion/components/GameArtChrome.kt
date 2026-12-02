/*
 * The panel's game-art chrome.
 *
 * These are the pieces that make the second screen look like it belongs to the game the player is
 * running: the disc's own banner behind the panel, its palette on a hairline, its sprites along the
 * bottom. They are deliberately told nothing about the panel's layout — the lead decides where they
 * sit — and they are all safe with null art, because "no disc yet" is the normal first state and a
 * companion panel that opens with a broken image is worse than a plain one.
 *
 * Every bitmap is loaded by `produceState` on [Dispatchers.IO]: the panel's first frame must not wait
 * on the file system, and a decode that fails leaves the theme's own background rather than a hole.
 */

package dev.stonedmodder.colosseum.ui.companion.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CatchingPokemon
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.art.ArtPalette
import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.ui.companion.CompanionArtTile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * How much of the banner is left visible behind the panel's text.
 *
 * The scrim is the theme's own background rather than black, because this panel is used in both
 * themes: black behind a light-theme label is unreadable, and a 96×32 menu graphic scaled to a tall
 * panel is a colour wash to begin with. At 0.86 the banner still tints every surface and still
 * identifies the game, while onSurface keeps the contrast it was designed with.
 */
private const val BACKDROP_SCRIM = 0.86f

/** Accent hairline; 2 dp is the thinnest line that survives the second screen's low pixel density. */
private val ACCENT_LINE = 2.dp

/**
 * The panel's full-bleed backdrop: the disc's banner, dimmed, with the sampled accent along its
 * bottom edge.
 *
 * With no art this is the theme's plain background — never an empty frame, never a placeholder icon.
 * The accent is only drawn when there is a sampled palette, so the null case stays exactly the
 * surface the panel was designed against.
 */
@Composable
fun GameArtBackdrop(art: GameArt?, modifier: Modifier = Modifier) {
    val banner by rememberArtBitmap(art?.bannerPath)
    val accent = art?.palette?.accent
    Box(modifier) {
        // Drawn first and always: the theme background is what shows through when the banner is
        // missing, still loading, or has holes in it.
        Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background))
        val image = banner
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background.copy(alpha = BACKDROP_SCRIM)))
        }
        if (accent != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(ACCENT_LINE)
                    .background(Color(accent))
            )
        }
    }
}

/**
 * The banner in a frame, for the panel header.
 *
 * Sized by the caller: the panel header gives it a width, and the 40 dp minimum keeps a banner-shaped
 * box even before the file decodes. The placeholder is the disc mark plus the disc's title, so a
 * header with no art still says which game it is looking at.
 */
@Composable
fun GameArtDiscBadge(
    art: GameArt?,
    title: String?,
    modifier: Modifier = Modifier,
    minWidth: Dp = 120.dp,
    minHeight: Dp = 40.dp
) {
    val banner by rememberArtBitmap(art?.bannerPath)
    Surface(
        modifier = modifier.defaultMinSize(minWidth = minWidth, minHeight = minHeight),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val image = banner
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp)
            )
        } else {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
                if (!title.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * The disc's own species art, up to four tiles, each with the name the disc gave it.
 *
 * A tile is a picture and two lines — name, dex number — because that is the difference between
 * "artwork" and "information": a strip of unnamed sprites is decoration the player cannot use. The
 * row is fixed-width (112 dp) rather than weighted, so a disc that yielded two sprites shows two
 * tiles at the same size as a disc that yielded four, instead of stretching them across the panel.
 *
 * A tile whose PNG does not decode is dropped rather than drawn as a hole: a missing file is a bug
 * worth seeing, and an empty frame reads as art that failed to load anyway.
 */
@Composable
fun GameArtGallery(
    tiles: List<CompanionArtTile>,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    if (tiles.isEmpty()) return
    val bitmaps = rememberArtBitmaps(tiles.map { it.path })
    val width = if (dense) 96.dp else 112.dp
    val height = if (dense) 84.dp else 96.dp
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top
    ) {
        tiles.forEachIndexed { index, tile ->
            val image = bitmaps.getOrNull(index) ?: return@forEachIndexed
            Column(
                modifier = Modifier.width(width),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(height),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                ) {
                    Image(
                        bitmap = image,
                        contentDescription = tile.contentDescription,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(7.dp)
                    )
                }
                Text(
                    text = tile.name,
                    style = if (dense) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (tile.dexNumber != null) {
                    Text(
                        text = tile.dexNumber,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * The disc's banner at panel width: the `opening.bnr` graphic, not a drawing of one.
 *
 * Used when the extraction got the banner but no species art — the panel then shows the one real
 * asset it has instead of a paragraph about the one it does not.
 */
@Composable
fun GameArtBannerPlate(art: GameArt?, modifier: Modifier = Modifier) {
    val image by rememberArtBitmap(art?.bannerPath)
    Surface(
        modifier = modifier.fillMaxWidth().aspectRatio(3f),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
        }
    }
}

/**
 * The sampled palette as four swatches, for the Settings "art" row.
 *
 * With no palette the row still occupies its place in the layout, as four dimmed chips: a row that
 * vanishes would make the settings screen jump when the disc is read.
 */
@Composable
fun GameArtPaletteSwatches(palette: ArtPalette?, modifier: Modifier = Modifier) {
    val swatch = 22.dp
    val shape = RoundedCornerShape(6.dp)
    val outline = MaterialTheme.colorScheme.outlineVariant
    val colours: List<Color> = palette?.colours()?.map { Color(it) }
        ?: List(4) { outline.copy(alpha = 0.35f) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        colours.forEach { colour ->
            Box(
                Modifier
                    .size(swatch)
                    .clip(shape)
                    .background(colour)
                    .border(1.dp, outline.copy(alpha = 0.7f), shape)
            )
        }
    }
}

// --- Bitmap loading --------------------------------------------------------------------------------

/**
 * One species sprite for a party row.
 *
 * The same decode path as the art gallery (`produceState` on [Dispatchers.IO], `inScaled = false`),
 * so a party sprite costs no more than an art tile and a missing file never stalls a frame. When the
 * disc has no sprite for the species — the extractor keeps eight, so most parties will have at least
 * one hole — the box is a neutral Poké Ball rather than a broken image: it is decoration saying
 * "the disc had no picture", not a claim about the Pokémon.
 */
@Composable
fun CompanionSprite(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val image by rememberArtBitmap(path)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (dense) 10.dp else 12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(if (dense) 4.dp else 6.dp)
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.CatchingPokemon,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxSize(0.56f)
                )
            }
        }
    }
}

/**
 * One PNG from disk, decoded off the main thread; null while loading, and null when it cannot be
 * decoded.
 *
 * `inScaled = false` keeps the banner at its 96×32 source size instead of letting the display
 * density inflate it into a needless allocation.
 */
@Composable
private fun rememberArtBitmap(path: String?): State<ImageBitmap?> =
    produceState<ImageBitmap?>(initialValue = null, path) {
        value = if (path.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    android.graphics.BitmapFactory
                        .decodeFile(path, android.graphics.BitmapFactory.Options().apply { inScaled = false })
                        ?.asImageBitmap()
                }.getOrNull()
            }
        }
    }

/** [paths] decoded in order, with nulls kept so a failed sprite does not shift the row. */
@Composable
private fun rememberArtBitmaps(paths: List<String>): List<ImageBitmap?> {
    val state by produceState<List<ImageBitmap?>>(initialValue = emptyList(), paths) {
        value = withContext(Dispatchers.IO) {
            paths.map { path ->
                runCatching {
                    android.graphics.BitmapFactory
                        .decodeFile(path, android.graphics.BitmapFactory.Options().apply { inScaled = false })
                        ?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return state
}
