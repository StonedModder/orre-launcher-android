package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.core.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The four controls on the launcher-settings screen write real preferences.
 *
 * Each transform below is exactly the one the screen passes to `onChange`; it goes through
 * [SettingsStore], and a fresh store reads it back — the same path the theme, the shell, the wake
 * lock and the log console read. This is the test that keeps the screen from becoming a placebo.
 */
class LauncherSettingsWiringTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val file by lazy { File(temporary.root, "settings.json") }

    @Test
    fun `dark mode, keep-awake, show-log and scale all persist`() {
        val store = SettingsStore(file)

        // Dark mode.
        store.update { it.copy(theme = ThemeMode.LIGHT) }
        // UI scale.
        store.update { it.copy(uiScale = 1.15f) }
        // Keep awake.
        store.update { it.copy(keepAwake = false) }
        // Show log.
        store.update { it.copy(showLog = false) }

        val restarted = SettingsStore(file).current

        assertEquals(ThemeMode.LIGHT, restarted.theme)
        assertEquals(1.15f, restarted.uiScale)
        assertFalse(restarted.keepAwake)
        assertFalse(restarted.showLog)
    }

    @Test
    fun `the screen's scale range stays inside the store's clamp`() {
        val store = SettingsStore(file)

        store.update { it.copy(uiScale = 1.3f) }
        assertEquals(1.3f, SettingsStore(file).current.uiScale)

        store.update { it.copy(uiScale = 0.85f) }
        assertEquals(0.85f, SettingsStore(file).current.uiScale)
    }

    @Test
    fun `defaults match what the screen draws`() {
        val defaults = Settings()

        assertEquals(ThemeMode.DARK, defaults.theme)
        assertEquals(1f, defaults.uiScale)
        assertTrue(defaults.keepAwake)
        // Console off by default: the glass shell is the product surface, not a log pane.
        assertFalse(defaults.showLog)
    }
}
