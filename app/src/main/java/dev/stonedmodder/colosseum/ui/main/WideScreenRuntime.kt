package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.WideScreenMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The wire between the toggle and the running game.
 *
 * The toggle used to be a fact about the launcher only: it changed which frame the app drew and
 * nothing else, so a player who asked for the wide layout got a wide window around a 4:3 game. The
 * native port renders the picture itself and can rebuild the frame between frames while the game
 * runs — so the missing piece was only a way for the app to reach it.
 *
 * **That way is a file, not JNI.** An earlier version of this file called
 * `nativeSetWidth(permille)` and waited for `host/widescreen.c` to export
 * `Java_dev_stonedmodder_colosseum_ui_main_WideScreenNative_nativeSetWidth`. Nothing in the port and
 * nothing in `patches/android/` ever defined it, so every push returned
 * [WideScreenOutcome.Unavailable] and the picture never widened — a silent failure
 * (`docs/android-port/03-widescreen.md` A.7). The port already has one contract with the launcher
 * that works in both directions without a symbol: a JSON file both sides agree on by name
 * (`host/settings.c:1-25`, `src/game-settings.js`). So the picture uses the same contract:
 *
 *   `files/game-settings.json` → `{"aspect": "16:9"}`
 *
 * written by [GameSettingsAspect] and read by the core before it creates its EFB. The value is the
 * exact string `COLO_WIDESCREEN` takes (`host/gx_glue.cpp:38-45`), so there is one parser and no
 * second convention. Two consequences, both good:
 *
 *  * The write happens when the *setting* changes, which is long before the game starts, so the
 *    first frame is already wide instead of 4:3-for-one-frame.
 *  * Nothing throws when the core is absent. The file is either there when the core loads or it is
 *    not; there is no `UnsatisfiedLinkError` and no "the symbol is missing" state at all.
 *
 * This file is two halves that are deliberately separate:
 *
 *  * [WideScreenBridge] is the decision: what value to write, when it is worth writing, what
 *    happened. No Android types — the whole state machine is asserted on the JVM.
 *  * [GameSettingsAspect] is the file: a merge-and-rename JSON write, so a key the core put there
 *    (its own `volumeMaster`, `msaa`) survives an aspect change.
 */

/** The port's settings-file channel, as a seam a test can replace. Must never throw. */
fun interface WideScreenSink {
    /** @return true when [aspect] reached the file the core reads. */
    fun write(aspect: String): Boolean
}

/**
 * `files/game-settings.json`, the file the core and the launcher share.
 *
 * The same file `host/settings.c` calls `COLO_SETTINGS_SAVE`: a JSON object of the launcher's
 * setting names to the values' names as the in-game Settings screen shows them. The app owns the
 * `aspect` key and nothing else — every other key is read back and written again untouched, because
 * the core writes the player's in-game changes into the same object.
 */
internal object GameSettingsAspect {

    /** Beside `settings.json` in `Context.getFilesDir()` (`AppContainer.kt:53`). */
    const val NAME = "game-settings.json"

    /** The key the core reads the picture's shape from. */
    const val KEY_ASPECT = "aspect"

    private val json = Json { prettyPrint = true }

    /** The aspect currently on disk, or null when the file is absent or says nothing. */
    fun read(directory: File): String? = try {
        val file = File(directory, NAME)
        if (!file.isFile) null else {
            // Read the same place the write puts it: inside the "env" object.
            (json.parseToJsonElement(file.readText(Charsets.UTF_8))
                .jsonObject["env"] as? JsonObject)
                ?.get(KEY_ASPECT)
                ?.let { (it as? JsonPrimitive)?.content }
        }
    } catch (_: Throwable) {
        // Unreadable, or not a JSON object: the caller will rewrite it from scratch.
        null
    }

