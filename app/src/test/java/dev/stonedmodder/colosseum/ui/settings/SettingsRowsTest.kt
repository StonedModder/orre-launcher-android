package dev.stonedmodder.colosseum.ui.settings

import dev.stonedmodder.colosseum.core.settings.FsrMode
import dev.stonedmodder.colosseum.core.settings.GameSettings
import dev.stonedmodder.colosseum.core.settings.GraphicsPreset
import dev.stonedmodder.colosseum.core.settings.PresentFilter
import dev.stonedmodder.colosseum.core.settings.Vsync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * The five pages, asserted as data.
 *
 * The rows are built by pure functions, so every claim the UI makes about a control — its label, its
 * current value, and which setting it writes — can be checked on the JVM. The rule this file exists
 * to enforce is the one a screenshot cannot: **a row that draws is a row that writes**, and it writes
 * the setting it names and nothing else.
 */
class SettingsRowsTest {

    /** Stands in for `GameSettingsState`: records what a row asked to be saved. */
    private class Recorder(initial: GameSettings = GameSettings()) {
        var current: GameSettings = initial
            private set

        val saves = mutableListOf<GameSettings>()

        val edit: SettingsEdit = { transform ->
            val next = transform(current)
            if (next != current) {
                current = next
                saves += next
            }
        }

        fun lastSave(): GameSettings = saves.last()
    }

    private fun rowsOf(sections: List<SettingsSection>): List<RowSpec> = sections.flatMap { it.rows }

    // ---------------------------------------------------------------- coverage

    @Test
    fun `every page's rows are labelled and show a current value`() {
        val pages = mapOf(
            "Gameplay" to gameplaySections(GameSettings(), { }),
            "Display" to displaySections(GameSettings(), { }),
            "Graphics" to graphicsSections(GameSettings(), { }),
            "Controls" to controlsSections(GameSettings(), { }, null, { }),
            "Audio" to audioSections(GameSettings(), { })
        )
        for ((page, sections) in pages) {
            val rows = rowsOf(sections)
            assertTrue("$page has rows", rows.isNotEmpty())
            for (row in rows) {
                assertTrue("$page: '${row.label}' has a label", row.label.isNotBlank())
                assertTrue("$page: '${row.label}' shows a value", row.value.isNotBlank())
                assertTrue("$page: '${row.key}' names its setting", row.key.isNotBlank())
            }
        }
    }

    @Test
    fun `each page covers exactly the settings it claims`() {
        assertEquals(
            listOf("skipMovies", "textSpeed", "hdText", "fastForward", "fastForwardSpeed", "fastForwardSounds"),
            rowsOf(gameplaySections(GameSettings(), { })).map { it.key }
        )
        assertEquals(
            listOf("fullscreen", "widescreen", "aspect", "frameRate", "vsync"),
            rowsOf(displaySections(GameSettings(), { })).map { it.key }
        )
        assertEquals(
            listOf(
                "graphicsPreset", "renderer", "resolution", "msaa", "fxaa", "anisotropic",
                "sharpen", "presentFilter", "fsrMode", "textures", "hdModels"
            ),
            rowsOf(graphicsSections(GameSettings(), { })).map { it.key }
        )
        assertEquals(
            listOf(
                "padBindings.A", "padBindings.B", "padBindings.X", "padBindings.Y",
                "padBindings.Z", "padBindings.L", "padBindings.R", "padBindings.START",
                "stickDeadzone", "triggerClick", "rumbleStrength", "cstickMove", "padBindings"
            ),
            rowsOf(controlsSections(GameSettings(), { }, null, { })).map { it.key }
        )
        assertEquals(
            listOf("volumeMaster", "volumeMusic", "volumeEffects", "volumeCries", "cryVolumeOwn"),
            rowsOf(audioSections(GameSettings(), { })).map { it.key }
        )
    }

    // ---------------------------------------------------------------- no placebo

