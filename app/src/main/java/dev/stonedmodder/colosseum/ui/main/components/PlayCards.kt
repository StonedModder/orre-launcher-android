package dev.stonedmodder.colosseum.ui.main.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.ui.main.CoreDiagnostic
import dev.stonedmodder.colosseum.ui.main.DiscFactRow
import dev.stonedmodder.colosseum.ui.main.DiscVerdict
import dev.stonedmodder.colosseum.ui.main.ReadinessRow
import dev.stonedmodder.colosseum.ui.main.ReadinessState
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * The disc validation surface: the four facts a player (or a support thread) needs, then the file
 * name. Used by both the accepted disc card and the rejection card, so a refused image is described
 * with exactly the same fields as an accepted one — the difference is the reason, not the detail.
 */
@Composable
fun DiscFactsBlock(facts: List<DiscFactRow>, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            facts.forEach { fact ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        fact.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        fact.value,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (fact.label == "Title" || fact.label == "File") FontFamily.Default else FontFamily.Monospace
                        ),
                        color = if (fact.missing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        modifier = Modifier.weight(1.6f)
                    )
                }
            }
        }
    }
}

/**
 * One card per state: an eyebrow that says where in setup this is, a title, one sentence of
 * explanation, the primary button, and whatever the state needs underneath it.
 *
 * The button is always enabled. A disabled primary is a dead end for a controller: nothing can be
 * focused, so A does nothing, which on this screen means the player cannot get out of the state.
 */
@Composable
fun StageCard(
    eyebrow: String,
    title: String,
    sentence: String,
    icon: ImageVector,
    tone: ChipTone,
    primaryLabel: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    primaryHint: String? = null,
    focusRequester: FocusRequester? = null,
    primaryIcon: ImageVector? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    secondary: (@Composable RowScope.() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val (container, contentColor, border) = when (tone) {
        ChipTone.BAD -> Triple(scheme.errorContainer, scheme.onErrorContainer, scheme.error.copy(alpha = 0.45f))
        ChipTone.WARN -> Triple(scheme.surfaceContainerHigh, scheme.onSurface, scheme.tertiary.copy(alpha = 0.55f))
        ChipTone.GOOD -> Triple(scheme.surfaceContainerHigh, scheme.onSurface, scheme.secondary.copy(alpha = 0.45f))
        ChipTone.NEUTRAL -> Triple(scheme.surfaceContainerHigh, scheme.onSurface, scheme.primary.copy(alpha = 0.35f))
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
        border = BorderStroke(1.dp, border)
    ) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
                Text(
                    eyebrow.uppercase(java.util.Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.75f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, color = contentColor)
            Text(
                sentence,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.85f)
            )
            if (content != null) content()
            PrimaryButton(
                label = primaryLabel,
                onClick = onPrimary,
                icon = primaryIcon,
                focusRequester = focusRequester
            )
            if (primaryHint != null) {
                Text(
                    primaryHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.7f)
                )
            }
            if (secondary != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = secondary)
            }
        }
    }
}

/** The big primary button: 64 dp tall, full width, and the one thing A presses. */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    container: Color = MaterialTheme.colorScheme.tertiary,
    onContainer: Color = MaterialTheme.colorScheme.onTertiary
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusGuard(true),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = onContainer)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

/**
 * The launch card: a big Play, and the desktop's "Update only / Play now" split adapted to what
 * exists on Android.
 *
 * Desktop offers a second route through the same button because a build can be updated first. On
 * Android nothing is built on the device, so the second route is a settings review: the same disc,
 * the core that will run it, the textures and the screen options, then Play. Both buttons are real
 * — neither writes a preference nothing reads.
 */
@Composable
fun ReadyLaunchCard(
    disc: DiscInfo,
    playLabel: String,
    playHint: String,
    onPlay: () -> Unit,
    onPlayWithSettings: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    focusRequester: FocusRequester? = null,
    onBackupSaves: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    "READY TO PLAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Box(Modifier.weight(1f))
                StatusChip(gameIdLine(disc.gameId, disc.revision) ?: disc.format.label, ChipTone.GOOD)
            }

            // The big target. 88 dp because this is the button the screen exists for, and a
            // handheld is held at arm's length.
            Button(
                onClick = onPlay,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 88.dp)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .focusGuard(true),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                )
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(34.dp))
                Text("  $playLabel", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }

            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SplitSecondary(label = "Play with settings", onClick = onPlayWithSettings, modifier = Modifier.weight(1f))
                    if (onBackupSaves != null) {
                        TextButton(onClick = onBackupSaves, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Back up saves")
                        }
                    }
                }
            } else {
                SplitSecondary(label = "Play with settings", onClick = onPlayWithSettings)
                if (onBackupSaves != null) {
                    TextButton(onClick = onBackupSaves, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Back up saves")
                    }
                }
            }
            SmallText(playHint)
        }
    }
}

