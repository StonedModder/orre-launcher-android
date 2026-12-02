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

/**
 * What a row does under the Fulldex intent model.
 *
 * - TOGGLE / CHOICE / SLIDER: value changes via Step (pad Left/Right) or Set (touch on pill/
 *   chevron/track). A is a no-op — there is no Open intent on these rows.
 * - ACTION: A / tap opens (Open intent).
 */
enum class RowKind {
    /** Boolean. Off/On pills are the hit targets; the row name only focuses. */
    TOGGLE,

    /** One of a list; chevrons step; the value is always shown. */
    CHOICE,

    /** A number in a range; left/right step it. */
    SLIDER,

    /** A command (reset the bindings, choose a button); A opens it. */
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
 * @property onSet direct value write from a touch (pill index, choice index, slider raw). Null
 *   when the row only steps.
 * @property onActivate Open intent (A / tap on an ACTION). Empty for value rows.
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
    val onStep: ((Int) -> Unit)? = null,
    val onSet: ((Int) -> Unit)? = null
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
                            // Fulldex: A only opens. Value rows have an empty onActivate.
                            if (row != null && row.enabled && row.kind == RowKind.ACTION) {
                                row.onActivate()
                            }
                            row != null && row.kind == RowKind.ACTION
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
        focused -> scheme.primaryContainer.copy(alpha = 0.55f)
        else -> scheme.surfaceContainerHigh
    }
    // Fulldex: the row name focuses; only ACTION rows open on a whole-row tap. Value rows open
    // nothing from the label — the visible control (pill, chevron) is the hit target.
    val rowClick: () -> Unit = {
        onFocus()
        if (row.kind == RowKind.ACTION && row.enabled) onActivate()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RowHeight)
                .focusProperties { canFocus = false }
                .clickable(enabled = row.enabled, onClickLabel = row.label, onClick = rowClick),
            shape = MaterialTheme.shapes.small,
            color = tone,
            border = border
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .background(
                            if (focused) scheme.primary else scheme.outlineVariant,
                            RoundedCornerShape(2.dp)
                        )
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (row.enabled) {
                            if (focused) scheme.onSurface else scheme.onSurface.copy(alpha = 0.92f)
                        } else {
                            scheme.onSurfaceVariant.copy(alpha = 0.55f)
                        },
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

                when (row.kind) {
                    RowKind.TOGGLE -> TogglePills(
                        on = row.value == "On",
                        enabled = row.enabled,
                        onFocus = onFocus,
                        onSet = { next -> row.onSet?.invoke(if (next) 1 else 0) }
                    )
                    RowKind.CHOICE, RowKind.SLIDER -> {
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                if (capturing) "Press a button\u2026" else row.value,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                color = when {
                                    capturing -> scheme.tertiary
                                    row.enabled -> scheme.primary
                                    else -> scheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            val fraction = row.fraction
                            if (fraction != null) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.width(96.dp).height(4.dp),
                                    color = scheme.primary,
                                    trackColor = scheme.outlineVariant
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
                    RowKind.ACTION -> {
                        Text(
                            if (capturing) "Press a button\u2026" else row.value,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                            color = when {
                                capturing -> scheme.tertiary
                                row.enabled -> scheme.primary
                                else -> scheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        // Touch: left half steps back, right half steps forward — same two gestures as the d-pad.
        if (row.onStep != null && row.enabled && row.kind != RowKind.TOGGLE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StepZone("\u2039", Modifier.weight(1f)) { onFocus(); onStep(-1) }
                StepZone("\u203A", Modifier.weight(1f)) { onFocus(); onStep(1) }
            }
        }
    }
}

/**
 * Fulldex Off/On pair. Each pill is its own Set target; tapping the row name only focuses.
 */
@Composable
private fun TogglePills(
    on: Boolean,
    enabled: Boolean,
    onFocus: () -> Unit,
    onSet: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(false to "Off", true to "On").forEach { (value, label) ->
            val selected = on == value
            Surface(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp, minWidth = 52.dp)
                    .focusProperties { canFocus = false }
                    .clickable(enabled = enabled) {
                        onFocus()
                        onSet(value)
                    },
                shape = RoundedCornerShape(8.dp),
                color = when {
                    selected && enabled -> scheme.primary
                    selected -> scheme.primary.copy(alpha = 0.4f)
                    else -> scheme.surfaceVariant.copy(alpha = 0.55f)
                },
                border = BorderStroke(
                    1.dp,
                    if (selected) scheme.primary else scheme.outlineVariant
                )
            ) {
                Box(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            selected && enabled -> scheme.onPrimary
                            selected -> scheme.onPrimary.copy(alpha = 0.7f)
                            else -> scheme.onSurfaceVariant
                        }
                    )
                }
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
                Prompt("A", "Open")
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