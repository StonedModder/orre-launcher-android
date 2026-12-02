package dev.stonedmodder.colosseum.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pad arithmetic behind the five pages: which row the d-pad lands on, what left/right and A do to
 * a value, and which core button a keycode is. All of it is pure, so all of it is asserted here
 * rather than by pressing buttons on a device.
 */
class SettingsNavTest {

    // ---------------------------------------------------------------- rows

    @Test
    fun `down walks to the last row and stops there`() {
        var index = 0
        repeat(4) { index = SettingsNav.down(index, 3) }
        assertEquals(2, index)
    }

    @Test
    fun `up stops at the first row`() {
        var index = 2
        repeat(4) { index = SettingsNav.up(index, 3) }
        assertEquals(0, index)
    }

    @Test
    fun `an empty page keeps the index at zero`() {
        assertEquals(0, SettingsNav.up(0, 0))
        assertEquals(0, SettingsNav.down(0, 0))
        assertEquals(0, SettingsNav.clamp(5, 0))
    }

    @Test
    fun `an index past a shortened page is clamped, not kept`() {
        // A row disappears when its parent setting turns off (the upscaling quality row does this).
        assertEquals(2, SettingsNav.clamp(7, 3))
        assertEquals(1, SettingsNav.clamp(1, 3))
    }

    @Test
    fun `first and last are the page's ends`() {
        assertEquals(0, SettingsNav.first(6))
        assertEquals(5, SettingsNav.last(6))
        assertEquals(0, SettingsNav.last(0))
    }

    // ---------------------------------------------------------------- pages

    @Test
    fun `page switching wraps in both directions`() {
        assertEquals(1, SettingsNav.page(0, 5, 1))
        assertEquals(0, SettingsNav.page(4, 5, 1))
        assertEquals(4, SettingsNav.page(0, 5, -1))
        assertEquals(3, SettingsNav.page(0, 5, -2))
        assertEquals(2, SettingsNav.page(2, 5, 5))
    }

    // ---------------------------------------------------------------- values

    @Test
    fun `left and right stop at the ends of a choice`() {
        val options = listOf("Off", "On", "Adaptive")
        assertEquals("Adaptive", RowSteps.step(options, "On", 1))
        assertEquals("Off", RowSteps.step(options, "On", -1))
        assertEquals("Adaptive", RowSteps.step(options, "Off", 9))
        assertEquals("Off", RowSteps.step(options, "Adaptive", -9))
    }

    @Test
    fun `A on a choice wraps to the first option`() {
        val options = listOf(30, 60, 120)
        assertEquals(60, RowSteps.cycleInt(options, 30))
        assertEquals(120, RowSteps.cycleInt(options, 60))
        assertEquals(30, RowSteps.cycleInt(options, 120))
    }

    @Test
    fun `a value the list does not offer snaps to the nearest option`() {
        // 5× and 6× are the desktop's, and this page offers 1×–4×: opening a desktop file must not
        // jump the row to Native.
        assertEquals(4, RowSteps.nearest(SHARPNESS_STEPS, 5))
        assertEquals(1, RowSteps.nearest(SHARPNESS_STEPS, 1))
        // 6× snaps to 4×, then A moves on to the first option.
        assertEquals(1, RowSteps.cycleInt(SHARPNESS_STEPS, 6))
        // 5× snaps to 4×, then left goes to 3×.
        assertEquals(3, RowSteps.stepInt(SHARPNESS_STEPS, 5, -1))
    }

    @Test
    fun `a slider steps inside its range and stops at both ends`() {
        assertEquals(55, RowSteps.stepped(50, 1, 0..100))
        assertEquals(100, RowSteps.stepped(100, 1, 0..100))
        assertEquals(0, RowSteps.stepped(0, -1, 0..100))
    }

    // ---------------------------------------------------------------- buttons

    @Test
    fun `every remappable keycode becomes the core's button name`() {
        assertEquals("PAD_A", PadButtons.ofKeyCode(PadKeys.BUTTON_A))
        assertEquals("PAD_B", PadButtons.ofKeyCode(PadKeys.BUTTON_B))
        assertEquals("PAD_X", PadButtons.ofKeyCode(PadKeys.BUTTON_X))
        assertEquals("PAD_Y", PadButtons.ofKeyCode(PadKeys.BUTTON_Y))
        assertEquals("PAD_LB", PadButtons.ofKeyCode(PadKeys.BUTTON_L1))
        assertEquals("PAD_RB", PadButtons.ofKeyCode(PadKeys.BUTTON_R1))
        assertEquals("PAD_LT", PadButtons.ofKeyCode(PadKeys.BUTTON_L2))
        assertEquals("PAD_RT", PadButtons.ofKeyCode(PadKeys.BUTTON_R2))
        assertEquals("PAD_START", PadButtons.ofKeyCode(PadKeys.BUTTON_START))
        assertEquals("PAD_BACK", PadButtons.ofKeyCode(PadKeys.BUTTON_SELECT))
        assertEquals("PAD_DPUP", PadButtons.ofKeyCode(PadKeys.DPAD_UP))
        assertNull(PadButtons.ofKeyCode(PadKeys.DPAD_CENTER))
    }

    @Test
    fun `button names read as the letters on the pad`() {
        assertEquals("RB", PadButtons.label("PAD_RB"))
        assertEquals("Start", PadButtons.label("PAD_START"))
        assertEquals("D-Pad Up", PadButtons.label("PAD_DPUP"))
    }

    @Test
    fun `a binding reads as one value, including a two-button hold`() {
        assertEquals("RB", PadButtons.describe(listOf("PAD_RB")))
        assertEquals("LB+RB", PadButtons.describe(listOf("PAD_LB", "PAD_RB")))
        assertEquals("Unbound", PadButtons.describe(emptyList()))
        assertEquals("Unbound", PadButtons.describe(null))
    }

    @Test
    fun `the key map takes A in both spellings and leaves unknown keys alone`() {
        assertEquals(PageAction.ACTIVATE, SettingsKeys.actionFor(PadKeys.DPAD_CENTER))
        assertEquals(PageAction.ACTIVATE, SettingsKeys.actionFor(PadKeys.BUTTON_A))
        assertEquals(PageAction.ACTIVATE, SettingsKeys.actionFor(PadKeys.ENTER))
        assertEquals(PageAction.BACK, SettingsKeys.actionFor(PadKeys.BUTTON_B))
        assertEquals(PageAction.BACK, SettingsKeys.actionFor(PadKeys.BACK))
        assertEquals(PageAction.NEXT_PAGE, SettingsKeys.actionFor(PadKeys.BUTTON_R1))
        assertEquals(PageAction.PREVIOUS_PAGE, SettingsKeys.actionFor(PadKeys.BUTTON_L1))
        assertEquals(PageAction.NONE, SettingsKeys.actionFor(PadKeys.BUTTON_START))
        assertEquals(PageAction.NONE, SettingsKeys.actionFor(1234))
    }

    // ---------------------------------------------------------------- sizing

    @Test
    fun `rows are thumb-stick sized, not cursor sized`() {
        assertTrue("row height is ${RowHeight.value} dp", RowHeight.value >= 56f)
    }
}
