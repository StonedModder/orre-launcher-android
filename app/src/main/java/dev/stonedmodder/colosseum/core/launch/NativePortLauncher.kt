/*
 * Starting the native port.
 *
 * The decision — is there a disc, is there a core, does the core accept this disc, did the start
 * happen — is pure data so it can be asserted on the JVM. Only [AndroidNativePortStarter] touches
 * Android, and it does nothing but build one intent for [GameActivity].
 */

package dev.stonedmodder.colosseum.core.launch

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
}

/**
 * [NativePortStarter] over [Context.startActivity].
 *
 * Before the activity starts it writes the player's settings to the file the core reads. This is
 * the only channel there is: the app cannot export environment variables into SDL's process
 * (measured — `COLO_COMPANION` never arrived), and `SdlGameActivity.getArguments()` passes nothing.
 * Writing here, on every launch, is what makes a settings change reach the game.
 */
class AndroidNativePortStarter(
    private val context: Context,
    private val settings: SettingsChannel? = SettingsChannel(context.filesDir)
) : NativePortStarter {
    override fun start(core: NativeCore.Installed, discPath: String) {
        // A failure to write must not stop the game: the core then runs on whatever it read last,
        // which is the previous settings rather than nothing.
        runCatching { settings?.write(settings.read()) }
        val intent = Intent(context, SdlGameActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // SdlGameActivity is SDL's own activity: it loads libsms_port.so and calls SDL_main on
            // its thread. The port finds the disc in the app's internal storage (host/android_main.c),
            // so there is nothing to pass — the GameActivity extras belong to the Compose preview.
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
}
