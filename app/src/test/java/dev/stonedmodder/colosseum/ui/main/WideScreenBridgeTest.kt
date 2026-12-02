package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.WideScreenMode
import dev.stonedmodder.colosseum.core.data.SettingsStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The bridge's state machine: what leaves the app, when, and what happens when storage is not there.
 *
 * The channel is a file — `files/game-settings.json`, key `aspect` — because the JNI symbol the old
 * bridge called was never exported by any core (`docs/android-port/03-widescreen.md` A.7). These
 * tests assert the bytes that reach the file, not a mock's call log, so a rename of the key or the
 * file fails here instead of on a device where the picture silently stays 4:3.
 */
class WideScreenBridgeTest {

    @get:Rule
    val temporary = TemporaryFolder()

    /** Every value the core would have read, in order. */
    private class RecordingSink(var accept: Boolean = true) : WideScreenSink {
        val written = mutableListOf<String>()
        override fun write(aspect: String): Boolean {
            if (accept) written += aspect
            return accept
        }
    }

    @After
    fun detach() {
        // The runtime is a process-wide singleton; leave it as a fresh process would find it.
        WideScreenRuntime.attachedFilesDir = null
    }

    @Test
    fun `the first push writes what the mode names into the file the core reads`() {
        val directory = temporary.newFolder("files")
        WideScreenRuntime.attachFilesDir(directory)
        val bridge = WideScreenBridge()

        assertEquals(WideScreenOutcome.Sent("16:9"), bridge.push(WideScreenMode.WIDE, 832, 468))
        assertEquals("16:9", bridge.sent)
        // The exact contract: files/game-settings.json, key "aspect", value a COLO_WIDESCREEN string.
        val file = File(directory, "game-settings.json")
        assertTrue("game-settings.json must exist", file.isFile)
        assertEquals("16:9", GameSettingsAspect.read(directory))
        val json = Json.parseToJsonElement(file.readText()).jsonObject
        // "aspect" lives inside the "env" block: that is the object the core reads and exports.
        assertEquals(JsonPrimitive("16:9"), json["env"]?.jsonObject?.get("aspect"))
    }

    @Test
    fun `a key the core wrote survives an aspect change`() {
        // host/settings.c writes the player's in-game changes into the same object; the launcher
        // owns "aspect" and nothing else.
        val directory = temporary.newFolder("files")
        File(directory, "game-settings.json").writeText(
            """{"version":1,"env":{"volumeMaster":"60","msaa":"4x"}}"""
        )
        WideScreenRuntime.attachFilesDir(directory)

        assertEquals(WideScreenOutcome.Sent("21:9"), WideScreenBridge().push(PicturePreset.RATIO_21_9, 1920, 1080))

        val json: JsonObject = Json.parseToJsonElement(File(directory, "game-settings.json").readText()).jsonObject
        val env = json["env"]!!.jsonObject
        assertEquals(JsonPrimitive("21:9"), env["aspect"])
        // The core's own keys are carried through unchanged.
        assertEquals(JsonPrimitive("60"), env["volumeMaster"])
        assertEquals(JsonPrimitive("4x"), env["msaa"])
    }

    @Test
    fun `the same picture twice is written once`() {
        val sink = RecordingSink()
        val bridge = WideScreenBridge(sink)

        bridge.push(WideScreenMode.WIDE, 832, 468)
        // A recomposition, the second screen asking for the same thing, a rotation that does not
        // change the aspect: none of these may rebuild the frame.
        assertEquals(WideScreenOutcome.Unchanged("16:9"), bridge.push(WideScreenMode.WIDE, 832, 468))
        assertEquals(WideScreenOutcome.Unchanged("16:9"), bridge.pushAspect("16:9"))
        assertEquals(listOf("16:9"), sink.written)
    }

    @Test
    fun `a mode change writes the new picture`() {
        val sink = RecordingSink()
        val bridge = WideScreenBridge(sink)

        bridge.push(WideScreenMode.AUTO, 1240, 540)   // Fill on a wider-than-4:3 panel: auto
        bridge.push(WideScreenMode.WIDE, 1240, 540)   // 16:9
        bridge.push(WideScreenMode.NARROW, 1240, 540) // 4:3

        assertEquals(listOf("auto", "16:9", "4:3"), sink.written)
    }

    @Test
    fun `auto writes one value whatever the window shape, because the core follows the surface`() {
        // `auto` is not a number: it tells the core to follow the window, so a resize is not a new
        // value and must not rewrite the file. This is the whole reason Fill exists as a preset.
        val sink = RecordingSink()
        val bridge = WideScreenBridge(sink)

        bridge.push(WideScreenMode.AUTO, 1240, 540)
        bridge.push(WideScreenMode.AUTO, 3440, 1440)
        bridge.push(WideScreenMode.AUTO, 1024, 768)

        assertEquals(listOf("auto"), sink.written)
    }

