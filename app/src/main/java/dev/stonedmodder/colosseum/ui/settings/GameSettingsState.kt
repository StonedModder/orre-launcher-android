/*
 * The five settings pages' state: one GameSettings, one writer.
 *
 * The model and the file are `core/settings`' (agent 1): [GameSettings] is theirs and
 * [SettingsChannel] is the store — `read()` and `write()`/`applyLive()`. Nothing in this package
 * defines a settings model or a second file format; a page turns a gesture into a new [GameSettings]
 * with `.copy(...)` and hands it to [GameSettingsState.update], which saves it.
 *
 * Saving goes through `applyLive` rather than `write`, so a volume change is heard in a game that is
 * already running (the core's JNI entry point) and is still on disk for the next launch. What
 * happened is kept in [status] and shown in the page's prompt bar, because "the slider moved" is not
 * evidence that anything was stored.
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.stonedmodder.colosseum.core.data.AppContainer
import dev.stonedmodder.colosseum.core.settings.GameSettings
import dev.stonedmodder.colosseum.core.settings.LiveApply
import dev.stonedmodder.colosseum.core.settings.SettingsChannel

/**
 * Where a change goes.
 *
 * @return the line the prompt bar should show, or null for a writer that has nothing to say (a test).
 */
fun interface GameSettingsWriter {
    fun save(settings: GameSettings): String?
}

/**
 * The current settings and the last save's outcome.
 *
 * @property settings what the pages read. Compose observes it, so a write redraws every row.
 * @property status the one line the prompt bar shows after a change, or null before the first one.
 */
class GameSettingsState(
    initial: GameSettings,
    private val writer: GameSettingsWriter
) {

    var settings by mutableStateOf(initial)
        private set

    var status by mutableStateOf<String?>(null)
        private set

    /**
     * Applies [transform] and saves the result.
     *
     * A transform that returns the same settings is not saved: the presets set six keys at once, and
     * re-picking the preset already applied would otherwise rewrite the file on every press. Every
     * transform that changes anything is written — a control that only redrew itself would be the
     * placebo this package exists to avoid.
     */
    fun update(transform: (GameSettings) -> GameSettings) {
        val next = transform(settings)
        if (next == settings) {
            status = "Already set"
            return
        }
        settings = next
        status = writer.save(next) ?: "Saved"
    }

    /** Re-reads the settings, for when the game's own Settings screen changed them. */
    fun reload(load: () -> GameSettings) {
        settings = load()
    }
}

/**
 * A state backed by the real file, read once and written on every change.
 *
 * @param channel the store, or null when there is none (a preview, or a JVM test of a screen): the
 *   pages then work against the defaults and say so instead of throwing.
 */
@Composable
fun rememberGameSettingsState(channel: SettingsChannel?): GameSettingsState = remember(channel) {
    if (channel == null) {
        GameSettingsState(GameSettings(), GameSettingsWriter { null })
    } else {
        GameSettingsState(channel.read()) { settings ->
            when (val result = channel.applyLive(settings)) {
                LiveApply.Applied -> "Saved · the game has it"
                LiveApply.NextLaunch -> "Saved · used next launch"
                is LiveApply.Refused -> "Saved · the game refused it (${result.code})"
            }
        }
    }
}

/**
 * The settings state a hosted page reads.
 *
 * The shell hosts the five pages by route (`ui/nav/SettingsScreens.kt`), so each one is entered with
 * no arguments and has to find the file itself. [AppContainer] is the process's single container and
 * owns `filesDir`, which is where `game-settings.json` lives; before the container exists (a preview,
 * a JVM test) the pages still compose, against the defaults.
 */
@Composable
fun rememberPageSettings(): GameSettingsState =
    rememberGameSettingsState(remember { AppContainer.peek()?.let { SettingsChannel(it.filesDir) } })
