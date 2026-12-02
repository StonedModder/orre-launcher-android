/*
 * The two pieces every live tab shares: a title block and an empty-state card.
 *
 * They live here rather than in components/ because they are shaped for these four tabs: one big
 * heading, one explanatory sentence, and a card that carries a reason rather than an action. Keeping
 * them in one file is what makes "the game is not running" look the same on the map, the inventory
 * and the session tabs instead of three slightly different apologies.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.companion.components.CompanionChip
import dev.stonedmodder.colosseum.ui.companion.components.CompanionTone

/** A tab's title line, an optional chip and one sentence of context. */
@Composable
fun LiveTabHeader(
    headline: String,
    detail: String,
    modifier: Modifier = Modifier,
    chip: String? = null,
    dense: Boolean = false
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = headline,
                style = if (dense) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.headlineSmall
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (chip != null) {
                Spacer(Modifier.width(10.dp))
                CompanionChip(text = chip, tone = CompanionTone.PLAYING)
            }
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
