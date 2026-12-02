package dev.stonedmodder.colosseum.ui.manage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.KeyValueRow
import dev.stonedmodder.colosseum.ui.main.components.MessageCard
import dev.stonedmodder.colosseum.ui.main.components.ProgressBlock
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.formatBytes

/**
 * The HD texture install, drawn from the task the installer is already writing.
 *
 * Nothing here starts work or guesses at it: the four steps are the installer's own phases, the
 * byte counts are its `done`/`total`, and a failure names the step it died on plus the installer's
 * sentence verbatim. The last running phase is remembered while the screen is open, because
 * `EventLog.failTask` keeps the error and drops the phase.
 */
@Composable
fun TextureInstallProgress(
    textures: TextureState,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    copyText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val task = textures.task
    var lastRunningPhase by remember { mutableStateOf<TaskPhase?>(null) }
    LaunchedEffect(task.phase) {
        if (task.running) lastRunningPhase = task.phase
    }
    val progress = remember(task, textures.verified, lastRunningPhase) {
        TextureProgress.of(task = task, textures = textures, lastRunningPhase = lastRunningPhase)
    }
    if (!progress.visible) return

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionLabel("Texture install")
            when {
                task.phase == TaskPhase.FAILED -> StatusChip("Failed", ChipTone.BAD)
                task.phase == TaskPhase.CANCELLED -> StatusChip("Paused", ChipTone.WARN)
                progress.finished -> StatusChip("Finished", ChipTone.GOOD)
                else -> StatusChip(progress.step.shortLabel, ChipTone.NEUTRAL)
            }
            when (progress.hashState) {
                HashState.CHECKING -> StatusChip("SHA-256", ChipTone.WARN)
                HashState.MATCHED -> StatusChip("SHA-256 verified", ChipTone.GOOD)
                HashState.MISMATCHED -> StatusChip("SHA-256 mismatch", ChipTone.BAD)
                HashState.UNKNOWN -> StatusChip("SHA-256 unchecked", ChipTone.NEUTRAL)
                HashState.NOT_CHECKED -> Unit
            }
        }

        StepStrip(progress)

        when {
            task.phase == TaskPhase.FAILED -> {
                MessageCard(
                    icon = Icons.Filled.Error,
                    title = progress.failedStep?.let { "Failed while ${it.label.lowercase()}" }
                        ?: "The install failed",
                    body = listOfNotNull(progress.error, progress.resumeLine).joinToString("\n\n"),
                    tone = ChipTone.BAD,
                    actions = {
                        TextButton(
                            onClick = onInstall,
                            modifier = Modifier.heightIn(min = ManageTarget)
                        ) { Text("Try again") }
                        TextButton(
                            onClick = { copyText(progress.error ?: "The HD texture install failed.") },
                            modifier = Modifier.heightIn(min = ManageTarget)
                        ) { Text("Copy error") }
                    }
                )
            }

            task.phase == TaskPhase.CANCELLED -> {
                MessageCard(
                    icon = Icons.Filled.Warning,
                    title = "Paused at ${progress.step.label.lowercase()}",
                    body = progress.resumeLine ?: "The install stopped. Nothing was deleted.",
                    tone = ChipTone.WARN,
                    actions = {
                        TextButton(
                            onClick = onInstall,
                            modifier = Modifier.heightIn(min = ManageTarget)
                        ) { Text(if (progress.resumable) "Continue" else "Start again") }
                    }
                )
            }

            progress.finished -> {
                MessageCard(
                    icon = Icons.Filled.Check,
                    title = "HD textures installed",
                    body = listOfNotNull(
                        progress.detail.ifBlank { null },
                        progress.hashLine,
                        textures.path?.let { "The native port reads them from $it." }
                    ).joinToString("\n\n"),
                    tone = ChipTone.GOOD
                )
            }

            else -> {
                ProgressBlock(
                    title = progress.title.ifBlank { "HD texture pack" },
                    detail = progress.bytesLine ?: progress.countsLine ?: progress.detail,
                    fraction = progress.fraction,
                    doneBytes = progress.done.takeIf { progress.bytesLine != null && it > 0 },
                    totalBytes = progress.total.takeIf { progress.bytesLine != null && it > 0 },
                    trailing = {
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.heightIn(min = ManageTarget)
                        ) { Text("Cancel") }
                    }
                )
                progress.countsLine?.takeIf { progress.step == TextureStep.UNPACK }?.let { SmallText(it) }
            }
        }

        HorizontalRule()
        SmallText(progress.hashLine)
        progress.resumeLine?.takeIf { task.running }?.let { SmallText(it) }
        KeyValueRow(
            "Pack",
            "${TextureProgress.spec.version} · ${formatBytes(TextureProgress.spec.size)} download · " +
                "${formatBytes(TextureProgress.spec.unpacked)} unpacked",
            monospace = true
        )
    }
}

/**
 * The four steps as a single row of dots and labels.
 *
 * It is a picture of where the installer is, not a control: a step cannot be skipped by tapping it,
 * because the installer does not offer that.
 */
@Composable
private fun StepStrip(progress: TextureProgress) {
    val order = listOf(TextureStep.DOWNLOAD, TextureStep.VERIFY, TextureStep.UNPACK, TextureStep.INSTALLED)
    val current = order.indexOf(progress.step).coerceAtLeast(0)
    val failed = progress.failedStep != null
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        order.forEachIndexed { index, step ->
            val done = index < current || (index == current && progress.finished)
            val active = index == current && !progress.finished
            val tone = when {
                failed && active -> ChipTone.BAD
                done -> ChipTone.GOOD
                active -> ChipTone.WARN
                else -> ChipTone.NEUTRAL
            }
            val colour = when (tone) {
                ChipTone.BAD -> MaterialTheme.colorScheme.error
                ChipTone.GOOD -> MaterialTheme.colorScheme.secondary
                ChipTone.WARN -> MaterialTheme.colorScheme.tertiary
                ChipTone.NEUTRAL -> MaterialTheme.colorScheme.outline
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(color = colour, shape = CircleShape, modifier = Modifier.size(8.dp)) {}
                Text(
                    step.shortLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Default),
                    color = if (active || done) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}