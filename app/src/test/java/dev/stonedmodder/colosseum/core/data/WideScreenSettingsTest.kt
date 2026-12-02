package dev.stonedmodder.colosseum.core.data

import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.core.WideScreenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The layout override has to survive a restart, because it is persisted like every other setting
 * rather than held in the UI: a player who forces the rail on a phone must find it still forced
 * after the process is killed, and a settings file written before this field existed must keep
 * meaning "let the width decide".
 */
class WideScreenSettingsTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val file by lazy { File(temporary.root, "settings.json") }

    @Test
    fun `the default is auto`() {
        assertEquals(WideScreenMode.AUTO, SettingsStore(file).current.wideScreen)
    }

    @Test
    fun `a file without the field still means auto`() {
        file.writeText("""{"theme":"LIGHT","showLog":false}""")
        val store = SettingsStore(file)
        assertEquals(WideScreenMode.AUTO, store.current.wideScreen)
        assertEquals(ThemeMode.LIGHT, store.current.theme)
    }

    @Test
    fun `wide and narrow are written and read back by a new instance`() {
        val store = SettingsStore(file)
        store.update { it.copy(wideScreen = WideScreenMode.WIDE) }
        assertTrue(file.readText().contains("\"wideScreen\""))
        assertTrue(file.readText().contains("WIDE"))
        assertEquals(WideScreenMode.WIDE, SettingsStore(file).current.wideScreen)

        store.update { it.copy(wideScreen = WideScreenMode.NARROW) }
        assertEquals(WideScreenMode.NARROW, SettingsStore(file).current.wideScreen)
    }

    @Test
    fun `a hand-edited mode falls back to auto and keeps the other settings`() {
        file.writeText("""{"wideScreen":"GIGANTIC","theme":"LIGHT","showLog":false}""")
        val store = SettingsStore(file)
        assertEquals(WideScreenMode.AUTO, store.current.wideScreen)
        assertEquals(ThemeMode.LIGHT, store.current.theme)
        assertEquals(false, store.current.showLog)
    }

    @Test
    fun `the rest of the settings are untouched by a layout flip`() {
        val store = SettingsStore(file)
        store.update { it.copy(showLog = false, theme = ThemeMode.LIGHT) }
        store.update { it.copy(wideScreen = WideScreenMode.NARROW) }
        val reloaded = SettingsStore(file).current
        assertEquals(WideScreenMode.NARROW, reloaded.wideScreen)
        assertEquals(ThemeMode.LIGHT, reloaded.theme)
        assertEquals(false, reloaded.showLog)
    }
}
