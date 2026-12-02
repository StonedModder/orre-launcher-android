package dev.stonedmodder.colosseum.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.ui.companion.components.CompanionEmptyNotice
import dev.stonedmodder.colosseum.ui.companion.components.logLevelColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The log face: the last 60 lines of the shared [dev.stonedmodder.colosseum.core.EventLog].
 *
 * 60 rather than "everything" because the panel is a glance, not a console: the newest lines are
 * what explain a failed launch, and rendering a thousand rows on a 3.92" display costs frames for
 * text nobody scrolled to. It sticks to the bottom so the panel behaves like `tail -f` while the
 * player watches a download.
 */
@Composable
fun CompanionLogFace(
    lines: List<LogLine>,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val shown = remember(lines) { lines.takeLast(MAX_LINES) }
    val listState = rememberLazyListState()

    LaunchedEffect(shown.size, shown.lastOrNull()?.at) {
        if (shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 9.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Recent activity",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (lines.size > MAX_LINES) "last $MAX_LINES of ${lines.size}" else "${lines.size} lines",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (shown.isEmpty()) {
            CompanionEmptyNotice("Nothing logged yet.")
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Positional keys on purpose: two identical log lines are legal (a retry loop can
                // emit the same text in the same millisecond) and duplicate LazyColumn keys would
                // throw, taking the panel down mid-session.
                items(shown) { line -> CompanionLogRow(line) }
            }
        }
    }
}

@Composable
private fun CompanionLogRow(line: LogLine) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(
            text = timeOf(line.at),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.width(8.dp))
        if (line.level != LogLevel.INFO && line.level != LogLevel.DEBUG) {
            Text(
                text = line.level.name.take(4),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = logLevelColor(line.level),
                maxLines = 1
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = line.text,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = logLevelColor(line.level),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.UK)

private fun timeOf(epochMillis: Long): String =
    if (epochMillis <= 0) "--:--:--"
    else runCatching {
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalTime().format(ClockFormat)
    }.getOrDefault("--:--:--")

private const val MAX_LINES = 60
