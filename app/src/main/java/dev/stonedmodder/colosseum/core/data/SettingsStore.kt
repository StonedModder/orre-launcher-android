/*
 * Settings: one JSON file, one StateFlow, atomic writes.
 *
 * The desktop launcher keeps its settings in the Electron user-data folder; Android has no such
 * place, so they live in the app's own storage. A settings file that cannot be read must never stop
 * the app from starting, and a crash mid-write must never leave a half-written file: both rules are
 * why [SettingsStore] writes beside the target and renames, and why every failure falls back to
 * defaults instead of throwing.
 */

package dev.stonedmodder.colosseum.core.data

import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.StartPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class SettingsStore(
    private val file: File,
    private val json: Json = DEFAULT_JSON
) {

    private val lock = Any()
    private val mutable = MutableStateFlow(read())

    init {
        migrateLegacyDefaults()
    }

    /**
     * One-time migration for the redesigned library.
     *
     * The activity log used to default to **on**, so every profile written before that changed has
     * `showLog: true` in its file — not because the player chose it, but because it was the default.
     * Docked across the foot of the library that console takes the room the game tile's name and
     * status need, which is exactly what made the tile look truncated.
     *
     * The stored value is therefore cleared once. The marker file is what keeps it to once: after
     * this migration a player who turns the console back on has made a real choice, and [read] will
     * respect it from then on. Migration is best-effort — a failure to write must never stop the app
     * starting, so it falls through to the in-memory value either way.
     */
    private fun migrateLegacyDefaults() {
        val directory = file.parentFile ?: return
        val marker = File(directory, "showlog-default.migrated")
        if (marker.exists()) return
        synchronized(lock) {
            if (mutable.value.showLog) {
                val next = mutable.value.copy(showLog = false)
                try {
                    write(next)
                } catch (_: java.io.IOException) {
                }
                mutable.value = next
            }
            runCatching {
                if (!directory.isDirectory) directory.mkdirs()
                marker.createNewFile()
            }
        }
    }

    val state: StateFlow<Settings> = mutable.asStateFlow()

    val current: Settings get() = mutable.value

    /**
     * Replaces the settings with [transform] of the current value and returns the result.
     *
     * Serialised: the caller's transform runs against the value that was current when it started,
     * so two near-simultaneous changes (a settings tap and a launch target pick) cannot overwrite
     * each other with stale copies. A write that fails (storage full) still applies for this
     * session: the player's tap is not lost, and the next successful write persists everything.
     */
    fun update(transform: (Settings) -> Settings): Settings = synchronized(lock) {
        val next = sanitise(transform(mutable.value))
        try {
            write(next)
        } catch (_: java.io.IOException) {
        }
        mutable.value = next
        next
    }

    /** Writes [settings] as they are (still clamped to the ranges the UI supports). */
    fun replace(settings: Settings): Settings = update { settings }

    /** Re-reads the file; used when something outside this process may have restored it. */
    fun reload(): Settings = synchronized(lock) {
        val loaded = read()
        mutable.value = loaded
        loaded
    }

    private fun read(): Settings {
        if (!file.isFile) return Settings()
        return try {
            sanitise(json.decodeFromString(Settings.serializer(), file.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            // Unreadable or from an incompatible version: defaults beat a crash on start.
            Settings()
        }
    }

    private fun write(settings: Settings) {
        val directory = file.parentFile ?: return
        if (!directory.isDirectory && !directory.mkdirs()) return
        val text = json.encodeToString(Settings.serializer(), settings)
        val temporary = File(directory, "${file.name}.part")
        try {
            FileOutputStream(temporary).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            Files.move(
                temporary.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } finally {
            temporary.delete()
        }
    }

    /** Keeps a value a corrupt or hand-edited file could put out of range inside the UI's limits. */
    private fun sanitise(settings: Settings): Settings = settings.copy(
        uiScale = settings.uiScale.takeIf { it.isFinite() }?.coerceIn(MIN_SCALE, MAX_SCALE) ?: 1f,
        lastPage = settings.lastPage.takeIf { it in StartPage.entries } ?: StartPage.PLAY
    )

    companion object {
        const val MIN_SCALE = 0.75f
        const val MAX_SCALE = 1.5f

        /**
         * Lenient on purpose: a newer version's fields are ignored, an unknown enum value falls
         * back to that field's default rather than losing every other setting, and defaults are
         * written so the file stays readable.
         */
        val DEFAULT_JSON: Json = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
