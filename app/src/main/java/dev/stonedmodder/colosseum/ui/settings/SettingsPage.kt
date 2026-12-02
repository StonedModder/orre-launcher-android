/*
 * One settings page: a header, a scrolling list of rows, and a prompt bar.
 *
 * The five pages differ only in which rows they build, so the drawing and the pad handling live
 * here once. Two rules from `android-dual-screen-handhelds` are structural here, not stylistic:
 *
 *  - **One focus target per page.** The page's Box is the only `focusable()` node; every row is
 *    `clickable` with `focusProperties { canFocus = false }`, so Compose's focus search cannot walk
 *    onto a row and fight the index. Stacking `focusable()` under `clickable()` would give each row
 *    two targets and presses would be eaten; this is the same fix, applied to a whole list.
 *  - **Rows are thumb-stick sized.** [RowHeight] is 56 dp minimum, and the value is always visible,
 *    because a settings row a player cannot read at arm's length is not a control.
 *
 * The prompt bar names the buttons that are actually bound to each gesture, including the page
 * switch, which is why it is built from the same constants the key handler uses.
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** The minimum height of a settings row: thumb-stick sized, not cursor sized. */
val RowHeight = 56.dp

/** What a row does when A is pressed on it. */
enum class RowKind {
    /** Flips a boolean; the row shows On/Off and a switch that only mirrors it. */
    TOGGLE,

    /** One of a list; left/right and A move through it, and the value is always shown. */
    CHOICE,

    /** A number in a range; left/right step it, and A steps it forward. */
    SLIDER,

    /** A command (reset the bindings, choose a button); the value says what it will do. */
    ACTION
}

/**
 * One labelled control, and everything needed to draw it and to change it.
 *
 * @property key the setting this row writes, named exactly as `GameSettings` names it. A row that
 *   writes nothing is not a row — there is no `key` for one, and no way to build one.
 * @property value the current value, already formatted: the player must be able to read it.
 * @property fraction the fill of a slider's bar, or null for the other kinds.
 * @property onStep left/right: -1 or +1. Null when the row has no second dimension.
 */
data class RowSpec(
    val key: String,
    val label: String,
    val value: String,
    val kind: RowKind,
    val detail: String? = null,
    val enabled: Boolean = true,
    val fraction: Float? = null,
    val onActivate: () -> Unit = {},
    val onStep: ((Int) -> Unit)? = null
)

/** A titled group of rows, as the desktop's `group-title` + `.settings-group` pair. */
data class SettingsSection(
    val title: String? = null,
    val rows: List<RowSpec>,
    val note: String? = null
)

/** Every row of a page, in drawing order. */
fun List<SettingsSection>.rows(): List<RowSpec> = flatMap { it.rows }

/**
 * A whole settings page.
 *
 * @param capture true while a Controls row is waiting for a button; the page then hands every key
 *   to [onCapturedKey] first, so the press that binds a control is not also read as navigation.
 * @param onCapturedKey true when it took the key.
 * @param onPageDelta LB/RB: -1 or +1 page, or null on a single page.
 */
@Composable
fun SettingsPage(
    eyebrow: String,
    title: String,
    description: String?,
    sections: List<SettingsSection>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    capture: Boolean = false,
    onCapturedKey: ((Int) -> Boolean)? = null,
    pageLabel: String? = null,
    onPageDelta: ((Int) -> Unit)? = null,
    status: String? = null
) {
    val rows = sections.rows()
    var index by remember { mutableIntStateOf(0) }
    val focused = SettingsNav.clamp(index, rows.size)
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }

    // A row can disappear (a sub-setting hidden with its parent), so the index is clamped rather
    // than trusted; writing it back keeps the ring and the value row in step.
    LaunchedEffect(rows.size) { index = SettingsNav.clamp(index, rows.size) }

    // The focus node is attached after the first composition, so the request waits one frame; asking
    // any earlier throws and leaves the page deaf to the d-pad until something else moves focus.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focusRequester.requestFocus() }
    }

    // Keep the focused row on screen. The list is flat (headers included), so the row's position is
    // its ordinal among rows plus the headers before it.
    LaunchedEffect(focused, rows.size) {
        val target = itemIndexFor(sections, focused)
        if (target >= 0) listState.animateScrollToItem(target)
    }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 6.dp)) {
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

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) {
                        // B is taken on the up edge by the shell; taking the down edge too would
                        // double-fire. Everything else only acts on the down edge.
                        return@onPreviewKeyEvent false
                    }
                    val code = event.key.nativeKeyCode
                    if (capture) return@onPreviewKeyEvent onCapturedKey?.invoke(code) ?: false
                    val row = rows.getOrNull(focused)
                    when (SettingsKeys.actionFor(code)) {
                        PageAction.BACK -> {
                            onBack()
                            true
                        }

                        PageAction.UP -> {
                            index = SettingsNav.up(focused, rows.size)
                            true
                        }

                        PageAction.DOWN -> {
                            index = SettingsNav.down(focused, rows.size)
                            true
                        }

                        PageAction.PREVIOUS_VALUE -> {
                            if (row != null && row.enabled) row.onStep?.invoke(-1)
                            row != null
                        }

                        PageAction.NEXT_VALUE -> {
                            if (row != null && row.enabled) row.onStep?.invoke(1)
                            row != null
                        }

                        PageAction.ACTIVATE -> {
                            if (row != null && row.enabled) row.onActivate()
                            row != null
                        }

                        PageAction.PREVIOUS_PAGE -> {
                            onPageDelta?.invoke(-1)
                            onPageDelta != null
                        }

                        PageAction.NEXT_PAGE -> {
                            onPageDelta?.invoke(1)
                            onPageDelta != null
                        }

                        PageAction.NONE -> false
                    }
                }
                .focusablePage()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                var rowOrdinal = 0
                sections.forEach { section ->
                    val heading = section.title
                    if (heading != null) {
                        item(key = "h:$heading") { SectionTitle(heading) }
                    }
                    section.rows.forEachIndexed { rowIndex, row ->
                        val ordinal = rowOrdinal + rowIndex
                        item(key = "row:${row.key}") {
                            SettingRowView(
                                row = row,
                                focused = ordinal == focused,
                                capturing = capture && ordinal == focused,
                                onFocus = { index = ordinal },
                                onActivate = { index = ordinal; if (row.enabled) row.onActivate() },
                                onStep = { delta -> index = ordinal; if (row.enabled) row.onStep?.invoke(delta) }
                            )
                        }
                    }
                    rowOrdinal += section.rows.size
                    val note = section.note
                    if (note != null) {
                        item(key = "n:$heading:${note.hashCode()}") { NoteText(note) }
                    }
                }
            }
        }

        PromptBar(
            capture = capture,
            pageLabel = pageLabel,
            onPageDelta = onPageDelta,
            status = status
        )
    }
}

