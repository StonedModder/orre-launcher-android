package dev.stonedmodder.colosseum.core.data

import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.StartPage
import dev.stonedmodder.colosseum.core.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Settings survive a restart, and never stop the app when the file is bad. */
class SettingsStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val file by lazy { File(temporary.root, "settings.json") }

    @Test
    fun `a missing file means defaults`() {
        val store = SettingsStore(file)
        assertEquals(Settings(), store.current)
        assertFalse(file.exists())
    }

    @Test
    fun `a change is written and read back by a new instance`() {
        val store = SettingsStore(file)
        store.update {
            it.copy(theme = ThemeMode.LIGHT, secondScreenMode = SecondScreenMode.SAVES, showLog = false)
        }
        assertTrue(file.isFile)

        val restarted = SettingsStore(file)
        assertEquals(ThemeMode.LIGHT, restarted.current.theme)
        assertEquals(SecondScreenMode.SAVES, restarted.current.secondScreenMode)
        assertFalse(restarted.current.showLog)
    }

    @Test
    fun `the written file is valid JSON and no temporary file is left behind`() {
        val store = SettingsStore(file)
        store.update { it.copy(secondScreenMode = SecondScreenMode.SAVES, lastPage = StartPage.SAVES) }
        val text = file.readText()
        assertTrue(text.contains("\"secondScreenMode\""))
        assertTrue(text.contains("SAVES"))
        assertNull(temporary.root.listFiles()!!.firstOrNull { it.name.endsWith(".part") })
    }

    @Test
    fun `a corrupt file falls back to defaults and can be replaced`() {
        file.writeText("{ this is not json")
        val store = SettingsStore(file)
        assertEquals(Settings(), store.current)
        store.update { it.copy(showLog = false) }
        assertFalse(SettingsStore(file).current.showLog)
    }

    @Test
    fun `an unknown enum value loses only that field`() {
        file.writeText(
            """
            {
              "theme": "PURPLE",
              "secondScreenMode": "COMPANION"
            }
            """.trimIndent()
        )
        val store = SettingsStore(file)
        assertEquals(ThemeMode.DARK, store.current.theme)
        assertEquals(SecondScreenMode.COMPANION, store.current.secondScreenMode)
    }

    @Test
    fun `a settings file with an emulator target still loads and ignores that field`() {
        file.writeText(
            """
            {
              "theme": "LIGHT",
              "launchTarget": "org.dolphinemu.dolphinemu",
              "stageDisc": true,
              "stageTreeUri": "content://tree/old",
              "emulatorArgs": "-v",
              "secondScreenMode": "STATUS",
              "showLog": false
            }
            """.trimIndent()
        )
        val store = SettingsStore(file)
        assertEquals(ThemeMode.LIGHT, store.current.theme)
        assertEquals(SecondScreenMode.STATUS, store.current.secondScreenMode)
        assertFalse(store.current.showLog)
        // The old field is not part of the model, and the next write drops it.
        store.update { it.copy(showAdvanced = true) }
        assertFalse(file.readText().contains("launchTarget"))
    }

    @Test
    fun `fields from a newer version are ignored`() {
        file.writeText("""{"theme":"LIGHT","somethingNew":true}""")
        assertEquals(ThemeMode.LIGHT, SettingsStore(file).current.theme)
    }

    @Test
    fun `a hand-edited scale is clamped to the supported range`() {
        file.writeText("""{"uiScale": 9.0}""")
        assertEquals(SettingsStore.MAX_SCALE, SettingsStore(file).current.uiScale, 0.001f)
        val store = SettingsStore(file)
        store.update { it.copy(uiScale = 0.1f) }
        assertEquals(SettingsStore.MIN_SCALE, store.current.uiScale, 0.001f)
    }

    @Test
    fun `updates are serialised so neither is lost`() {
        val store = SettingsStore(file)
        store.update { it.copy(showAdvanced = true) }
        store.update { it.copy(keepAwake = false) }
        assertTrue(store.current.showAdvanced)
        assertFalse(store.current.keepAwake)
        assertEquals(store.current, SettingsStore(file).current)
    }

    @Test
    fun `the state flow follows every update`() {
        val store = SettingsStore(file)
        val seen = mutableListOf<Settings>()
        seen += store.state.value
        // Default is off; flip it on so the flow is forced to emit a new value.
        store.update { it.copy(showLog = true) }
        seen += store.state.value
        assertFalse(seen.first().showLog)
        assertTrue(seen.last().showLog)
    }
}
