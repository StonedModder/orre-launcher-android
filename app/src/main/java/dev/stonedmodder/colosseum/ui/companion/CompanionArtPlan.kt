/*
 * What the panel's art face shows, decided without Android.
 *
 * The second screen is the smaller one — ~538×468 dp on a Thor — and it is read at arm's length, so
 * the art face is a headline, at most four tiles and two short lines. Which four, what they are
 * called and what the face says when there is nothing to draw are all decisions about *data*, so
 * they live here as plain Kotlin and are tested on the JVM; the composable only paints the result.
 *
 * The rules are deliberately conservative. Nothing is invented: a sprite with no name from the disc
 * is labelled by its dex number, and a tile only exists when its PNG path is known to be a file.
 * A face with no art says so and points at the one action that fixes it, rather than drawing an
 * empty frame.
 */

package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.art.SpriteArt
import java.util.Locale

/** How much art the panel has to work with. */
enum class CompanionArtState {
    /** No disc, or a disc nothing could be read from. */
    NONE,

    /** The banner (and maybe a palette), but no species sprites. */
    BANNER_ONLY,

    /** At least one species sprite, with whatever names the disc page supplied. */
    SPRITES
}

/** One sprite tile: the file to draw and the words under it. */
data class CompanionArtTile(
    val path: String,
    /** The species name, or an honest stand-in ("Species 196", "Sprite 2"). */
    val name: String,
    /** `#196`, or null when the disc page did not say which species this is. */
    val dexNumber: String?,
    /** What a screen reader says; the visible name alone is ambiguous out of context. */
    val contentDescription: String
)

/**
 * The art face, ready to paint.
 *
 * @property headline one line, always present.
 * @property detail one sentence under the headline, always present — this is where the "no art yet"
 *   explanation lives, so a face with no tiles is still a face.
 * @property tiles at most [MAX_TILES], in disc order.
 * @property footnote an optional second line (a retry hint, or the count that did not fit).
 */
data class CompanionArtPlan(
    val state: CompanionArtState,
    val headline: String,
    val detail: String,
    val tiles: List<CompanionArtTile> = emptyList(),
    val footnote: String? = null
) {
    val hasTiles: Boolean get() = tiles.isNotEmpty()
}

/**
 * The panel's tabs.
 *
 * The order is the order they appear in: the five live tabs first (they exist only during a
 * session), then the four the panel keeps before, during and after one.
 */
enum class CompanionTab { PARTY, MAP, ITEMS, SESSION, CONTROLS, ART, STATUS, SAVES, LOG }

/**
 * The tabs a panel shows.
 *
 * The five live tabs read the port's state file, so they appear and disappear with [gameRunning].
 * The other four are always there, which is what keeps the art, status, saves and log faces working
 * before, during and after a session. [CompanionTab.CONTROLS] is static content, but it is still a
 * during-play tab: a player looking for the mapping is holding the handheld mid-session, and the
 * Status tab already carries a shorter version of it outside one.
 */
fun visibleCompanionTabs(gameRunning: Boolean): List<CompanionTab> = buildList {
    if (gameRunning) {
        add(CompanionTab.PARTY)
        add(CompanionTab.MAP)
        add(CompanionTab.ITEMS)
        add(CompanionTab.SESSION)
        add(CompanionTab.CONTROLS)
    }
    add(CompanionTab.ART)
    add(CompanionTab.STATUS)
    add(CompanionTab.SAVES)
    add(CompanionTab.LOG)
}

/**
 * The tab a freshly shown panel starts on.
 *
 * During play it is the map: where the player is changes as they move and is the one thing on this
 * panel the top screen cannot show at all — the party's HP is one tap away, and a session's numbers
 * change slowly. Otherwise art wins when it exists, and status wins when it does not, because
 * "choose a disc" is then the only useful thing to say.
 */
fun initialCompanionTab(art: GameArt?, gameRunning: Boolean = false): CompanionTab = when {
    gameRunning -> CompanionTab.MAP
    art?.hasArt == true -> CompanionTab.ART
    else -> CompanionTab.STATUS
}

/** How many tiles the art face has room for at 538×468 dp: a 2×2 grid of large sprites. */
const val MAX_ART_TILES = 4

/**
 * Builds the art face for [art].
 *
 * @param art the extracted art, or null before anything has been read.
 * @param discTitle the disc's title, used only to name what the art came from.
 * @param limit 1..[MAX_ART_TILES]; the caller passes fewer when the panel is shorter.
 */
fun planCompanionArt(
    art: GameArt?,
    discTitle: String?,
    limit: Int = MAX_ART_TILES
): CompanionArtPlan {
    val wanted = limit.coerceIn(1, MAX_ART_TILES)
    val sprites = art?.sprites?.filter { it.hasFile }.orEmpty()

    if (sprites.isEmpty()) {
        return if (art?.hasArt == true) {
            CompanionArtPlan(
                state = CompanionArtState.BANNER_ONLY,
                headline = "Art from your disc",
                detail = "The title art on this panel came from your own disc. " +
                    "Its species artwork was not readable this time.",
                footnote = "Choose the disc again to retry the artwork."
            )
        } else {
            CompanionArtPlan(
                state = CompanionArtState.NONE,
                headline = "Your disc's art",
                detail = "Choose a GameCube image on the top screen. This panel draws its banner " +
                    "and Pokémon from your file — nothing is shipped with the app.",
                footnote = null
            )
        }
    }

    val shown = pickSpread(sprites, wanted)
    val tiles = shown.mapIndexed { index, sprite ->
        val name = sprite.name?.trim().orEmpty()
        val label = when {
            name.isNotEmpty() -> name
            sprite.national > 0 -> "Species ${sprite.national}"
            else -> "Sprite ${index + 1}"
        }
        val dex = if (sprite.national > 0) {
            String.format(Locale.ROOT, "#%03d", sprite.national)
        } else {
            null
        }
        CompanionArtTile(
            path = sprite.path,
            name = label,
            dexNumber = dex,
            contentDescription = if (dex == null) label else "$label, number ${sprite.national}"
        )
    }

    val source = discTitle?.takeIf { it.isNotBlank() } ?: "your disc"
    val total = sprites.size
    val detail = when (total) {
        1 -> "The one species sprite read from $source."
        tiles.size -> "${tiles.size} species sprites read from $source."
        else -> "${tiles.size} of $total species sprites read from $source."
    }
    return CompanionArtPlan(
        state = CompanionArtState.SPRITES,
        headline = "From your disc",
        detail = detail,
        tiles = tiles,
        footnote = if (total > tiles.size) "Spaced across the disc's dex, not its first four." else null
    )
}

/**
 * [count] of [sprites], evenly spaced and keeping disc order, endpoints included.
 *
 * The extractor keeps eight sprites spread over the whole dex; four of those eight taken from the
 * front would cluster them back together, which is exactly what the spread was for. Taking the
 * first and last plus the gaps keeps the panel a sample of the disc rather than of its first rows.
 * Fewer sprites than [count] are all returned, in order.
 */
private fun pickSpread(sprites: List<SpriteArt>, count: Int): List<SpriteArt> {
    if (count <= 0) return emptyList()
    if (sprites.size <= count) return sprites
    if (count == 1) return listOf(sprites.first())
    val last = sprites.size - 1
    return (0 until count).map { index -> sprites[index * last / (count - 1)] }
}
