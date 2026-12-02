/*
 * The session tab's face: six fixed rows, two of them the launcher's own facts.
 *
 * A list of labelled values rather than cards, because the player is comparing numbers ("how much
 * money", "which floor") and a card per row would put a border between a label and its value. Rows
 * that carry a statement about missing data are muted; rows that carry real data are not, so the eye
 * finds the real ones without reading every word.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.companion.CompanionLive

/** Draws the session tab. */
@Composable
fun CompanionSessionFace(
    state: LauncherState,
    live: CompanionLive,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val plan = planCompanionSession(state, live)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)
    ) {
        LiveTabHeader(headline = plan.headline, detail = plan.detail, dense = dense)
        Column(Modifier.fillMaxWidth()) {
            plan.rows.forEachIndexed { index, row ->
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
                SessionRow(row = row, dense = dense)
            }
        }
    }
}

/** Label on the left, value right-aligned so the numbers form one column. */
@Composable
private fun SessionRow(row: CompanionSessionRow, dense: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (dense) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = row.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(if (dense) 84.dp else 96.dp)
        )
        Text(
            text = row.value,
            style = MaterialTheme.typography.titleSmall,
            color = if (row.known) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
