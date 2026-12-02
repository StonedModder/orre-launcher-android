/*
 * Process-wide wiring.
 *
 * Built once from [ColosseumApp] so the main window and the companion presentation share one
 * repository, one log and one set of flows: two instances would mean two save lists and a log that
 * only half the screens see.
 */

package dev.stonedmodder.colosseum.core.data

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.os.StatFs
import dev.stonedmodder.colosseum.BuildConfig
import dev.stonedmodder.colosseum.art.BitmapPixels
import dev.stonedmodder.colosseum.art.DiscArtRepository
import dev.stonedmodder.colosseum.art.GameArtRepository
import dev.stonedmodder.colosseum.art.StageArtSource
import dev.stonedmodder.colosseum.core.CompanionHost
import dev.stonedmodder.colosseum.core.CompanionHub
import dev.stonedmodder.colosseum.core.EventLog
import dev.stonedmodder.colosseum.core.LauncherRepository
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.companion.CompanionStatePath
import dev.stonedmodder.colosseum.core.companion.CompanionStateRepository
import dev.stonedmodder.colosseum.core.companion.FileCompanionStateSource
import dev.stonedmodder.colosseum.display.CompanionKeeper
import dev.stonedmodder.colosseum.core.disc.ContentResolverDiscSource
import dev.stonedmodder.colosseum.core.disc.DiscReader
import dev.stonedmodder.colosseum.core.disc.DiscStager
import dev.stonedmodder.colosseum.core.install.NativeCoreInstaller
import dev.stonedmodder.colosseum.core.launch.AndroidNativePortStarter
import dev.stonedmodder.colosseum.core.launch.FileSystemNativeCore
import dev.stonedmodder.colosseum.core.launch.NativeCoreSource
import dev.stonedmodder.colosseum.core.launch.NativePortLauncher
import dev.stonedmodder.colosseum.core.saves.SaveStore
import dev.stonedmodder.colosseum.core.textures.TextureInstaller
import dev.stonedmodder.colosseum.core.textures.UrlConnectionRangeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.File

/** Everything the app needs to run, created once for the process. */
class AppContainer private constructor(private val context: Context) : CompanionHost {

    val filesDir: File = context.filesDir
    val contentResolver: ContentResolver = context.contentResolver

    val settingsStore = SettingsStore(File(filesDir, "settings.json"))
    val eventLog = EventLogImpl()

    override val log: EventLog get() = eventLog
    override val hub = CompanionHub()

    /**
     * The file the port writes its live state to.
     *
     * `COLO_COMPANION` wins because that is the port's own contract; the private-storage fallback
     * is where the two processes meet when nothing exported it.
     */
    val companionStateFile: File = CompanionStatePath.resolve(
        env = { name -> System.getenv(name) },
        // The port writes beside the disc it booted when nothing names a path, and the disc it boots
        // is `disc.iso` in this directory — so that, not `companion/state.json`, is where the two
        // processes actually meet. Measured: the app cannot export COLO_COMPANION into SDL's process,
        // so relying on the variable alone left the panel on "Waiting for the game" forever.
        fallback = CompanionStatePath.portDefaultFor(filesDir, "disc.iso")
    )

    /** One poller for the whole process; the panel and the main window share this flow. */
    override val companion = CompanionStateRepository(
        source = FileCompanionStateSource(file = { companionStateFile })
    )

    /**
     * The disc's art, kept on the container so the fallback second-screen activity can draw the
     * party's sprites while the main window is stopped behind the game.
     */
    override val art = MutableStateFlow<dev.stonedmodder.colosseum.art.GameArt?>(null)

    private val companionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val saveStore = SaveStore(
        savesDir = File(filesDir, "saves"),
        backupsDir = File(filesDir, "backups")
    )

    val textureInstaller = TextureInstaller(
        texturesDir = File(filesDir, "textures"),
        http = UrlConnectionRangeSource(),
        log = eventLog
    )

    val discReader = DiscReader(contentResolver, File(filesDir, "banner"))

    /**
     * Copies the chosen disc into `filesDir/discs`, which is the only place the port can be pointed
     * at: it opens the image with fopen(), and a content URI means nothing to it.
     */
    val discStager = DiscStager(
        discsDir = File(filesDir, "discs"),
        input = ContentResolverDiscSource(contentResolver)
    )

