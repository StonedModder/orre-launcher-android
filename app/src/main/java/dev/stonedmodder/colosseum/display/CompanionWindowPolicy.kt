package dev.stonedmodder.colosseum.display

/**
 * The window flags every companion window is created with, and the key-forwarding rule that goes
 * with them.
 *
 * **Why this exists.** The panel is a *second screen of a handheld*, not a dialog over a game. On the
 * AYN Thor the lower panel is touch-enabled and sits in the same input group as the pad, so a window
 * there that accepts focus takes the controller away from the game the moment a thumb touches the
 * panel: the game stops receiving d-pad and face buttons, and nothing on either screen explains why.
 * The fix is `FLAG_NOT_FOCUSABLE` — the window still receives `onTouchEvent` (which is how the panel's
 * buttons work) but never becomes the focused window, so the game keeps the pad.
 *
 * **Why the constants are copied instead of imported.** `WindowManager.LayoutParams.FLAG_*` are
 * compile-time constants in the SDK, but importing the class makes this file un-runnable on the JVM,
 * and the whole point is that the flag values and the forwarding rule are asserted by a unit test
 * rather than discovered on a device. The values below are the public SDK values; a test pins them.
 */
object CompanionWindowPolicy {

    /** `WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE` — the panel never takes input focus. */
    const val FLAG_NOT_FOCUSABLE: Int = 0x00000008

    /**
     * `WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL`.
     *
     * Implied by [FLAG_NOT_FOCUSABLE] on every platform this app runs on, and kept only so a log
     * line can name it when a device reports it explicitly.
     */
    const val FLAG_NOT_TOUCH_MODAL: Int = 0x00000020

    /** `WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN` — draw into the panel's real bounds. */
    const val FLAG_LAYOUT_IN_SCREEN: Int = 0x00000100

    /** `WindowManager.LayoutParams.FLAG_SECURE` — carried by the Thor's panel, not set by us. */
    const val FLAG_SECURE: Int = 0x00002000

    /**
     * The flags a companion window gets.
     *
     * Not-focusable is the whole point; `LAYOUT_IN_SCREEN` is here because the panel has its own nav
     * bar and gesture handle and would otherwise lose a strip of a 468 dp-tall screen to them. Note
     * what is deliberately **absent**: `FLAG_LAYOUT_NO_LIMITS` lays a secondary-display window out at
     * the *primary* display's width and clips the overflow, which on a 1240-wide panel is a ~680 px
     * loss that looks like a rendering bug.
     */
    val PANEL_FLAGS: Int = FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN

    /** `KeyEvent.KEYCODE_BACK`. */
    const val KEYCODE_BACK: Int = 4

    /**
     * [base] with the panel's flags added.
     *
     * Used instead of a bare `addFlags` so the exact bit pattern is a tested value rather than a
     * literal at each call site — the two hosts (a `Presentation` and [CompanionActivity]) must agree,
     * or touching one of them steals the pad and the other does not.
     */
    fun apply(base: Int = 0): Int = base or PANEL_FLAGS

    /**
     * True when a window with [flags] would take input focus, i.e. when the pad could be pulled off
     * the game. False is the state the panel must be in.
     */
    fun takesGamepadFocus(flags: Int): Boolean = (flags and FLAG_NOT_FOCUSABLE) == 0

    /**
     * Whether a key that reached the panel should be handed to the host window.
     *
     * A not-focusable window should receive no keys at all, but the platform does deliver them in
     * three cases this app cannot rule out: the frame between the window being added and the flag
     * taking effect, a vendor ROM that ignores the flag, and a key that arrived while the panel was
     * briefly the only window on its display. Swallowing those would make the pad appear dead, so
     * they are forwarded to the host — **except Back**, which the panel uses as its own "close the
     * menu" gesture and which must never be forwarded as a game command (a stray Back on the panel
     * would otherwise reach the game and quit it).
     *
     * [hostAlive] is passed rather than assumed: forwarding into a finishing activity is what turns
     * a stray key into a `BadTokenException` in a log nobody reads.
     */
    fun forwardsKey(keyCode: Int, hostAlive: Boolean): Boolean =
        hostAlive && keyCode != KEYCODE_BACK

    /** Flag names for a log line, in bit order. Unknown bits are printed as hex. */
    fun describe(flags: Int): String {
        val names = buildList {
            if (flags and FLAG_NOT_FOCUSABLE != 0) add("NOT_FOCUSABLE")
            if (flags and FLAG_NOT_TOUCH_MODAL != 0) add("NOT_TOUCH_MODAL")
            if (flags and FLAG_LAYOUT_IN_SCREEN != 0) add("LAYOUT_IN_SCREEN")
            if (flags and FLAG_SECURE != 0) add("SECURE")
        }
        val unknown = flags and (FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL or
            FLAG_LAYOUT_IN_SCREEN or FLAG_SECURE).inv()
        return buildString {
            append(names.joinToString(prefix = "[", separator = ",", postfix = "]"))
            if (unknown != 0) append("+0x").append(Integer.toHexString(unknown))
        }
    }
}
