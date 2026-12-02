/*
 * The HD-texture switch, as the core reads it.
 *
 * The toggle used to write a `.off` marker into the texture folder that nothing ever opened. The
 * pack folder was still on disk, still named by the texture path the core was given, and turning the
 * switch off changed a label and nothing else — a placebo setting.
 *
 * The core does not read files in the texture folder. It reads the launcher's settings channel:
 * `files/game-settings.json`, whose `env` half becomes the process environment the core boots with
 * (`core/settings/SettingsSchema.kt`, `SMS_TEXTURE_PACKS`). Off is the string `"0"`, which the core
 * reads as "no packs"; on is the folder list. So the switch belongs in that channel, and this class
 * is the only thing in the texture code that knows it exists.
 *
 * Why an adapter instead of a second file: a setting is only real if the reader is the same reader
 * the game uses. Writing `hdTextures` into some other file would be a fresh placebo with better
 * spelling. [KEY] names the setting the way this app talks about it; the channel's field is
 * `textures` (the desktop launcher's name) and its environment key is `SMS_TEXTURE_PACKS`.
 */

package dev.stonedmodder.colosseum.core.textures

import dev.stonedmodder.colosseum.core.settings.SettingsChannel
import java.io.File

/**
 * The HD-texture switch, stored in the settings channel the core boots from.
 *
 * @param channel the app's settings channel; [inAppFiles] builds the one the app uses.
 */
class HdTexturesSetting(private val channel: SettingsChannel) {

    /** The settings file the core reads: `files/game-settings.json`. */
    val file: File get() = channel.file

    /**
     * Whether the core will load the HD pack at its next boot.
     *
     * Read from the channel, not from a field of this object: an absent file or an absent field
     * means on, which is what a player who never touched the switch expects.
     */
    fun enabled(): Boolean = channel.read().textures

    /**
     * Writes the switch into the channel, keeping every other setting.
     *
     * The channel sanitizes and re-encodes the whole document, so a key another screen owns (aspect,
     * a volume, the game's own in-game changes) survives this call.
     */
    fun set(enabled: Boolean) {
        val current = channel.read()
        channel.write(current.copy(textures = enabled))
    }

    /**
     * The environment the core will boot with, for a diagnostics screen or a test.
     *
     * `SMS_TEXTURE_PACKS` is `"0"` when the switch is off and the pack folder list when it is on.
     */
    fun environment(): Map<String, String> = channel.environment(channel.read())

    companion object {
        /** The name this app uses for the switch. The channel stores it as `textures`. */
        const val KEY = "hdTextures"

        /** `files/game-settings.json` under the app's files directory. */
        fun inAppFiles(filesDir: File): HdTexturesSetting = HdTexturesSetting(SettingsChannel(filesDir))
    }
}
