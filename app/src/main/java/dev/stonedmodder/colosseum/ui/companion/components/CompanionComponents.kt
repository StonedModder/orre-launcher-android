package dev.stonedmodder.colosseum.ui.companion.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared pieces of the companion panel.
 *
 * The panel is read at arm's length on a 3.92" screen next to a 6" one, so everything here is
 * deliberately larger and flatter than the main window: one accent per surface, 48 dp minimum touch
 * targets, and no nested cards. Colours come from [MaterialTheme.colorScheme] only, so the panel
 * follows the light/dark setting without a second palette to keep in sync.
 */

/** Tonal meaning of a chip or accent, mapped onto theme colours. */
enum class CompanionTone { READY, IDLE, WORKING, PLAYING, PROBLEM }

@Composable
fun CompanionChip(text: String, tone: CompanionTone, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        CompanionTone.READY -> scheme.secondaryContainer to scheme.onSecondaryContainer
        CompanionTone.IDLE -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        CompanionTone.WORKING -> scheme.primaryContainer to scheme.onPrimaryContainer
        CompanionTone.PLAYING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        CompanionTone.PROBLEM -> scheme.errorContainer to scheme.onErrorContainer
    }
    Surface(
        modifier = modifier.defaultMinSize(minHeight = 32.dp),
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            maxLines = 1
        )
    }
}

/** A flat card: one hairline border, no elevation. Elevation reads as blur on a small panel. */
@Composable
fun CompanionCard(
    modifier: Modifier = Modifier,
    dense: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.cardCorner),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (dense) 12.dp else 16.dp,
                vertical = if (dense) 10.dp else 14.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 10.dp),
            content = content
        )
    }
}

/**
 * The panel's one big action.
 *
 * Height is put in explicitly rather than left to Material's defaults: 64 dp is the minimum that
 * still feels targetable on the Thor's lower panel through a stylus or a thumb, and the button is
 * the reason the second screen exists, so it gets the space.
 */
@Composable
fun CompanionAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    leadingIcon: ImageVector? = null,
    height: Dp = 56.dp,
    dense: Boolean = false,
    fillWidth: Boolean = true
) {
    val minHeight = if (dense) Dimens.touchTarget else maxOf(height, Dimens.touchTarget)
    val content: @Composable RowScope.() -> Unit = {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            style = if (dense) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    val shape = RoundedCornerShape(Dimens.cardCorner)
    val sizing = modifier
        .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
        .height(minHeight)
    if (primary) {
        Button(
            onClick = onClick,
            modifier = sizing,
            enabled = enabled,
            shape = shape,
            contentPadding = ButtonDefaults.ContentPadding,
            content = content
        )
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = sizing,
            enabled = enabled,
            shape = shape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            content = content
        )
    }
}

/** Label/value line. Values are right-aligned so a column of them scans as a table. */
@Composable
fun CompanionSummaryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    mono: Boolean = false
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) FontFamily.Monospace else null,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(2f, fill = false)
        )
    }
}

/** Small caption above a group of rows, e.g. "DIS C". */
@Composable
fun CompanionSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}

/** Progress for whatever long task the repository is running, mirrored live from the main window. */
@Composable
fun CompanionTaskProgress(task: TaskState, modifier: Modifier = Modifier, dense: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    CompanionCard(modifier, dense = dense) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = task.title.ifBlank { "Working" },
                style = if (dense) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val fraction = task.fraction
            if (fraction != null) {
                Text(
                    text = "${(fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        val fraction = task.fraction
        if (task.phase == TaskPhase.FAILED) {
            Text(
                text = task.error ?: "That did not finish.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.error
            )
        } else if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = scheme.primary,
                trackColor = scheme.surfaceContainerHighest
            )
        } else {
            // No measurable total: an indeterminate bar is honest, a fake percentage is not.
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = scheme.primary,
                trackColor = scheme.surfaceContainerHighest
            )
        }
        if (task.detail.isNotBlank()) {
            Text(
                text = task.detail,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** One-line explanation where a list would be. Never a disabled control. */
@Composable
fun CompanionEmptyNotice(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Dimens.sectionGap),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * The disc's banner art, decoded straight from the file the disc reader wrote beside the image.
 *
 * `BitmapFactory` is used rather than an image library because the panel cannot add dependencies and
 * a banner is a 96×32 PNG; decoding happens off the main thread so a slow external volume cannot
 * stall the second screen's first frame.
 */
@Composable
fun CompanionDiscBanner(
    path: String?,
    fallback: String,
    modifier: Modifier = Modifier
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path) {
        value = if (path.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
            }
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp)
            )
        } else if (fallback.isBlank()) {
            // No disc yet: a filled tile reading "NO DISC" would repeat the header's status chip,
            // so the empty case gets a quiet disc mark instead of a second label.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.fillMaxSize(0.52f)
                )
            }
        } else {
            Box(Modifier.fillMaxSize().background(Color.Transparent), contentAlignment = Alignment.Center) {
                Text(
                    text = fallback,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

/** A button-cap with the button's name, used by the controls cheat-sheet. */
@Composable
fun CompanionKeyCap(keys: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.defaultMinSize(minWidth = 34.dp, minHeight = 30.dp),
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(
            text = keys,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

/** Thin separator for groups inside a card. */
@Composable
fun CompanionDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** Level colour for a log line: errors must be findable by colour alone from across a room. */
@Composable
fun logLevelColor(level: LogLevel): Color = when (level) {
    LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
    LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
    LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
    LogLevel.ERROR -> MaterialTheme.colorScheme.error
}
