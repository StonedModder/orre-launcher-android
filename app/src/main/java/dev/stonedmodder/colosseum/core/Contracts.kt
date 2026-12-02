package dev.stonedmodder.colosseum.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import dev.stonedmodder.colosseum.core.install.InstallOutcome

/**
 * The one facade the UI and the second-screen panel talk to.
 *
 * Everything here is safe to call from any coroutine scope: implementations do their own
 * dispatching and never block the caller. Public methods take content URIs as strings so the
 * whole contract stays JVM-testable without Robolectric.
 */
interface LauncherRepository {

    val state: StateFlow<LauncherState>

    /** Re-read disc, textures, saves, storage and the installed native core. */
    suspend fun refresh()

    /**
     * Take a persistable read grant on [uri], inspect the image, and stage a verified copy in app
     * storage for the native port.
     */
    suspend fun pickDisc(uri: String)

    /**
     * Copy the disc already chosen into app storage again.
     *
     * The port opens a path, so a disc that was inspected but could not be copied (cancelled, out
     * of space, provider disconnected) cannot be played until this succeeds.
     */
    suspend fun stageDisc()

    /** Stop a disc copy that is running. The old copy, if any, is left alone. */
    fun cancelDiscStaging()

    /** Delete the staged copy without forgetting the disc. */
    suspend fun removeStagedDisc()

    suspend fun forgetDisc()

    /** Start the native port with the chosen disc. */
    suspend fun launch(): LaunchResult

    // Native core ------------------------------------------------------------

    /**
     * Verifies the core at [uri] (a `.zip` holding `libsms_port.so`, or the library itself) and
     * installs it as the active core. The returned refusal is already a player-facing sentence.
     */
    suspend fun installNativeCore(uri: String): InstallOutcome

    /** Makes an already-installed core the one Play starts. */
    suspend fun activateNativeCore(id: String): Boolean

    /** Deletes an installed core. Returns false when it was already gone. */
    suspend fun removeNativeCore(id: String): Boolean

    /**
     * The player says the game is over.
     *
     * Android gives a launcher no reliable way to observe another app's process, so the playing
     * state is bounded by this call rather than guessed from activity lifecycle events.
     */
    fun gameStopped()

    suspend fun updateSettings(transform: (Settings) -> Settings)

    // Textures ---------------------------------------------------------------

    suspend fun installTextures()

    fun cancelTextures()

    suspend fun removeTextures()

    /** Turns the installed texture pack on or off without deleting it. */
    suspend fun setTexturesEnabled(enabled: Boolean)

    // Saves ------------------------------------------------------------------

    suspend fun importSaves(uris: List<String>)

    /** Write one save out through SAF. Returns a player-facing line. */
    suspend fun exportSave(id: String, destinationUri: String): String

    suspend fun backupSaves()

    suspend fun restoreSave(id: String)

    suspend fun deleteSave(id: String)

    // Log --------------------------------------------------------------------

    fun clearLog()

    fun log(level: LogLevel, text: String)
}

/** Live log, shared by the main window and the companion panel. */
interface EventLog {
    val lines: StateFlow<List<LogLine>>
    val task: StateFlow<TaskState>
    fun log(level: LogLevel, text: String)
    fun startTask(title: String, detail: String = "", total: Long = 0)
    fun updateTask(detail: String = "", done: Long = -1, total: Long = -1)
    fun finishTask(detail: String = "")
    fun failTask(error: String)
    fun cancelTask()
    fun clear()
}

/** Companion → main window. A one-shot channel; the main window collects while it is visible. */
interface CompanionCommands {
    val commands: SharedFlow<CompanionCommand>
    fun send(command: CompanionCommand)
}

class CompanionHub : CompanionCommands {
    private val channel = MutableSharedFlow<CompanionCommand>(extraBufferCapacity = 8)
    override val commands: SharedFlow<CompanionCommand> = channel
    override fun send(command: CompanionCommand) {
        channel.tryEmit(command)
    }
}

/** Implemented by the app container; lets the second screen ask for data and commands. */
interface CompanionHost {
    val repository: LauncherRepository
    val hub: CompanionHub
    val log: EventLog

    /**
     * The port's live state, shared by the main window and the second-screen activity so both read
     * the same snapshot instead of polling the file twice.
     */
    val companion: dev.stonedmodder.colosseum.core.companion.CompanionStateRepository

    /**
     * The disc's extracted art.
     *
     * It lives on the host rather than in the main activity because the panel is handed over to
     * [dev.stonedmodder.colosseum.display.CompanionActivity] when the game starts — exactly when the
     * party sprites are needed — and that activity has no art of its own to pass.
     */
    val art: kotlinx.coroutines.flow.StateFlow<dev.stonedmodder.colosseum.art.GameArt?>
}

/**
 * The bridge the embedded Pokédex WebView calls. Implemented by [dev.stonedmodder.colosseum.pokedex.DiscFileBridge].
 *
 * Hex/byte payloads travel as base64 because `@JavascriptInterface` can only pass primitives and
 * strings; reads are capped at [MAX_READ] bytes per call and the page loops.
 */
interface DiscBridge {
    /** Opens the current disc read-only. Returns a handle, or 0 when there is no readable disc. */
    fun openDisc(): Int
    fun size(handle: Int): Long
    /** Base64 of up to [MAX_READ] bytes at [offset]; empty string at end of file. */
    fun read(handle: Int, offset: Long, length: Int): String
    fun close(handle: Int)

    /** Page → app: progress and status lines for the main window's log. */
    fun log(text: String)

    companion object {
        const val MAX_READ = 256 * 1024
    }
}
