package dev.stonedmodder.colosseum.ui.main.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * The activity console, docked under the page. Follows the newest line unless the user scrolls up;
 * copy and clear are real actions, not decoration.
 */
@Composable
fun LogConsole(
    lines: List<LogLine>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    listHeight: androidx.compose.ui.unit.Dp = 176.dp
) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty() && listState.layoutInfo.totalItemsCount > 0) {
            runCatching { listState.animateScrollToItem(lines.lastIndex) }
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.fillMaxWidth()) {
            // A hairline instead of a floating card: this is a dock attached to the bottom bar.
            Surface(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.fillMaxWidth().height(1.dp)) {}
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("Activity log", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                StatusChip("${lines.size} lines")
                androidx.compose.foundation.layout.Box(Modifier.weight(1f))
                // Nothing to copy or clear yet: a disabled action is honest, an enabled no-op is not.
                TextButton(onClick = onCopy, enabled = lines.isNotEmpty()) { Text("Copy") }
                TextButton(onClick = onClear, enabled = lines.isNotEmpty()) { Text("Clear") }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Hide the activity log", modifier = Modifier.size(20.dp))
                }
            }
            HorizontalRule()
            if (lines.isEmpty()) {
                // One compact row while idle: the dock used to hold a 96 dp empty card, which cost
                // a tablet real estate for nothing. It grows the moment there is output.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Dimens.cardPadding, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Ready when you are.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Disc checks, downloads and launch output appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().height(listHeight)
                ) {
                    items(lines) { line ->
                        LogRow(line)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRow(line: LogLine) {
    val color = when (line.level) {
        LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
        LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            formatClock(line.at),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(color = color, shape = CircleShape, modifier = Modifier.padding(top = 6.dp).size(6.dp)) {}
        Text(
            line.text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = color,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * The task ribbon under the title bar: what is running, how far it has got, and the two things a
 * player wants from it — stop it, or read the log. Also surfaces a failure until it is retried.
 */
@Composable
fun TaskBanner(
    task: TaskState,
    onCancel: (() -> Unit)?,
    onViewLog: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val failed = task.phase == TaskPhase.FAILED
    if (!task.running && !failed) return
    val container = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val content = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = container,
        tonalElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.gutter, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (failed) {
                    Icon(Icons.Filled.Error, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = content
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        when {
                            failed -> task.title.ifBlank { "Task failed" }
                            task.title.isNotBlank() -> task.title
                            else -> "Working"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = content,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        when {
                            failed -> task.error ?: task.detail.ifBlank { "The log has the last step it reached." }
                            task.detail.isNotBlank() -> task.detail
                            else -> "Please keep the app open."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.85f),
                        maxLines = 2
                    )
                }
                if (!failed && task.fraction != null) {
                    Text(
                        formatPercent(task.fraction!!),
                        style = MaterialTheme.typography.titleSmall,
                        color = content,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (!failed && onCancel != null) {
                    TextButton(onClick = onCancel) { Text("Stop", color = content) }
                }
                if (onViewLog != null) {
                    TextButton(onClick = onViewLog) { Text("Log", color = content) }
                }
            }
            if (!failed && task.fraction != null) {
                LinearProgressIndicator(
                    progress = { task.fraction!! },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = content,
                    trackColor = content.copy(alpha = 0.25f)
                )
            }
        }
    }
}
