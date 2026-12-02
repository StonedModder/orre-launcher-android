package dev.stonedmodder.colosseum.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.CompanionCommand
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.WideScreenMode
import dev.stonedmodder.colosseum.ui.companion.components.CompanionAction
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.CompanionDivider
import dev.stonedmodder.colosseum.ui.companion.components.CompanionKeyCap
import dev.stonedmodder.colosseum.ui.companion.components.CompanionSectionLabel
import dev.stonedmodder.colosseum.ui.companion.components.CompanionSummaryRow
import dev.stonedmodder.colosseum.ui.companion.components.CompanionTaskProgress
import dev.stonedmodder.colosseum.ui.companion.components.formatBytes

/**
 * The status face: the answer to "can I play, and with what".
 *
 * Order is deliberate — if the player only reads the top third of a 3.92" panel, it must be the
 * action, then why it is or is not available, then the supporting detail. That is also why the
 * playing face is pushed above everything else while the native port runs: there is exactly one useful
 * action then, and it is a backup.
 */
@Composable
fun CompanionStatusFace(
    state: LauncherState,
    onCommand: (CompanionCommand) -> Unit,
    large: Boolean = false,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)
    ) {
        if (state.gameRunning) {
            CompanionPlayingCard(state = state, onCommand = onCommand, dense = dense)
        }
        CompanionPrimaryAction(state = state, onCommand = onCommand, large = large, dense = dense)
        CompanionLayoutAction(state = state, onCommand = onCommand, dense = dense)
        if (state.task.running || state.task.phase == TaskPhase.FAILED) {
            CompanionTaskProgress(task = state.task, dense = dense)
        }
        CompanionStatusSummary(state = state, large = large, dense = dense)
        if (state.disc == null && large) {
            // On the bigger status face the empty state leaves a lot of panel unused; these are the
            // three things this screen is actually for, which is more useful than blank space.
            CompanionCard(dense = dense) {
                Text(
                    text = "What this screen does",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf(
                    "Pick your disc on the top screen, then play from here.",
                    "Back up the memory card with one tap while you play.",
                    "Show the log when a download or a launch goes wrong."
                ).forEach { line ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        if (large) {
            // The tabbed layout already exposes saves and settings; the statuses-only layout does
            // not, so it carries the shortcuts that would otherwise be unreachable.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                CompanionAction(
                    text = "Saves",
                    onClick = { onCommand(CompanionCommand.OPEN_SAVES) },
                    primary = false,
                    modifier = Modifier.weight(1f),
                    fillWidth = false
                )
                CompanionAction(
                    text = "Pokédex",
                    onClick = { onCommand(CompanionCommand.OPEN_POKEDEX) },
                    primary = false,
                    modifier = Modifier.weight(1f),
                    fillWidth = false
                )
                CompanionAction(
                    text = "Settings",
                    onClick = { onCommand(CompanionCommand.OPEN_SETTINGS) },
                    primary = false,
                    modifier = Modifier.weight(1f),
                    fillWidth = false
                )
            }
        }
    }
}

/** The one large button, plus the sentence that explains it when it cannot act. */
@Composable
private fun CompanionPrimaryAction(
    state: LauncherState,
    onCommand: (CompanionCommand) -> Unit,
    large: Boolean,
    dense: Boolean
) {
    val disc = state.disc
    val core = state.nativeCore
    val installed = core as? NativeCore.Installed
    val actionHeight = if (large) 72.dp else 60.dp
    val note = MaterialTheme.colorScheme.onSurfaceVariant

    when {
        disc == null -> {
            CompanionAction(
                text = "Choose disc image",
                onClick = { onCommand(CompanionCommand.PICK_DISC) },
                leadingIcon = Icons.Rounded.FolderOpen,
                height = actionHeight,
                dense = dense
            )
            Text(
                text = "Pick a GameCube image and this panel shows its title, format and size.",
                style = MaterialTheme.typography.bodySmall,
                color = note
            )
        }

        !disc.supported -> {
            CompanionAction(
                text = "Choose another disc",
                onClick = { onCommand(CompanionCommand.PICK_DISC) },
                leadingIcon = Icons.Rounded.FolderOpen,
                height = actionHeight,
                dense = dense
            )
            Text(
                text = disc.note ?: "This image cannot be played as it is.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        installed == null -> {
            CompanionAction(
                text = "Native port not installed",
                onClick = { onCommand(CompanionCommand.OPEN_SETTINGS) },
                enabled = false,
                leadingIcon = Icons.Rounded.PlayArrow,
                height = actionHeight,
                dense = dense
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "This build does not include the native port.",
                    style = MaterialTheme.typography.bodySmall,
                    color = note,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                CompanionAction(
                    text = "Settings",
                    onClick = { onCommand(CompanionCommand.OPEN_SETTINGS) },
                    primary = false,
                    dense = true,
                    fillWidth = false,
                    modifier = Modifier.widthIn(min = 120.dp)
                )
            }
        }

        !installed.accepts(disc.gameId) -> {
            CompanionAction(
                text = "Disc does not match the core",
                onClick = { onCommand(CompanionCommand.OPEN_SETTINGS) },
                enabled = false,
                leadingIcon = Icons.Rounded.PlayArrow,
                height = actionHeight,
                dense = dense
            )
            Text(
                text = NativeCoreMessages.mismatch(installed, disc.gameId),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        else -> CompanionAction(
            text = "Play",
            onClick = { onCommand(CompanionCommand.LAUNCH) },
            leadingIcon = Icons.Rounded.PlayArrow,
            height = actionHeight,
            dense = dense
        )
    }
}

/**
 * The frame switch for the other screen.
 *
 * The player's hands are on the panel while the launcher is on the top screen, so the top screen's
 * layout is exactly the kind of setting that should not need a reach: one command and the window
 * redraws in place, no restart and no trip back through Settings. It is deliberately an outline
 * button rather than a second filled one — the primary action owns the accent.
 *
 * The label carries both halves of the state: what the frame is now, and what the next tap makes it.
 * A toggle that only names the current value leaves the player guessing which way it goes. AUTO
 * cannot promise a direction, because the direction depends on how wide the main window is — a fact
 * this panel, running on another display, is not shown — so it says what it does instead of what it
 * will become.
 */
@Composable
private fun CompanionLayoutAction(
    state: LauncherState,
    onCommand: (CompanionCommand) -> Unit,
    dense: Boolean
) {
    val mode = state.settings.wideScreen
    val label = when (mode) {
        WideScreenMode.WIDE -> "Wide layout: on · switch to single pane"
        WideScreenMode.NARROW -> "Single pane: on · switch to wide layout"
        WideScreenMode.AUTO -> "Auto layout · tap to override"
    }
    CompanionAction(
        text = label,
        onClick = { onCommand(CompanionCommand.TOGGLE_WIDE) },
        primary = false,
        height = 44.dp,
        dense = dense
    )
}

@Composable
private fun CompanionStatusSummary(state: LauncherState, large: Boolean, dense: Boolean) {
    val disc = state.disc
    val textures = state.textures
    val core = state.nativeCore
    CompanionCard(dense = dense) {
        CompanionSectionLabel("Setup")
        CompanionSummaryRow(
            label = "Disc",
            value = if (disc == null) "None" else "${disc.format.label} · ${formatBytes(disc.sizeBytes)}",
            large = large
        )
        CompanionDivider()
        CompanionSummaryRow(
            label = "Textures",
            value = when {
                !textures.installed -> "Not installed"
                textures.verified -> "${textures.version ?: "Installed"} · verified"
                else -> textures.version ?: "Installed"
            },
            large = large
        )
        CompanionDivider()
        CompanionSummaryRow(
            label = "Native port",
            value = when (core) {
                is NativeCore.Installed -> core.buildId
                is NativeCore.Missing -> "Not installed"
            },
            large = large
        )
        CompanionDivider()
        CompanionSummaryRow(
            label = "Saves",
            // The count is launcher state; the trainer line is the disc's own save, which the top
            // screen never shows. Put both here rather than making the panel say what the top says.
            value = when {
                state.saves.isEmpty() -> "None yet"
                state.saves.first().summary.isNullOrBlank() ->
                    if (state.saves.size == 1) "1 in library" else "${state.saves.size} in library"
                else -> "${state.saves.size} · ${state.saves.first().summary}"
            },
            large = large
        )
    }
}

/**
 * The playing face.
 *
 * Nothing here fights the native port for attention: a calm card, one action, and the controls the
 * player cannot see anywhere else on a handheld (the second screen is in their hands, the game is on
 * the other one). Control meanings are the ones the game's own manual gives; R and L are only used
 * in battle and Z is unused, which is stated rather than guessed at.
 */
@Composable
internal fun CompanionPlayingCard(
    state: LauncherState,
    onCommand: (CompanionCommand) -> Unit,
    dense: Boolean
) {
    // The top screen is running the native port while this is on screen, so the save's contents are
    // something only the panel can show. That is the whole justification for the second display
    // during play.
    val newest = state.saves.firstOrNull()
    CompanionCard(dense = dense) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "Playing in the native port",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "The launcher waits while the game runs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        CompanionDivider()
        CompanionSectionLabel("Latest save")
        Text(
            text = newest?.summary?.takeIf { it.isNotBlank() }
                ?: if (newest == null) "No save in the library yet" else newest.fileName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (newest != null) {
            Text(
                text = "${formatBytes(newest.bytes)} · ${shortWhen(newest.modifiedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        CompanionAction(
            text = "Back up saves",
            onClick = { onCommand(CompanionCommand.BACKUP_SAVES) },
            leadingIcon = Icons.Rounded.Save,
            dense = dense
        )
        CompanionSectionLabel("GameCube controls")
        CompanionControlsCheatSheet()
        // The launcher cannot observe another app's process, so the player closes the playing state
        // explicitly rather than the panel guessing and being wrong.
        TextButton(
            onClick = { onCommand(CompanionCommand.GAME_STOPPED) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Game finished", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A short "when" for the panel: exact minutes matter, time zones do not. */
private fun shortWhen(at: Long): String {
    if (at <= 0) return "unknown time"
    val minutes = ((System.currentTimeMillis() - at) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 60 * 24 -> "${minutes / 60} h ago"
        else -> "${minutes / (60 * 24)} d ago"
    }
}

/** Accurate Colosseum field/battle mapping; no invented bindings. */
private val ColosseumControls: List<Pair<String, String>> = listOf(
    "A" to "Talk, confirm, check",
    "B" to "Cancel; hold to run",
    "X / Y" to "Menu",
    "Start" to "Menu",
    "D-pad" to "Move, select",
    "C-stick" to "Select command",
    "L" to "Battle: change pick",
    "R" to "Hold: move details",
    "Z" to "Not used"
)

@Composable
private fun CompanionControlsCheatSheet() {
    val half = (ColosseumControls.size + 1) / 2
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ColosseumControls.take(half).forEach { (keys, meaning) ->
                ControlLine(keys, meaning)
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ColosseumControls.drop(half).forEach { (keys, meaning) ->
                ControlLine(keys, meaning)
            }
        }
    }
}

@Composable
private fun ControlLine(keys: String, meaning: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CompanionKeyCap(keys)
        Spacer(Modifier.width(8.dp))
        Text(
            text = meaning,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