    /**
     * Write `{"aspect": aspect}` into [directory]/[NAME], keeping every other key.
     *
     * Written beside the target and renamed, the same rule `SettingsStore` follows: the core may
     * `fopen` this file at any moment, and a half-written object would make it fall back to 4:3.
     *
     * @return false when the directory cannot be created or written — never throws.
     */
    fun write(directory: File, aspect: String): Boolean = try {
        if (!directory.isDirectory && !directory.mkdirs()) {
            false
        } else {
            val file = File(directory, NAME)
            val existing = try {
                json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            } catch (_: Throwable) {
                JsonObject(emptyMap())
            }
            // The `aspect` key lives inside the `env` object: that is the block the core reads and
            // exports as environment variables (host/android_settings.c). Writing it at the top
            // level would produce a file the core parses and finds nothing in.
            val env = (existing["env"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
            env[KEY_ASPECT] = JsonPrimitive(aspect)
            val merged = JsonObject(
                existing.toMutableMap().apply {
                    put("version", JsonPrimitive(1))
                    put("env", JsonObject(env))
                    remove(KEY_ASPECT)
                }
            )
            val text = json.encodeToString(JsonElement.serializer(), merged) + "\n"
            val temporary = File(directory, "$NAME.part")
            temporary.writeText(text, Charsets.UTF_8)
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                // Some app-storage mounts refuse ATOMIC_MOVE; a plain rename is still atomic enough
                // on the same filesystem, and the `.part` file never has the real name.
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        }
    } catch (_: Throwable) {
        false
    }
}

/**
 * The real sink: write the aspect into the app's files directory.
 *
 * The directory is not known here — this object has no `Context`, and it is called from a
 * composition, not from an activity. [WideScreenRuntime.attachFilesDir] sets it when a host has one;
 * otherwise it is discovered from the process, which is exact rather than clever: the app's data
 * directory is `/data/user/0/<package>/files`, the package is the process name, and the process name
 * is the first field of `/proc/self/cmdline` (this is also the directory
 * `SDL_AndroidGetInternalStoragePath()` hands the core, `patches/android/0004-host-android-glue.patch:91`).
 * The `:remote` suffix a secondary process carries is stripped, and `/data/data/<package>/files` is
 * tried too because it is the same directory under its old name.
 */
internal object WideScreenSettingsFile : WideScreenSink {

    override fun write(aspect: String): Boolean {
        val directory = WideScreenRuntime.filesDir() ?: return false
        return GameSettingsAspect.write(directory, aspect)
    }
}

/**
 * What one push did.
 *
 * [Sent] and [Unavailable] carry the value that was attempted, [Unchanged] the value already in
 * force, so a caller (the log, a test, an in-game overlay) can say which without recomputing it.
 */
sealed interface WideScreenOutcome {

    /** The `aspect` string this outcome is about. */
    val aspect: String

    data class Sent(override val aspect: String) : WideScreenOutcome
    data class Unchanged(override val aspect: String) : WideScreenOutcome
    data class Unavailable(override val aspect: String) : WideScreenOutcome
}

/**
 * The state machine between a [PicturePreset] and the core's settings file.
 *
 * It writes at most one value per change: the renderer's rebuild is a real operation (it frees and
 * rebuilds the EFB, and `GXPC_SetWidescreen` is inert once the EFB exists), so a recomposition, a
 * rotation that does not change the aspect, or the same tap twice must not rewrite the file.
 * [lastSent] is only updated when the write *succeeded*, so a push that arrived before the storage
 * was reachable is retried by the next one instead of being remembered as done.
 */
class WideScreenBridge(private val sink: WideScreenSink = WideScreenSettingsFile) {

    private var lastSent: String? = null

    /** The value last confirmed written, or null when nothing has been confirmed this session. */
    val sent: String? get() = synchronized(this) { lastSent }

    /** Write [preset]'s value for a panel of [panelWidthDp] x [panelHeightDp]. */
    fun push(preset: PicturePreset, panelWidthDp: Int, panelHeightDp: Int): WideScreenOutcome =
        pushAspect(WideScreen.plan(preset, panelWidthDp, panelHeightDp).value)

    /** [push] for a [WideScreenMode], through [WideScreen.resolvePreset]. */
    fun push(mode: WideScreenMode, panelWidthDp: Int, panelHeightDp: Int): WideScreenOutcome =
        push(WideScreen.resolvePreset(mode, panelWidthDp, panelHeightDp), panelWidthDp, panelHeightDp)

    /**
     * Write [aspect] (a `COLO_WIDESCREEN` value) to the file.
     *
     * Synchronised because the launcher's composition and an in-game control may both call it; the
     * body is one small file write, so there is nothing to wait for.
     */
    fun pushAspect(aspect: String): WideScreenOutcome = synchronized(this) {
        if (aspect == lastSent) return WideScreenOutcome.Unchanged(aspect)
        if (!sink.write(aspect)) return WideScreenOutcome.Unavailable(aspect)
        lastSent = aspect
        WideScreenOutcome.Sent(aspect)
    }

    /**
     * Forget what was confirmed.
     *
     * A new game process reads the file at start, so the value on disk is what matters, not the
     * memo; resetting makes the next push write it again anyway. That is cheap (one small file) and
     * it repairs a file the core or the player deleted while the launcher was up.
     */
    fun reset() = synchronized(this) { lastSent = null }
}

/**
 * The process-wide bridge, and the calls the rest of the app makes.
 *
 * The game runs in the launcher's process (`SdlGameActivity` is an in-process `SDLActivity`), so one
 * instance is enough for the launcher, the second screen and an in-game control; nothing here holds
 * a `Context`.
 */
object WideScreenRuntime {

    private val bridge = WideScreenBridge()

    /** The value last confirmed written, for a log line or a test. */
    val sent: String? get() = bridge.sent

    /**
     * The directory the core reads `game-settings.json` from, set by a host that has a `Context`.
     *
     * Optional: when it is null the directory is discovered from the process (see
     * [WideScreenSettingsFile]). Tests point it at a temporary folder.
     */
    @Volatile
    var attachedFilesDir: File? = null

    /** Bind the app's files directory. Safe to call more than once. */
    fun attachFilesDir(directory: File) {
        attachedFilesDir = directory
    }

    /** The files directory in use, or null when the process cannot name one. */
    internal fun filesDir(): File? = attachedFilesDir ?: discoverFilesDir()

    private fun discoverFilesDir(): File? {
        val packageName = processName() ?: return null
        return listOf("/data/user/0/$packageName/files", "/data/data/$packageName/files")
            .map(::File)
            .firstOrNull { it.isDirectory }
    }

    /** The process's package name: the first NUL-separated field of `/proc/self/cmdline`. */
    private fun processName(): String? = try {
        File("/proc/self/cmdline").readBytes()
            .toString(Charsets.UTF_8)
            .substringBefore('\u0000')
            .substringBefore(':')
            .ifBlank { null }
    } catch (_: Exception) {
        null
    }

    /**
     * The mode (or the window) changed while the app is up: write the picture if it differs from
     * the one the file already has.
     */
    fun push(mode: WideScreenMode, screenWidthDp: Int, screenHeightDp: Int): WideScreenOutcome =
        bridge.push(mode, screenWidthDp, screenHeightDp)

    /** [push] for an explicit preset (a settings row that names 21:9 directly). */
    fun push(preset: PicturePreset, screenWidthDp: Int, screenHeightDp: Int): WideScreenOutcome =
        bridge.push(preset, screenWidthDp, screenHeightDp)

    /**
     * A game is about to start: write the picture again even when this process already wrote it,
     * because a core that has not read the file yet is the one case where "already there" is not
     * enough — and because the core may have rewritten the file from its own settings screen.
     *
     * Called by whoever hosts the game surface, before the core loads. It is here, and not in the
     * activity, so the launcher and the game surface share one memo instead of two.
     */
    fun pushOnStart(mode: WideScreenMode, screenWidthDp: Int, screenHeightDp: Int): WideScreenOutcome {
        bridge.reset()
        return bridge.push(mode, screenWidthDp, screenHeightDp)
    }

    /** [pushOnStart] for an explicit preset. */
    fun pushOnStart(preset: PicturePreset, screenWidthDp: Int, screenHeightDp: Int): WideScreenOutcome {
        bridge.reset()
        return bridge.push(preset, screenWidthDp, screenHeightDp)
    }
}
