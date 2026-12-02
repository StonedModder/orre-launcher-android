package dev.stonedmodder.colosseum.display

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the app's own menu is open on the companion panel.
 *
 * **Why the panel needs a mode of its own.** The design rule for a second screen is that it is a
 * companion during play and the *app's menu* when the app has one open — never a mirror, never a
 * placeholder, and never a screen that only ever shows menus. This app has no full-screen modal on
 * the top screen while a game runs, so "the app's menu" is the panel itself: opening it takes the
 * panel over, and the game's own picture on the top screen stays whole and unobstructed.
 *
 * **Why it is process-wide and not activity state.** The panel is drawn by three different owners
 * over one session — a `Presentation` while the launcher is in front, [CompanionActivity] after the
 * handover, and the same composable as a wide-layout pane — and the menu must not vanish because the
 * window that happened to be showing it was replaced. [CompanionActivity]'s statics already work this
 * way for the same reason.
 *
 * **It is not the game's pause.** Nothing here tells the native port to stop; the panel is an
 * overlay on a second screen and cannot pause another process's game. It is the launcher's menu,
 * shown where there is room for it. That distinction is why the face says "Menu", not "Paused", on
 * the button and why the panel's own copy never claims the game has stopped.
 *
 * All accessors are main-thread in practice (they are driven from composition and from the
 * controller); the flow itself is safe to read from anywhere.
 */
object CompanionPause {

    private val state = CompanionPauseState()

    /** True while the app's menu owns the panel. */
    val paused: StateFlow<Boolean> = state.paused

    /** Open the menu: the panel stops showing live content until [close]. */
    fun open() = state.open()

    /** Leave the menu: the panel goes back to live companion content. */
    fun close() = state.close()

    /** Open when closed, close when open. */
    fun toggle() = state.toggle()

    /** Explicit setter, for a host that knows the state rather than the transition. */
    fun set(paused: Boolean) = state.set(paused)

    /** True right now, without collecting. */
    fun isPaused(): Boolean = state.paused.value

    /** Forget any open menu: called when a game ends, so the next session starts on live content. */
    fun reset() = state.set(false)
}

/**
 * The observable behind [CompanionPause], split out so the transitions are unit-testable.
 *
 * Deliberately tiny and free of Android: the interesting behaviour is "a game ending clears the
 * menu" and "a toggle is idempotent in both directions", both of which are pure state.
 */
class CompanionPauseState {

    private val _paused = MutableStateFlow(false)

    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    fun open() {
        _paused.value = true
    }

    fun close() {
        _paused.value = false
    }

    fun toggle() {
        _paused.value = !_paused.value
    }

    fun set(paused: Boolean) {
        _paused.value = paused
    }
}
