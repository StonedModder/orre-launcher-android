/*
 * Settings → Controls: one row per GameCube button, and the two stick/rumble numbers.
 *
 * Wording from `orre-launcher/src/index.html:644-660`, restricted to what a handheld with a built-in
 * pad can use: the desktop's keyboard column and its GameCube-adapter section are not here.
 *
 * A remap is two presses: A on the row, then the button. The captured keycode is translated to the
 * core's own name (`PAD_RB`) and stored in `GameSettings.padBindings`; the bindings file itself is
 * written by `ControllerBindings.fileText` through the store, so this screen never spells the file
 * format. "Reset all to defaults" empties the map rather than writing the defaults into it, which is
 * what makes the core fall back to its own layout (`bindings.js:86-95`).
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.core.settings.ControllerBindings
import dev.stonedmodder.colosseum.core.settings.GameSettings

/** The GameCube buttons this page remaps, in the order the desktop lists them. */
val REMAPPABLE_CONTROLS: List<String> = listOf("A", "B", "X", "Y", "Z", "L", "R", "START")

/** The name a player knows the control by. */
fun controlLabel(control: String): String = when (control) {
    "START" -> "Start"
    else -> control
}

/** The button a control uses now: what the player chose, or the core's own default. */
fun boundButtons(settings: GameSettings, control: String): List<String> =
    settings.padBindings[control] ?: ControllerBindings.DEFAULT_PADS[control] ?: emptyList()

fun controlsSections(
    settings: GameSettings,
    edit: SettingsEdit,
    capturing: String?,
    onCapture: (String) -> Unit
): List<SettingsSection> = listOf(
    SettingsSection(
        title = "Buttons",
        rows = REMAPPABLE_CONTROLS.map { control ->
            RowSpec(
                key = "padBindings.$control",
                label = controlLabel(control),
                value = if (capturing == control) {
                    "Press a button…"
                } else {
                    PadButtons.describe(boundButtons(settings, control))
                },
                kind = RowKind.ACTION,
                detail = "Default ${PadButtons.describe(ControllerBindings.DEFAULT_PADS[control])}. " +
                    "Press A, then the button this should use.",
                onActivate = { onCapture(control) }
            )
        },
        note = "Two controls may share a button: the game is told both, and it is your choice what that does."
    ),
    SettingsSection(
        title = "Sticks and rumble",
        rows = listOf(
            sliderRow(
                key = "stickDeadzone",
                label = "Stick dead zone",
                value = settings.stickDeadzone,
                range = 0..50,
                step = 1,
                detail = "How far the sticks move before the game sees them. Raise it if you walk by yourself.",
                edit = edit,
                format = ::percentLabel
            ) { s, value -> s.copy(stickDeadzone = value) },
            sliderRow(
                key = "triggerClick",
                label = "Trigger click",
                value = settings.triggerClick,
                range = 10..100,
                step = 5,
                detail = "How far an analog trigger goes before it counts as L or R pressed.",
                edit = edit,
                format = ::percentLabel
            ) { s, value -> s.copy(triggerClick = value) },
            sliderRow(
                key = "rumbleStrength",
                label = "Rumble strength",
                value = settings.rumbleStrength,
                range = 0..100,
                step = 5,
                detail = "How hard the pad rumbles; 0% turns rumble off.",
                edit = edit,
                format = ::percentLabel
            ) { s, value -> s.copy(rumbleStrength = value) },
            toggleRow(
                key = "cstickMove",
                label = "C-Stick moves like the Control Stick",
                checked = settings.cstickMove,
                detail = "Walk and move menu cursors with the right stick while the left one is still, as in XD.",
                edit = edit
            ) { s, on -> s.copy(cstickMove = on) }
        )
    ),
    SettingsSection(
        title = "Defaults",
        rows = listOf(
            actionRow(
                key = "padBindings",
                label = "Reset all to defaults",
                value = if (settings.padBindings.isEmpty()) "Already default" else "${settings.padBindings.size} changed",
                detail = "Forgets every remap and lets the core use its own layout.",
                edit = edit,
                enabled = settings.padBindings.isNotEmpty() || settings.keyBindings.isNotEmpty()
            ) { s -> s.copy(padBindings = emptyMap(), keyBindings = emptyMap()) }
        )
    )
)

private fun percentLabel(value: Int): String = "$value%"

/**
 * The settings with [control] bound to the button [keyCode] is, or null when that key is not a button
 * (or is B, which cancels).
 *
 * A reaches this function as `DPAD_CENTER`, because the activity rewrites `BUTTON_A` before the view
 * hierarchy sees it (`ui/nav/ShellKeys.kt:66-69`); translating it back here is what makes "press A to
 * bind A" possible at all. Only `padBindings` changes: the keyboard map is the desktop's business and
 * a Thor has no keyboard.
 */
fun bindKey(settings: GameSettings, control: String, keyCode: Int): GameSettings? {
    val button = when (keyCode) {
        PadKeys.DPAD_CENTER, PadKeys.ENTER -> "PAD_A"
        PadKeys.BUTTON_B, PadKeys.BACK -> null
        else -> PadButtons.ofKeyCode(keyCode)
    } ?: return null
    return settings.copy(padBindings = settings.padBindings + (control to listOf(button)))
}

@Composable
fun ControlsSettingsScreen(
    settings: GameSettings,
    edit: SettingsEdit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null,
    pageLabel: String? = null,
    onPageDelta: ((Int) -> Unit)? = null
) {
    var capturing by remember { mutableStateOf<String?>(null) }

    val captureKey: (Int) -> Boolean = { code ->
        val control = capturing
        if (control == null) {
            false
        } else {
            val next = bindKey(settings, control, code)
            if (next != null) edit { next }
            // A key that is not a pad button is swallowed rather than treated as a cancel: the
            // player pressed something, and closing the row is less surprising than leaving it
            // waiting forever on a key that will never arrive.
            capturing = null
            true
        }
    }

    SettingsPage(
        eyebrow = "Settings",
        title = "Controls",
        description = "Each GameCube button, and how the sticks and rumble behave.",
        sections = controlsSections(settings, edit, capturing, onCapture = { capturing = it }),
        onBack = {
            if (capturing != null) capturing = null else onBack()
        },
        modifier = modifier,
        capture = capturing != null,
        onCapturedKey = captureKey,
        status = status ?: capturing?.let { "Binding ${controlLabel(it)}" },
        pageLabel = pageLabel,
        onPageDelta = onPageDelta
    )
}
