package dev.stonedmodder.colosseum.input

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The bytes the native side will read.
 *
 * The format is documented in `docs/TOUCH-PAD.md`; these tests are what keeps the code and the
 * document from drifting, because both the shape (one object per line, three decimals, decimal
 * bitmask) and the failure modes (locale, negative zero, partial file) are pinned here.
 */
class TouchPadWireTest {

    @Test
    fun `a neutral state is one compact line`() {
        assertEquals(
            "{\"v\":1,\"x\":0.000,\"y\":0.000,\"btn\":0,\"t\":1700000000000}",
            PadWire.line(PadState.Empty, 1_700_000_000_000L)
        )
    }

    @Test
    fun `axes keep three decimals and their sign`() {
        val line = PadWire.line(PadState(stickX = -0.5f, stickY = 0.125f), 7L)
        assertTrue(line, line.contains("\"x\":-0.500"))
        assertTrue(line, line.contains("\"y\":0.125"))
    }

    @Test
    fun `a value that rounds to negative zero is written as zero`() {
        // -0.000 is legal JSON but a reader that formats it back gets a sign nobody asked for.
        val line = PadWire.line(PadState(stickX = -0.0001f, stickY = 0.0004f), 7L)
        assertTrue(line, line.contains("\"x\":0.000"))
        assertTrue(line, line.contains("\"y\":0.000"))
    }

    @Test
    fun `buttons go out as one decimal mask`() {
        val state = PadState.Empty
            .with(PadButton.A, true)
            .with(PadButton.Z, true)
            .with(PadButton.DPAD_LEFT, true)
        val line = PadWire.line(state, 7L)
        assertTrue(line, line.contains("\"btn\":1089"))
    }

    @Test
    fun `an out of range axis cannot reach the wire`() {
        val line = PadWire.line(PadState(stickX = 9f, stickY = -9f), 7L)
        assertTrue(line, line.contains("\"x\":1.000"))
        assertTrue(line, line.contains("\"y\":-1.000"))
    }

    @Test
    fun `the line parses as the documented object`() {
        val state = PadState(stickX = 0.25f, stickY = -0.75f, buttons = 0x0081)
        val parsed = Json.parseToJsonElement(PadWire.line(state, 42L)) as JsonObject

        assertEquals(1, parsed["v"]!!.jsonPrimitive.int)
        assertEquals(0.25, parsed["x"]!!.jsonPrimitive.double, 0.0005)
        assertEquals(-0.75, parsed["y"]!!.jsonPrimitive.double, 0.0005)
        assertEquals(0x0081, parsed["btn"]!!.jsonPrimitive.int)
        assertEquals(42L, parsed["t"]!!.jsonPrimitive.int.toLong())
    }

    @Test
    fun `the bridge replaces the file on every push`() {
        val dir = File(createTempDir(), "touchpad")
        val file = File(dir, "pad.jsonl")
        val bridge = JsonLineTouchPadBridge(file) { 1_000L }

        bridge.push(PadState.Empty)
        assertEquals(1, file.readLines().size)

        bridge.push(PadState(stickX = 0.5f, buttons = PadButton.B.bit))
        val lines = file.readLines()
        assertEquals("a state is the current state, not a history", 1, lines.size)
        assertTrue(lines[0], lines[0].contains("\"btn\":2"))
        assertTrue(lines[0], lines[0].endsWith("}"))
    }

    @Test
    fun `the bridge creates its parent directory`() {
        val base = createTempDir()
        val file = File(File(base, "a/b/c"), "pad.jsonl")
        assertTrue(!file.parentFile!!.exists())

        JsonLineTouchPadBridge(file) { 5L }.push(PadState(stickY = -1f))
        assertTrue(file.exists())
        assertTrue(file.readText().endsWith("\n"))
        assertTrue(file.readText().contains("\"y\":-1.000"))
    }

    @Test
    fun `a second push does not leave the temp file behind`() {
        val dir = createTempDir()
        val file = File(dir, "pad.jsonl")
        val bridge = JsonLineTouchPadBridge(file) { 5L }
        repeat(3) { bridge.push(PadState.Empty) }
        assertEquals(listOf("pad.jsonl"), dir.list()!!.toList())
    }

    private fun createTempDir(): File = temp.newFolder()

    @get:Rule
    val temp = TemporaryFolder()
}
