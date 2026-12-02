package dev.stonedmodder.colosseum.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.CompanionCommand
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.SaveSlot
import dev.stonedmodder.colosseum.ui.companion.components.CompanionAction
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.CompanionEmptyNotice
import dev.stonedmodder.colosseum.ui.companion.components.formatBytes
import dev.stonedmodder.colosseum.ui.companion.components.formatDate
import dev.stonedmodder.colosseum.ui.companion.components.formatHashPrefix

/**
 * The save face: the four newest saves and one backup button.
 *
 * Four is the number that fits above the fold on the Thor's lower panel without scrolling, and it is
 * also the number of saves a Colosseum memory card realistically holds in rotation. The panel is
 * deliberately read-only about files: SAF pickers need an activity result, and the second screen has
 * no activity behind a `Presentation` — so the export route is a hint, not a dead button.
 */
@Composable
fun CompanionSavesFace(
    state: LauncherState,
    onCommand: (CompanionCommand) -> Unit,
    large: Boolean = false,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val newest = remember(state.saves) {
        state.saves.sortedByDescending { it.modifiedAt }.take(NEWEST_SHOWN)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Memory card",
                    style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (state.saves.size) {
                        0 -> "Nothing backed up yet"
                        1 -> "1 save in the library"
                        else -> "${state.saves.size} saves in the library"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            CompanionAction(
                text = "Back up now",
                onClick = { onCommand(CompanionCommand.BACKUP_SAVES) },
                leadingIcon = Icons.Rounded.Save,
                primary = true,
                dense = true,
                fillWidth = false,
                modifier = Modifier.widthIn(min = 160.dp)
            )
        }
        Text(
            text = "Exporting needs a file picker, so it stays on the Saves screen of the main " +
                "window — this panel can back up and list, not choose destinations.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (newest.isEmpty()) {
            CompanionCard(dense = dense) {
                CompanionEmptyNotice("No saves yet. Import a .gci memory card on the main screen and it appears here.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 9.dp)
            ) {
                items(newest) { slot ->
                    CompanionSaveRow(slot = slot, large = large, dense = dense)
                }
            }
        }
    }
}

@Composable
private fun CompanionSaveRow(slot: SaveSlot, large: Boolean, dense: Boolean) {
    CompanionCard(dense = dense) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = slot.fileName,
                    style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(slot.gameId ?: "Unknown game")
                        append(" · ")
                        append(formatBytes(slot.bytes))
                        append(" · ")
                        append(formatDate(slot.modifiedAt))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!slot.summary.isNullOrBlank()) {
                    Text(
                        text = slot.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatHashPrefix(slot.sha256),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Export on\nthe Saves screen",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 2
            )
        }
    }
}

/** How many saves the panel lists: what fits without scrolling on the Thor's lower display. */
private const val NEWEST_SHOWN = 4
