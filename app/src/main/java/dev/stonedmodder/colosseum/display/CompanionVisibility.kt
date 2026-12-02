package dev.stonedmodder.colosseum.display

import dev.stonedmodder.colosseum.core.SecondScreenMode

/**
 * A short-lived claim that a panel activity was just started for a display.
 *
 * `CompanionActivity.isLiveOn` only becomes true once the activity's `onCreate` has run, which is
 * after `startActivity` returns. The launcher's controller and the keeper can both decide to show
 * the panel within the same frame (the controller hands over as the launcher stops, the keeper
 * notices the same stop), and without a claim both would launch one and the player would get two
 * windows fighting over the display. A claim is recorded when the intent is built, cleared when the
 * activity registers itself, and expires on its own so a launch that never arrives cannot make the
 * keeper wait forever.
 *
 * Pure and clock-injected so the expiry is asserted on the JVM.
 */
class PanelClaim(private val ttlMillis: Long = 2_000L) {

    private var claimedAt: Long? = null

    /** Record that a panel was just launched. */
    fun claim(nowMillis: Long) {
        claimedAt = nowMillis
    }

    /** The activity is live: no claim is needed any more. */
    fun clear() {
        claimedAt = null
    }

    /** True while a launch is in flight and has not yet produced an activity. */
    fun isClaimed(nowMillis: Long): Boolean {
        val at = claimedAt ?: return false
        val age = nowMillis - at
        return age >= 0 && age < ttlMillis
    }
}

/**
 * What the process-level guardian should do about the companion window right now.
 *
 * Ordered from "the player is owed a panel" to "there is nothing to draw on": only [SHOW] means
 * nobody owns the second screen and the keeper must put the panel back. Every other value is a
 * *reason* the panel is legitimately absent, which is what makes the decision loggable and
 * testable instead of a bare boolean.
 */
enum class CompanionPresence {
    /** A game is running, the display is there, and no window is on it: put the panel back. */
    SHOW,

    /** The launcher window is in front: its `SecondScreenController` owns the panel (dialog). */
    LAUNCHER_OWNS,

    /** The second screen is switched off in settings. The player asked for a dark panel. */
    MODE_OFF,

    /** No usable second display is attached right now (hot-plug in flight, Thor toggle off). */
    NO_DISPLAY,

    /** The player hid the panel by hand; only an explicit reopen clears this. */
    DISMISSED;

    /** True only for [SHOW]: nobody else owns the panel and a display is available. */
    val wantsPanel: Boolean get() = this == SHOW

    /** True when the panel is absent because of the player's own choice, not a failure. */
    val playerChoice: Boolean get() = this == DISMISSED || this == MODE_OFF
}

/**
 * The one question the keeper asks: should the companion be on screen?
 *
 * This is the re-open decision, and it is deliberately a pure function of four facts rather than a
 * tangle of lifecycle callbacks:
 *
 *  - [gameRunning] — while the launcher is in front its controller draws the panel as a dialog; the
 *    keeper only acts once the game's own activity has pushed the launcher into the background.
 *  - [displayPresent] — a hot-plug is a normal event on the Thor (the "dual screen" toggle removes
 *    and re-adds the panel), so an absent display is a state to wait out, never an error.
 *  - [userDismissed] — an explicit hide must survive display events and state changes, otherwise
 *    the panel fights the player. It is cleared by an explicit reopen, by the next game, and by
 *    switching the second screen back on, so a hide can never silence the panel forever.
 *  - [mode] — `SecondScreenMode.OFF` beats everything, exactly as it does in
 *    [SecondScreenPolicy.shouldShow].
 *
 * Precedence is part of the contract: mode first (the player's strongest "no"), then hardware,
 * then an explicit dismissal, then ownership. Tests pin the order because two of these reasons can
 * be true at once and the log line must name the one that actually decided.
 */
object CompanionVisibility {

    /** Should the companion be showing, and if not, why not? */
    fun shouldShow(
        gameRunning: Boolean,
        displayPresent: Boolean,
        userDismissed: Boolean,
        mode: SecondScreenMode = SecondScreenMode.COMPANION
    ): CompanionPresence = when {
        mode == SecondScreenMode.OFF -> CompanionPresence.MODE_OFF
        !displayPresent -> CompanionPresence.NO_DISPLAY
        userDismissed -> CompanionPresence.DISMISSED
        !gameRunning -> CompanionPresence.LAUNCHER_OWNS
        else -> CompanionPresence.SHOW
    }

    /** Short phrase for the log and the launcher's status line. */
    fun describe(presence: CompanionPresence): String = when (presence) {
        CompanionPresence.SHOW -> "showing"
        CompanionPresence.LAUNCHER_OWNS -> "owned by the launcher window"
        CompanionPresence.MODE_OFF -> "off in settings"
        CompanionPresence.NO_DISPLAY -> "no second display"
        CompanionPresence.DISMISSED -> "hidden by the player"
    }
}

/**
 * Bounds the automatic relaunch so a panel that cannot stay up does not spin the window manager.
 *
 * The keeper relaunches on its own: when the game starts, when a display is plugged back in, and
 * when the panel activity finishes. The last one is the dangerous case — a display that is
 * disappearing while the panel is being recreated can produce a launch, an immediate finish, and
 * another launch, at frame rate. The gate allows at most [maxAttempts] launches inside
 * [windowMillis] with at least [minGapMillis] between them; anything beyond that is logged and
 * dropped until the window rolls over or a display event resets it.
 *
 * Pure and clock-injected (a `now` in elapsed milliseconds) so the behaviour is asserted on the JVM
 * rather than reproduced by hand on a handheld.
 */
class CompanionLaunchGate(
    private val windowMillis: Long = 30_000L,
    private val minGapMillis: Long = 1_500L,
    private val maxAttempts: Int = 4
) {
    private var attempts = 0
    private var windowStart = 0L
    private var lastAttempt = 0L
    private var everAttempted = false

    /** True when another launch may be made at [nowMillis]. */
    fun allow(nowMillis: Long): Boolean {
        if (!everAttempted) return true
        if (nowMillis - windowStart >= windowMillis) return true
        if (nowMillis - lastAttempt < minGapMillis) return false
        return attempts < maxAttempts
    }

    /** Record a launch that was attempted at [nowMillis], successful or not. */
    fun record(nowMillis: Long) {
        if (!everAttempted || nowMillis - windowStart >= windowMillis) {
            windowStart = nowMillis
            attempts = 0
        }
        attempts += 1
        lastAttempt = nowMillis
        everAttempted = true
    }

    /** Forget every attempt: the next launch is allowed immediately. Called on display events. */
    fun reset() {
        attempts = 0
        windowStart = 0L
        lastAttempt = 0L
        everAttempted = false
    }
}
