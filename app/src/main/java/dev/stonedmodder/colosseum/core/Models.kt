package dev.stonedmodder.colosseum.core

import kotlinx.serialization.Serializable
import java.io.File

/**
 * What a disc image file turned out to be.
 *
 * Mirrors `describe()` in the upstream desktop launcher's `src/disc.js`, minus the checks that
 * only matter when the launcher builds the port itself: on Android the launcher validates the
 * image, and the native port reads it through the app. A Wii image or a compressed format is
 * reported rather than rejected outright.
 */
@Serializable
data class DiscInfo(
    /** SAF URI the user picked, as a string. Persisted with a read grant. */
    val uri: String,
    val displayName: String,
    val format: DiscFormat,
    /** Six ASCII bytes from 0x00, e.g. "GC6E01". Null unless the header parsed. */
    val gameId: String? = null,
    val revision: Int? = null,
    val title: String? = null,
    val sizeBytes: Long = 0,
    /**
     * Bytes the file must hold to contain everything the game reads (`storedSize(dataEnd())`).
     * Null when the file table could not be read. An image shorter than this is trimmed.
     */
    val neededBytes: Long? = null,
    /** True only for the release the launcher supports: GC6E01, revision 0, ISO or CISO. */
    val supported: Boolean = false,
    /** Player-facing reason when [supported] is false. */
    val note: String? = null,
    /** Absolute path to a PNG of the disc's banner, when one could be decoded. */
    val bannerPath: String? = null,
    val checkedAt: Long = 0
)

/**
 * The disc as a real file the native port can open.
 *
 * The port takes a path, not a `content://` URI, so the chosen image is copied into app storage and
 * this record is what the launcher hands over. [bytes] and [gameId] are the values the copy was
 * verified with, so a file that no longer matches them is not the copy that was checked.
 */
@Serializable
data class StagedDisc(
    /** Absolute path of the verified copy. */
    val path: String,
    val bytes: Long,
    /** Six ASCII bytes from the copied disc header, e.g. "GC6E01". */
    val gameId: String,
    /** When the copy was verified, in milliseconds since the epoch. */
    val verifiedAt: Long
) {
    val file: File get() = File(path)

    /** True when the file is still there and still the size that was verified. */
    fun intact(): Boolean = file.isFile && file.length() == bytes
}

@Serializable
enum class DiscFormat {
    ISO, CISO, RVZ, GCZ, WIA, WBFS, ZIP, SEVEN_Z, RAR, WII, DAMAGED_CISO, UNKNOWN;

    val label: String
        get() = when (this) {
            ISO -> "Disc image"
            CISO -> "CISO (compressed)"
            RVZ -> "RVZ (compressed)"
            GCZ -> "GCZ (compressed)"
            WIA -> "WIA (compressed)"
            WBFS -> "WBFS"
            ZIP -> "ZIP archive"
            SEVEN_Z -> "7z archive"
            RAR -> "RAR archive"
            WII -> "Wii disc"
            DAMAGED_CISO -> "Damaged CISO"
            UNKNOWN -> "Unknown file"
        }
}

/** Where a save sits. */
@Serializable
enum class SaveSource { LIBRARY, BACKUP, IMPORTED }

/**
 * One memory-card save the app owns a copy of.
 *
 * Stored as a 64 KiB GameCube `.gci` block (header + data + comment): the format the game itself
 * writes to a memory card, so the same file can be copied to one and used on hardware.
 */
@Serializable
data class SaveSlot(
    val id: String,
    val fileName: String,
    val bytes: Long,
    val modifiedAt: Long,
    val sha256: String? = null,
    val source: SaveSource = SaveSource.LIBRARY,
    /** Game the save belongs to, read from the GCI header ("GC6E01"). */
    val gameId: String? = null,
    /** Trainer/party line decoded from the save body when it could be read. */
    val summary: String? = null,
    val path: String? = null
)

@Serializable
data class StorageInfo(
    val appBytes: Long = 0,
    val texturesBytes: Long = 0,
    val savesBytes: Long = 0,
    val backupsBytes: Long = 0,
    val freeBytes: Long = 0
)

/** Phases of a long task, mirrored into the UI's progress banner and the companion panel. */
@Serializable
enum class TaskPhase { IDLE, PREPARING, DOWNLOADING, VERIFYING, EXTRACTING, WORKING, DONE, FAILED, CANCELLED }

