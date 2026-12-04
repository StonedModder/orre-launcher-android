package dev.stonedmodder.colosseum.ui.main.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState

/**
 * Failure card for a background task (texture install, save restore).
 *
 * Kept after the old Play cards were removed: Settings still surfaces task failures this way.
 */
@Composable
fun TaskFailureCard(task: TaskState, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    if (task.phase != TaskPhase.FAILED) return
    MessageCard(
        icon = Icons.Filled.Error,
        title = task.title.ifBlank { "That did not finish" },
        body = task.error
            ?: task.detail.ifBlank {
                "The task stopped before it finished. The log has the last step it reached."
            },
        tone = ChipTone.BAD,
        modifier = modifier,
        actions = if (onRetry != null) {
            { TextButton(onClick = onRetry) { Text("Try again") } }
        } else {
            null
        }
    )
}
