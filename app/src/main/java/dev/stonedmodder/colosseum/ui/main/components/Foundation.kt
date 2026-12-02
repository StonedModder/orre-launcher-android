package dev.stonedmodder.colosseum.ui.main.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.stonedmodder.colosseum.ui.theme.Dimens
import java.util.Locale

/** Width bucket for the adaptive frame. Material3-adaptive is not a dependency here. */
enum class WidthClass {
    COMPACT, MEDIUM, EXPANDED;

    val isCompact: Boolean get() = this == COMPACT
    val hasRail: Boolean get() = this != COMPACT

    companion object {
        fun of(widthDp: Int): WidthClass = when {
            widthDp >= 840 -> EXPANDED
            widthDp >= 600 -> MEDIUM
            else -> COMPACT
        }
    }
}

/**
 * True on a landscape phone (screen height < 480 dp). Screens tighten their vertical rhythm while
 * keeping the navigation rail, which is what the width calls for.
 */
val LocalDenseLayout = staticCompositionLocalOf { false }

/**
 * Keeps the focus target off a disabled control, so D-pad traversal skips it instead of
 * stopping on something that cannot be activated. Apply before `clickable`/`focusable`.
 */
fun Modifier.focusGuard(enabled: Boolean): Modifier = this.focusProperties { canFocus = enabled }

/** A hairline-bordered card — the launcher's `.panel`. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(Dimens.cardPadding),
    tone: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = tone,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = { Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
    )
}

/** Small uppercase group label, as in the desktop launcher's settings panes. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(Locale.US),
        modifier = modifier.padding(start = 2.dp, top = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp
    )
}

/** Screens' title block: eyebrow, headline, one explaining sentence. */
@Composable
fun ScreenHeader(
    eyebrow: String,
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                eyebrow.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
            Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

enum class ChipTone { NEUTRAL, GOOD, WARN, BAD }

@Composable
fun StatusChip(text: String, tone: ChipTone = ChipTone.NEUTRAL, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val background: Color
    val foreground: Color
    when (tone) {
        ChipTone.NEUTRAL -> {
            background = scheme.surfaceVariant
            foreground = scheme.onSurfaceVariant
        }
        ChipTone.GOOD -> {
            background = scheme.secondary.copy(alpha = 0.18f)
            foreground = scheme.secondary
        }
        ChipTone.WARN -> {
            background = scheme.tertiary.copy(alpha = 0.20f)
            foreground = scheme.tertiary
        }
        ChipTone.BAD -> {
            background = scheme.error.copy(alpha = 0.16f)
            foreground = scheme.error
        }
    }
    Surface(modifier = modifier, shape = RoundedCornerShape(6.dp), color = background) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = foreground,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/** A tinted explanation card: warning, error or neutral information with an optional action row. */
@Composable
fun MessageCard(
    icon: ImageVector,
    title: String,
    body: String,
    tone: ChipTone = ChipTone.NEUTRAL,
    modifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        ChipTone.BAD -> scheme.errorContainer to scheme.onErrorContainer
        ChipTone.WARN -> scheme.tertiary.copy(alpha = 0.14f) to scheme.tertiary
        ChipTone.GOOD -> scheme.secondaryContainer to scheme.onSecondaryContainer
        ChipTone.NEUTRAL -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = container,
        border = BorderStroke(1.dp, content.copy(alpha = 0.28f))
    ) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = content, fontWeight = FontWeight.SemiBold)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.92f))
            if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
    }
}

/** Centred empty state with a single obvious next step. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(2.dp))
            action()
        }
    }
}

/** Label left, value right — the settings rows' base line. */
@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = if (monospace) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyMedium,
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A copy-able filesystem path, monospaced so it can be read out character by character. */
@Composable
fun PathBlock(
    path: String?,
    label: String = "Path",
    modifier: Modifier = Modifier,
    copy: ((String) -> Unit)? = null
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
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    path ?: "Not available yet",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (copy != null && !path.isNullOrBlank()) {
                TextButton(onClick = { copy(path) }) { Text("Copy") }
            }
        }
    }
}

/** A numbered instruction row used by the guide and the play screen's how-it-works strip. */
@Composable
fun NumberedStep(number: Int, title: String, body: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(26.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            if (body != null) {
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) trailing()
    }
}

/** Labelled linear progress with an optional byte count and percentage. */
@Composable
fun ProgressBlock(
    title: String,
    detail: String,
    fraction: Float?,
    modifier: Modifier = Modifier,
    doneBytes: Long? = null,
    totalBytes: Long? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (fraction != null) {
                Text(
                    formatPercent(fraction),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            if (trailing != null) trailing()
        }
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(6.dp))
            if (doneBytes != null && totalBytes != null && totalBytes > 0) {
                Text(
                    "${formatBytes(doneBytes)} of ${formatBytes(totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
        }
    }
}

/** Standard scrolling page body: gutter padding, section gaps, content width cap handled by the shell. */
@Composable
fun ScreenBody(modifier: Modifier = Modifier, verticalPadding: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    val dense = LocalDenseLayout.current
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.gutter, vertical = (verticalPadding ?: if (dense) 10 else 20).dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
        content = content
    )
}

/** 1 dp hairline in the outline colour, for separating rows inside a panel. */
@Composable
fun HorizontalRule(modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.outlineVariant, modifier = modifier.fillMaxWidth().height(1.dp)) {}
}

/** Small secondary text, used under row titles. */
@Composable
fun SmallText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
