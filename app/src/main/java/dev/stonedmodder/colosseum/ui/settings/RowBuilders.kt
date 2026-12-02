/*
 * The four row shapes, built from a setting and a way to write it.
 *
 * Fulldex rule (docs/UI-INPUT-MODES.md): the shown value IS the selection. Left/Right changes a
 * toggle, picker or slider; A only opens links/actions. A toggle/picker/slider has no Open intent,
 * so A on it is a no-op. Touch still taps the Off/On pill or chevron (Set/Step), never the row name
 * alone for a value change.
 */

package dev.stonedmodder.colosseum.ui.settings

import dev.stonedmodder.colosseum.core.settings.GameSettings

/** Applies a change to the settings and saves it. The one thing a row is allowed to do. */
typealias SettingsEdit = ((GameSettings) -> GameSettings) -> Unit

/**
 * A boolean. Pad Left/Right flips it; A does nothing. Touch hits the Off or On pill (Set).
 */
fun toggleRow(
    key: String,
    label: String,
    checked: Boolean,
    detail: String?,
    edit: SettingsEdit,
    enabled: Boolean = true,
    write: (GameSettings, Boolean) -> GameSettings
): RowSpec = RowSpec(
    key = key,
    label = label,
    value = if (checked) "On" else "Off",
    kind = RowKind.TOGGLE,
    detail = detail,
    enabled = enabled,
    // Fulldex: A on a toggle is a no-op. The value changes only through Step (pad) or Set (pill).
    onActivate = {},
    onStep = { delta ->
        val next = when {
            delta > 0 -> true
            delta < 0 -> false
            else -> !checked
        }
        if (next != checked) edit { write(it, next) }
    },
    onSet = { value ->
        val next = value != 0
        if (next != checked) edit { write(it, next) }
    }
)

/**
 * One of [options]. Pad Left/Right steps without wrapping at the ends (chevrons dim at ends);
 * A is a no-op. Touch hits a chevron or a preview card.
 */
fun <T> choiceRow(
    key: String,
    label: String,
    options: List<T>,
    current: T,
    detail: String?,
    labelOf: (T) -> String,
    edit: SettingsEdit,
    enabled: Boolean = true,
    write: (GameSettings, T) -> GameSettings
): RowSpec = RowSpec(
    key = key,
    label = label,
    value = labelOf(current),
    kind = RowKind.CHOICE,
    detail = detail,
    enabled = enabled,
    onActivate = {},
    onStep = { delta -> edit { write(it, RowSteps.step(options, current, delta)) } },
    onSet = { index ->
        val picked = options.getOrNull(index) ?: return@RowSpec
        edit { write(it, picked) }
    }
)

/**
 * A number in [range], moved by [step]. Pad Left/Right steps and stops at the ends; A is a no-op.
 * Touch drags the track or taps it (Set).
 */
fun sliderRow(
    key: String,
    label: String,
    value: Int,
    range: IntRange,
    step: Int,
    detail: String?,
    edit: SettingsEdit,
    enabled: Boolean = true,
    format: (Int) -> String = { it.toString() },
    write: (GameSettings, Int) -> GameSettings
): RowSpec {
    val span = (range.last - range.first).coerceAtLeast(1)
    return RowSpec(
        key = key,
        label = label,
        value = format(value),
        kind = RowKind.SLIDER,
        detail = detail,
        enabled = enabled,
        fraction = ((value - range.first).toFloat() / span).coerceIn(0f, 1f),
        onActivate = {},
        onStep = { delta -> edit { write(it, (value + delta * step).coerceIn(range.first, range.last)) } },
        onSet = { raw ->
            val next = raw.coerceIn(range.first, range.last)
            edit { write(it, next) }
        }
    )
}

/** A command: A runs it (Open intent), and the value says what will happen. */
fun actionRow(
    key: String,
    label: String,
    value: String,
    detail: String?,
    edit: SettingsEdit,
    enabled: Boolean = true,
    run: (GameSettings) -> GameSettings
): RowSpec = RowSpec(
    key = key,
    label = label,
    value = value,
    kind = RowKind.ACTION,
    detail = detail,
    enabled = enabled,
    onActivate = { edit { run(it) } }
)
