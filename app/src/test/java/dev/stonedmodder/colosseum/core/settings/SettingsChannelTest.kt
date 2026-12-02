package dev.stonedmodder.colosseum.core.settings

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The channel's promises: one file at a known path, written whole or not at all; a reader that never
 * throws; and the two ways a change reaches a running core.
 */
class SettingsChannelTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val filesDir: File by lazy { temporary.newFolder("files") }
    private val channel by lazy { SettingsChannel(filesDir, bridge = SettingsBridge { SettingsChannel.CODE_NOT_RUNNING }) }

    // ------------------------------------------------------------------ the path

    @Test
    fun `the file is files game-settings json`() {
        assertEquals(File(filesDir, "game-settings.json"), channel.file)
        assertEquals("files/game-settings.json", "files/" + SettingsSchema.FILE_NAME)
    }

    // ------------------------------------------------------------------ writing

    @Test
    fun `a write leaves one complete file and no temporary`() {
        assertTrue(channel.write(GameSettings(frameRate = 120)))
        assertTrue(channel.file.isFile)
        val text = channel.file.readText()
        assertTrue(text.contains("\"version\": ${SettingsSchema.VERSION}"))
        assertTrue(text.contains("\"COLO_FPS\": \"120\""))
        assertNull(
            "the temp file must not survive the write",
            filesDir.listFiles()?.firstOrNull { it.name.endsWith(".tmp") }
        )
        assertEquals(120, channel.read().frameRate)
    }

    @Test
    fun `the file is replaced whole, so a reader never sees half a document`() {
        channel.write(GameSettings(frameRate = 30))
        channel.write(GameSettings(frameRate = 120))
        // Whatever a reader opens is a whole document: both halves, valid JSON, the new value.
        val text = channel.file.readText()
        val settings = SettingsSchema.decode(text)
        assertEquals(120, settings.frameRate)
        assertNotNull(SettingsSchema.element(text))
        assertEquals(120, channel.read().frameRate)
    }

    @Test
    fun `the atomic write replaces an existing file`() {
        val target = File(filesDir, "atomic.txt")
        assertTrue(writeAtomically(target, "one"))
        assertTrue(writeAtomically(target, "two"))
        assertEquals("two", target.readText())
    }

    @Test
    fun `a write that cannot land returns false instead of throwing`() {
        // A directory in the file's place makes both the rename and the fallback fail.
        val target = File(filesDir, "blocked")
        assertTrue(target.mkdirs())
        assertFalse(writeAtomically(target, "nope"))
    }

    // ------------------------------------------------------------------ reading

    @Test
    fun `a missing file is the desktop defaults`() {
        assertEquals(GameSettings(), channel.read())
        assertFalse(channel.file.exists())
    }

    @Test
    fun `a corrupt or half-written file is the defaults`() {
        channel.file.writeText("""{"version": 1, "env": {"COLO_FPS": "1""")
        assertEquals(GameSettings(), channel.read())
        channel.file.writeText("")
        assertEquals(GameSettings(), channel.read())
    }

    @Test
    fun `settings written by a newer build keep the fields this one knows`() {
        channel.file.writeText(
            """
            {
              "version": 99,
              "settings": { "frameRate": 120, "aNewSwitch": true, "widescreen": "16:10" }
            }
            """.trimIndent()
        )
        val settings = channel.read()
        assertEquals(120, settings.frameRate)
        assertEquals(Widescreen.WIDE_16_10, settings.widescreen)
        assertEquals(GameSettings().resolution, settings.resolution)
    }

    // ------------------------------------------------------------------ live changes

    @Test
    fun `a running core is told, and the file is written either way`() {
        val applied = SettingsChannel(filesDir, bridge = SettingsBridge { SettingsChannel.CODE_APPLIED })
        assertEquals(LiveApply.Applied, applied.applyLive(GameSettings(volumeMusic = 40)))
        assertTrue(applied.file.isFile)
        assertEquals(40, applied.read().volumeMusic)
    }

    @Test
    fun `a core that is not running means next launch, not a failure`() {
        assertEquals(LiveApply.NextLaunch, channel.applyLive(GameSettings(frameRate = 30)))
        assertTrue(channel.file.isFile)
        assertEquals(30, channel.read().frameRate)
    }

    @Test
    fun `a refusal is reported with the core's code and the file stays written`() {
        val refusing = SettingsChannel(filesDir, bridge = SettingsBridge { SettingsChannel.CODE_VERSION })
        assertEquals(LiveApply.Refused(SettingsChannel.CODE_VERSION), refusing.applyLive(GameSettings()))
        assertTrue(refusing.file.isFile)
    }

    @Test
    fun `the environment handed to the core is the one in the file`() {
        val settings = GameSettings(frameRate = 120, widescreen = Widescreen.WIDE_16_9)
        channel.write(settings)
        val root = SettingsSchema.element(channel.file.readText()) as JsonObject
        val inFile = root["env"] as JsonObject
        assertEquals("120", (inFile["COLO_FPS"] as JsonPrimitive).content)
        assertEquals("16:9", (inFile["COLO_WIDESCREEN"] as JsonPrimitive).content)
        assertEquals(channel.environment(settings), SettingsSchema.toEnvironment(settings, channel.paths))
    }

    // ------------------------------------------------------------------ bindings

    @Test
    fun `bindings are written beside the settings and named in the environment`() {
        val settings = GameSettings(keyBindings = mapOf("A" to listOf("ENTER")))
        channel.write(settings)
        val bindings = channel.bindingsFile!!
        assertTrue(bindings.isFile)
        assertTrue(bindings.readText().contains("A = ENTER"))
        assertEquals(bindings.absolutePath, channel.environment(settings)["COLO_BINDINGS"])
    }

    @Test
    fun `resetting the bindings removes the file instead of writing the defaults into it`() {
        val bindings = channel.bindingsFile!!
        channel.write(GameSettings(keyBindings = mapOf("A" to listOf("ENTER"))))
        assertTrue(bindings.isFile)
        channel.write(GameSettings())
        assertFalse(bindings.exists())
        assertNull(channel.environment(GameSettings())["COLO_BINDINGS"])
    }

    @Test
    fun `clear removes both files`() {
        channel.write(GameSettings(keyBindings = mapOf("A" to listOf("ENTER"))))
        assertTrue(channel.file.isFile)
        assertTrue(channel.bindingsFile!!.isFile)
        channel.clear()
        assertFalse(channel.file.exists())
        assertFalse(channel.bindingsFile!!.exists())
    }

    // ------------------------------------------------------------------ the game's own changes

    @Test
    fun `the game's own settings changes are read once and applied`() {
        val target = channel.gameChangesFile!!
        target.writeText("""{"msaa":"4x","volumeMusic":"60","notASetting":"On"}""")
        val changed = channel.takeGameChanges(GameSettings())
        assertNotNull(changed)
        assertEquals(4, changed!!.msaa)
        assertEquals(60, changed.volumeMusic)
        assertFalse("the file is taken once, not once per poll", target.exists())
        assertNull(channel.takeGameChanges(GameSettings()))
    }

    @Test
    fun `a game change that cannot be read is dropped, not guessed at`() {
        val target = channel.gameChangesFile!!
        target.writeText("""{"frameRate":"144 fps","brightness":"lots","vsync":"Adaptive"}""")
        val changed = channel.takeGameChanges(GameSettings())
        assertNotNull(changed)
        assertEquals("an unreadable frame rate keeps the setting", 60, changed!!.frameRate)
        assertEquals("an unreadable brightness keeps the setting", 100, changed.brightness)
        assertEquals(Vsync.ADAPTIVE, changed.vsync)
    }

    @Test
    fun `the game's own labels translate the way its screen shows them`() {
        val changes = mapOf(
            "resolution" to "Native",
            "anisotropic" to "8x",
            "sharpen" to "Off",
            "aspect" to "Whole Multiples",
            "presentFilter" to "FSR 1",
            "fsrMode" to "Ultra Performance",
            "fullscreenMode" to "Exclusive",
            "exclusiveResolution" to "1920 x 1080",
            "display" to "Monitor 2",
            "textures" to "Off"
        )
        val text = changes.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
        val changed = SettingsChannel.translateGameChanges(text, GameSettings())!!
        assertEquals(1, changed.resolution)
        assertEquals(8, changed.anisotropic)
        assertEquals(0, changed.sharpen)
        assertEquals(Aspect.INTEGER, changed.aspect)
        assertEquals(PresentFilter.FSR, changed.presentFilter)
        assertEquals(FsrMode.ULTRA_PERFORMANCE, changed.fsrMode)
        assertEquals(FullscreenMode.EXCLUSIVE, changed.fullscreenMode)
        assertEquals("1920x1080", changed.exclusiveResolution)
        assertEquals(DisplayTarget.Monitor(2), changed.display)
        assertFalse(changed.textures)
    }

    @Test
    fun `nothing to change is null`() {
        assertNull(SettingsChannel.translateGameChanges("{}", GameSettings()))
        assertNull(SettingsChannel.translateGameChanges("not json", GameSettings()))
        assertNull(SettingsChannel.translateGameChanges("""{"unknown":"On"}""", GameSettings()))
    }
}
