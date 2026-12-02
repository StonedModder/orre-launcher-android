/*
 * The inventory tab's face: the rows the port sent, or one sentence saying it sent none.
 *
 * The list is a LazyColumn because the port is free to report more items than fit; the header stays
 * outside it so the tab still says what it is when the list scrolls away. A row with no count prints
 * the name alone rather than "×1": the count is data, and data that was not sent is not one.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard

/** Draws the inventory tab. */
@Composable
fun CompanionInventoryFace(
    live: CompanionLive,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val plan = planCompanionInventory(live)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)
    ) {
        LiveTabHeader(headline = plan.heading, detail = plan.detail, dense = dense)
        if (plan.isEmpty) {
            CompanionCard(dense = dense) {
                Text(
                    text = when (live) {
                        is CompanionLive.Live -> "No items reported"
                        else -> "Nothing to list"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = plan.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                items(plan.rows) { row ->
                    InventoryRow(row = row, dense = dense)
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

/** Name on the left, count on the right; the count is monospaced so the column lines up. */
@Composable
private fun InventoryRow(row: CompanionInventoryRow, dense: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = row.contentDescription }
            .padding(vertical = if (dense) 7.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = row.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = row.count ?: "—",
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            color = if (row.count != null) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1
        )
    }
}
