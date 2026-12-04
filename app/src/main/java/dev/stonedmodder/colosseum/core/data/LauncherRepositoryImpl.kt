/*
 * The one facade the UI talks to.
 *
 * Wiring only: each concern lives in its own class (disc, saves, textures, launch, settings) and
 * this class composes them into the single snapshot [LauncherState] the windows draw from, keeping
 * the persisted disc across restarts and turning every failure into a line the player can read.
 */

package dev.stonedmodder.colosseum.core.data

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.EventLog
import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LauncherRepository
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.disc.DiscReader
import dev.stonedmodder.colosseum.core.disc.CoreDiscPlacement
import dev.stonedmodder.colosseum.core.disc.DiscStager
import dev.stonedmodder.colosseum.core.install.CoreInstallMessages
import dev.stonedmodder.colosseum.core.install.InstallOutcome
import dev.stonedmodder.colosseum.core.install.NativeCoreInstaller
import dev.stonedmodder.colosseum.core.launch.LaunchVerification
import dev.stonedmodder.colosseum.core.launch.LaunchWatchdog
import dev.stonedmodder.colosseum.core.launch.NativeCoreSource
import dev.stonedmodder.colosseum.core.launch.NativePortLauncher
import dev.stonedmodder.colosseum.core.saves.SaveStore
import dev.stonedmodder.colosseum.core.textures.TextureInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * [LauncherRepository] over the real filesystem, content resolver and package manager.
 *
 * The disc URI is persisted here rather than in [Settings] because [DiscInfo] is the value the UI
 * needs; `disc.json` keeps the last verdict so a cold start can draw the disc card before the image
 * is read again.
 */
/** `disc.iso` in the app's internal storage: what the native core opens, and what we adopt. */
private const val PLACED_DISC_NAME = "disc.iso"

