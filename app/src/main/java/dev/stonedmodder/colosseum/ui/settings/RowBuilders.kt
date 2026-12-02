/*
 * The four row shapes, built from a setting and a way to write it.
 *
 * Every row here is a closure over `(GameSettings) -> GameSettings`, so the same function that draws
 * "Skip movies · Off" also knows how to turn it on, and there is nowhere for a control to exist
 * without a write. The pages below then read as a list of settings rather than a list of widgets.
 */

package dev.stonedmodder.colosseum.ui.settings

import dev.stonedmodder.colosseum.core.settings.GameSettings

/** Applies a change to the settings and saves it. The one thing a row is allowed to do. */
typealias SettingsEdit = ((GameSettings) -> GameSettings) -> Unit

/** A boolean, flipped by A. */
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
    onActivate = { edit { write(it, !checked) } }
)

/** One of [options]: left/right stops at the ends, A moves on and wraps. */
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
    onActivate = { edit { write(it, RowSteps.cycle(options, current)) } },
    onStep = { delta -> edit { write(it, RowSteps.step(options, current, delta)) } }
)

/**
 * A number in [range], moved by [step].
 *
 * A steps forward and wraps to the bottom, which is what makes a held A sweep the whole range; the
 * d-pad stops at the ends so the player can see where the range ends.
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
        onActivate = {
            val next = if (value + step > range.last) range.first else value + step
            edit { write(it, next) }
        },
        onStep = { delta -> edit { write(it, (value + delta * step).coerceIn(range.first, range.last)) } }
    )
}

/** A command: A runs it, and the value says what will happen. */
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
