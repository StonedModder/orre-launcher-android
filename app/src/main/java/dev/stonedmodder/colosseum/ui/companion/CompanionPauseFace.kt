package dev.stonedmodder.colosseum.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExitToApp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.companion.components.CompanionAction
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.CompanionSectionLabel

/**
 * The menu face: what the panel shows when the app's menu is open during play.
 *
 * It replaces the live content in the *same window* rather than opening a second one — one window per
 * display, and the window that is already there is the one that is definitely still attached after a
 * hot-plug. The top screen is untouched: the game keeps drawing its own picture, which is the point of
 * putting the menu here at all.
 *
 * Order is deliberate. "Resume" is first because the common reason to open this menu is an accidental
 * tap; the two useful-in-play actions come next; "End session" is last, outlined rather than filled,
 * and separated by a label, because it is the one irreversible press on the screen and a thumb-stick
 * user must not fall onto it.
 */
@Composable
fun CompanionPauseFace(
    onAction: (CompanionPauseAction) -> Unit,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
    /** Session facts worth showing while the game is held up, already formatted, or null. */
    summary: String? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)
    ) {
        Text(
            text = "Menu",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = summary ?: "The game keeps running on the top screen. This panel is the launcher's " +
                "menu while it is open.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        CompanionAction(
            text = "Resume",
            onClick = { onAction(CompanionPauseAction.RESUME) },
            primary = true,
            leadingIcon = Icons.Rounded.PlayArrow,
            dense = dense
        )
        CompanionAction(
            text = "Back up saves",
            onClick = { onAction(CompanionPauseAction.SAVES) },
            primary = false,
            leadingIcon = Icons.Rounded.Save,
            dense = dense
        )
        CompanionAction(
            text = "Settings",
            onClick = { onAction(CompanionPauseAction.SETTINGS) },
            primary = false,
            leadingIcon = Icons.Rounded.Settings,
            dense = dense
        )
        CompanionSectionLabel("Session")
        CompanionCard(dense = dense) {
            Text(
                text = "Resume puts the party back on this screen; the game is never interrupted " +
                    "for this menu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            CompanionAction(
                text = "End session",
                onClick = { onAction(CompanionPauseAction.END_SESSION) },
                primary = false,
                leadingIcon = Icons.Rounded.ExitToApp,
                dense = dense
            )
        }
    }
}
