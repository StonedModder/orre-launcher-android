package dev.stonedmodder.colosseum.ui.nav

import android.view.KeyEvent

/** What the shell does with a button before any screen sees it. */
enum class ShellCommand {
    /** B on a pad, Back on the device. */
    BACK,

    /** Start on a pad: the settings hub, from wherever the player is. */
    OPEN_SETTINGS
}

/**
 * The shell's share of the gamepad, decided in one place.
 *
 * The rule this file exists to satisfy: **route buttons centrally, not only on the focused item.**
 * A modifier on each card can handle A, because A means "activate the thing I am on" and there is
 * always a focused thing. B and Start have no such target — Start must open Settings from a list,
 * from a text field, from a page with nothing focused at all — so they are claimed by the activity
 * in `dispatchKeyEvent`, before the view hierarchy and before any screen's own key handler.
 *
 * Everything here is a pure function of `(keyCode, action)` so the mapping is unit-testable off a
 * device; the activity is the only caller and it only has to translate the answer into navigator
 * calls.
 */
object ShellKeys {

    /** The buttons the shell claims. Everything else is left to the focused control. */
    private val shellButtons = setOf(
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_START
    )

    /**
     * The command [keyCode] carries on [action], or null when the shell does not act on this edge.
     *
     * Back is taken on ACTION_UP, which is where the platform itself acts on it: taking the down
     * edge as well would double-fire on a pad that reports both, and taking only the down edge
     * would swallow a press the platform still expects to see the end of.
     */
    fun commandFor(keyCode: Int, action: Int, repeatCount: Int = 0): ShellCommand? = when {
        action == KeyEvent.ACTION_UP &&
            (keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BACK) -> ShellCommand.BACK

        // A held Start repeats; only the first press opens the hub.
        action == KeyEvent.ACTION_DOWN && repeatCount == 0 &&
            keyCode == KeyEvent.KEYCODE_BUTTON_START -> ShellCommand.OPEN_SETTINGS

        else -> null
    }

    /** True for the keys the shell arbitrates, so the activity knows not to hand them on blindly. */
    fun isShellButton(keyCode: Int): Boolean = keyCode in shellButtons

    /**
     * A pad button that means "the key the platform already understands", or null.
     *
     * `KEYCODE_BUTTON_A` is not something Compose's `clickable` listens for — it activates on
     * `DPAD_CENTER` and `ENTER`. Rather than reimplement activation per screen (which is how one
     * screen ends up with A working and another without), the activity rewrites A into
     * `DPAD_CENTER` and re-dispatches it, so every focusable control in the app gets pad activation
     * from the platform's own code path.
     */
    fun confirmTranslation(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER
        else -> null
    }

    /**
     * A direction key the shell passes straight through to focus traversal, or null.
     *
     * Listed rather than inferred so the intent is explicit: the d-pad and both sticks' synthetic
     * hat keys move focus through Compose, and the shell must never consume them — that is the one
     * job it delegates entirely.
     */
    fun isDirection(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER -> true

        else -> false
    }
}

/**
 * The bridge between the activity and the composition.
 *
 * The activity dispatches keys; the navigator that can act on them lives in the composition. This
 * holder is the seam: the shell installs its handler in a `DisposableEffect` and clears it on
 * dispose, and the activity calls [dispatch] from `dispatchKeyEvent` at any time — including before
 * the first frame, when there is no handler and every command honestly reports "not handled".
 */
class ShellKeyRouter {

    @Volatile
    private var handler: ((ShellCommand) -> Boolean)? = null

    fun install(handler: (ShellCommand) -> Boolean) {
        this.handler = handler
    }

    fun clear() {
        handler = null
    }

    /** True when the shell acted on [command] and the key must not reach the screens. */
    fun dispatch(command: ShellCommand): Boolean = handler?.invoke(command) ?: false
}
