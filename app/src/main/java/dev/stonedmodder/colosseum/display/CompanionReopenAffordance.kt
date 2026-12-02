package dev.stonedmodder.colosseum.display

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme

/**
 * The launcher's way back to the companion panel: a small always-available card that re-shows it.
 *
 * **Why it sits in the launcher at all.** The panel lives on a display the launcher does not own,
 * so it can be taken away by events the player never sees: the Thor's dual-screen toggle, a
 * low-memory kill of the panel activity, a background-launch refusal. When that happens the main
 * screen used to show nothing about it — the panel was simply missing, with no control that could
 * bring it back. This card is that control, and it is also the status line: it says whether the
 * panel is up and on which display, which is what turns "it vanished again" into something the
 * player can act on.
 *
 * **Placement.** Rendered by [dev.stonedmodder.colosseum.MainActivity] as an overlay rather than
 * inside `AppShell`, because it is not part of any page: the panel belongs to Settings in spirit,
 * but the player needs it from wherever they are when it disappears. Vertically centred on the
 * right edge so it can never cover the top bar, the bottom navigation or the log console.
 *
 * **Stable for screenshot tests.** The open button always carries the content description
 * `"Open second screen"` and the test tag [OPEN_TAG], whatever the panel's state; a capture script
 * can find and press it without knowing which face the panel is on.
 */
@Composable
fun CompanionReopenAffordance(
    displayLabel: String?,
    live: Boolean,
    onOpen: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    // No second display, no control: there is nothing to open, and a permanent offer that always
    // says "no display attached" is noise on a phone that will never have one.
    if (displayLabel == null) return

    val tone = if (live) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
    val status = if (live) "Showing" else "Not showing"

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Filled.Devices,
                contentDescription = null,
                tint = if (live) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(tone)
                    )
                    Text(
                        "Second screen",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                Text(
                    // The label is the display's own name ("Screen-2" on a Thor) so a screenshot
                    // shows which screen the panel is on, not just that it exists.
                    "$status · $displayLabel",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onOpen,
                modifier = Modifier
                    .testTag(OPEN_TAG)
                    .semantics { contentDescription = OPEN_DESCRIPTION }
            ) {
                Text("Open", maxLines = 1)
            }
            if (live) {
                IconButton(onClick = onHide, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = HIDE_DESCRIPTION,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/** Test tag on the re-show control, stable across panel state and theme. */
const val OPEN_TAG: String = "companion-open"

/** Accessibility label and screenshot-test anchor for the re-show control. */
const val OPEN_DESCRIPTION: String = "Open second screen"

/** Accessibility label for the "hide the panel" control. */
const val HIDE_DESCRIPTION: String = "Hide second screen"

@Preview(name = "Second screen — missing", showBackground = true, widthDp = 420, heightDp = 200)
@Composable
private fun CompanionReopenMissingPreview() {
    ColosseumTheme(mode = ThemeMode.DARK) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CompanionReopenAffordance(
                displayLabel = "Screen-2",
                live = false,
                onOpen = {},
                onHide = {}
            )
        }
    }
}

@Preview(name = "Second screen — showing", showBackground = true, widthDp = 420, heightDp = 200)
@Composable
private fun CompanionReopenLivePreview() {
    ColosseumTheme(mode = ThemeMode.DARK) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CompanionReopenAffordance(
                displayLabel = "Screen-2",
                live = true,
                onOpen = {},
                onHide = {}
            )
        }
    }
}
