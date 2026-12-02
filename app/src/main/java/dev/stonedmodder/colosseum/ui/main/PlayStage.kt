package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore

/**
 * The one state the Play screen is in.
 *
 * Play is the app's core surface, and every one of its states has a different next step: pick a
 * disc, replace a rejected one, copy the disc the port will open, install the core, start the
 * port, or — once it is running — get out of the way. Encoding that as a single ordered value
 * (rather than a pile of `when` branches over five nullable fields) is what keeps the card, the
 * button label and the explanation from ever disagreeing with each other.
 *
 * The order below is the order the states are reached in, and [playStage] resolves them with the
 * first rule that matches, so a later state can never mask an earlier one.
 */
enum class PlayStage {

    /** Nothing chosen yet. The only useful action is Android's file picker. */
    NO_DISC,

    /** A file was chosen and read, but it is not a disc this app can play. */
    DISC_REJECTED,

    /** A supported disc, not yet copied into app storage — the port opens a path, not a URI. */
    DISC_READY,

    /** The disc is ready, but there is no core to start it (or the core was built for another disc). */
    CORE_MISSING,

    /** Disc, copy and core all check out. Play is the next step. */
    READY,

    /** Play was pressed and the launcher is waiting for the game surface to take over. */
    LAUNCHING,

    /** The native port is up. The launcher is a control panel again, not a launcher. */
    RUNNING
}

/**
 * The single action the Play screen offers in a given stage.
 *
 * One value, not a label plus a lambda, so the card, the gamepad handler and the unit tests all
 * read the same decision. [PlayScreen] maps a kind to the matching [UIActions] callback.
 */
enum class PlayActionKind {
    PICK_DISC,
    COPY_DISC,
    CANCEL_COPY,
    INSTALL_CORE,
    CHECK_AGAIN,
    PLAY,
    BACKUP_SAVES
}

/** The stage's primary action: what the big button says and which callback it runs. */
data class PlayPrimary(
    val kind: PlayActionKind,
    val label: String,
    /** One line under the button that says what pressing it will do. */
    val hint: String
)

/**
 * The stage for [state], given whether the player has just pressed Play.
 *
 * [launching] is UI-local because the launcher cannot see the port's process: the repository
 * reports `gameRunning` only once the activity has been started, and a failed start never reports
 * at all. The Play screen therefore keeps its own short-lived "we asked" flag and drops it when
 * [LauncherState.gameRunning] arrives or after a timeout (see `PlayScreen`).
 */
fun playStage(state: LauncherState, launching: Boolean = false): PlayStage {
    if (state.gameRunning) return PlayStage.RUNNING
    val disc = state.disc ?: return PlayStage.NO_DISC
    if (!disc.supported) return PlayStage.DISC_REJECTED
    if (state.staged == null) return PlayStage.DISC_READY
    val core = state.nativeCore as? NativeCore.Installed
        ?: return PlayStage.CORE_MISSING
    if (!core.accepts(disc.gameId)) return PlayStage.CORE_MISSING
    if (launching) return PlayStage.LAUNCHING
    return PlayStage.READY
}

/**
 * The primary action for [stage].
 *
 * Every stage gets an enabled, focusable button: a disabled button cannot be reached or activated
 * with a gamepad's A, and "Play is unreachable" is the one thing the core surface must never do.
 * Where the next step is not Play (a disc to copy, a core to install) the button performs that
 * step instead of sitting greyed out with an explanation.
 */
fun primaryAction(stage: PlayStage, state: LauncherState): PlayPrimary = when (stage) {
    PlayStage.NO_DISC -> PlayPrimary(
        kind = PlayActionKind.PICK_DISC,
        label = "Choose disc image",
        hint = "Opens Android's file picker. The file stays where it is; the app gets read access to that one file."
    )

    PlayStage.DISC_REJECTED -> PlayPrimary(
        kind = PlayActionKind.PICK_DISC,
        label = "Choose another file",
        hint = "The reason this image was refused is on the disc card. Pick the file described there."
    )

    PlayStage.DISC_READY -> if (state.task.running) {
        PlayPrimary(
            kind = PlayActionKind.CANCEL_COPY,
            label = "Stop copying",
            hint = "The partial copy is removed. Nothing else is touched, and the copy can be started again."
        )
    } else {
        PlayPrimary(
            kind = PlayActionKind.COPY_DISC,
            label = "Copy the disc",
            hint = "Writes a checked copy into app storage — the native port opens a file, not a document URI."
        )
    }

    PlayStage.CORE_MISSING -> {
        val installed = state.nativeCore as? NativeCore.Installed
        if (installed != null) {
            PlayPrimary(
                kind = PlayActionKind.INSTALL_CORE,
                label = "Install a core for this disc",
                hint = "This core was built for ${installed.discId ?: "an unnamed disc"}; Play needs one built for the disc you chose."
            )
        } else {
            PlayPrimary(
                kind = PlayActionKind.INSTALL_CORE,
                label = "Install native core",
                hint = "Pick the port's .so or its .zip. The library and its port.json are checked before anything is copied."
            )
        }
    }

    PlayStage.READY -> PlayPrimary(
        kind = PlayActionKind.PLAY,
        label = "Play",
        hint = "Starts the native port with this disc. Saves and textures stay where they are."
    )

    PlayStage.LAUNCHING -> PlayPrimary(
        kind = PlayActionKind.CHECK_AGAIN,
        label = "Check again",
        hint = "If the game did not appear, this re-reads the launcher's state and the activity log says why."
    )

    PlayStage.RUNNING -> PlayPrimary(
        kind = PlayActionKind.BACKUP_SAVES,
        label = "Back up saves",
        hint = "A dated zip of the memory card, taken while the game is running."
    )
}

/**
 * Android key codes the launcher treats as "A".
 *
 * Compose's `clickable` answers D-pad centre and Enter, but a gamepad's A arrives as
 * `KEYCODE_BUTTON_A`, which nothing in the framework maps to a click. They are spelled out here
 * instead of imported from `android.view.KeyEvent` so the mapping can be unit-tested on the JVM,
 * where the Android framework classes are stubs.
 */
object PlayKeys {
    /** `KeyEvent.KEYCODE_BUTTON_A` */
    const val BUTTON_A = 96

    /** `KeyEvent.KEYCODE_DPAD_CENTER` */
    const val DPAD_CENTER = 23

    /** `KeyEvent.KEYCODE_ENTER` */
    const val ENTER = 66

    /** `KeyEvent.KEYCODE_NUMPAD_ENTER` */
    const val NUMPAD_ENTER = 160
}

/** True for the key codes that mean "activate the focused control" on this device. */
fun isPrimaryActivationKey(keyCode: Int): Boolean = when (keyCode) {
    PlayKeys.BUTTON_A,
    PlayKeys.DPAD_CENTER,
    PlayKeys.ENTER,
    PlayKeys.NUMPAD_ENTER -> true
    else -> false
}

/**
 * How long the Play screen shows [PlayStage.LAUNCHING] before it admits it does not know.
 *
 * Starting the port is a `startActivity` plus a library load; a couple of seconds is normal. The
 * flag is not allowed to outlive a failed start, because a card stuck on "Starting…" is worse than
 * no feedback at all.
 */
const val LAUNCHING_TIMEOUT_MILLIS = 8_000L
