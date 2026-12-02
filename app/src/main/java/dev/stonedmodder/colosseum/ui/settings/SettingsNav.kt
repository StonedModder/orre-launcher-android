/*
 * The pad's arithmetic for the settings pages, kept out of the composables.
 *
 * A settings page is a vertical list of rows with one focus ring. Compose's own focus search is not
 * used for it: it does not wrap, it sticks at the edges of a lazy list, and a fast vertical move
 * skews it (`android-dual-screen-handhelds` → "Do not use Compose's spatial focus search to drive a
 * grid"). The page owns one index instead and moves it with the functions below, which are pure and
 * therefore asserted by a JVM test rather than by a device run.
 */

package dev.stonedmodder.colosseum.ui.settings

/** Row movement and page switching. Every function clamps or wraps deliberately, and says which. */
object SettingsNav {

    /** One row up, stopping at the first row. */
    fun up(index: Int, count: Int): Int = if (count <= 0) 0 else (index - 1).coerceIn(0, count - 1)

    /** One row down, stopping at the last row. */
    fun down(index: Int, count: Int): Int = if (count <= 0) 0 else (index + 1).coerceIn(0, count - 1)

    /** First row. */
    fun first(count: Int): Int = 0

    /** Last row. */
    fun last(count: Int): Int = if (count <= 0) 0 else count - 1

    /** The index held after [count] changed underneath it (a row disappeared when a setting hid it). */
    fun clamp(index: Int, count: Int): Int = if (count <= 0) 0 else index.coerceIn(0, count - 1)

    /**
     * The tab after [delta] tabs, wrapping. Page switching is a two-button gesture (LB/RB) with no
     * visible edge, so wrapping is what the player expects; the rows above stop at their ends
     * instead, because there the end of the list is visible on screen.
     */
    fun page(index: Int, count: Int, delta: Int): Int {
        if (count <= 0) return 0
        val step = delta % count
        return ((index + step) % count + count) % count
    }
}

/**
 * Picking the next value of a choice row.
 *
 * Two different gestures, two different edges:
 *  - left/right *stops* at the ends, so the player can see the list has an end;
 *  - A *wraps*, because it is a single button that means "the next one" and a dead press at the end
 *    reads as a broken control.
 *
 * A stored value that is not in the offered list (a file written by the desktop with 6×, say) is
 * moved to the nearest offered option rather than silently jumping to the first.
 */
object RowSteps {

    fun <T> step(options: List<T>, current: T, delta: Int): T {
        if (options.isEmpty()) return current
        val at = options.indexOf(current)
        // A value outside the list (Custom preset, desktop-only rate) lands on the first option
        // on +1 and the last on -1 — same first-press rule as [cycle], without wrapping after that.
        if (at < 0) return options[if (delta >= 0) 0 else options.lastIndex]
        return options[(at + delta).coerceIn(0, options.lastIndex)]
    }

    fun <T> cycle(options: List<T>, current: T, delta: Int = 1): T {
        if (options.isEmpty()) return current
        val at = options.indexOf(current)
        val size = options.size
        // A current value that is not one of the options (a derived preset reading "Custom") starts
        // outside the ring, so the first press lands on the first option rather than the second.
        if (at < 0) return options[if (delta >= 0) 0 else size - 1]
        return options[((at + delta) % size + size) % size]
    }

    /** [step] for a list of numbers, snapping a value that is not in the list to the nearest one. */
    fun stepInt(options: List<Int>, current: Int, delta: Int): Int =
        step(options, nearest(options, current), delta)

    /** [cycle] for a list of numbers, snapping a value that is not in the list to the nearest one. */
    fun cycleInt(options: List<Int>, current: Int, delta: Int = 1): Int =
        cycle(options, nearest(options, current), delta)

    /** The option closest to [current]; the first option when the list is empty. */
    fun nearest(options: List<Int>, current: Int): Int =
        options.minByOrNull { kotlin.math.abs(it - current) } ?: current

    /** A value moved by [delta] inside [range], stopping at both ends. */
    /**
     * A value moved by one [step] in the [delta] direction, stopping at both ends of [range].
     *
     * A slider moves in its own increments (sharpness by 1, a percentage by 5), so the step is a
     * parameter rather than one: moving a 0..100 row by one per press takes a hundred presses.
     */
    fun stepped(value: Int, delta: Int, range: IntRange, step: Int = 5): Int =
        (value + delta * step).coerceIn(range.first, range.last)
}

/**
 * The Android keycodes a pad reports, spelled out instead of imported from `android.view.KeyEvent`.
 *
 * The same choice `ui/main/PlayStage.kt:161-176` makes and for the same reason: these are compile
 * time constants, and writing them here lets [PadButtons] be unit-tested on the JVM with no
 * `android.jar` behind it.
 */
