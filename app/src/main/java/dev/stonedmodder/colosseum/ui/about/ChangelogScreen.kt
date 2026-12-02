/*
 * What's new: the port's own release notes, offline.
 *
 * The desktop launcher shows a release list from the changelog it publishes. This is the Android
 * equivalent over the changelog bundled in the APK: the same releases, parsed by the existing
 * `ChangelogParser`, rendered without a network call. The current version's release is marked so
 * the player can see where they are.
 */

package dev.stonedmodder.colosseum.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.data.Changelog
import dev.stonedmodder.colosseum.core.data.ChangelogRelease
import dev.stonedmodder.colosseum.core.data.ChangelogParser
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.EmptyState
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SettingsGroup
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StatusChip

/**
 * The "What's new" screen.
 *
 * [changelog] is the parsed bundled file; [currentVersion] is the running launcher version, used
 * only to mark the release the player is on. An empty changelog is a normal state.
 */
@Composable
fun ChangelogScreen(
    changelog: Changelog,
    currentVersion: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current = ChangelogParser.baseVersion(currentVersion)

    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Release notes",
            title = "What's new",
            description = "Notes that shipped with this build. No network needed.",
            trailing = { TextButton(onClick = onBack) { Text("Back") } }
        )

        val beta = changelog.beta
        if (beta != null) {
            SettingsGroup("In progress (beta)") {
                NotesBlock(beta.launcher, beta.game)
            }
        }

        if (changelog.releases.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.NewReleases,
                title = "No release notes",
                body = "This build did not include a readable changelog. The releases are published " +
                    "with the launcher; a fresh install of a released APK carries them."
            )
            return@ScreenBody
        }

        changelog.releases.forEach { release ->
            ReleaseCard(release, isCurrent = release.version == current)
        }

        SmallText(
            "Version ${currentVersion.ifBlank { "unknown" }} · notes are read from the changelog " +
                "bundled in the APK."
        )
    }
}

@Composable
private fun ReleaseCard(release: ChangelogRelease, isCurrent: Boolean) {
    SettingsGroup("Version ${release.version}") {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                release.title.ifBlank { "Release ${release.version}" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (isCurrent) StatusChip("You are here", ChipTone.GOOD)
            if (release.hotfixFor != null) StatusChip("Hotfix", ChipTone.WARN)
        }
        val date = release.date
        if (date != null) SmallText(date)
        if (release.hotfixFor != null) {
            SmallText("Fixes ${release.hotfixFor}.")
        }
        NotesBlock(release.launcher, release.game)
    }
}

/** The launcher's notes and, when present, the game-version notes under their own heading. */
@Composable
private fun NotesBlock(launcher: List<String>, game: List<String>) {
    if (launcher.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            launcher.forEach { note ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    if (game.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "In the game",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                game.forEach { note ->
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (launcher.isEmpty() && game.isEmpty()) {
        SmallText("No notes for this release.")
    }
}
