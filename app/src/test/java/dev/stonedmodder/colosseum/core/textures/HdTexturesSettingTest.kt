package dev.stonedmodder.colosseum.core.textures

import dev.stonedmodder.colosseum.core.settings.SettingsChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The switch the core boots with.
 *
 * The test that matters is the last line of each case: what `SMS_TEXTURE_PACKS` becomes. That string
 * is what the core reads, so if it says "0" the game loads no pack — the toggle is real, not a label.
 */
class HdTexturesSettingTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private fun setting() = HdTexturesSetting.inAppFiles(temporary.root)

    @Test
    fun `with no settings file the textures are on`() {
        val setting = setting()

        assertTrue(setting.enabled())
        assertEquals(File(temporary.root, "game-settings.json").path, setting.file.path)
        assertEquals(
            File(temporary.root, "textures").absolutePath,
            setting.environment()["SMS_TEXTURE_PACKS"]
        )
    }

    @Test
    fun `off is the value the core reads as no packs`() {
        val setting = setting()

        setting.set(false)

        assertTrue(setting.file.isFile)
        assertFalse(setting.enabled())
        assertEquals("0", setting.environment()["SMS_TEXTURE_PACKS"])
    }

    @Test
    fun `on again restores the pack folder for the core`() {
        val setting = setting()
        setting.set(false)

        setting.set(true)

        assertTrue(setting.enabled())
        assertEquals(
            File(temporary.root, "textures").absolutePath,
            setting.environment()["SMS_TEXTURE_PACKS"]
        )
    }

    @Test
    fun `the switch is read back from the file by a fresh channel`() {
        setting().set(false)

        // As after a restart, or from the core's own reader.
        val fresh = HdTexturesSetting(SettingsChannel(temporary.root))
        assertFalse(fresh.enabled())
    }

    @Test
    fun `turning the switch off keeps the other settings another screen owns`() {
        val channel = SettingsChannel(temporary.root)
        val before = channel.read()

        setting().set(false)

        val after = channel.read()
        assertFalse(after.textures)
        // Every other field is whatever the channel's own defaults are, unchanged by the write.
        assertEquals(before.copy(textures = false).msaa, after.msaa)
        assertEquals(before.copy(textures = false).widescreen, after.widescreen)
        assertEquals(before.copy(textures = false).frameRate, after.frameRate)
        // And the environment still carries the unrelated keys.
        assertTrue(channel.environment(after).containsKey("SMS_TEXTURE_PACKS"))
        assertTrue(channel.environment(after).containsKey("SMS_MSAA"))
    }
}