    /**
     * The disc's own art: banner, sampled palette and a handful of sprites, cached in `filesDir/art`.
     *
     * The cache is keyed by disc URI, so a different disc simply misses; extraction is a separate
     * suspend call ([DiscArtRepository.refresh]) because it spins a WebView and must not run during
     * composition or while a game is in front.
     */
    val gameArtCache = GameArtRepository(
        dir = File(filesDir, "art"),
        discUri = { repository.state.value.disc?.uri },
        log = { eventLog.log(LogLevel.INFO, it) }
    )

    val gameArt = DiscArtRepository(
        source = StageArtSource(context, contentResolver) { eventLog.log(LogLevel.INFO, it) },
        pixels = BitmapPixels(),
        cache = gameArtCache,
        log = { eventLog.log(LogLevel.INFO, it) }
    )

    /**
     * The native port this build ships, plus any core the player installs through Settings.
     * Discovery reads the APK's native library folder, the app's own installed cores and the
     * legacy flat `files/native-core/` metadata; there is no external package to look for.
     */
    val nativeCoreInstaller = NativeCoreInstaller(coreDir = File(filesDir, "native-core"))

    /**
     * A core that ships inside this build carries no metadata beside it — the APK delivers the
     * library and nothing else — so the launcher reported "Native port not installed" while the
     * core was sitting in nativeLibraryDir (measured on the Thor). The build id is derived from the
     * library that is actually there (its size and timestamp), never invented, and the disc id is
     * the one this build was compiled against. Written once; a core installed through Settings has
     * its own metadata and is found first anyway.
     */
    private val seededCoreMetadata: File? = run {
        val coreDir = File(filesDir, "native-core")
        val metadata = File(coreDir, "port.json")
        val library = context.applicationInfo.nativeLibraryDir?.let { File(it, "libsms_port.so") }
        if (library != null && library.isFile && !metadata.isFile) {
            runCatching {
                coreDir.mkdirs()
                val id = "%x-%x".format(library.length(), library.lastModified())
                metadata.writeText("""{"buildId":"shipped-$id","discId":"GC6E01"}""", Charsets.UTF_8)
                metadata
            }.getOrNull()
        } else {
            null
        }
    }

    val nativeCoreSource: NativeCoreSource = FileSystemNativeCore(
        coreDir = File(filesDir, "native-core"),
        nativeLibraryDir = context.applicationInfo.nativeLibraryDir?.let { File(it) },
        abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
        installed = nativeCoreInstaller
    )

    val nativePortLauncher = NativePortLauncher(AndroidNativePortStarter(context))

    override val repository: LauncherRepository = LauncherRepositoryImpl(
        contentResolver = contentResolver,
        discReader = discReader,
        discStager = discStager,
        saveStore = saveStore,
        textures = textureInstaller,
        nativeCores = nativeCoreSource,
        nativePort = nativePortLauncher,
        settingsStore = settingsStore,
        log = eventLog,
        filesDir = filesDir,
        appVersion = BuildConfig.VERSION_NAME,
        freeBytes = ::freeBytes,
        coreInstaller = nativeCoreInstaller
    )

    /**
     * Guardian for the companion panel while the launcher window is not in front.
     *
     * It lives on the container, not on an activity, because the case it exists for is exactly the
     * one where no launcher activity is visible: the game's own activity has the main screen, and
     * the panel activity on the second display can finish at any moment (Thor dual-screen toggle, a
     * low-memory kill, a display that comes back). An activity-owned watcher would be stopped at
     * that point; the container is created in `Application.onCreate` and outlives every transition.
     *
     * It draws nothing. It reads the same repository the panel and the launcher read, asks
     * [dev.stonedmodder.colosseum.display.CompanionVisibility] whether somebody should own the
     * second screen, and starts the panel activity when nobody does.
     */
    val companionKeeper = CompanionKeeper(context, this)

    /** Starts the one-a-second poll; it idles whenever the launcher is not in a game. */
    init {
        companion.start(
            scope = companionScope,
            running = repository.state.map { it.gameRunning }
        )
        companionKeeper.start()
    }

    /** Free space on the volume the app lives on, for the storage row. */
    fun freeBytes(): Long = runCatching { StatFs(filesDir.absolutePath).availableBytes }.getOrDefault(0)

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        /** Creates the container, or returns the one already created. */
        fun init(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }

        /** The container, or null before [init] (a test JVM, or a ContentProvider starting early). */
        fun peek(): AppContainer? = instance

        fun require(): AppContainer =
            instance ?: error("ColosseumApp.onCreate has not run yet; the container is not available.")
    }
}