    @Test
    fun `a forced mode ignores the window shape`() {
        val sink = RecordingSink()
        val bridge = WideScreenBridge(sink)

        bridge.push(WideScreenMode.NARROW, 1240, 540)
        bridge.push(WideScreenMode.NARROW, 1920, 1080)
        bridge.push(WideScreenMode.NARROW, 640, 480)

        assertEquals(listOf("4:3"), sink.written)
    }

    @Test
    fun `a value that could not be written is not remembered, so the next push retries`() {
        val sink = RecordingSink(accept = false)
        val bridge = WideScreenBridge(sink)

        assertEquals(WideScreenOutcome.Unavailable("16:9"), bridge.push(WideScreenMode.WIDE, 832, 468))
        assertNull(bridge.sent)
        assertTrue(sink.written.isEmpty())

        // The storage became reachable (the app was attached to a files directory): same value, once.
        sink.accept = true
        assertEquals(WideScreenOutcome.Sent("16:9"), bridge.push(WideScreenMode.WIDE, 832, 468))
        assertEquals(WideScreenOutcome.Unchanged("16:9"), bridge.push(WideScreenMode.WIDE, 832, 468))
        assertEquals(listOf("16:9"), sink.written)
    }

    @Test
    fun `a restarted core gets the file written again`() {
        val sink = RecordingSink()
        val bridge = WideScreenBridge(sink)

        bridge.push(WideScreenMode.WIDE, 832, 468)
        bridge.reset()   // a game is about to start and may rewrite the file from its own menu
        bridge.push(WideScreenMode.WIDE, 832, 468)

        assertEquals(listOf("16:9", "16:9"), sink.written)
    }

    @Test
    fun `with no files directory the call is reported, not thrown`() {
        // The default sink resolves the app's files directory from the process. In a JVM test there
        // is no /data/user/0/<package>/files, which is exactly the state of a launcher whose
        // storage could not be reached: the answer is Unavailable, never an exception.
        WideScreenRuntime.attachedFilesDir = null
        val bridge = WideScreenBridge()
        assertEquals(WideScreenOutcome.Unavailable("16:9"), bridge.push(WideScreenMode.WIDE, 832, 468))
        assertNull(bridge.sent)
    }

    @Test
    fun `an unwritable directory is reported, not thrown`() {
        val missing = File(temporary.root, "not-a-directory")
        assertTrue("the fixture must exist", missing.createNewFile())
        assertEquals(WideScreenOutcome.Unavailable("16:9"), WideScreenBridge().pushAspect("16:9"))
        // A file where the directory should be cannot be written into.
        WideScreenRuntime.attachFilesDir(missing)
        assertEquals(WideScreenOutcome.Unavailable("16:9"), WideScreenBridge().pushAspect("16:9"))
    }

    @Test
    fun `a corrupt settings file is replaced, not merged into`() {
        val directory = temporary.newFolder("files")
        File(directory, "game-settings.json").writeText("{ not json")
        WideScreenRuntime.attachFilesDir(directory)

        assertEquals(WideScreenOutcome.Sent("4:3"), WideScreenBridge().pushAspect("4:3"))
        assertEquals("4:3", GameSettingsAspect.read(directory))
    }

    @Test
    fun `the persisted mode is what a fresh session writes`() {
        // Settings -> disk -> a new process's bridge: the value written after a restart is the one
        // the player chose, not the default.
        val directory = temporary.newFolder("files")
        val file = File(directory, "settings.json")
        SettingsStore(file).update { it.copy(wideScreen = WideScreenMode.WIDE) }

        val reloaded: Settings = SettingsStore(file).current
        WideScreenRuntime.attachFilesDir(directory)
        val bridge = WideScreenBridge()
        bridge.push(reloaded.wideScreen, 832, 468)

        assertEquals(WideScreenMode.WIDE, reloaded.wideScreen)
        assertEquals("16:9", GameSettingsAspect.read(directory))
    }

    @Test
    fun `the process-wide runtime writes the file the shell's call site reaches`() {
        // A smoke test of the object the composition calls: one write, then Unchanged.
        val directory = temporary.newFolder("files")
        WideScreenRuntime.attachFilesDir(directory)

        val outcome = WideScreenRuntime.push(WideScreenMode.NARROW, 832, 468)
        assertEquals(WideScreenOutcome.Sent("4:3"), outcome)
        assertEquals("4:3", GameSettingsAspect.read(directory))
        assertEquals(WideScreenOutcome.Unchanged("4:3"), WideScreenRuntime.push(WideScreenMode.NARROW, 832, 468))
    }
}