class LauncherRepositoryImpl(
    private val contentResolver: ContentResolver,
    private val discReader: DiscReader,
    private val discStager: DiscStager,
    private val saveStore: SaveStore,
    private val textures: TextureInstaller,
    private val nativeCores: NativeCoreSource,
    private val nativePort: NativePortLauncher,
    private val settingsStore: SettingsStore,
    private val log: EventLog,
    private val filesDir: File,
    private val appVersion: String,
    private val freeBytes: () -> Long,
    private val coreInstaller: NativeCoreInstaller = NativeCoreInstaller(File(filesDir, "native-core")),
    private val clock: () -> Long = System::currentTimeMillis
) : LauncherRepository {

    private val discFile = File(filesDir, "disc.json")

    /** The verified copy's record; the bytes themselves live in `filesDir/discs`. */
    private val stagedFile = File(filesDir, "staged.json")

    /**
     * The file name the native core opens on Android (`host/android_main.c`: the app's internal
     * storage, `disc.iso`), which is also where a development push or a previous session leaves the
     * image. Adopting it is what keeps the app's idea of the disc in step with the running game.
     */
    private val placedDisc = File(filesDir, PLACED_DISC_NAME)
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val mutex = Mutex()
    private val mutable = MutableStateFlow(
        LauncherState(
            disc = readDisc(),
            staged = readStaged(),
            nativeCore = NativeCore.unprobed,
            settings = settingsStore.current,
            task = log.task.value,
            appVersion = appVersion
        )
    )

    /** Held outside the state so the UI can watch a task without the repository owning a scope. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var texturesJob: Job? = null

    /** The coroutine copying a disc, so the player can stop it. */
    @Volatile
    private var stagingJob: Job? = null

    /** When the current game was launched by this process, or null when nothing is running. */
    @Volatile
    private var runningSince: Long? = null

    override val state: StateFlow<LauncherState> =
        combine(mutable, log.task) { snapshot, task -> snapshot.copy(task = task) }
            .stateIn(scope, SharingStarted.Eagerly, mutable.value.copy(task = log.task.value))

    override suspend fun refresh() {
        mutex.withLock {
            val disc = loadDisc() ?: adoptPlacedDisc()
            val staged = loadStaged(disc)
            val core = withContext(Dispatchers.IO) { nativeCores.discover() }
            val saves = withContext(Dispatchers.IO) { saveStore.list() }
            val texturesState = withContext(Dispatchers.IO) { textures.state() }
            val storage = withContext(Dispatchers.IO) { storageNow() }
            val cores = withContext(Dispatchers.IO) { coreInstaller.list() }
            mutable.update {
                it.copy(
                    disc = disc,
                    staged = staged,
                    nativeCore = core,
                    saves = saves,
                    textures = texturesState,
                    settings = settingsStore.current,
                    storage = storage,
                    appVersion = appVersion,
                    installedCores = cores
                )
            }
        }
    }

    override suspend fun pickDisc(uri: String) {
        withContext(Dispatchers.IO) {
            val job = coroutineContext[Job]
            stagingJob = job
            try {
                val parsed = Uri.parse(uri)
                try {
                    contentResolver.takePersistableUriPermission(
                        parsed,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    log.log(
                        LogLevel.WARN,
                        "This file could not be granted to the launcher permanently; you may need to choose it again after a restart."
                    )
                } catch (_: IllegalArgumentException) {
                    log.log(LogLevel.WARN, "This file cannot be kept across restarts; choose it again if it goes missing.")
                }
                val info = discReader.describe(uri)
                writeDisc(info)
                // The old copy belongs to the old disc, and a copy of a different image must never
                // be what the port opens under this disc's name.
                val hadCopy = discardStaged()
                mutable.update { it.copy(disc = info, staged = null) }
                log.log(
                    LogLevel.INFO,
                    "Checked ${info.displayName}: ${info.gameId ?: info.format.label}" +
                        if (info.supported) "." else " — ${info.note.orEmpty()}"
                )
                if (hadCopy) {
                    log.log(LogLevel.INFO, "Removed the previous disc's staged copy.")
                }
                if (info.supported) copyDisc(info)
            } catch (cancelled: CancellationException) {
                log.cancelTask()
                log.log(LogLevel.WARN, "The disc copy was cancelled. Nothing partial was kept.")
                throw cancelled
            } finally {
                if (stagingJob === job) stagingJob = null
            }
        }
    }

    override suspend fun stageDisc() {
        withContext(Dispatchers.IO) {
            val info = mutable.value.disc
            if (info == null) {
                log.log(LogLevel.INFO, "Choose a disc image first.")
                return@withContext
            }
            if (!info.supported) {
                log.log(LogLevel.WARN, info.note ?: "This disc image cannot be copied.")
                return@withContext
            }
            val job = coroutineContext[Job]
            stagingJob = job
            try {
                copyDisc(info)
            } catch (cancelled: CancellationException) {
                log.cancelTask()
                log.log(LogLevel.WARN, "The disc copy was cancelled. Nothing partial was kept.")
                throw cancelled
            } finally {
                if (stagingJob === job) stagingJob = null
            }
        }
    }

    override fun cancelDiscStaging() {
        val job = stagingJob
        if (job == null) {
            log.log(LogLevel.INFO, "There is no disc copy to cancel.")
            return
        }
        job.cancel()
    }

    override suspend fun removeStagedDisc() {
        withContext(Dispatchers.IO) {
            val removed = discardStaged()
            mutable.update { it.copy(staged = null, storage = storageNow()) }
            log.log(
                LogLevel.INFO,
                if (removed) "Removed the app's copy of the disc." else "There was no disc copy to remove."
            )
        }
    }

    override suspend fun forgetDisc() {
        mutex.withLock {
            discFile.delete()
            discardStaged()
            mutable.update { it.copy(disc = null, staged = null, storage = storageNow()) }
            log.log(LogLevel.INFO, "Forgot the disc image.")
        }
    }

    /**
     * Starts the native port with the chosen disc, then checks that a window actually appeared.
     *
     * Three stages, each logged with the concrete values a diagnostic needs:
     *
     *  1. *decide* — the pure refusals in [NativePortLauncher] (`no-disc`, `core-mismatch`, …). A
     *     refusal is final: nothing was started, so nothing is watched.
     *  2. *start* — `startActivity` returning. This proves only that the intent was accepted; the
     *     line says so, because the whole bug this exists for is an accepted start with no window.
     *  3. *verify* — [NativePortLauncher.awaitWindow] waits (bounded) for `SdlGameActivity` to reach
     *     `onResume`, or reports that it was destroyed first, or that nothing appeared in time. The
     *     playing state is only set when the window was seen, so a silent failure can no longer
     *     leave the launcher claiming a game is running.
     *
     * The core is re-discovered first: a build can gain the port, and a player can delete the
     * files, without the launcher being restarted. Call from the main thread: it starts an
     * activity, and a background start is refused on Android 10+.
     */
    override suspend fun launch(): LaunchResult {
        val snapshot = mutable.value
        val core = withContext(Dispatchers.IO) { nativeCores.discover() }
        if (core != snapshot.nativeCore) {
            mutable.update { it.copy(nativeCore = core) }
        }
        val buildId = (core as? NativeCore.Installed)?.buildId ?: "none"
        val discId = snapshot.disc?.gameId ?: "none"

        // Stage 1: decide.
        val result = nativePort.launch(snapshot.disc, snapshot.staged, core)
        if (!result.ok) {
            log.log(
                LogLevel.WARN,
                "Launch refused at stage ${result.route} (build $buildId, disc $discId, staged " +
                    "${snapshot.staged?.path ?: "none"}): ${result.message ?: "no reason given"}"
            )
            runningSince = null
            mutable.update { it.copy(gameRunning = false) }
            return result
        }

        // Stage 2: start accepted. Not proof of anything; say exactly that.
        log.log(
            LogLevel.INFO,
            "Launch: start accepted (build $buildId, disc $discId, staged ${snapshot.staged?.path ?: "none"}); " +
                "watching for the game window for ${LaunchWatchdog.DEFAULT_TIMEOUT_MILLIS / 1000} s."
        )

        // Stage 3: verify.
        val verification = nativePort.awaitWindow()
            ?: LaunchVerification.unavailable(
                timeoutSeconds = (LaunchWatchdog.DEFAULT_TIMEOUT_MILLIS / 1000).toInt(),
                detail = "this build's starter cannot observe the game activity"
            )
        log.log(
            if (verification.verified) LogLevel.INFO else LogLevel.WARN,
            "Launch: window check after ${verification.waitedMillis} ms — outcome " +
                "${verification.outcome.name.lowercase()}, created=${verification.created}, " +
                "resumed=${verification.resumed}, destroyed=${verification.destroyed}, " +
                "timeout=${verification.timeoutSeconds} s (build $buildId, disc $discId)" +
                if (verification.detail.isBlank()) "." else " — ${verification.detail}."
        )

        val watched = nativePort.watched(buildId, snapshot.disc?.gameId, verification)
        log.log(
            if (watched.ok) LogLevel.INFO else LogLevel.ERROR,
            "${watched.route}: ${watched.message}"
        )
        if (watched.ok) {
            runningSince = clock()
            mutable.update { it.copy(gameRunning = true) }
        } else {
            runningSince = null
            mutable.update { it.copy(gameRunning = false) }
        }
        return watched
    }

    override fun gameStopped() {
        runningSince = null
        mutable.update { it.copy(gameRunning = false) }
        log.log(LogLevel.INFO, "Game finished; the launcher is back to being the launcher.")
    }

    // Native core ------------------------------------------------------------

    /**
     * Copies the chosen document into app storage first, then lets [NativeCoreInstaller] verify it.
     *
     * The copy is deliberate: a SAF stream may be a one-shot pipe, and a verification that ran
     * twice (header, then hash) would need to seek. The temporary file never outlives this call.
     */
    override suspend fun installNativeCore(uri: String): InstallOutcome = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        val name = parsed.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "core"
        val upload = File(filesDir, "native-core-upload.tmp")
        val outcome = try {
            val input = contentResolver.openInputStream(parsed)
                ?: return@withContext refuseInstall(InstallOutcome.Refused(NativeCoreInstaller.CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_SOURCE))
            input.use { source -> upload.outputStream().use { target -> source.copyTo(target) } }
            coreInstaller.install(upload, name)
        } catch (_: SecurityException) {
            InstallOutcome.Refused(NativeCoreInstaller.CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_SOURCE)
        } catch (_: IOException) {
            InstallOutcome.Refused(NativeCoreInstaller.CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_SOURCE)
        } finally {
            upload.delete()
        }
        when (outcome) {
            is InstallOutcome.Installed -> {
                val line = buildString {
                    append("Installed native core ")
                    append(outcome.core.buildId)
                    append(" (")
                    append(outcome.core.abi)
                    outcome.core.version?.let { append(", ").append(it) }
                    append(").")
                }
                log.log(LogLevel.INFO, line)
                mutable.update { it.copy(coreNotice = line) }
                refreshCoreState()
            }
            is InstallOutcome.Refused -> return@withContext refuseInstall(outcome)
        }
        outcome
    }

    override suspend fun activateNativeCore(id: String): Boolean = withContext(Dispatchers.IO) {
        val activated = coreInstaller.setActive(id)
        log.log(
            if (activated) LogLevel.INFO else LogLevel.WARN,
            if (activated) {
                "Now using native core $id."
            } else {
                "That native core is no longer installed."
            }
        )
        if (activated) refreshCoreState()
        activated
    }

    override suspend fun removeNativeCore(id: String): Boolean = withContext(Dispatchers.IO) {
        val removed = coreInstaller.remove(id)
        if (removed) {
            log.log(LogLevel.INFO, "Removed native core $id.")
            mutable.update { it.copy(coreNotice = null) }
            refreshCoreState()
        } else {
            log.log(LogLevel.INFO, "That native core was already gone.")
        }
        removed
    }

    /** Logs a refusal and leaves its sentence on the state so the card that asked can show it. */
    private fun refuseInstall(refusal: InstallOutcome.Refused): InstallOutcome {
        log.log(LogLevel.WARN, refusal.message)
        mutable.update { it.copy(coreNotice = refusal.message) }
        return refusal
    }

    /** Re-reads the active core, the list and storage after the core folder changed. */
    private suspend fun refreshCoreState() {
        val core = withContext(Dispatchers.IO) { nativeCores.discover() }
        val cores = withContext(Dispatchers.IO) { coreInstaller.list() }
        val storage = withContext(Dispatchers.IO) { storageNow() }
        mutable.update { it.copy(nativeCore = core, installedCores = cores, storage = storage) }
    }

    override suspend fun updateSettings(transform: (Settings) -> Settings) {
        val next = settingsStore.update(transform)
        mutable.update { it.copy(settings = next) }
    }

    // Textures ---------------------------------------------------------------

    override suspend fun installTextures() {
        val job = coroutineContext[Job]
        texturesJob = job
        try {
            textures.install()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            log.log(LogLevel.ERROR, error.message ?: "The HD textures could not be installed.")
        } finally {
            if (texturesJob === job) texturesJob = null
            withContext(Dispatchers.IO) {
                val texturesState = textures.state()
                val storage = storageNow()
                mutable.update { it.copy(textures = texturesState, storage = storage) }
            }
        }
    }

    override fun cancelTextures() {
        val job = texturesJob
        if (job == null) {
            log.log(LogLevel.INFO, "There is no HD texture install to cancel.")
            return
        }
        job.cancel()
    }

    override suspend fun removeTextures() {
        withContext(Dispatchers.IO) {
            textures.remove()
            val texturesState = textures.state()
            val storage = storageNow()
            mutable.update { it.copy(textures = texturesState, storage = storage) }
        }
    }

    override suspend fun setTexturesEnabled(enabled: Boolean) {
        withContext(Dispatchers.IO) {
            textures.setEnabled(enabled)
            mutable.update { it.copy(textures = textures.state()) }
        }
    }

    // Saves ------------------------------------------------------------------

    override suspend fun importSaves(uris: List<String>) {
        if (uris.isEmpty()) return
        withContext(Dispatchers.IO) {
            val failures = ArrayList<String>()
            var imported = 0
            for (uri in uris) {
                try {
                    val bytes = contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                        ?: throw IOException("The file could not be opened.")
                    val slot = saveStore.import(bytes)
                    imported++
                    log.log(LogLevel.INFO, "Imported ${slot.fileName} (${Format.bytes(slot.bytes)}).")
                } catch (error: SecurityException) {
                    failures += "A save file could not be read; choose it again."
                    log.log(LogLevel.WARN, failures.last())
                } catch (error: IOException) {
                    failures += error.message ?: "A save file could not be imported."
                    log.log(LogLevel.WARN, failures.last())
                }
            }
            mutable.update { it.copy(saves = saveStore.list()) }
            if (imported == 0 && failures.isNotEmpty()) {
                throw IOException(failures.joinToString(" "))
            }
        }
    }

    override suspend fun exportSave(id: String, destinationUri: String): String =
        withContext(Dispatchers.IO) {
            val slot = saveStore.slot(id) ?: throw IOException("That save is no longer in the library.")
            val out = contentResolver.openOutputStream(Uri.parse(destinationUri), "wt")
                ?: throw IOException("The save could not be written to the chosen folder.")
            val name = saveStore.export(id, out)
            val line = "Exported $name (${Format.bytes(slot.bytes)})."
            log.log(LogLevel.INFO, line)
            line
        }

    override suspend fun backupSaves() {
        withContext(Dispatchers.IO) {
            val backup = saveStore.backup("manual")
            if (backup == null) {
                log.log(LogLevel.INFO, "There are no saves to back up yet.")
            } else {
                log.log(
                    LogLevel.INFO,
                    "Backed up ${backup.files} ${if (backup.files == 1) "save" else "saves"} (${Format.bytes(backup.bytes)})."
                )
            }
            mutable.update { it.copy(saves = saveStore.list(), storage = storageNow()) }
        }
    }

    override suspend fun restoreSave(id: String) {
        withContext(Dispatchers.IO) {
            val slot = saveStore.restore(id)
            log.log(LogLevel.INFO, "Restored ${slot.fileName} from a backup.")
            mutable.update { it.copy(saves = saveStore.list(), storage = storageNow()) }
        }
    }

    override suspend fun deleteSave(id: String) {
        withContext(Dispatchers.IO) {
            val deleted = saveStore.delete(id)
            log.log(
                LogLevel.INFO,
                if (deleted) "Deleted $id." else "$id was already gone."
            )
            mutable.update { it.copy(saves = saveStore.list(), storage = storageNow()) }
        }
    }

    // Log --------------------------------------------------------------------

    override fun clearLog() = log.clear()

    override fun log(level: LogLevel, text: String) = log.log(level, text)

    // Internals --------------------------------------------------------------

    /**
     * Copies the chosen disc into app storage, reporting through the shared task banner.
     *
     * A failed copy is logged and leaves the previous [LauncherState.staged] record alone; only
     * cancellation is rethrown, so the player can stop a long copy and the caller's coroutine can
     * end the way a cancelled coroutine should.
     */
    private suspend fun copyDisc(info: DiscInfo) {
        log.startTask("Disc copy", "Copying ${info.displayName} into app storage", info.sizeBytes)
        try {
            val staged = discStager.stage(info.uri, info.displayName) { done, total ->
                log.updateTask(
                    detail = if (total > 0) {
                        "${Format.bytes(done)} of ${Format.bytes(total)}"
                    } else {
                        Format.bytes(done)
                    },
                    done = done,
                    total = total
                )
            }
            writeStaged(staged)
            // Point files/disc.iso at the verified copy now, not only at launch: the core opens
            // that single name, and a player who stages then force-stops before Play still needs it.
            runCatching {
                CoreDiscPlacement.ensure(java.io.File(staged.path), filesDir)
            }.onFailure { error ->
                log.log(
                    LogLevel.WARN,
                    "Disc copy is verified but disc.iso could not be prepared yet: " +
                        (error.message ?: "unknown error") +
                        ". Play will retry."
                )
            }
            mutable.update { it.copy(staged = staged, storage = storageNow()) }
            log.finishTask("Copied ${Format.bytes(staged.bytes)} into app storage.")
            log.log(LogLevel.INFO, "Disc copy verified: ${staged.path} (${Format.bytes(staged.bytes)}).")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            val line = error.message ?: "The disc image could not be copied into the app."
            log.failTask(line)
            log.log(LogLevel.ERROR, line)
        } catch (error: RuntimeException) {
            // A provider or the filesystem can fail in ways that are not IOException; a copy that
            // cannot finish must be a log line, never a crash in the middle of the Play screen.
            val line = "The disc image could not be copied into the app: ${error.message ?: "unknown error"}."
            log.failTask(line)
            log.log(LogLevel.ERROR, line)
        }
    }

    /** Deletes the staged image and its record; true when either was there. */
    private fun discardStaged(): Boolean {
        val removedBytes = discStager.discard()
        val removedRecord = stagedFile.isFile && stagedFile.delete()
        return removedBytes || removedRecord
    }

    /**
     * The persisted staged record, or null when it no longer describes a file on disk.
     *
     * The size check is the same one the launch path uses: a record whose file was deleted, or
     * truncated outside the app, is not a verified copy any more.
     */
    private fun readStaged(): StagedDisc? {
        if (!stagedFile.isFile) return null
        val staged = try {
            json.decodeFromString(StagedDisc.serializer(), stagedFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
        if (staged == null) {
            // A record that cannot be parsed cannot vouch for the bytes beside it.
            stagedFile.delete()
            discStager.discard()
            return null
        }
        if (!staged.intact()) {
            discardStaged()
            return null
        }
        return staged
    }

    /** The staged record, but only when it belongs to the disc currently chosen. */
    private fun loadStaged(disc: DiscInfo?): StagedDisc? {
        val staged = readStaged() ?: return null
        if (disc == null || staged.gameId != disc.gameId) {
            discardStaged()
            return null
        }
        return staged
    }

    private fun writeStaged(staged: StagedDisc) {
        runCatching {
            filesDir.mkdirs()
            val temporary = File(filesDir, "staged.json.part")
            temporary.writeText(json.encodeToString(StagedDisc.serializer(), staged), Charsets.UTF_8)
            if (!temporary.renameTo(stagedFile)) {
                temporary.delete()
            }
        }
    }

    /**
     * A disc put in place without the picker.
     *
     * The native core opens `files/disc.iso` — that is the path `host/android_main.c` computes for
     * Android, and it is where a development push or a previous session leaves the image. Without
     * this the app reports "no disc" and shows the panel's empty state while the game is happily
     * booting that very file. Adopting it also records it as staged, because it already sits at the
     * destination the stager would copy to: nothing is duplicated for a 1.4 GB image.
     */
    private suspend fun adoptPlacedDisc(): DiscInfo? {
        val placed = placedDisc
        if (!placed.isFile || placed.length() < 0x440) return null
        val info = try {
            discReader.describeFile(placed)
        } catch (_: IOException) {
            return null
        }
        val gameId = info.gameId ?: return null
        writeDisc(info)
        writeStaged(
            StagedDisc(
                path = placed.absolutePath,
                bytes = info.sizeBytes,
                gameId = gameId,
                verifiedAt = System.currentTimeMillis()
            )
        )
        return info
    }

    private suspend fun loadDisc(): DiscInfo? {
        val stored = readDisc() ?: return null
        return try {
            val fresh = discReader.describe(stored.uri, stored.displayName)
            val merged = fresh.copy(bannerPath = fresh.bannerPath ?: stored.bannerPath)
            writeDisc(merged)
            merged
        } catch (_: FileNotFoundException) {
            unavailable(stored)
        } catch (_: SecurityException) {
            unavailable(stored)
        } catch (_: IOException) {
            unavailable(stored)
        }
    }

    /**
     * The disc could not be read now. The stored entry is kept: a card that is temporarily out of
     * the device, or a provider that is restarting, should not cost the player their choice.
     */
    private fun unavailable(stored: DiscInfo): DiscInfo = stored.copy(
        supported = false,
        note = "This disc image can no longer be read. Choose it again if it was moved or deleted.",
        checkedAt = clock()
    )

    private fun readDisc(): DiscInfo? {
        if (!discFile.isFile) return null
        return try {
            json.decodeFromString(DiscInfo.serializer(), discFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDisc(info: DiscInfo) {
        runCatching {
            filesDir.mkdirs()
            val temporary = File(filesDir, "disc.json.part")
            temporary.writeText(json.encodeToString(DiscInfo.serializer(), info), Charsets.UTF_8)
            if (!temporary.renameTo(discFile)) {
                temporary.delete()
            }
        }
    }

    private fun storageNow() = StorageUsage.compute(
        filesDir = filesDir,
        texturesDir = textures.root(),
        savesDir = saveStore.savesDirectory,
        backupsDir = saveStore.backupsDirectory,
        freeBytes = freeBytes()
    )
}
