/*
 * Diagnostics: one screen that can answer "why did nothing happen".
 *
 * The report is built here, from the snapshot the shell already has plus the device readings, so a
 * player never has to find a log file: the summary says how much log there is and whether a native
 * crash was recorded, the two buttons hand the whole thing to another app or to the clipboard, and
 * the preview shows exactly the text that will be sent — not a paraphrase of it.
 *
 * Deliberate dependencies: only the theme (OrreColors / MaterialTheme) and the pure report builder.
 * This screen does not touch the glass chrome, so it can be wired into any host without dragging a
 * second design system along, and it takes every piece of data as a parameter so the orchestrator
 * decides where it reads them from.
 */

package dev.stonedmodder.colosseum.ui.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.diagnostics.CrashReport
import dev.stonedmodder.colosseum.core.diagnostics.DiagnosticsDevice
import dev.stonedmodder.colosseum.core.diagnostics.DiagnosticsFacts
import dev.stonedmodder.colosseum.core.diagnostics.DiagnosticsReport
import dev.stonedmodder.colosseum.core.github.GitHubSubmitResult
import dev.stonedmodder.colosseum.core.github.SendOutcome
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens
import dev.stonedmodder.colosseum.ui.theme.OrreColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How long the "Copied" acknowledgement stays next to the button. */
private const val COPIED_MILLIS = 2_000L

/**
 * The diagnostics destination.
 *
 * @param state the launcher snapshot — disc, staged copy, core, settings.
 * @param log the event log's ring buffer, oldest first.
 * @param crash the newest native crash, or null when there is none (a normal state).
 * @param lastLaunch the last launch result this session produced, or null when Play was never pressed.
 * @param onShare receives the finished report text; the host builds the `ACTION_SEND` intent
 *   (`DiagnosticsExporter.export(...).intent` does that).
 * @param onCopy receives the same text for the clipboard.
 * @param onSendToGitHub receives the report and returns what happened (API post or browser URL).
 *   Null hides the GitHub button entirely — only used by previews.
 * @param onOpenUrl opens a URL in the browser (the pre-filled issue link).
 * @param facts device readings for a preview or a test; null means read them from the device.
 * @param generatedAt the report's timestamp, a parameter so a preview is stable.
 */
@Composable
fun DiagnosticsScreen(
    state: LauncherState,
    log: List<LogLine>,
    crash: CrashReport?,
    lastLaunch: LaunchResult?,
    onBack: () -> Unit,
    onShare: (String) -> Unit,
    onCopy: (String) -> Unit,
    onSendToGitHub: (suspend (String) -> SendOutcome)? = null,
    onOpenUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    facts: DiagnosticsFacts? = null,
    generatedAt: Long = System.currentTimeMillis()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceFacts = facts ?: remember(context) { DiagnosticsDevice.facts(context) }
    val report = remember(deviceFacts, state, log, crash, lastLaunch, generatedAt) {
        DiagnosticsReport.build(
            facts = deviceFacts,
            state = state,
            lastLaunch = lastLaunch,
            crash = crash,
            log = log,
            generatedAt = generatedAt
        )
    }

    var copied by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(COPIED_MILLIS)
        copied = false
    }

    Column(
        modifier
            .fillMaxSize()
            .background(OrreColors.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.gutter, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
    ) {
        Header(state = state, onBack = onBack)

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
        ) {
            Stat("Log lines", log.size.toString(), Modifier.weight(1f))
            Stat(
                "Native crash",
                if (crash == null) "None" else crash.signal.signalName,
                Modifier.weight(1f),
                warn = crash != null
            )
            Stat(
                "Device",
                deviceFacts.model?.takeIf { it.isNotBlank() } ?: "Unknown",
                Modifier.weight(1f)
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { onShare(report) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = OrreColors.Accent,
                    contentColor = OrreColors.NameSelected
                ),
                modifier = Modifier.heightIn(min = Dimens.touchTarget)
            ) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Text("  Share diagnostics")
            }
            OutlinedButton(
                onClick = {
                    onCopy(report)
                    copied = true
                },
                modifier = Modifier.heightIn(min = Dimens.touchTarget)
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Text("  Copy to clipboard")
            }
            if (copied) {
                Text(
                    "Copied",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrreColors.Good
                )
            }
        }

        if (onSendToGitHub != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    enabled = !sending,
                    onClick = {
                        sending = true
                        status = null
                        scope.launch {
                            val outcome = try {
                                withContext(Dispatchers.IO) { onSendToGitHub(report) }
                            } catch (t: Throwable) {
                                sending = false
                                status = t.message ?: t.javaClass.simpleName
                                return@launch
                            }
                            sending = false
                            status = outcome.result.message
                            // Public builds always land here with NoToken and open the browser.
                            // Failed API posts also fall through so the report still leaves the device.
                            if (outcome.shouldOpenBrowser || outcome.result is GitHubSubmitResult.Created) {
                                val url = when (val r = outcome.result) {
                                    is GitHubSubmitResult.Created -> r.url.ifBlank { outcome.openUrl }
                                    else -> outcome.openUrl
                                }
                                if (url.isNotBlank()) onOpenUrl(url)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OrreColors.Band,
                        contentColor = OrreColors.Name
                    ),
                    modifier = Modifier.heightIn(min = Dimens.touchTarget)
                ) {
                    Icon(Icons.Filled.Upload, contentDescription = null)
                    Text(if (sending) "  Sending…" else "  Send to GitHub")
                }
            }
            status?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (msg.startsWith("Report sent")) OrreColors.Good else OrreColors.Sub
                )
            }
            Text(
                "Send to GitHub opens a pre-filled issue in your browser. No account token is " +
                    "stored in the app. Share and Copy still work offline.",
                style = MaterialTheme.typography.bodySmall,
                color = OrreColors.Sub
            )
        }

        Text(
            "The preview below is exactly what is shared, copied, or sent. Absolute file paths are " +
                "reduced to file names before it is assembled.",
            style = MaterialTheme.typography.bodySmall,
            color = OrreColors.Sub
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = OrreColors.Band
        ) {
            Text(
                text = report,
                modifier = Modifier
                    .heightIn(min = 160.dp, max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                ),
                color = OrreColors.Name
            )
        }
    }
}

