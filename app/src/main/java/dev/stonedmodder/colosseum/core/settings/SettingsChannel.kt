/*
 * The channel: one file, written before the core loads, plus one JNI call for live changes.
 *
 * Why a file and not the environment. The desktop starts the game with 29 environment variables and
 * up to thirty more (`orre-launcher/src/port.js:492-596`). Android has no equivalent: an app cannot
 * export a variable into SDL's process. That is not a guess — it was measured twice. An exported
 * `COLO_COMPANION` never arrived and the second screen sat on "Waiting for the game"
 * (`core/data/AppContainer.kt:62-72`), and `SdlGameActivity.getArguments()` returns `emptyArray()`
 * (`SdlGameActivity.kt:31`), so there is no argv either. The native entry point reads exactly one
 * variable, `COLO_DISC` (`patches/android/0004-host-android-glue.patch:111`), and that is the whole
 * settings surface the core has today.
 *
 * So both sides agree on a file in the app's private storage — the same directory SDL calls the
 * internal storage path, which is where `disc.iso` already lives and where the core already looks:
 *
 *     /data/user/0/dev.stonedmodder.colosseum/files/game-settings.json
 *
 * The core reads it once, at the top of `colo_boot()`, before any subsystem initialises, and calls
 * `setenv(name, value, 1)` for each entry of its `env` object. Everything else — clamping, defaults,
 * "the player changed nothing" — is decided here, on the Kotlin side, so the C side is a loop.
 *
 * Timing is the contract, and it is the launcher's to keep: [write] must have returned before the
 * activity that loads the library is started. `NativePortLauncher` is the one place that starts it,
 * so the write belongs beside that call, not in `onCreate` of the game activity — by then SDL may
 * already have loaded the library on another thread.
 *
 * The write is atomic (temp file, fsync, rename) because the reader is another process that may
 * start between two writes: a half-written JSON document would make the core boot with defaults, and
 * a player would see their settings silently ignored.
 */

package dev.stonedmodder.colosseum.core.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.FileOutputStream

/**
 * The one native call this contract adds.
 *
 * Implemented by the core as a JNI method on `NativeSettingsBridge` — the exact symbol is
 *
 *     Java_dev_stonedmodder_colosseum_core_settings_NativeSettingsBridge_nativeApplySettings
 *         (JNIEnv*, jobject, jstring) -> jint
 *
 * where the `jobject` is the Kotlin object's singleton and the `jstring` is the same JSON document
 * that was just written to disk. It returns 0 when the core took the document, a negative code when
 * it did not. A launcher-side fake lets the JVM tests assert the channel without a device.
 */
fun interface SettingsBridge {
    /** @return one of the `CODE_*` constants in [SettingsChannel]. */
    fun apply(json: String): Int
}

/**
 * [SettingsBridge] over the shipped core's JNI entry point.
 *
 * It never loads the library itself. The library is loaded by SDL when the game activity starts, in
 * *this* process — the game runs in a second activity of the same process (`00-architecture.md`
 * §1.9) — so the call succeeds exactly while the game is running and throws
 * `UnsatisfiedLinkError` before that. Loading it here instead would run SDL's `JNI_OnLoad` at a
 * moment SDL did not choose, to no benefit: the file is already written, and the next boot reads it.
 */
object NativeSettingsBridge : SettingsBridge {

    /**
     * The core's live-apply entry point. Deliberately declared here and not in `SdlGameActivity`:
     * the settings package owns the contract, and a test double can stand in for it.
     */
    private external fun nativeApplySettings(json: String): Int

    override fun apply(json: String): Int = try {
        nativeApplySettings(json)
    } catch (_: UnsatisfiedLinkError) {
        SettingsChannel.CODE_NOT_RUNNING
    } catch (_: Throwable) {
        SettingsChannel.CODE_NOT_RUNNING
    }
}

/** What happened to a live change. */
sealed interface LiveApply {

    /** The core read the document and took it without a restart. */
    data object Applied : LiveApply

    /** The file is written and will be read at the next launch; the core is not running, or is older. */
    data object NextLaunch : LiveApply

    /** The core read the document and refused it. The file is still written. */
    data class Refused(val code: Int) : LiveApply
}

