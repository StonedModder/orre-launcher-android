package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.core.CompanionCommand

/**
 * Which of the panel's two jobs it is doing right now.
 *
 * A dual-screen handheld gets one window per display, so the second screen has to serve both roles
 * from the same window: live companion content during play, and the app's own menu when that menu is
 * open. Two window types for one display race over which is attached, and the one that is not
 * currently attached is the one nobody remembers to update — which is exactly where a stale
 * screenshot lives.
 *
 * This is the whole visibility policy of the panel, in one pure function, because it is the rule the
 * player notices: a panel that shows the menu during play looks unused, and a panel that shows the
 * party while the menu is open means the menu has nowhere to go but over the game.
 */
enum class CompanionPanelRole {

    /** A game is running and no menu is open: the panel shows live content from the port. */
    COMPANION,

    /** The app's menu is open while a game runs: it takes the panel over. */
    PAUSED,

    /** No game is running: the panel is the launcher's face (status, saves, log). */
    BROWSE;

    /** True while the panel is showing live in-game content rather than a menu. */
    val showsLiveContent: Boolean get() = this == COMPANION

    /** True while the menu owns the panel. */
    val showsMenu: Boolean get() = this == PAUSED
}

/**
 * The role for the current state.
 *
 * Deliberate asymmetries, both of which a test pins:
 *
 *  - **The menu only takes over while a game runs.** Opening it from the launcher must not replace
 *    the launcher's own faces with a pause menu for a game that is not running; there the top screen
 *    already is the menu.
 *  - **A pause flag left set cannot blank the launcher.** If the game ends while the menu is open,
 *    [BROWSE] wins and the panel returns to its normal faces — the flag is also cleared on that
 *    transition, but the role must not depend on the cleanup having run.
 */
fun companionPanelRole(gameRunning: Boolean, paused: Boolean): CompanionPanelRole = when {
    !gameRunning -> CompanionPanelRole.BROWSE
    paused -> CompanionPanelRole.PAUSED
    else -> CompanionPanelRole.COMPANION
}

/**
 * What a press on the panel's menu can mean.
 *
 * A separate type from [CompanionCommand] because two of these are *panel-local* (open and close the
 * menu on this screen) and have no meaning to the main window: the launcher is stopped while a game
 * runs, so a "close the menu" command sent through the hub would be delivered to nobody and the panel
 * would sit on its menu forever.
 */
enum class CompanionPauseAction {

    /** The player pressed "Menu" on the live face. */
    OPEN_MENU,

    /** The player pressed "Resume" in the menu. */
    RESUME,

    /** Back up the saves while playing. */
    SAVES,

    /** Open the launcher's settings on the top screen. */
    SETTINGS,

    /** The player says the session is over. */
    END_SESSION;

    /** True for the two actions that only change which face this panel shows. */
    val panelLocal: Boolean get() = this == OPEN_MENU || this == RESUME
}

/**
 * The command a menu action sends to the main window, or null when the action stays on the panel.
 *
 * Kept pure so the mapping is asserted: an action wired to the wrong command is invisible in a
 * screenshot and only shows up as "the button does something else".
 */
fun pauseActionCommand(action: CompanionPauseAction): CompanionCommand? = when (action) {
    CompanionPauseAction.OPEN_MENU, CompanionPauseAction.RESUME -> null
    CompanionPauseAction.SAVES -> CompanionCommand.OPEN_SAVES
    CompanionPauseAction.SETTINGS -> CompanionCommand.OPEN_SETTINGS
    CompanionPauseAction.END_SESSION -> CompanionCommand.GAME_STOPPED
}