@Composable
private fun Header(state: LauncherState, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "DIAGNOSTICS",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp),
                color = OrreColors.Accent
            )
            Text(
                "Diagnostics report",
                style = MaterialTheme.typography.headlineSmall,
                color = OrreColors.NameSelected
            )
            Text(
                "Versions, disc identity, settings, the last launch and the log — one text to send.",
                style = MaterialTheme.typography.bodyMedium,
                color = OrreColors.Sub
            )
        }
        if (state.appVersion.isNotBlank()) {
            Text(
                state.appVersion,
                style = MaterialTheme.typography.labelMedium,
                color = OrreColors.Hint
            )
        }
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier, warn: Boolean = false) {
    Surface(modifier = modifier, shape = RoundedCornerShape(10.dp), color = OrreColors.Tile) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = OrreColors.Sub
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (warn) OrreColors.Warn else OrreColors.NameSelected
            )
        }
    }
}

// -- previews ---------------------------------------------------------------------------------

private fun previewFacts() = DiagnosticsFacts(
    appVersion = "0.0.3-debug",
    versionCode = 3,
    buildType = "debug",
    manufacturer = "AYN",
    model = "Thor",
    androidRelease = "13",
    sdkInt = 33,
    supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
    displayWidthPx = 1920,
    displayHeightPx = 1080,
    displayDensityDpi = 420,
    displayRefreshHz = 60f
)

private fun previewLog() = listOf(
    LogLine(1_764_787_200_000, dev.stonedmodder.colosseum.core.LogLevel.INFO, "Disc staged: 1.4 GB"),
    LogLine(1_764_787_201_000, dev.stonedmodder.colosseum.core.LogLevel.INFO, "Launch: requesting native-core build v0.1.0+gc6e01 for disc GC6E01, arm64-v8a"),
    LogLine(1_764_787_209_000, dev.stonedmodder.colosseum.core.LogLevel.ERROR, "Launch: no game window appeared within 8 s.")
)

@Preview(name = "Diagnostics", widthDp = 900, heightDp = 900, showBackground = true)
@Composable
private fun DiagnosticsPreview() {
    ColosseumTheme {
        DiagnosticsScreen(
            state = LauncherState(appVersion = "0.0.3-debug"),
            log = previewLog(),
            crash = null,
            lastLaunch = LaunchResult(ok = false, route = "launch-failed", message = "no window"),
            onBack = {},
            onShare = {},
            onCopy = {},
            facts = previewFacts(),
            generatedAt = 1_764_787_210_000
        )
    }
}