    @Test
    fun `A on every enabled row saves a change to the setting it names`() {
        // Two kinds are checked by their own tests below: a control row asks for a button instead of
        // writing (the write happens on the captured press), and the renderer row has one option and
        // writes the value it already holds.
        for (page in allPages(GameSettings())) {
            for (row in page.rows) {
                if (!row.enabled) continue
                if (row.key == "renderer" || row.key.startsWith("padBindings.")) continue
                val recorder = Recorder()
                val fresh = rebuild(page.page, recorder)
                val target = rowsOf(fresh).first { it.key == row.key }
                target.onActivate()
                val changed = changedFields(GameSettings(), recorder.current)
                assertTrue("${page.page} '${row.key}' saved nothing", recorder.saves.isNotEmpty())
                assertTrue(
                    "${page.page} '${row.key}' changed ${changed - allowed(row.key)}",
                    changed.all { it in allowed(row.key) }
                )
            }
        }
    }

    @Test
    fun `left and right never touch a setting the row does not name`() {
        for (page in allPages(GameSettings())) {
            for (row in page.rows) {
                if (row.onStep == null) continue
                if (!row.enabled) continue
                for (delta in listOf(-1, 1)) {
                    val recorder = Recorder()
                    val target = rowsOf(rebuild(page.page, recorder)).first { it.key == row.key }
                    target.onStep?.invoke(delta)
                    val changed = changedFields(GameSettings(), recorder.current)
                    assertTrue(
                        "${page.page} '${row.key}' step $delta changed ${changed - allowed(row.key)}",
                        changed.all { it in allowed(row.key) }
                    )
                }
            }
        }
    }

