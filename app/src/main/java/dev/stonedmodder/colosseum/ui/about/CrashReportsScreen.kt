/*
 * Crash reports: the last native crash, parsed and shareable.
 *
 * The screen is given the already-selected [CrashReport]; it does not read logcat itself. A null
 * report is a normal state ("no crash in the log") and gets an explanation rather than an error.
 * "Share" and "Copy" hand text back to the caller so the platform intents stay in the app layer.
 */

package dev.stonedmodder.colosseum.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.diagnostics.CrashReport
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.EmptyState
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.KeyValueRow
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SettingsGroup
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.formatTimestamp

/**
 * The crash-report screen.
 *
 * [report] is the newest crash in the log, or null when there is none. [onShare] and [onCopy]
 * receive the full report text; [onRefresh] re-reads the log.
 */
@Composable
fun CrashReportsScreen(
    report: CrashReport?,
    launcherVersion: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onShare: (String) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Diagnostics",
            title = "Crash reports",
            description = "The newest crash the native core logged, with the log around it.",
            trailing = {
                TextButton(onClick = onBack) { Text("Back") }
                TextButton(onClick = onRefresh) { Text("Refresh") }
            }
        )

        val crash = report
        if (crash == null) {
            EmptyState(
                icon = Icons.Filled.BugReport,
                title = "No crash in the log",
                body = "The core has not logged a crash since Android last cleared its buffers. " +
                    "If the game just closed on its own, open it again, let it fail, and come back " +
                    "here — the crash buffer keeps the most recent crash until it is full."
            )
            return@ScreenBody
        }

        val share = crash.shareText(launcherVersion)

        SettingsGroup("Last crash") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(crash.signal.signalName, ChipTone.BAD)
                Text(
                    crash.signal.summary,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HorizontalRule()
            KeyValueRow("Signal", "${crash.signal.signalName} (${crash.signal.signal})", monospace = true)
            HorizontalRule()
            KeyValueRow("Fault address", crash.signal.address, monospace = true)
            HorizontalRule()
            KeyValueRow("Program counter", crash.signal.pc, monospace = true)
            HorizontalRule()
            KeyValueRow("Symbol", crash.signal.symbol, monospace = true)
            HorizontalRule()
            KeyValueRow("Offset", crash.signal.offset, monospace = true)
            if (crash.capturedAt > 0) {
                HorizontalRule()
                KeyValueRow("Captured", formatTimestamp(crash.capturedAt))
            }
        }

        SettingsGroup("Log around the crash") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = crash.context.joinToString("\n"),
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SmallText("Lines are exactly what logcat held; nothing here is reconstructed.")
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onShare(share) }) { Text("Share report") }
            TextButton(onClick = { onCopy(share) }) { Text("Copy") }
            TextButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Text("Re-read log")
            }
        }
    }
}