/** The second route on the launch card. */
@Composable
private fun SplitSecondary(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * A refused image, with its facts, the reader's own sentence for why, and the exact fix.
 *
 * This is the card that has to be good: a player whose disc was refused is the player most likely
 * to give up, and "not supported" on its own tells them nothing about which of five problems they
 * have.
 */
@Composable
fun RejectedDiscCard(
    disc: DiscInfo,
    verdict: DiscVerdict,
    onChooseAnother: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = scheme.errorContainer,
        border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Error, contentDescription = null, tint = scheme.onErrorContainer, modifier = Modifier.size(20.dp))
                Text(
                    verdict.headline,
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onErrorContainer,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                "This file was read, and it is not a disc this launcher can play.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onErrorContainer.copy(alpha = 0.9f)
            )
            DiscFactsBlock(verdict.facts)
            if (verdict.reason.isNotBlank()) {
                Text(
                    "Why: ${verdict.reason}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onErrorContainer
                )
            }
            if (verdict.fix.isNotBlank()) {
                Text(
                    "What to do: ${verdict.fix}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onErrorContainer,
                    fontWeight = FontWeight.Medium
                )
            }
            PrimaryButton(
                label = "Choose another file",
                onClick = onChooseAnother,
                focusRequester = focusRequester,
                container = scheme.error,
                onContainer = scheme.onError
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onForget) {
                    Text("Forget this disc", color = scheme.onErrorContainer)
                }
            }
        }
    }
}

/**
 * The core-missing diagnostic. Names the file, the ABI, where the launcher looked, and the three
 * steps that end the state — never an emulator, because no emulator is in this path.
 */
@Composable
fun CoreMissingCard(
    diagnostic: CoreDiagnostic,
    onInstall: () -> Unit,
    onCheckAgain: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    chipLabel: String = "Not installed"
) {
    Panel(modifier = modifier, tone = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            SectionLabel("Native port")
            StatusChip(chipLabel, ChipTone.WARN)
        }
        Text(
            diagnostic.title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            diagnostic.sentence,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DiscFactsBlock(diagnostic.rows.map { it.copy(missing = false) })
        HorizontalRule()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            diagnostic.steps.forEachIndexed { index, step -> NumberedStep(index + 1, step) }
        }
        PrimaryButton(
            label = "Install native core",
            onClick = onInstall,
            focusRequester = focusRequester,
            icon = null
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCheckAgain, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                Text("Check again")
            }
        }
    }
}

/** Copying the disc: the one step between a checked image and a playable one. */
@Composable
fun CopyDiscCard(
    disc: DiscInfo,
    task: TaskState,
    onCopy: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    StageCard(
        eyebrow = "Step 2 of 3",
        title = "Copy the disc into the app",
        sentence = "The native port opens the disc by path, so the checked image has to be written into " +
            "app storage first — ${formatBytes(disc.sizeBytes)} for this one, verified as it is copied.",
        icon = Icons.Filled.PlayArrow,
        tone = ChipTone.NEUTRAL,
        primaryLabel = if (task.running) "Stop copying" else "Copy the disc",
        onPrimary = if (task.running) onCancel else onCopy,
        primaryHint = if (task.running) {
            "The partial copy is deleted. The disc you picked is untouched and the copy can be restarted."
        } else {
            "Android's read grant is not enough for the port: it needs a real file it can seek in."
        },
        focusRequester = focusRequester,
        modifier = modifier,
        content = {
            if (task.running) {
                ProgressBlock(
                    title = task.title.ifBlank { "Copying the disc" },
                    detail = task.detail,
                    fraction = task.fraction,
                    doneBytes = task.done.takeIf { it > 0 },
                    totalBytes = task.total.takeIf { it > 0 }
                )
            }
        }
    )
}

/** The texture pack and HD models, stated as readiness rather than as a separate chore. */
@Composable
fun ReadinessCard(rows: List<ReadinessRow>, modifier: Modifier = Modifier) {
    Panel(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Setup readiness")
            val blocked = rows.count { it.state == ReadinessState.BLOCKED }
            if (blocked == 0) StatusChip("Ready", ChipTone.GOOD) else StatusChip("$blocked to do", ChipTone.WARN)
        }
        rows.forEach { row ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 34.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (icon, tint) = when (row.state) {
                    ReadinessState.OK -> Icons.Filled.CheckCircle to MaterialTheme.colorScheme.secondary
                    ReadinessState.OPTIONAL -> Icons.Filled.Warning to MaterialTheme.colorScheme.tertiary
                    ReadinessState.BLOCKED -> Icons.Filled.Error to MaterialTheme.colorScheme.error
                }
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Text(
                    row.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    row.value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = if (row.state == ReadinessState.BLOCKED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!row.required) {
                    Text(
                        "optional",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalRule()
        SmallText(
            "HD models come from the port's own default and are not switchable here yet; the texture " +
                "pack is optional — the game runs without it, with its original textures."
        )
    }
}

/** While the launcher waits for the game surface. */
@Composable
fun LaunchingCard(
    discTitle: String?,
    onCheckAgain: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onBackupSaves: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                Text(
                    "Starting the native port",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                "${discTitle ?: "The game"} is being handed to the port. The game window opens on top of " +
                    "the launcher; if it does not, the activity log has the reason.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PrimaryButton(
                label = "Check again",
                onClick = onCheckAgain,
                focusRequester = focusRequester
            )
            if (onBackupSaves != null) {
                TextButton(onClick = onBackupSaves, modifier = Modifier.heightIn(min = Dimens.touchTarget)) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Back up saves")
                }
            }
        }
    }
}

/** The game is running: the launcher is a control panel, and the one useful action is a backup. */
@Composable
fun InGameCard(
    discTitle: String?,
    onBackupSaves: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
    ) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text(
                    "The native port is running ${discTitle ?: "your game"}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(
                "Switch back from the recent-apps screen. Back up your saves here whenever you want a " +
                    "dated copy — the game keeps writing to the memory card while it runs.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            PrimaryButton(
                label = "Back up saves",
                onClick = onBackupSaves,
                focusRequester = focusRequester,
                icon = Icons.Filled.Save,
                container = MaterialTheme.colorScheme.secondary,
                onContainer = MaterialTheme.colorScheme.onSecondary
            )
        }
    }
}
