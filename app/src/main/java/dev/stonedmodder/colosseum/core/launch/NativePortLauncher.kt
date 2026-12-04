/*
 * Starting the native port.
 *
 * The decision — is there a disc, is there a core, does the core accept this disc, did the start
 * happen — is pure data so it can be asserted on the JVM. Only [AndroidNativePortStarter] touches
 * Android, and it does nothing but build one intent for [GameActivity].
 */

package dev.stonedmodder.colosseum.core.launch

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import dev.stonedmodder.colosseum.SdlGameActivity
import dev.stonedmodder.colosseum.core.settings.SettingsChannel
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.disc.CoreDiscPlacement
import dev.stonedmodder.colosseum.core.disc.CoreDiscPlacementException

/** A start that did not happen, with a line the player can read. */
class PortLaunchException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Starts the activity that hosts the native port. Injectable so launch decisions stay testable. */
fun interface NativePortStarter {
    /**
     * @param discPath absolute path of the verified staged copy — what the port's `fopen` gets.
     *   Never a content URI: the native side has no way to resolve one.
     */
    @Throws(PortLaunchException::class)
    fun start(core: NativeCore.Installed, discPath: String)
}

/**
 * Decides whether the native port can start, and says exactly why when it cannot.
 *
 * No emulator is involved at any point. A missing core is reported with the same sentence the
 * rest of the app uses, and a core that names a different disc is refused before the activity is
 * started — so a mismatch can never turn into a confusing crash inside the port.
 *
 * The port opens the disc with `fopen`, so only a staged copy can start it. A disc that has been
 * inspected but not copied yet is refused with its own route rather than handing the port a URI it
 * cannot use.
 */
class NativePortLauncher(private val starter: NativePortStarter) {

    fun launch(disc: DiscInfo?, staged: StagedDisc?, core: NativeCore): LaunchResult {
        if (disc == null) {
            return LaunchResult(
                ok = false,
                route = "no-disc",
                message = "Choose your disc image first, then play."
            )
        }
        if (!disc.supported) {
            return LaunchResult(
                ok = false,
                route = "disc-unsupported",
                message = disc.note ?: "This disc image cannot be played as it is."
            )
        }
        if (staged == null) {
            return LaunchResult(
                ok = false,
                route = "disc-not-staged",
                message = "The disc image has not been copied into the app yet, so the port has no " +
                    "file to open. Copy the disc, then play."
            )
        }
        if (!staged.intact()) {
            return LaunchResult(
                ok = false,
                route = "staged-missing",
                message = "The app's copy of the disc is missing or a different size, so it cannot " +
                    "be opened. Copy the disc again."
            )
        }
        val installed = when (core) {
            is NativeCore.Missing -> return LaunchResult(
                ok = false,
                route = "core-missing",
                message = NativeCoreMessages.missing(core)
            )
            is NativeCore.Installed -> core
        }
        if (!installed.accepts(disc.gameId)) {
            return LaunchResult(
                ok = false,
                route = "core-mismatch",
                message = NativeCoreMessages.mismatch(installed, disc.gameId)
            )
        }
        return try {
            starter.start(installed, staged.path)
            LaunchResult(
                ok = true,
                route = "native-core",
                message = "Starting the native port (build ${installed.buildId})."
            )
        } catch (failure: PortLaunchException) {
            LaunchResult(
                ok = false,
                route = "launch-failed",
                message = "The native port could not be started. Try again, or reinstall the port build."
            )
        } catch (_: RuntimeException) {
            LaunchResult(
                ok = false,
                route = "launch-failed",
                message = "The native port could not be started. Try again, or reinstall the port build."
            )
        }
    }

    /**
     * Watches for the game window, when the starter can be watched.
     *
     * Null means the starter is a plain [NativePortStarter] (a JVM test, or a platform with no
     * lifecycle callbacks at all): the caller must then treat the start as unproven rather than
     * pretending it worked. The call is bounded by the watchdog's own timeout and never throws.
     */
    suspend fun awaitWindow(): LaunchVerification? =
        (starter as? WindowVerifyingStarter)?.awaitGameWindow()