/**
 * The settings file, and the side files it names.
 *
 * @param filesDir the app's internal files directory — `context.filesDir`, which is also what
 *   `SDL_AndroidGetInternalStoragePath()` returns and where `disc.iso` is staged.
 * @param paths where the texture folders, language pack, bindings file and the game's own settings
 *   file are. Defaults to [SettingsPaths.forApp].
 * @param capabilities what the installed core understands, for the randomizer's bit layout.
 * @param bridge the JNI call; [NativeSettingsBridge] in the app, a fake in a test.
 */
class SettingsChannel(
    filesDir: File,
    val paths: SettingsPaths = SettingsPaths.forApp(filesDir),
    private val capabilities: RandomizerCapabilities = RandomizerCapabilities(),
    private val bridge: SettingsBridge = NativeSettingsBridge
) {

    /** The file the core reads. Its name is [SettingsSchema.FILE_NAME] on both sides. */
    val file: File = File(filesDir, SettingsSchema.FILE_NAME)

    /** The bindings file, when the player changed a control. */
    val bindingsFile: File? get() = paths.bindingsFile

    /** The file the game writes its own Settings changes to (`COLO_SETTINGS_SAVE`). */
    val gameChangesFile: File? get() = paths.gameChangesFile

    // ------------------------------------------------------------------ writing

    /**
     * Writes the settings, and the bindings file when there are bindings to write.
     *
     * @return true when the settings file is in place. A false return is not an exception the
     *   caller has to handle: the next launch simply reads whatever was there before, which is the
     *   previous settings rather than a half-written document.
     */
    fun write(settings: GameSettings): Boolean {
        val sanitized = SettingsSchema.sanitize(settings)
        writeBindings(sanitized)
        return writeAtomically(file, SettingsSchema.encode(sanitized, paths, capabilities))
    }

    /**
     * Writes [settings] and tells a running core about them.
     *
     * The file is written first and unconditionally: it is the guarantee. The JNI call is the
     * courtesy that lets a volume change be heard without leaving the game.
     */
    fun applyLive(settings: GameSettings): LiveApply {
        val sanitized = SettingsSchema.sanitize(settings)
        write(sanitized)
        val json = SettingsSchema.encode(sanitized, paths, capabilities)
        return when (val code = bridge.apply(json)) {
            CODE_APPLIED -> LiveApply.Applied
            CODE_NOT_RUNNING -> LiveApply.NextLaunch
            else -> LiveApply.Refused(code)
        }
    }

    /** Removes the settings file, which makes the next launch the game's own defaults. */
    fun clear() {
        runCatching { if (file.exists()) file.delete() }
        runCatching { File(file.parentFile, file.name + ".tmp").delete() }
        paths.bindingsFile?.let { runCatching { it.delete() } }
    }

    /**
     * `bindings.txt`, or no file at all when nothing was changed.
     *
     * The desktop only names `COLO_BINDINGS` when a binding differs from the game's own
     * (`main.js:1165-1170`); doing the same here keeps "reset all to defaults" honest — it deletes
     * the file instead of writing the defaults into it.
     */
    private fun writeBindings(settings: GameSettings) {
        val target = paths.bindingsFile ?: return
        if (ControllerBindings.isEmpty(settings.keyBindings, settings.padBindings)) {
            runCatching { if (target.exists()) target.delete() }
            return
        }
        writeAtomically(
            target,
            ControllerBindings.fileText(settings.keyBindings, settings.padBindings)
        )
    }

    // ------------------------------------------------------------------ reading

    /**
     * The settings on disk, or the desktop's defaults.
     *
     * Never throws: an absent, empty, corrupt or half-written file is the defaults. A file written by
     * a newer launcher is read field by field, so a field this build does not know is ignored and
     * everything else survives.
     */
    fun read(): GameSettings {
        if (!file.isFile) return GameSettings()
        val text = runCatching { file.readText() }.getOrNull() ?: return GameSettings()
        return SettingsSchema.decode(text)
    }

    /** The environment these settings would hand the core, for a diagnostics screen or a test. */
    fun environment(settings: GameSettings): Map<String, String> =
        SettingsSchema.toEnvironment(SettingsSchema.sanitize(settings), paths, capabilities)

    // ------------------------------------------------------------------ the game's own changes

    /**
     * Reads the changes the player made on the game's own Settings screen, and applies them.
     *
     * The game writes `{"msaa":"4x","volumeMusic":"60"}` — the launcher's setting names and the
     * values as its screen shows them — to the file named by `COLO_SETTINGS_SAVE`, and the desktop
     * reads and deletes it every half second while the game runs (`game-settings.js:69-74`). This is
     * the same translation, for the settings this app has a field for; a value it cannot read is
     * dropped rather than guessed at.
     *
     * @return the settings with the changes applied, or null when the file was absent or held
     *   nothing this build understands.
     */
    fun takeGameChanges(current: GameSettings = read()): GameSettings? {
        val target = paths.gameChangesFile ?: return null
        if (!target.isFile) return null
        val text = runCatching { target.readText() }.getOrNull()
        // Removed before parsing, as the desktop does: a change is taken once, not once per poll.
        runCatching { target.delete() }
        if (text.isNullOrBlank()) return null
        return translateGameChanges(text, current)
    }

    companion object {

        /** The core took the document. */
        const val CODE_APPLIED = 0

        /** The library is not loaded in this process, so the game is not running (or is older). */
        const val CODE_NOT_RUNNING = -1

        /** The document was not JSON, or had no `env` object. */
        const val CODE_MALFORMED = -2

        /** The document's version is one the core does not read. */
        const val CODE_VERSION = -3

        /** A crash was caught inside the core while applying; the file is still authoritative. */
        const val CODE_INTERNAL = -4

        /**
         * Translates the game's own `{"key": "label"}` document into [GameSettings].
         *
         * The readers are `game-settings.js:24-54` one for one. Only the keys this app has a field
         * for are handled: `exclusiveResolution` and `display` are desktop display concepts that
         * Android resolves itself, but they are read anyway so a shared file stays meaningful.
         */
        fun translateGameChanges(text: String, current: GameSettings): GameSettings? {
            val root = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return null
            var settings = current
            var changed = false
            for ((key, value) in root) {
                val label = (value as? JsonPrimitive)?.content ?: continue
                val next = applyChange(settings, key, label) ?: continue
                if (next != settings) {
                    settings = next
                    changed = true
                }
            }
            return if (changed) settings else null
        }

        /** One key from the game's document, or null when it is not one this build understands. */
        private fun applyChange(settings: GameSettings, key: String, label: String): GameSettings? =
            when (key) {
                "fullscreen" -> onOff(label)?.let { settings.copy(fullscreen = it) }
                "fullscreenMode" -> when (label) {
                    "Borderless" -> settings.copy(fullscreenMode = FullscreenMode.DESKTOP)
                    "Exclusive" -> settings.copy(fullscreenMode = FullscreenMode.EXCLUSIVE)
                    else -> null
                }
                "exclusiveResolution" -> {
                    val match = Regex("^(\\d{3,5}) x (\\d{3,5})$").find(label)
                    when {
                        label == "Desktop" -> settings.copy(exclusiveResolution = "desktop")
                        match != null -> settings.copy(
                            exclusiveResolution = "${match.groupValues[1]}x${match.groupValues[2]}"
                        )
                        else -> null
                    }
                }
                "display" -> {
                    val match = Regex("^Monitor (\\d+)( \\(primary\\))?$").find(label)
                    when {
                        match == null -> null
                        match.groupValues[2].isNotEmpty() ->
                            settings.copy(display = DisplayTarget.Primary)
                        else -> settings.copy(
                            display = DisplayTarget.Monitor(match.groupValues[1].toInt())
                        )
                    }
                }
                "aspect" -> when (label) {
                    "Keep" -> settings.copy(aspect = Aspect.KEEP)
                    "Stretch" -> settings.copy(aspect = Aspect.STRETCH)
                    "Whole Multiples" -> settings.copy(aspect = Aspect.INTEGER)
                    else -> null
                }
                "brightness" -> number(label, 50, 200)?.let { settings.copy(brightness = it) }
                "frameRate" -> when (label) {
                    "30 fps" -> settings.copy(frameRate = 30)
                    "60 fps" -> settings.copy(frameRate = 60)
                    "120 fps" -> settings.copy(frameRate = 120)
                    else -> null
                }
                "vsync" -> when (label) {
                    "Off" -> settings.copy(vsync = Vsync.OFF)
                    "On" -> settings.copy(vsync = Vsync.ON)
                    "Adaptive" -> settings.copy(vsync = Vsync.ADAPTIVE)
                    else -> null
                }
                "overlay" -> onOff(label)?.let { settings.copy(overlay = it) }
                "resolution" ->
                    if (label == "Native") {
                        settings.copy(resolution = 1)
                    } else {
                        times(label, listOf(2, 3, 4, 5, 6))?.let { settings.copy(resolution = it) }
                    }
                "msaa" -> times(label, listOf(2, 4, 8))?.let { settings.copy(msaa = it) }
                "fxaa" -> onOff(label)?.let { settings.copy(fxaa = it) }
                "anisotropic" ->
                    times(label, listOf(2, 4, 8, 16))?.let { settings.copy(anisotropic = it) }
                "sharpen" ->
                    if (label == "Off") {
                        settings.copy(sharpen = 0)
                    } else {
                        number(label, 0, 100)?.let { settings.copy(sharpen = it) }
                    }
                "presentFilter" -> when (label) {
                    "Bilinear" -> settings.copy(presentFilter = PresentFilter.BILINEAR)
                    "Sharp" -> settings.copy(presentFilter = PresentFilter.SHARP)
                    "Nearest" -> settings.copy(presentFilter = PresentFilter.NEAREST)
                    "FSR 1" -> settings.copy(presentFilter = PresentFilter.FSR)
                    "NIS" -> settings.copy(presentFilter = PresentFilter.NIS)
                    else -> null
                }
                "fsrMode" -> FsrMode.entries
                    .firstOrNull { it.wire == label.lowercase().filter { c -> !c.isWhitespace() } }
                    ?.let { settings.copy(fsrMode = it) }
                "textures" -> onOff(label)?.let { settings.copy(textures = it) }
                "shaderWarmup" -> onOff(label)?.let { settings.copy(shaderWarmup = it) }
                "volumeMaster" -> number(label, 0, 100)?.let { settings.copy(volumeMaster = it) }
                "volumeMusic" -> number(label, 0, 100)?.let { settings.copy(volumeMusic = it) }
                "volumeEffects" -> number(label, 0, 100)?.let { settings.copy(volumeEffects = it) }
                else -> null
            }

        /** `On`/`Off`, as the game's screen spells them. */
        private fun onOff(label: String): Boolean? = when (label) {
            "On" -> true
            "Off" -> false
            else -> null
        }

        /** A whole number in `lo..hi`, or null. */
        private fun number(label: String, lo: Int, hi: Int): Int? {
            val value = label.toIntOrNull() ?: return null
            return if (value in lo..hi) value else null
        }

        /** `Off` is 0; `2x` is 2 when 2 is allowed, else null. */
        private fun times(label: String, allowed: List<Int>): Int? {
            if (label == "Off") return 0
            val match = Regex("^(\\d+)x$").find(label) ?: return null
            val value = match.groupValues[1].toIntOrNull() ?: return null
            return if (value in allowed) value else null
        }
    }
}

/**
 * Writes [text] to [target] through a sibling temp file and a rename.
 *
 * `rename(2)` is atomic within one filesystem, which is the whole point: a reader in another process
 * sees either the old document or the new one, never a truncated one. The temp file is fsynced
 * before the rename so a power loss leaves the old file rather than an empty one. If the rename is
 * refused for any reason the direct write still leaves a complete document — just without that
 * guarantee — and the temp file is removed either way.
 *
 * @return true when the document is in place at [target].
 */
internal fun writeAtomically(target: File, text: String): Boolean {
    val parent = target.parentFile
    if (parent != null && !parent.exists()) parent.mkdirs()
    val temporary = File(parent, target.name + ".tmp")
    val bytes = text.toByteArray(Charsets.UTF_8)
    try {
        FileOutputStream(temporary).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (temporary.renameTo(target)) return true
    } catch (_: Exception) {
        // Fall through: a settings write must not throw into a launch.
    }
    val written = runCatching { target.writeBytes(bytes) }.isSuccess
    runCatching { if (temporary.exists()) temporary.delete() }
    return written
}
