/*
 * About: the numbers a support conversation needs, in one place.
 *
 * This is the Android answer to the desktop launcher's "Versions for support" row: launcher
 * version, the native core's build id, the exact path that core was loaded from, the disc's
 * identity and the device ABI. Everything is read from [AboutInfo]; nothing is computed here, so
 * the values shown are the values the test asserts.
 */

package dev.stonedmodder.colosseum.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.diagnostics.AboutInfo
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.KeyValueRow
import dev.stonedmodder.colosseum.ui.main.components.MessageCard
import dev.stonedmodder.colosseum.ui.main.components.PathBlock
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SettingsGroup
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import dev.stonedmodder.colosseum.ui.main.components.gameIdLine
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info

/**
 * The About screen.
 *
 * [onCopy] receives any value the player taps "Copy" beside (the build id, the core path, the
 * whole version block); the screen never touches the clipboard itself.
 */
@Composable
fun AboutScreen(
    info: AboutInfo,
    onBack: () -> Unit,
    onOpenCrashReports: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Support",
            title = "About",
            description = "The exact versions and paths to quote when something goes wrong.",
            trailing = { TextButton(onClick = onBack) { Text("Back") } }
        )

        SettingsGroup("Versions") {
            KeyValueRow(
                "Launcher version",
                info.launcherVersion.ifBlank { "unknown" },
                monospace = true
            )
            HorizontalRule()
            KeyValueRow(
                "Native core build",
                info.coreBuildId ?: "not identified",
                monospace = true
            )
            if (info.coreDerived) {
                SmallText(
                    "This build ships the core inside the APK with no metadata beside it, so the id " +
                        "is derived from that library's size and timestamp — the same id the launcher " +
                        "records when it seeds the core's metadata."
                )
            }
            HorizontalRule()
            KeyValueRow(
                "Core source",
                when {
                    info.coreInstalled -> "Installed through Settings"
                    info.coreDerived -> "Shipped in this APK"
                    else -> "Not found"
                }
            )
        }

        SettingsGroup("Native core path") {
            PathBlock(
                path = info.corePath,
                label = "Loaded from",
                copy = onCopy
            )
            SmallText(
                "This is the library the launcher starts. The app looks in the APK's native library " +
                    "folder first, then in its own native-core folder."
            )
        }

        SettingsGroup("Game") {
            KeyValueRow("Disc", info.discTitle?.takeIf { it.isNotBlank() } ?: "No disc chosen")
            HorizontalRule()
            KeyValueRow("Game ID", gameIdLine(info.gameId, info.discRevision) ?: "—", monospace = true)
            HorizontalRule()
            KeyValueRow("Format", info.discFormat ?: "—")
            HorizontalRule()
            KeyValueRow("Size", if (info.discSizeBytes > 0) formatBytes(info.discSizeBytes) else "—")
            HorizontalRule()
            KeyValueRow(
                "Copy in app storage",
                if (info.discStaged) "Ready to play" else "Not copied yet"
            )
        }

        SettingsGroup("Device") {
            KeyValueRow("ABI", info.deviceAbi, monospace = true)
        }

        MessageCard(
            icon = Icons.Filled.Info,
            title = "Bring your own disc",
            body = "This app contains no game data. It plays the copy of Pokémon Colosseum you " +
                "provide, and it is not affiliated with Nintendo, Creatures, GAME FREAK or The " +
                "Pokémon Company."
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpenCrashReports) { Text("Crash reports") }
            TextButton(onClick = onOpenChangelog) { Text("What's new") }
            TextButton(onClick = onOpenSettings) { Text("Launcher settings") }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onCopy(versionBlock(info)) }) { Text("Copy version details") }
        }

        Text(
            "Built on Colosseum Launcher by chasem-dev. The desktop launcher's MIT-licensed work — " +
                "its disc checks, texture pack and save handling — is the basis for this port.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The multi-line block "Copy version details" puts on the clipboard. */
internal fun versionBlock(info: AboutInfo): String = buildString {
    appendLine("Launcher: ${info.launcherVersion.ifBlank { "unknown" }}")
    appendLine("Core build: ${info.coreBuildId ?: "not identified"}")
    appendLine("Core path: ${info.corePath ?: "not found"}")
    appendLine("Game: ${gameIdLine(info.gameId, info.discRevision) ?: "no disc"}")
    appendLine("Format: ${info.discFormat ?: "—"}")
    appendLine("ABI: ${info.deviceAbi}")
}
