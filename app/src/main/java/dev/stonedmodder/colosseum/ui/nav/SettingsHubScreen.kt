package dev.stonedmodder.colosseum.ui.nav

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.main.components.Panel
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel

/**
 * The Settings landing page: an index of the five sub-pages, then the informational routes.
 *
 * It is a list of destinations rather than a stack of sections on purpose. On a pad, a page that is
 * one long scroll of controls is a trap: the d-pad has to walk every toggle to reach the one at the
 * bottom, and B leaves the whole of Settings instead of leaving one page. Five short pages, each
 * reachable in one press and left in one press, is the shape a controller wants.
 *
 * The "This build" group is the same shape and reads top to bottom as "what is this" → "what
 * changed" → "what broke" → "tell us": About, What's new, Crash reports, Diagnostics. Diagnostics is
 * the one that leaves the device (it sends a report with no account or sign-in), so it sits last,
 * where a d-pad reaches it deliberately rather than on the way to something else.
 *
 * Every row is a single focus target (`Surface(onClick = …)` supplies both the click and the focus
 * node — no separate `focusable()`, which would give Compose two targets for one row).
 */
@Composable
fun SettingsHubScreen(
    onOpen: (ShellRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    // Focus lands on the first row as the page opens, so a d-pad press moves from "Gameplay" rather
    // than from nowhere. Requested after composition, and swallowed if the node is not placed yet:
    // the next press would just start traversal at the top anyway.
    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstRow.requestFocus() }
    }

    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Orre Launcher",
            title = "Settings",
            description = "Five pages for this Colosseum / XD install. Start returns here from anywhere."
        )

        Panel {
            SectionLabel("The game")
            SettingsPage.entries.forEachIndexed { index, page ->
                ShellNavRow(
                    label = page.label,
                    description = page.description,
                    icon = page.icon,
                    onClick = { onOpen(page.route) },
                    modifier = if (index == 0) Modifier.focusRequester(firstRow) else Modifier
                )
            }
        }

        Panel {
            SectionLabel("This build")
            ShellNavRow(
                label = "About",
                description = "Version, credits, and the no-game-data notice",
                icon = ShellRouteIcons.about,
                onClick = { onOpen(ShellRoute.About) }
            )
            ShellNavRow(
                label = "What's new",
                description = "Releases, read from the bundled changelog",
                icon = ShellRouteIcons.changelog,
                onClick = { onOpen(ShellRoute.Changelog) }
            )
            ShellNavRow(
                label = "Crash reports",
                description = "The last native crash, and a copy button",
                icon = ShellRouteIcons.crashReports,
                onClick = { onOpen(ShellRoute.CrashReports) }
            )
            ShellNavRow(
                label = "Diagnostics",
                description = "Build report, checks, and one-tap send to the developer",
                icon = ShellRouteIcons.diagnostics,
                onClick = { onOpen(ShellRoute.Diagnostics) }
            )
        }

        Panel {
            SectionLabel("The files")
            ShellNavRow(
                label = "Manage game",
                description = "Disc copy, native core, storage",
                icon = ShellTab.MANAGE.icon,
                onClick = { onOpen(ShellRoute.ManageGame) }
            )
        }
    }
}

/**
 * One destination: icon, name, one line of what it is, chevron.
 *
 * 56 dp minimum height, the thumb-stick target the rest of the launcher uses, and the whole row is
 * the target — a player driving this with a pad should not have to aim.
 */
@Composable
fun ShellNavRow(
    label: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "›",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
