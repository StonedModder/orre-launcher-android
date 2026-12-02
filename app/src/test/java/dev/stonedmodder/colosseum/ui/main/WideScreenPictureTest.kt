package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.WideScreenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The picture the toggle asks the native renderer for, and the exact string it is asked with.
 *
 * The unit of the wire is now the port's own `COLO_WIDESCREEN` value — `4:3`, `16:9`, `21:9` or
 * `auto` — because that is what `files/game-settings.json` carries into C
 * (`docs/android-port/03-widescreen.md` A.8). These tests pin:
 *
 *  * the preset → string table, character for character, because a typo there is a picture that
 *    silently stays 4:3;
 *  * the numeric view (thousandths of 4:3) the log line and the old JNI contract used;
 *  * the two edges: a window with no size, a window wider than the port will build;
 *  * Fill on the Thor's bottom panel, where the value must collapse to 4:3 because 1.148:1 is not
 *    expressible.
 */
class WideScreenPictureTest {

    private val thorTop = 1920 to 1080      // the dual-screen handheld, top panel
    private val thorBottom = 1240 to 1080   // its bottom panel: 1.148:1
    private val sixteenByNine = 1920 to 1080
    private val fourByThree = 640 to 480
    private val ultrawide = 3440 to 1440

    // ------------------------------------------------------------------ preset → value

    @Test
    fun `every preset maps to the exact string the port parses`() {
        // A.8: the value is what `sscanf("%f:%f")` or the literal "auto" sees in host/gx_glue.cpp.
        assertEquals("4:3", PicturePreset.RATIO_4_3.value)
        assertEquals("16:9", PicturePreset.RATIO_16_9.value)
        assertEquals("21:9", PicturePreset.RATIO_21_9.value)
        assertEquals("auto", PicturePreset.FILL.value)
    }

    @Test
    fun `every preset maps to the renderer's thousandths`() {
        assertEquals(1000, PicturePreset.RATIO_4_3.permille)
        assertEquals(1333, PicturePreset.RATIO_16_9.permille)
        assertEquals(1750, PicturePreset.RATIO_21_9.permille)
        // Fill has no constant width: it is the window's shape, computed at the call site.
        assertNull(PicturePreset.FILL.permille)
        assertTrue(PicturePreset.FILL.followsWindow)
        assertFalse(PicturePreset.RATIO_16_9.followsWindow)
    }

    @Test
    fun `the labels are the ones the settings screen shows`() {
        assertEquals("4:3", PicturePreset.RATIO_4_3.label)
        assertEquals("16:9", PicturePreset.RATIO_16_9.label)
        assertEquals("21:9", PicturePreset.RATIO_21_9.label)
        assertEquals("Fill", PicturePreset.FILL.label)
    }

    @Test
    fun `21 by 9 is 1750 thousandths, which is a 1120 wide EFB`() {
        // 7/3 over 4/3 = 1.75; efbWidthFor(1.75) = 1120 (gx_render.cpp:1336).
        assertEquals(1750, WideScreen.permille(PicturePreset.RATIO_21_9, 1920, 1080))
        assertEquals(1.75f, WideScreen.picture(PicturePreset.RATIO_21_9, 1920, 1080), 0.0005f)
    }

    // ------------------------------------------------------------------ mode → preset

    @Test
    fun `the Thor's top panel defaults to 16 by 9, not auto and not 4 by 3`() {
        // 1920x1080 is exactly 16:9, so `auto` would resolve to the same picture; naming it
        // explicitly is what keeps it right if the surface is ever resized.
        assertEquals(PicturePreset.RATIO_16_9, WideScreen.defaultPreset(thorTop.first, thorTop.second))
        assertEquals(PicturePreset.RATIO_16_9, WideScreen.resolvePreset(WideScreenMode.AUTO, 832, 468))
        assertEquals("16:9", WideScreen.plan(PicturePreset.RATIO_16_9, thorTop.first, thorTop.second).value)
    }

    @Test
    fun `the Thor's bottom panel defaults to Fill, which collapses to 4 by 3`() {
        // 1240x1080 = 1.148:1. No COLO_WIDESCREEN value can express it (four clamps), so the value
        // written is 4:3 and the compositor cover-crops: 1440 px of 4:3 at 1080 tall keeps 86.11 %.
        assertEquals(PicturePreset.FILL, WideScreen.defaultPreset(thorBottom.first, thorBottom.second))
        val plan = WideScreen.plan(PicturePreset.FILL, thorBottom.first, thorBottom.second)
        assertEquals("4:3", plan.value)
        assertTrue(plan.collapsedToFourThree)
        assertEquals(0.1389f, plan.cropFraction, 0.0005f)
    }

