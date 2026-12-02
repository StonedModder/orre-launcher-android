/*
 * The panel's art face: the one thing on the second screen that is not a launcher summary.
 *
 * It answers "what is in this game", using only what the player's own disc gave up — the title
 * graphic, and species artwork with the disc's names and dex numbers. It is deliberately not a
 * mirror of anything on the top screen: the top screen runs the game, and this is the field guide
 * you glance at while it does.
 *
 * The layout is sized for the Thor's second panel (538×468 dp): one headline, one sentence, one row
 * of at most four tiles, one footnote. Nothing scrolls, because a scroll on a screen that is in
 * your hands during play is a control you will never use.
 */

package dev.stonedmodder.colosseum.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.GameArtBannerPlate
import dev.stonedmodder.colosseum.ui.companion.components.GameArtGallery

/**
 * Draws the plan from [planCompanionArt].
 *
 * Every branch says something: tiles when there are sprites, the banner when that is all the disc
 * yielded, and a plain explanation when neither exists. A face that renders as an empty box reads
 * as a crash, which is the one impression a second screen must never give.
 */
@Composable
fun CompanionArtFace(
    art: GameArt?,
    discTitle: String?,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val plan = remember(art, discTitle, dense) {
        planCompanionArt(art, discTitle, if (dense) 3 else MAX_ART_TILES)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 7.dp else 10.dp)
    ) {
        Text(
            text = plan.headline,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = plan.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        when {
            plan.hasTiles -> GameArtGallery(tiles = plan.tiles, dense = dense)
            art?.bannerPath != null -> GameArtBannerPlate(art = art)
            else -> CompanionCard(dense = dense) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Nothing read yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "The art is read from the image you chose. No Nintendo artwork is " +
                        "stored in this app, and none is in the APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        plan.footnote?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