@Serializable
data class TaskState(
    val phase: TaskPhase = TaskPhase.IDLE,
    val title: String = "",
    val detail: String = "",
    val done: Long = 0,
    val total: Long = 0,
    val startedAt: Long = 0,
    val error: String? = null
) {
    val running: Boolean
        get() = phase != TaskPhase.IDLE && phase != TaskPhase.DONE &&
            phase != TaskPhase.FAILED && phase != TaskPhase.CANCELLED

    /** 0f..1f, or null when the task has no measurable total (spinner). */
    val fraction: Float?
        get() = if (total > 0) (done.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
}

@Serializable
data class TextureState(
    val installed: Boolean = false,
    val version: String? = null,
    val folder: String? = null,
    /** Absolute path to the installed pack root (the folder the port's texture loader reads). */
    val path: String? = null,
    val enabled: Boolean = true,
    val bytes: Long = 0,
    val verified: Boolean = false,
    val task: TaskState = TaskState()
)

@Serializable
enum class ThemeMode { DARK, LIGHT, SYSTEM }

@Serializable
enum class SecondScreenMode {
    /** Do not show anything on a second display. */
    OFF,

    /** Party, bag and map during play; setup actions in the launcher. */
    COMPANION,

    /** Disc art and Play in the launcher; party during play. */
    STATUS,

    /** Companion save management; disabled while the game has the card open. */
    SAVES
}

@Serializable
enum class StartPage { PLAY, SAVES, POKEDEX, SETTINGS, GUIDE }

/**
 * Which frame the launcher draws, independent of how wide the window happens to be.
 *
 * The width class the app picks from `Configuration.screenWidthDp` is usually right, but a handheld
 * can be held either way and a player may want the rail on a narrow window (or a single pane on a
 * wide one). Keeping the override in settings, rather than in a transient UI flag, means the choice
 * survives a rotation, a restart and the second screen's remote control, which reads the same
 * snapshot.
 */
@Serializable
enum class WideScreenMode {
    /** Today's behaviour: the width class decides, nothing is forced. */
    AUTO,

    /** Force the expanded frame — navigation rail and the two-column Play layout — at any width. */
    WIDE,

    /** Force the compact frame — bottom bar, one column — even on a wide window. */
    NARROW
}

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.DARK,
    val uiScale: Float = 1f,
    val secondScreenMode: SecondScreenMode = SecondScreenMode.COMPANION,
    /**
     * Show the log console on the main screen.
     *
     * Off by default: the console is a diagnostic, and docked across the foot of the library it
     * takes the room the game tile's name and status need. Fulldex shows no such panel on its
     * library for the same reason — the log is one press away when a launch actually fails, which
     * is the only time it is read.
     */
    val showLog: Boolean = false,
    val showAdvanced: Boolean = false,
    /** Keep the screen awake while a long task runs. */
    val keepAwake: Boolean = true,
    val lastPage: StartPage = StartPage.PLAY,
    /**
     * Frame override. Defaults to [WideScreenMode.AUTO], which is the pure width-class behaviour, so
     * an existing settings file without the field keeps drawing exactly as it did. The value is an
     * enum, so a corrupt or hand-edited file cannot put it somewhere invalid: kotlinx-serialization's
     * `coerceInputValues` turns an unknown name back into this default (see `SettingsStore`).
     */
    val wideScreen: WideScreenMode = WideScreenMode.AUTO,
    /** Version of the changelog the player has already seen. */
    val changelogSeen: String? = null
)

/** Everything the UI and the companion panel draw from. One immutable snapshot. */
@Serializable
data class LauncherState(
    val disc: DiscInfo? = null,
    /**
     * The verified copy of [disc] in app storage, when one exists. The native port is started with
     * this path; a disc without one is inspected but not playable, because the port cannot open a
     * content URI.
     */
    val staged: StagedDisc? = null,
    val textures: TextureState = TextureState(),
    /** The native port this build can start, or the reason it cannot. */
    val nativeCore: NativeCore = NativeCore.unprobed,
    val saves: List<SaveSlot> = emptyList(),
    val settings: Settings = Settings(),
    val task: TaskState = TaskState(),
    val storage: StorageInfo = StorageInfo(),
    val gameRunning: Boolean = false,
    val appVersion: String = "",
    /** Cores the player installed through Settings, active first. At most one is [InstalledCore.active]. */
    val installedCores: List<dev.stonedmodder.colosseum.core.install.InstalledCore> = emptyList(),
    /** The last install refusal, so the card that started it can say what was wrong. */
    val coreNotice: String? = null
) {
    /** True when the disc is supported, its verified copy is staged, and the core can start it. */
    val readyToPlay: Boolean
        get() {
            val core = nativeCore as? NativeCore.Installed ?: return false
            return disc?.supported == true && staged != null && core.accepts(disc.gameId)
        }
}

/** Result of asking the native port to start. */
@Serializable
data class LaunchResult(
    val ok: Boolean,
    /** What the app did: "native-core", "core-missing", "core-mismatch", "no-disc", … */
    val route: String = "",
    val message: String? = null
)

/** Commands the companion panel can send to the main window. */
enum class CompanionCommand {
    PICK_DISC, LAUNCH, OPEN_SAVES, OPEN_POKEDEX, BACKUP_SAVES, OPEN_SETTINGS,

    /**
     * Flip the main window between the wide and the single-pane frame. Appended rather than placed
     * with the page commands so the wire values of the existing ones never move.
     */
    TOGGLE_WIDE,

    /** The player says the game is over, so the panel drops its playing face. */
    GAME_STOPPED
}

/** One log line in the console / companion log tab. */
@Serializable
data class LogLine(val at: Long, val level: LogLevel = LogLevel.INFO, val text: String)

@Serializable
enum class LogLevel { DEBUG, INFO, WARN, ERROR }

/**
 * A physical display that is not the one the main window is on.
 *
 * Detected by the native side (see `display/SecondScreenPolicy.kt`) and handed to the settings
 * screen so the player can see what the app found, e.g. "Second screen — 1240×1080, 60 Hz".
 */
@Serializable
data class SecondScreenInfo(
    val id: Int,
    val label: String,
    val widthDp: Int,
    val heightDp: Int,
    val refreshHz: Float = 60f,
    /** True while the companion panel is actually showing on this display. */
    val active: Boolean = false,
    /** False when the display refused a Presentation window; the app then offers the activity fallback. */
    val presentationCapable: Boolean = true
)