    @Test
    fun `Fill on a 16 by 9 panel stays auto`() {
        val plan = WideScreen.plan(PicturePreset.FILL, sixteenByNine.first, sixteenByNine.second)
        assertEquals("auto", plan.value)
        assertFalse(plan.collapsedToFourThree)
        assertEquals(0f, plan.cropFraction, 0f)
    }

    @Test
    fun `Fill on an ultrawide panel stays auto`() {
        assertEquals("auto", WideScreen.plan(PicturePreset.FILL, ultrawide.first, ultrawide.second).value)
    }

    @Test
    fun `Fill on a panel with no size stays auto`() {
        assertEquals("auto", WideScreen.plan(PicturePreset.FILL, 0, 0).value)
        assertEquals("auto", WideScreen.plan(PicturePreset.FILL, 1240, 0).value)
    }

    @Test
    fun `a fixed preset never collapses`() {
        PicturePreset.values().filter { !it.followsWindow }.forEach { preset ->
            listOf(thorTop, thorBottom, ultrawide, fourByThree).forEach { (w, h) ->
                val plan = WideScreen.plan(preset, w, h)
                assertEquals("$preset at ${w}x$h", preset.value, plan.value)
                assertFalse(plan.collapsedToFourThree)
            }
        }
    }

    @Test
    fun `single pane asks for the game's own 4 by 3`() {
        assertEquals(1000, WideScreen.nativePermille(WideScreenMode.NARROW, thorTop.first, thorTop.second))
        assertEquals(1.0f, WideScreen.picture(WideScreenMode.NARROW, thorTop.first, thorTop.second), 0.0005f)
    }

    @Test
    fun `wide asks for 16 by 9`() {
        assertEquals(1333, WideScreen.nativePermille(WideScreenMode.WIDE, thorTop.first, thorTop.second))
        assertEquals(4f / 3f, WideScreen.picture(WideScreenMode.WIDE, thorTop.first, thorTop.second), 0.001f)
    }

    @Test
    fun `auto is as wide as the window`() {
        // (1240 / 540) / (4 / 3) = 1.7222...: a 1.148 panel is FILL, and FILL is the window's shape.
        assertEquals(1722, WideScreen.nativePermille(WideScreenMode.AUTO, 1240, 540))
        // A 4:3 window asks for 4:3: the window and the picture agree.
        assertEquals(1000, WideScreen.nativePermille(WideScreenMode.AUTO, fourByThree.first, fourByThree.second))
        assertEquals(1.0f, WideScreen.picture(WideScreenMode.AUTO, fourByThree.first, fourByThree.second), 0.0005f)
    }

    @Test
    fun `auto on a 16 by 9 window is exactly what wide asks for`() {
        // Not a bug: on a 16:9 screen the two modes differ in the launcher's frame, and the first
        // toggle away from AUTO goes to the single pane, whose picture does change.
        assertEquals(
            WideScreen.nativePermille(WideScreenMode.WIDE, sixteenByNine.first, sixteenByNine.second),
            WideScreen.nativePermille(WideScreenMode.AUTO, sixteenByNine.first, sixteenByNine.second)
        )
    }

    @Test
    fun `an ultrawide window is clamped to the widest frame the renderer builds`() {
        // 750 * 5120 / 1080 = 3555; the renderer stops at 3:1 (gx_render.cpp).
        assertEquals(3000, WideScreen.nativePermille(WideScreenMode.AUTO, 5120, 1080))
        assertEquals(3.0f, WideScreen.picture(WideScreenMode.AUTO, 5120, 1080), 0.0005f)
    }

    @Test
    fun `a window with no size asks for 4 by 3 instead of dividing by zero`() {
        assertEquals(1000, WideScreen.nativePermille(WideScreenMode.AUTO, 0, 0))
        assertEquals(1000, WideScreen.nativePermille(WideScreenMode.AUTO, 1240, 0))
        assertEquals(1000, WideScreen.nativePermille(WideScreenMode.AUTO, -1, 540))
    }

    @Test
    fun `every forced mode is inside the renderer's range at every window shape`() {
        listOf(320 to 240, 1240 to 540, 1080 to 2400, 5120 to 1080).forEach { (w, h) ->
            WideScreenMode.values().forEach { mode ->
                val permille = WideScreen.nativePermille(mode, w, h)
                assertTrue("$mode at ${w}x$h: $permille", permille in 1000..3000)
            }
        }
    }

    @Test
    fun `the chip cycle changes the picture on a handheld that is not 16 by 9`() {
        // AUTO -> WIDE -> NARROW -> AUTO, at the Thor's bottom panel's shape, never repeats.
        val seen = generateSequence(WideScreenMode.AUTO) { WideScreen.next(it) }
            .take(3)
            .map { WideScreen.nativePermille(it, 1240, 540) }
            .toList()
        assertEquals(3, seen.toSet().size)
    }
}