    @Test
    fun `a step moves the value it shows`() {
        val recorder = Recorder()
        // A row is built from one snapshot of the settings, so a second press needs a second row:
        // that is exactly what the page does on every recomposition.
        val deadzoneUp = rowsOf(controlsSections(recorder.current, recorder.edit, null, { }))
            .first { it.key == "stickDeadzone" }
        deadzoneUp.onStep?.invoke(1)
        assertEquals(11, recorder.lastSave().stickDeadzone)

        val deadzoneDown = rowsOf(controlsSections(recorder.current, recorder.edit, null, { }))
            .first { it.key == "stickDeadzone" }
        deadzoneDown.onStep?.invoke(-1)
        assertEquals(10, recorder.lastSave().stickDeadzone)

        val volume = rowsOf(audioSections(recorder.current, recorder.edit)).first { it.key == "volumeMusic" }
        volume.onStep?.invoke(-1)
        assertEquals(95, recorder.lastSave().volumeMusic)

        val msaa = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "msaa" }
        msaa.onStep?.invoke(1)
        assertEquals(2, recorder.lastSave().msaa)
    }

    @Test
    fun `the renderer row writes the one backend this device has`() {
        val recorder = Recorder(GameSettings(renderer = "vulkan"))
        val row = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "renderer" }
        assertEquals("vulkan (not built here)", row.value)
        row.onActivate()
        assertEquals(GameSettings.RENDERER_GLES3, recorder.lastSave().renderer)
        val after = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "renderer" }
        assertEquals("OpenGL ES 3", after.value)
    }

    @Test
    fun `a captured button binds that control and nothing else`() {
        val bound = bindKey(GameSettings(), "A", PadKeys.BUTTON_X)
        assertEquals(listOf("PAD_X"), bound?.padBindings?.get("A"))
        assertEquals(emptySet<String>(), changedFields(GameSettings(), bound!!) - "padBindings")

        // A reaches the page as DPAD_CENTER, and B and BACK cancel instead of binding.
        assertEquals(listOf("PAD_A"), bindKey(GameSettings(), "Y", PadKeys.DPAD_CENTER)?.padBindings?.get("Y"))
        assertNull(bindKey(GameSettings(), "A", PadKeys.BUTTON_B))
        assertNull(bindKey(GameSettings(), "A", PadKeys.BACK))
        assertNull(bindKey(GameSettings(), "A", 1234))
    }

    @Test
    fun `picking a preset writes every picture key it sets`() {
        val recorder = Recorder()
        val preset = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "graphicsPreset" }
        preset.onActivate()
        val saved = recorder.lastSave()
        assertEquals(GraphicsPreset.LOW, saved.graphicsPreset)
        assertEquals(1, saved.resolution)
        assertEquals(0, saved.anisotropic)
        assertEquals(0, saved.msaa)
    }

    @Test
    fun `changing a picture key after a preset reads back as Custom`() {
        val recorder = Recorder()
        val preset = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "graphicsPreset" }
        preset.onActivate()
        val msaa = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "msaa" }
        msaa.onActivate()
        assertEquals(GraphicsPreset.CUSTOM, recorder.current.graphicsPreset)
        val shown = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "graphicsPreset" }
        assertEquals("Custom", shown.value)
    }

    @Test
    fun `the upscaling quality row is offered only for FSR and NIS`() {
        val bilinear = rowsOf(graphicsSections(GameSettings(), { })).first { it.key == "fsrMode" }
        assertFalse(bilinear.enabled)

        val recorder = Recorder(GameSettings(presentFilter = PresentFilter.FSR, fsrMode = FsrMode.QUALITY))
        val fsr = rowsOf(graphicsSections(recorder.current, recorder.edit)).first { it.key == "fsrMode" }
        assertTrue(fsr.enabled)
        fsr.onActivate()
        assertEquals(FsrMode.BALANCED, recorder.lastSave().fsrMode)
    }

    @Test
    fun `reset all to defaults empties the bindings instead of writing them`() {
        val changed = GameSettings(
            padBindings = mapOf("A" to listOf("PAD_B")),
            keyBindings = mapOf("A" to listOf("SPACE"))
        )
        val recorder = Recorder(changed)
        val reset = rowsOf(controlsSections(recorder.current, recorder.edit, null, { })).last { it.key == "padBindings" }
        assertTrue(reset.enabled)
        assertEquals("1 changed", reset.value)
        reset.onActivate()
        assertTrue(recorder.lastSave().padBindings.isEmpty())
        assertTrue(recorder.lastSave().keyBindings.isEmpty())

        val untouched = rowsOf(controlsSections(GameSettings(), { }, null, { })).last { it.key == "padBindings" }
        assertFalse("nothing to reset, so nothing to press", untouched.enabled)
        assertEquals("Already default", untouched.value)
    }

    // ---------------------------------------------------------------- controls

    @Test
    fun `a control row shows the core's default until it is remapped`() {
        val rows = rowsOf(controlsSections(GameSettings(), { }, null, { }))
        assertEquals("A", rows.first { it.key == "padBindings.A" }.value)
        assertEquals("RB", rows.first { it.key == "padBindings.Z" }.value)
        assertEquals("LT", rows.first { it.key == "padBindings.L" }.value)
        assertEquals("RT", rows.first { it.key == "padBindings.R" }.value)
        assertEquals("Start", rows.first { it.key == "padBindings.START" }.value)

        val remapped = GameSettings(padBindings = mapOf("A" to listOf("PAD_X")))
        assertEquals(
            "X",
            rowsOf(controlsSections(remapped, { }, null, { })).first { it.key == "padBindings.A" }.value
        )
    }

    @Test
    fun `the row being bound says so instead of showing a stale value`() {
        val rows = rowsOf(controlsSections(GameSettings(), { }, capturing = "B", onCapture = { }))
        assertEquals("Press a button…", rows.first { it.key == "padBindings.B" }.value)
        assertEquals("A", rows.first { it.key == "padBindings.A" }.value)
    }

    @Test
    fun `A on a control row asks for a button rather than binding one`() {
        var asked: String? = null
        val rows = rowsOf(controlsSections(GameSettings(), { }, null, onCapture = { asked = it }))
        rows.first { it.key == "padBindings.Z" }.onActivate()
        assertEquals("Z", asked)
    }

    @Test
    fun `the dead zone and rumble rows read as percentages`() {
        val rows = rowsOf(controlsSections(GameSettings(stickDeadzone = 10, rumbleStrength = 100), { }, null, { }))
        assertEquals("10%", rows.first { it.key == "stickDeadzone" }.value)
        assertEquals("100%", rows.first { it.key == "rumbleStrength" }.value)
    }

    // ---------------------------------------------------------------- sound

    @Test
    fun `the cry volume row is only usable with its own switch on`() {
        val off = rowsOf(audioSections(GameSettings(), { })).first { it.key == "volumeCries" }
        assertFalse(off.enabled)

        val recorder = Recorder(GameSettings(cryVolumeOwn = true, volumeCries = 50))
        val on = rowsOf(audioSections(recorder.current, recorder.edit)).first { it.key == "volumeCries" }
        assertTrue(on.enabled)
        assertEquals("50%", on.value)
        on.onActivate()
        assertEquals(55, recorder.lastSave().volumeCries)
    }

    // ---------------------------------------------------------------- display

    @Test
    fun `frame rate offers the three rates the core accepts`() {
        val row = rowsOf(displaySections(GameSettings(), { })).first { it.key == "frameRate" }
        assertEquals("60 fps (default)", row.value)
        val recorder = Recorder()
        val fresh = rowsOf(displaySections(recorder.current, recorder.edit)).first { it.key == "frameRate" }
        fresh.onActivate()
        assertEquals(120, recorder.lastSave().frameRate)
    }

    @Test
    fun `vsync shows Off, On or Adaptive`() {
        val on = rowsOf(displaySections(GameSettings(vsync = Vsync.ADAPTIVE), { })).first { it.key == "vsync" }
        assertEquals("Adaptive", on.value)
        val off = rowsOf(displaySections(GameSettings(), { })).first { it.key == "vsync" }
        assertEquals("Off", off.value)
    }

    // ---------------------------------------------------------------- helpers

    private data class Page(val page: String, val rows: List<RowSpec>)

    private fun allPages(settings: GameSettings): List<Page> = listOf(
        Page("Gameplay", rowsOf(gameplaySections(settings, { }))),
        Page("Display", rowsOf(displaySections(settings, { }))),
        Page("Graphics", rowsOf(graphicsSections(settings, { }))),
        Page("Controls", rowsOf(controlsSections(settings, { }, null, { }))),
        Page("Audio", rowsOf(audioSections(settings, { })))
    )

    private fun rebuild(page: String, recorder: Recorder): List<SettingsSection> = when (page) {
        "Gameplay" -> gameplaySections(recorder.current, recorder.edit)
        "Display" -> displaySections(recorder.current, recorder.edit)
        "Graphics" -> graphicsSections(recorder.current, recorder.edit)
        "Controls" -> controlsSections(recorder.current, recorder.edit, null, { })
        else -> audioSections(recorder.current, recorder.edit)
    }

    /** The `GameSettings` fields that differ between two values, read by reflection on the data class. */
    private fun changedFields(a: GameSettings, b: GameSettings): Set<String> {
        val changed = linkedSetOf<String>()
        for (field in GameSettings::class.java.declaredFields) {
            if (field.isSynthetic || Modifier.isStatic(field.modifiers)) continue
            field.isAccessible = true
            if (field.get(a) != field.get(b)) changed += field.name
        }
        return changed
    }

    /**
     * The fields a row is allowed to touch. Everything else is the row's own key, with two documented
     * exceptions: a preset sets six picture keys (and, for Steam Deck, the screen shape), and the
     * reset row clears the keyboard map too.
     */
    private fun allowed(key: String): Set<String> = when {
        key == "graphicsPreset" -> setOf(
            "resolution", "msaa", "fxaa", "anisotropic", "sharpen", "presentFilter", "widescreen", "fullscreen"
        )

        key == "padBindings" -> setOf("padBindings", "keyBindings")
        key.startsWith("padBindings.") -> setOf("padBindings")
        else -> setOf(key)
    }
}