/** The LazyColumn position of row [ordinal]: its own place plus one per header before it. */
private fun itemIndexFor(sections: List<SettingsSection>, ordinal: Int): Int {
    var seen = 0
    var position = 0
    for (section in sections) {
        if (section.title != null) position++
        if (ordinal < seen + section.rows.size) return position + (ordinal - seen)
        position += section.rows.size
        seen += section.rows.size
        if (section.note != null) position++
    }
    return -1
}

/**
 * The page's single focus target.
 *
 * `focusable()` is deliberately *not* paired with `clickable()` anywhere in this package; this is
 * the one node that holds focus, and the rows only react to touch through their own `clickable`.
 */
private fun Modifier.focusablePage(): Modifier = this.focusable()

@Composable
private fun SettingRowView(
    row: RowSpec,
    focused: Boolean,
    capturing: Boolean,
    onFocus: () -> Unit,
    onActivate: () -> Unit,
    onStep: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val border = when {
        focused -> BorderStroke(2.dp, scheme.primary)
        else -> BorderStroke(1.dp, scheme.outlineVariant)
    }
    val tone = when {
        focused -> scheme.primaryContainer.copy(alpha = 0.42f)
        else -> scheme.surfaceContainer
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RowHeight)
                .focusProperties { canFocus = false }
                .clickable(enabled = row.enabled, onClickLabel = row.label, onClick = onActivate),
            shape = MaterialTheme.shapes.small,
            color = tone,
            border = border
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // A focused row gets a bar the eye finds without reading; the colour alone is not
                // enough at arm's length on a 1080p panel.
                Box(
                    Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .background(if (focused) scheme.primary else scheme.outlineVariant, RoundedCornerShape(2.dp))
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (row.enabled) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val detail = row.detail
                    if (detail != null) {
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (row.kind == RowKind.TOGGLE) {
                    Text(
                        row.value,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (row.value == "On") scheme.secondary else scheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(checked = row.value == "On", onCheckedChange = null, enabled = row.enabled)
                } else {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (capturing) "Press a button\u2026" else row.value,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (capturing) {
                                scheme.tertiary
                            } else if (row.enabled) {
                                scheme.primary
                            } else {
                                scheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        val fraction = row.fraction
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.width(96.dp).height(4.dp)
                            )
                        } else if (row.onStep != null && !capturing) {
                            Text(
                                "\u2039  \u203A",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }
        // Touch: a tap on the left half steps back, the right half steps forward - the same two
        // gestures the d-pad has, so a finger and a stick do the same thing.
        if (row.onStep != null && row.enabled) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StepZone("\u2039", Modifier.weight(1f)) { onFocus(); onStep(-1) }
                StepZone("\u203A", Modifier.weight(1f)) { onFocus(); onStep(1) }
            }
        }
    }
}

@Composable
private fun StepZone(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier
            .height(24.dp)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(Locale.US),
        modifier = Modifier.padding(start = 2.dp, top = 12.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp
    )
}

@Composable
private fun NoteText(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * The bottom strip: every button the page uses, named.
 *
 * The rule it satisfies is "a prompt must name the button actually bound": A is the pad's bottom
 * face button and the activity rewrites it to DPAD_CENTER, so the bar says A, not Centre.
 */
@Composable
private fun PromptBar(
    capture: Boolean,
    pageLabel: String?,
    onPageDelta: ((Int) -> Unit)?,
    status: String?
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (capture) {
                Prompt("B", "Cancel")
                Text(
                    "Press the button this control should use",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            } else {
                Prompt("▲▼", "Row")
                Prompt("◀▶", "Adjust")
                Prompt("A", "Change")
                Prompt("B", "Back")
                if (onPageDelta != null) Prompt("LB/RB", pageLabel ?: "Page")
            }
            Spacer(Modifier.weight(1f))
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun Prompt(button: String, meaning: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Text(
                button,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
        Text(meaning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}