    /**
     * The result of a start that has been watched, with the evidence folded into `message`.
     *
     * Kept here, beside the refusals, so every route the launcher can emit is written down in one
     * file. `message` is the only place these outcomes may differ to a player: [LaunchResult] itself
     * is a model shared with the UI and the companion panel, so its shape does not change.
     */
    fun watched(buildId: String, gameId: String?, verification: LaunchVerification): LaunchResult {
        val disc = gameId ?: "unknown disc"
        return when (verification.outcome) {
            LaunchOutcome.VERIFIED -> LaunchResult(
                ok = true,
                route = LaunchRoute.GAME_VERIFIED,
                message = "Started the native port (build $buildId); the game window appeared after " +
                    "${formatSeconds(verification.waitedMillis)}."
            )
            LaunchOutcome.DIED_ON_START -> LaunchResult(
                ok = false,
                route = LaunchRoute.GAME_DIED_ON_START,
                message = "The game closed as soon as it started (build $buildId, disc $disc). " +
                    "The native boot exited before the window stayed up — often a missing or " +
                    "unreadable disc.iso, or a core that will not load on this device. Open " +
                    "Diagnostics, send a report, and try copying the disc again."
            )
            LaunchOutcome.NO_WINDOW -> LaunchResult(
                ok = false,
                route = LaunchRoute.GAME_NO_WINDOW,
                message = "The native port (build $buildId) was started for $disc, but no game window " +
                    "appeared within ${verification.timeoutSeconds} seconds. The core may have failed " +
                    "to load, or the disc copy may be unreadable — the log says how far it got."
            )
            LaunchOutcome.UNVERIFIED -> LaunchResult(
                ok = true,
                route = LaunchRoute.GAME_UNVERIFIED,
                message = "Started the native port (build $buildId). This build cannot confirm that " +
                    "the game window appeared (${verification.detail.ifBlank { "no window observer" }})."
            )
        }
    }

    /** One decimal place, without touching the default locale (a `,` decimal would read as a list). */
    private fun formatSeconds(millis: Long): String {
        val tenths = (millis.coerceAtLeast(0) + 50) / 100
        return "${tenths / 10}.${tenths % 10} s"
    }
}

/**
 * [NativePortStarter] over [Context.startActivity], and the only thing that can say whether the
 * start produced a window.
 *
 * Before the activity starts it writes the player's settings to the file the core reads. This is
 * the only channel there is: the app cannot export environment variables into SDL's process
 * (measured — `COLO_COMPANION` never arrived), and `SdlGameActivity.getArguments()` passes nothing.
 * Writing here, on every launch, is what makes a settings change reach the game.
 *
 * `startActivity` returning is not evidence: the activity can be created and destroyed before it
 * resumes. [GameWindowObserver] is registered on the Application (both activities share this
 * process) and [awaitGameWindow] watches it through [LaunchWatchdog]. When there is no Application
 * — a JVM test, or a `Context` that is not the app — the observer is not installed and
 * [awaitGameWindow] reports [LaunchOutcome.UNVERIFIED] rather than pretending.
 */
class AndroidNativePortStarter(
    private val context: Context,
    private val settings: SettingsChannel? = SettingsChannel(context.filesDir),
    private val watchdog: LaunchWatchdog = LaunchWatchdog(),
    private val observer: GameWindowObserver? =
        (context.applicationContext as? Application)?.let { GameWindowObserver.install(it) }
) : WindowVerifyingStarter {
    override fun start(core: NativeCore.Installed, discPath: String) {
        // A failure to write must not stop the game: the core then runs on whatever it read last,
        // which is the previous settings rather than nothing.
        runCatching { settings?.write(settings.read()) }

        // The core opens files/disc.iso (colo_android_disc). The stager wrote files/discs/<name>.iso.
        // Without this step those two never meet and SDL_main returns in ~100 ms on a fresh install.
        val staged = java.io.File(discPath)
        val placed = try {
            CoreDiscPlacement.ensure(staged, context.filesDir)
        } catch (error: CoreDiscPlacementException) {
            throw PortLaunchException(error.message ?: "The disc could not be prepared for the game.", error)
        }
        // Belt and suspenders: colo_android_disc() prefers COLO_DISC over the default name. Setting
        // it in this process is enough — SdlGameActivity runs in-process, and getenv sees it.
        runCatching {
            android.system.Os.setenv("COLO_DISC", placed.absolutePath, true)
        }

        // Forget the last session before the new one, so a game that resumed last time cannot vouch
        // for a start that never produced a window.
        observer?.reset()
        val intent = Intent(context, SdlGameActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // SdlGameActivity is SDL's own activity: it loads libsms_port.so and calls SDL_main on
            // its thread. The disc is now at files/disc.iso (and COLO_DISC); nothing else to pass.
        }
        try {
            context.startActivity(intent)
        } catch (missing: ActivityNotFoundException) {
            throw PortLaunchException("The game activity is not declared in this build.", missing)
        } catch (refused: SecurityException) {
            throw PortLaunchException("Android refused to start the game activity.", refused)
        } catch (failed: RuntimeException) {
            throw PortLaunchException("Android could not start the game activity.", failed)
        }
    }

    override suspend fun awaitGameWindow(): LaunchVerification {
        val probe = observer
            ?: return LaunchVerification.unavailable(
                timeoutSeconds = watchdog.timeoutSeconds,
                detail = "no Application to register ActivityLifecycleCallbacks on"
            )
        return watchdog.await(probe)
    }
}
