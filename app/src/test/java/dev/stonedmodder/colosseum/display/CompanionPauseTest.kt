package dev.stonedmodder.colosseum.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The panel's menu state, and the capture naming that goes with it.
 *
 * The menu is process-wide because the window that shows it can be replaced mid-session (the handover
 * from a `Presentation` to [CompanionActivity]); it must not close because the window changed, and it
 * must not outlive the game it was opened in.
 */
class CompanionPauseTest {

    @Test
    fun `the menu starts closed`() {
        assertFalse(CompanionPauseState().paused.value)
    }

    @Test
    fun `opening and closing are idempotent`() {
        val state = CompanionPauseState()
        state.open()
        state.open()
        assertTrue(state.paused.value)
        state.close()
        state.close()
        assertFalse(state.paused.value)
    }

    @Test
    fun `toggle flips both ways`() {
        val state = CompanionPauseState()
        state.toggle()
        assertTrue(state.paused.value)
        state.toggle()
        assertFalse(state.paused.value)
    }

    @Test
    fun `a game ending clears the menu`() {
        val state = CompanionPauseState()
        state.open()
        state.set(false)
        assertFalse(state.paused.value)
    }

    @Test
    fun `the process-wide menu reflects the same state the panel reads`() {
        CompanionPause.reset()
        assertFalse(CompanionPause.isPaused())
        CompanionPause.open()
        assertTrue(CompanionPause.isPaused())
        assertTrue(CompanionPause.paused.value)
        CompanionPause.close()
        assertFalse(CompanionPause.isPaused())
        assertEquals(false, CompanionPause.paused.value)
    }

    // Capture naming ----------------------------------------------------------

    @Test
    fun `a capture is named for the run so two of them are both kept`() {
        val first = PanelCapture.fileName(1_700_000_000_000L)
        val second = PanelCapture.fileName(1_700_000_001_000L)
        assertTrue(first, first.startsWith(PanelCapture.PREFIX))
        assertTrue(first, first.endsWith(".png"))
        assertNotEquals("a fixed name would destroy the first capture", first, second)
    }

    @Test
    fun `capture names sort in time order`() {
        val names = listOf(999L, 1_000L, 12_345L, 1_700_000_000_000L).map(PanelCapture::fileName)
        assertEquals(names.sorted(), names)
    }

    @Test
    fun `a capture file lands inside the directory it was asked for`() {
        val dir = java.io.File("/tmp/panels")
        assertEquals(java.io.File(dir, PanelCapture.fileName(42L)), PanelCapture.fileIn(dir, 42L))
    }

    @Test
    fun `a negative timestamp does not produce an unusable name`() {
        val name = PanelCapture.fileName(-5L)
        assertTrue(name, name.startsWith(PanelCapture.PREFIX))
        assertFalse(name.contains("-5"))
    }

    @Test
    fun `the pixel copy codes are the SDK values`() {
        // PixelCopy.SUCCESS..ERROR_SOURCE_INCOMPLETE, in order.
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), listOf(
            PanelCapture.SUCCESS,
            PanelCapture.ERROR_UNKNOWN,
            PanelCapture.ERROR_TIMEOUT,
            PanelCapture.ERROR_SOURCE_INVALID,
            PanelCapture.ERROR_DESTINATION_INVALID,
            PanelCapture.ERROR_SOURCE_NO_DATA,
            PanelCapture.ERROR_SOURCE_INCOMPLETE
        ))
    }

    @Test
    fun `every capture result explains itself`() {
        val codes = listOf(
            PanelCapture.SUCCESS,
            PanelCapture.ERROR_UNKNOWN,
            PanelCapture.ERROR_TIMEOUT,
            PanelCapture.ERROR_SOURCE_INVALID,
            PanelCapture.ERROR_DESTINATION_INVALID,
            PanelCapture.ERROR_SOURCE_NO_DATA,
            PanelCapture.ERROR_SOURCE_INCOMPLETE
        )
        val texts = codes.map(PanelCapture::resultText)
        assertEquals("each failure reads differently", codes.size, texts.toSet().size)
        texts.forEach { assertNotEquals("", it.trim()) }
        // An unknown code still names the code rather than swallowing it.
        assertTrue(PanelCapture.resultText(99).contains("99"))
    }
}
