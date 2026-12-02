/*
 * The entry point that ties the four surfaces together.
 *
 * A launcher needs one place to send "Settings", "About", "What's new" and "Crash reports". This
 * host owns the small amount of state those screens share — which destination is showing, the
 * newest crash (read once, refreshable), and the parsed changelog — and passes the rest straight
 * through from [LauncherState] and [UIActions]. It does not touch the repository itself.
 */

package dev.stonedmodder.colosseum.ui.about

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.diagnostics.AboutInfo
import dev.stonedmodder.colosseum.core.diagnostics.AssetChangelog
import dev.stonedmodder.colosseum.core.diagnostics.CrashReport
import dev.stonedmodder.colosseum.core.diagnostics.CrashReports
import dev.stonedmodder.colosseum.core.diagnostics.DeviceFacts
import dev.stonedmodder.colosseum.core.diagnostics.LogcatCrashSource
import dev.stonedmodder.colosseum.ui.main.UIActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The surfaces this host can show. */
enum class AboutDestination { SETTINGS, ABOUT, CRASH_REPORTS, CHANGELOG }

/**
 * Hosts the launcher-settings / about / crash-report / changelog surfaces.
 *
 * [onClose] is called when the player backs out of the root (Launcher settings); the parent decides
 * whether that means "go to Play" or "finish the activity".
 */
@Composable
fun AboutHost(
    state: LauncherState,
    actions: UIActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    startAt: AboutDestination = AboutDestination.SETTINGS
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var destination by remember { mutableStateOf(startAt) }

    val info = remember(state, context) {
        AboutInfo.of(state, DeviceFacts.abi(), DeviceFacts.shippedCore(context))
    }
    val changelog = remember(context) { AssetChangelog(context.assets).load() }

    var report by remember { mutableStateOf<CrashReport?>(null) }
    var scanned by remember { mutableStateOf(false) }

    val rescan: () -> Unit = {
        scope.launch {
            report = withContext(Dispatchers.IO) { CrashReports.latest(LogcatCrashSource()) }
            scanned = true
        }
    }
    LaunchedEffect(Unit) {
        if (!scanned) rescan()
    }

    val openChangelog: () -> Unit = {
        actions.updateSettings { it.copy(changelogSeen = state.appVersion) }
        destination = AboutDestination.CHANGELOG
    }

    when (destination) {
        AboutDestination.SETTINGS -> LauncherSettingsScreen(
            settings = state.settings,
            onChange = actions.updateSettings,
            onBack = onClose,
            onOpenAbout = { destination = AboutDestination.ABOUT },
            onOpenCrashReports = { destination = AboutDestination.CRASH_REPORTS },
            onOpenChangelog = { openChangelog() },
            modifier = modifier
        )

        AboutDestination.ABOUT -> AboutScreen(
            info = info,
            onBack = { destination = AboutDestination.SETTINGS },
            onOpenCrashReports = { destination = AboutDestination.CRASH_REPORTS },
            onOpenChangelog = { openChangelog() },
            onOpenSettings = { destination = AboutDestination.SETTINGS },
            onCopy = actions.copyText,
            modifier = modifier
        )

        AboutDestination.CRASH_REPORTS -> CrashReportsScreen(
            report = report,
            launcherVersion = state.appVersion,
            onBack = { destination = AboutDestination.ABOUT },
            onRefresh = rescan,
            onShare = { text -> shareText(context, text) },
            onCopy = actions.copyText,
            modifier = modifier
        )

        AboutDestination.CHANGELOG -> ChangelogScreen(
            changelog = changelog,
            currentVersion = state.appVersion,
            onBack = { destination = AboutDestination.SETTINGS },
            modifier = modifier
        )
    }
}

/** Hands [text] to the system share sheet; the app owns no transport of its own. */
private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Colosseum launcher crash report")
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Share crash report"))
}
