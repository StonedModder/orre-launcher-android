package dev.stonedmodder.colosseum.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.SaveSlot
import dev.stonedmodder.colosseum.core.SaveSource
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.ConfirmDialog
import dev.stonedmodder.colosseum.ui.main.components.EmptyState
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.Panel
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.focusGuard
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import dev.stonedmodder.colosseum.ui.main.components.formatTimestamp
import dev.stonedmodder.colosseum.ui.main.components.shortHash
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * Saves: the `.gci` library, newest first, with import, dated backups, export and restore.
 * A row expands rather than opening a dialog so the list stays readable on a 6-inch handheld.
 */
// Compact widths cannot fit three labelled buttons on one line; let the toolbar wrap instead of
// squeezing "Refresh" into three letters.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SavesScreen(
    state: LauncherState,
    actions: UIActions,
    modifier: Modifier = Modifier
) {
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    val saves = state.saves.sortedByDescending { it.modifiedAt }
    val pendingSlot = saves.firstOrNull { it.id == pendingDelete }

    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Saved games",
            title = "Saves",
            description = "Your memory-card files and the dated backups the app keeps of them."
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = actions.importSaves,
                    modifier = Modifier.heightIn(min = Dimens.touchTarget),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Import…", maxLines = 1)
                }
                OutlinedButton(
                    onClick = actions.backupSaves,
                    modifier = Modifier.heightIn(min = Dimens.touchTarget),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Back up all", maxLines = 1)
                }
                OutlinedButton(
                    onClick = actions.refresh,
                    modifier = Modifier.heightIn(min = Dimens.touchTarget),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Refresh", maxLines = 1)
                }
            }
            SmallText(storageLine(state))
        }

        SectionLabel("Library")

        if (saves.isEmpty()) {
            Panel {
                EmptyState(
                    icon = Icons.Filled.Save,
                    title = "No saves yet",
                    body = "The game keeps your progress in a GameCube memory-card file. Export a save as a " +
                        ".gci from a memory-card tool, then import that file here and the app keeps its own " +
                        "copy, with dated backups.",
                    action = {
                        Button(onClick = actions.importSaves, modifier = Modifier.heightIn(min = 52.dp)) {
                            Text("Import .gci files")
                        }
                    }
                )
                HorizontalRule()
                SmallText(
                    "Importing never overwrites the card the game writes to. Back up all writes a dated zip you can restore later."
                )
            }
        } else {
            Panel(contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                saves.forEachIndexed { index, slot ->
                    if (index > 0) HorizontalRule(Modifier.padding(horizontal = 16.dp))
                    SaveRow(
                        slot = slot,
                        expanded = slot.id == expandedId,
                        onToggle = { expandedId = if (expandedId == slot.id) null else slot.id },
                        onExport = { actions.exportSave(slot.id) },
                        onRestore = { actions.restoreSave(slot.id) },
                        onDelete = { pendingDelete = slot.id }
                    )
                }
            }
            SmallText("Newest first. A save is a 64 KB GameCube memory-card block; the hash proves two copies are identical.")
        }
    }

    if (pendingSlot != null) {
        ConfirmDialog(
            title = "Delete this save?",
            text = "${pendingSlot.fileName} is removed from this app's library. Backups and the memory card the " +
                "game uses are not touched.",
            confirmLabel = "Delete save",
            onConfirm = { actions.deleteSave(pendingSlot.id) },
            onDismiss = { pendingDelete = null }
        )
    }
}

private fun storageLine(state: LauncherState): String {
    val saves = state.storage.savesBytes
    val backups = state.storage.backupsBytes
    val free = state.storage.freeBytes
    return "Saves ${formatBytes(saves)} · Backups ${formatBytes(backups)} · ${formatBytes(free)} free on this device"
}

@Composable
private fun SaveRow(
    slot: SaveSlot,
    expanded: Boolean,
    onToggle: () -> Unit,
    onExport: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .focusGuard(true)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    slot.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(sourceLabel(slot.source), sourceTone(slot.source))
                    if (slot.gameId != null) StatusChip(slot.gameId)
                    Text(
                        "${formatBytes(slot.bytes)} · ${formatTimestamp(slot.modifiedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Hide save actions" else "Show save actions",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalRule()
                if (slot.summary != null) {
                    Text(slot.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SHA-256", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        shortHash(slot.sha256) ?: "not computed",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (slot.path != null) {
                    Text(
                        slot.path,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onExport, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                        Text("Export…")
                    }
                    OutlinedButton(onClick = onRestore, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                        Text("Restore")
                    }
                    TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                        Text("  Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                SmallText("Restore replaces this copy with the chosen backup, after backing up the current one.")
            }
        }
    }
}

private fun sourceLabel(source: SaveSource): String = when (source) {
    SaveSource.LIBRARY -> "Library"
    SaveSource.BACKUP -> "Backup"
    SaveSource.IMPORTED -> "Imported"
}

private fun sourceTone(source: SaveSource): ChipTone = when (source) {
    SaveSource.LIBRARY -> ChipTone.GOOD
    SaveSource.BACKUP -> ChipTone.NEUTRAL
    SaveSource.IMPORTED -> ChipTone.WARN
}

@Preview(name = "Saves — library", widthDp = 420, heightDp = 900, showBackground = true)
@Composable
private fun SavesPreview() {
    ColosseumTheme {
        SavesScreen(state = sampleState(), actions = sampleActions())
    }
}

@Preview(name = "Saves — empty, light", widthDp = 900, heightDp = 700, showBackground = true)
@Composable
private fun SavesEmptyPreview() {
    ColosseumTheme(mode = dev.stonedmodder.colosseum.core.ThemeMode.LIGHT) {
        SavesScreen(state = sampleState().copy(saves = emptyList()), actions = sampleActions())
    }
}
