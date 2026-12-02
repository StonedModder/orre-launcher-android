package dev.stonedmodder.colosseum.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The focus flags the companion window is created with, pinned on the JVM.
 *
 * This is the defect that made the panel unusable in play: a focusable window on the Thor's lower
 * panel takes the gamepad off the game the moment a thumb touches it, and nothing on either screen
 * says why. The flag values are copied into [CompanionWindowPolicy] so the rule can be asserted here
 * instead of discovered on a device, and this test is what keeps the copies honest.
 */
class CompanionWindowPolicyTest {

    // The values themselves ---------------------------------------------------

    @Test
    fun `the flag constants are the public SDK values`() {
        // WindowManager.LayoutParams, verbatim. A copy that drifts is a panel that steals the pad.
        assertEquals(0x00000008, CompanionWindowPolicy.FLAG_NOT_FOCUSABLE)
        assertEquals(0x00000020, CompanionWindowPolicy.FLAG_NOT_TOUCH_MODAL)
        assertEquals(0x00000100, CompanionWindowPolicy.FLAG_LAYOUT_IN_SCREEN)
        assertEquals(0x00002000, CompanionWindowPolicy.FLAG_SECURE)
        assertEquals(4, CompanionWindowPolicy.KEYCODE_BACK)
    }

    @Test
    fun `every panel window is not focusable and laid out in screen`() {
        val flags = CompanionWindowPolicy.PANEL_FLAGS
        assertTrue("not focusable", flags and CompanionWindowPolicy.FLAG_NOT_FOCUSABLE != 0)
        assertTrue("laid out in screen", flags and CompanionWindowPolicy.FLAG_LAYOUT_IN_SCREEN != 0)
    }

    @Test
    fun `the panel does not ask for layout-no-limits`() {
        // FLAG_LAYOUT_NO_LIMITS lays a secondary-display window out at the *primary* display's width
        // and clips the overflow: a ~680 px loss on a 1240-wide panel that reads as a render bug.
        assertEquals(0, CompanionWindowPolicy.PANEL_FLAGS and 0x00000200)
    }

    @Test
    fun `the panel does not make itself secure`() {
        // The Thor's display carries FLAG_SECURE on its own; setting it here would only make the
        // panel harder to diagnose without protecting anything the player can see.
        assertEquals(0, CompanionWindowPolicy.PANEL_FLAGS and CompanionWindowPolicy.FLAG_SECURE)
    }

    // Applying them -----------------------------------------------------------

    @Test
    fun `applying the panel flags never drops a flag the host already had`() {
        val base = CompanionWindowPolicy.FLAG_SECURE or CompanionWindowPolicy.FLAG_NOT_TOUCH_MODAL
        val applied = CompanionWindowPolicy.apply(base)
        assertEquals(base, applied and base)
        assertTrue(applied and CompanionWindowPolicy.FLAG_NOT_FOCUSABLE != 0)
    }

    @Test
    fun `applying the panel flags is idempotent`() {
        val once = CompanionWindowPolicy.apply(0)
        assertEquals(once, CompanionWindowPolicy.apply(once))
        assertEquals(CompanionWindowPolicy.PANEL_FLAGS, once)
    }

    @Test
    fun `the applied window takes no gamepad focus`() {
        assertFalse(CompanionWindowPolicy.takesGamepadFocus(CompanionWindowPolicy.apply(0)))
        assertFalse(CompanionWindowPolicy.takesGamepadFocus(CompanionWindowPolicy.PANEL_FLAGS))
    }

    @Test
    fun `a window without the flag would take focus, and layout-in-screen alone does not stop it`() {
        assertTrue("a bare window", CompanionWindowPolicy.takesGamepadFocus(0))
        assertTrue(
            "laying out in screen is not the same switch",
            CompanionWindowPolicy.takesGamepadFocus(CompanionWindowPolicy.FLAG_LAYOUT_IN_SCREEN)
        )
    }

    // Key forwarding ----------------------------------------------------------

    @Test
    fun `a key that reaches the panel goes to the host`() {
        // KEYCODE_BUTTON_A: the pad's confirm button.
        assertTrue(CompanionWindowPolicy.forwardsKey(96, hostAlive = true))
        assertTrue(CompanionWindowPolicy.forwardsKey(19, hostAlive = true)) // DPAD_UP
    }

    @Test
    fun `back is never forwarded`() {
        // On the panel Back closes the menu; forwarded to the game it would quit it.
        assertFalse(CompanionWindowPolicy.forwardsKey(CompanionWindowPolicy.KEYCODE_BACK, hostAlive = true))
    }

    @Test
    fun `nothing is forwarded into a finishing host`() {
        assertFalse(CompanionWindowPolicy.forwardsKey(96, hostAlive = false))
        assertFalse(CompanionWindowPolicy.forwardsKey(19, hostAlive = false))
    }

    // The log line ------------------------------------------------------------

    @Test
    fun `the flags describe themselves for logcat`() {
        val text = CompanionWindowPolicy.describe(CompanionWindowPolicy.PANEL_FLAGS)
        assertTrue(text, text.contains("NOT_FOCUSABLE"))
        assertTrue(text, text.contains("LAYOUT_IN_SCREEN"))
        assertFalse("the panel does not set it", text.contains("SECURE"))
    }

    @Test
    fun `an unknown flag is printed as hex rather than dropped`() {
        val text = CompanionWindowPolicy.describe(CompanionWindowPolicy.FLAG_NOT_FOCUSABLE or 0x40000000)
        assertTrue(text, text.contains("40000000"))
        assertNotEquals("", text.trim())
    }
}