object PadKeys {
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val ENTER = 66
    const val NUMPAD_ENTER = 160
    const val BUTTON_A = 96
    const val BUTTON_B = 97
    const val BUTTON_C = 98
    const val BUTTON_X = 99
    const val BUTTON_Y = 100
    const val BUTTON_Z = 101
    const val BUTTON_L1 = 102
    const val BUTTON_R1 = 103
    const val BUTTON_L2 = 104
    const val BUTTON_R2 = 105
    const val BUTTON_THUMBL = 106
    const val BUTTON_THUMBR = 107
    const val BUTTON_START = 108
    const val BUTTON_SELECT = 109
}

/**
 * The pad's buttons as the core names them (`kPadButtons`, `GameSettings.PAD_BUTTONS`).
 *
 * A remap row captures the button that was pressed and stores its *core* name, so the bindings file
 * the core reads is written from one place ([dev.stonedmodder.colosseum.core.settings.ControllerBindings])
 * and nothing here has to know the file format.
 */
object PadButtons {

    /** The core's name for the button [keyCode] is, or null when it is not a remappable button. */
    fun ofKeyCode(keyCode: Int): String? = when (keyCode) {
        PadKeys.BUTTON_A -> "PAD_A"
        PadKeys.BUTTON_B -> "PAD_B"
        PadKeys.BUTTON_X -> "PAD_X"
        PadKeys.BUTTON_Y -> "PAD_Y"
        PadKeys.BUTTON_L1 -> "PAD_LB"
        PadKeys.BUTTON_R1 -> "PAD_RB"
        PadKeys.BUTTON_L2 -> "PAD_LT"
        PadKeys.BUTTON_R2 -> "PAD_RT"
        PadKeys.BUTTON_START -> "PAD_START"
        PadKeys.BUTTON_SELECT -> "PAD_BACK"
        PadKeys.BUTTON_THUMBL -> "PAD_LSTICK"
        PadKeys.BUTTON_THUMBR -> "PAD_RSTICK"
        PadKeys.DPAD_UP -> "PAD_DPUP"
        PadKeys.DPAD_DOWN -> "PAD_DPDOWN"
        PadKeys.DPAD_LEFT -> "PAD_DPLEFT"
        PadKeys.DPAD_RIGHT -> "PAD_DPRIGHT"
        else -> null
    }

    /** A short name for the prompt bar and the row's value: `PAD_RB` reads `RB`. */
    fun label(wire: String): String = when (wire) {
        "PAD_A" -> "A"
        "PAD_B" -> "B"
        "PAD_X" -> "X"
        "PAD_Y" -> "Y"
        "PAD_LB" -> "LB"
        "PAD_RB" -> "RB"
        "PAD_LT" -> "LT"
        "PAD_RT" -> "RT"
        "PAD_START" -> "Start"
        "PAD_BACK" -> "Back"
        "PAD_LSTICK" -> "L3"
        "PAD_RSTICK" -> "R3"
        "PAD_DPUP" -> "D-Pad Up"
        "PAD_DPDOWN" -> "D-Pad Down"
        "PAD_DPLEFT" -> "D-Pad Left"
        "PAD_DPRIGHT" -> "D-Pad Right"
        "PAD_GUIDE" -> "Guide"
        else -> wire
    }

    /** The buttons bound to a control, as one readable value: `RB`, `LB+RB`, or `Unbound`. */
    fun describe(wires: List<String>?): String {
        if (wires.isNullOrEmpty()) return "Unbound"
        return wires.joinToString("+") { label(it) }
    }
}

/** What a press means on a settings page, before the page decides whether it applies. */
enum class PageAction {
    UP,
    DOWN,
    PREVIOUS_VALUE,
    NEXT_VALUE,
    ACTIVATE,
    BACK,
    PREVIOUS_PAGE,
    NEXT_PAGE,

    /** A key the page does not use; it must be passed on, not swallowed. */
    NONE
}

/**
 * The page's key map, as a pure function of the keycode.
 *
 * A is `DPAD_CENTER` by the time the page sees it — the activity rewrites `BUTTON_A` before the view
 * hierarchy (`ui/nav/ShellKeys.kt:66-69`) — but both spellings are accepted so a pad that reaches the
 * composition without the rewrite still works. B and BACK are listed for the same reason: the shell
 * claims them first, and the page handles them only as a fallback.
 */
object SettingsKeys {

    fun actionFor(keyCode: Int): PageAction = when (keyCode) {
        PadKeys.DPAD_UP -> PageAction.UP
        PadKeys.DPAD_DOWN -> PageAction.DOWN
        PadKeys.DPAD_LEFT -> PageAction.PREVIOUS_VALUE
        PadKeys.DPAD_RIGHT -> PageAction.NEXT_VALUE
        PadKeys.DPAD_CENTER, PadKeys.ENTER, PadKeys.NUMPAD_ENTER, PadKeys.BUTTON_A -> PageAction.ACTIVATE
        PadKeys.BUTTON_B, PadKeys.BACK -> PageAction.BACK
        PadKeys.BUTTON_L1 -> PageAction.PREVIOUS_PAGE
        PadKeys.BUTTON_R1 -> PageAction.NEXT_PAGE
        else -> PageAction.NONE
    }
}
