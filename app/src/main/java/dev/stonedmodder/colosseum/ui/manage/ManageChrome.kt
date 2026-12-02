package dev.stonedmodder.colosseum.ui.manage

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The minimum target every control on these screens is held to.
 *
 * 56 dp rather than the shell's 48: this screen is a list of destructive actions used with thumbs
 * on a handheld, and a mis-hit here deletes a 2 GB download.
 */
val ManageTarget = 56.dp

/** One controller hint: the button, then what it does here. */
data class Hint(val button: String, val action: String)

/** The launcher's navigation hints, shared by Manage and Guide so the two never disagree. */
val LauncherHints: List<Hint> = listOf(
    Hint("D-pad", "move"),
    Hint("A", "select"),
    Hint("B", "back"),
    Hint("Touch", "works everywhere")
)

/**
 * The bar pinned under the scrolling content.
 *
 * It is a real row of the screen rather than a floating overlay, so it never covers the last card
 * and it is the same height whatever the content does. Non-focusable on purpose: a controller
 * should not be able to stop on a sentence.
 */
@Composable
fun GamepadHintBar(
    hints: List<Hint> = LauncherHints,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            hints.forEach { hint ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 20.dp)
                    ) {
                        Text(
                            hint.button,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                    Text(
                        hint.action,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * The confirmation used by every destructive action here.
 *
 * Written rather than reused from the shell's `ConfirmDialog` because these dialogs have to hold
 * the same 56 dp target as the buttons behind them, and because the confirm button is disabled
 * until the request is still valid — a dialog whose subject disappeared under it says so instead of
 * firing at whatever is there now.
 */
@Composable
fun ManageConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    destructive: Boolean = true
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                if (!confirmEnabled) {
                    Text(
                        "This changed while the dialog was open, so there is nothing left to delete. " +
                            "Close this and check the card again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                modifier = Modifier
                    .heightIn(min = ManageTarget)
                    .focusProperties { canFocus = confirmEnabled }
            ) {
                Text(
                    confirmLabel,
                    color = if (!confirmEnabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else if (destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ManageTarget)) {
                Text("Cancel")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

/** A small square swatch used by the storage bar's legend. */
@Composable
internal fun LegendSwatch(color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Surface(color = color, shape = RoundedCornerShape(2.dp), modifier = modifier.size(9.dp)) {}
}

/**
 * A filesystem path with a copy button, sized like every other control on these screens.
 *
 * The shell's `PathBlock` uses a 40 dp text button; here the copy target is 56 dp, because this is
 * where a player copies the one path a bug report needs, and a miss costs a retype.
 */
@Composable
fun ManagePathBlock(
    path: String?,
    label: String,
    copy: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    path ?: "Not available yet",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!path.isNullOrBlank()) {
                TextButton(
                    onClick = { copy(path) },
                    modifier = Modifier.heightIn(min = ManageTarget)
                ) { Text("Copy") }
            }
        }
    }
}