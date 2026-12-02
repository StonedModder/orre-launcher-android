package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.WideScreenMode
import dev.stonedmodder.colosseum.ui.main.components.WidthClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mode → width class decision, which is the only thing standing between a settings value and a
 * different frame on screen.
 *
 * The three widths are one from each [WidthClass] bucket (a phone, a small tablet, a 1240 dp
 * window); every combination of them with the three modes is covered, because the interesting
 * failure is always the mode that silently falls back to the measured width.
 *
 * The dp arithmetic is the other half, and it is not decoration: 1920x1080 at 369 dpi is 832.5 dp,
 * which is *below* the 840 dp line `WidthClass.of` draws, so on the Thor's own top panel the
 * two-column Play never appeared (`docs/android-port/03-widescreen.md` B.2 gap 1). [WideScreen]
 * measures with its own 800 dp floor, and these tests pin both the arithmetic and the floor.
 */
class WideScreenTest {

    private val compactWidth = 360
    private val mediumWidth = 700
    private val expandedWidth = 1240

    /** The Thor, measured: 369 dpi, top panel 1920x1080, bottom panel 1240x1080. */
    private val thorDpi = 369
    private val thorTopPx = 1920 to 1080
    private val thorBottomPx = 1240 to 1080

    @Test
    fun `auto keeps the measured width class`() {
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.AUTO, compactWidth))
        assertEquals(WidthClass.MEDIUM, WideScreen.resolve(WideScreenMode.AUTO, mediumWidth))
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, expandedWidth))
    }

    @Test
    fun `wide forces the expanded frame at every width`() {
        listOf(compactWidth, mediumWidth, expandedWidth).forEach { width ->
            assertEquals(
                "WIDE at ${width}dp",
                WidthClass.EXPANDED,
                WideScreen.resolve(WideScreenMode.WIDE, width)
            )
        }
    }

    @Test
    fun `narrow forces the compact frame at every width`() {
        listOf(compactWidth, mediumWidth, expandedWidth).forEach { width ->
            assertEquals(
                "NARROW at ${width}dp",
                WidthClass.COMPACT,
                WideScreen.resolve(WideScreenMode.NARROW, width)
            )
        }
    }

    @Test
    fun `a forced frame is the frame a real device of that class would get`() {
        // Same enum values, so the shell needs no forced branches and cannot drift from the
        // measured layout: WIDE is a 1280 dp tablet, NARROW is a 400 dp phone.
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.WIDE, compactWidth))
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.NARROW, expandedWidth))
    }

    @Test
    fun `the width class boundaries are 600 and 800 dp`() {
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.AUTO, 599))
        assertEquals(WidthClass.MEDIUM, WideScreen.resolve(WideScreenMode.AUTO, 600))
        assertEquals(WidthClass.MEDIUM, WideScreen.resolve(WideScreenMode.AUTO, 799))
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, 800))
    }

    // ------------------------------------------------------------------ the Thor's dp arithmetic

    @Test
    fun `1920 by 1080 at 369 dpi is 832 and a half dp, not 840`() {
        val (widthPx, heightPx) = thorTopPx
        assertEquals(832.52, WideScreen.dpFor(widthPx, thorDpi), 0.01)
        assertEquals(468.29, WideScreen.dpFor(heightPx, thorDpi), 0.01)
        // `Configuration.screenWidthDp` truncates, so the composition sees 832.
        assertEquals(832, WideScreen.dpFor(widthPx, thorDpi).toInt())
        // 832.5 dp is under the old 840 dp line: this is why the two-column Play never appeared.
        assertEquals(WidthClass.MEDIUM, WidthClass.of(832))
        assertEquals(WidthClass.MEDIUM, WidthClass.of(833))
    }

    @Test
    fun `the top panel gets the expanded frame with the corrected floor`() {
        val widthDp = WideScreen.dpFor(thorTopPx.first, thorDpi).toInt()
        assertEquals(832, widthDp)
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, widthDp))
        // Rounded up instead of truncated, the answer does not change: 833 dp is still EXPANDED.
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, 833))
        assertEquals(WidthClass.EXPANDED, WideScreen.widthClassFor(832))
        assertEquals(WidthClass.EXPANDED, WideScreen.widthClassFor(800))
    }

    @Test
    fun `the bottom panel stays compact and keeps no rail`() {
        val widthDp = WideScreen.dpFor(thorBottomPx.first, thorDpi).toInt()
        assertEquals(537, widthDp)
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.AUTO, widthDp))
        // The 600 dp rail floor is unchanged, so a 1240 px panel is still the phone frame.
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.AUTO, 599))
        assertEquals(WidthClass.MEDIUM, WideScreen.resolve(WideScreenMode.AUTO, 600))
    }

    @Test
    fun `the expanded floor still separates a 1280 dp tablet from a 720 dp window`() {
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, 1280))
        assertEquals(WidthClass.MEDIUM, WideScreen.resolve(WideScreenMode.AUTO, 720))
    }

    @Test
    fun `the rail appears from 600 dp and the two columns from 800 dp`() {
        // The two thresholds the shell branches on, asserted as booleans so the mapping from
        // threshold to visible change is explicit.
        assertFalse(WideScreen.widthClassFor(599).hasRail)
        assertTrue(WideScreen.widthClassFor(600).hasRail)
        assertNotEquals(WidthClass.EXPANDED, WideScreen.widthClassFor(799))
        assertEquals(WidthClass.EXPANDED, WideScreen.widthClassFor(800))
    }

    // ------------------------------------------------------------------ the mode cycle

    @Test
    fun `toggling a forced frame swaps it for the other one`() {
        assertEquals(WideScreenMode.NARROW, WideScreen.toggled(WideScreenMode.WIDE, expandedWidth))
        assertEquals(WideScreenMode.WIDE, WideScreen.toggled(WideScreenMode.NARROW, compactWidth))
    }

    @Test
    fun `toggling auto goes the other way from what is showing`() {
        // A wide window already shows the rail, so the only visible change is the single pane.
        assertEquals(WideScreenMode.NARROW, WideScreen.toggled(WideScreenMode.AUTO, expandedWidth))
        assertEquals(WideScreenMode.NARROW, WideScreen.toggled(WideScreenMode.AUTO, mediumWidth))
        // A narrow window is the mirror image.
        assertEquals(WideScreenMode.WIDE, WideScreen.toggled(WideScreenMode.AUTO, compactWidth))
    }

    @Test
    fun `the first toggle from auto always changes the frame`() {
        listOf(320, 599, 600, 799, 800, 832, 1240).forEach { width ->
            val showing = WideScreen.resolve(WideScreenMode.AUTO, width)
            val next = WideScreen.toggled(WideScreenMode.AUTO, width)
            assertNotEquals("AUTO at ${width}dp", showing, WideScreen.resolve(next, width))
        }
    }

    @Test
    fun `the chip label names the frame the player is looking at`() {
        assertEquals("AUTO", WideScreen.chipLabel(WideScreenMode.AUTO))
        assertEquals("WIDE", WideScreen.chipLabel(WideScreenMode.WIDE))
        assertEquals("SINGLE", WideScreen.chipLabel(WideScreenMode.NARROW))

        assertEquals("Wide layout", WideScreen.describe(WideScreenMode.WIDE))
        assertEquals("Single pane", WideScreen.describe(WideScreenMode.NARROW))
        assertEquals("Automatic layout", WideScreen.describe(WideScreenMode.AUTO))
    }

    @Test
    fun `the chip cycles through every mode and comes back to auto`() {
        assertEquals(WideScreenMode.WIDE, WideScreen.next(WideScreenMode.AUTO))
        assertEquals(WideScreenMode.NARROW, WideScreen.next(WideScreenMode.WIDE))
        assertEquals(WideScreenMode.AUTO, WideScreen.next(WideScreenMode.NARROW))
    }

    @Test
    fun `auto goes single-pane when a companion panel is on a second display`() {
        // The panel is the second surface; splitting this window too would say everything twice.
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.AUTO, 1240, hasSecondScreen = true))
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.AUTO, 903, hasSecondScreen = true))
        // Without a second screen the width still decides.
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, 1240, hasSecondScreen = false))
        // Including on the Thor's own top panel, which is what the 800 dp floor bought.
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.AUTO, 832, hasSecondScreen = false))
    }

    @Test
    fun `a forced mode ignores the second display`() {
        assertEquals(WidthClass.EXPANDED, WideScreen.resolve(WideScreenMode.WIDE, 400, hasSecondScreen = true))
        assertEquals(WidthClass.COMPACT, WideScreen.resolve(WideScreenMode.NARROW, 1240, hasSecondScreen = true))
    }

    @Test
    fun `the first flip from auto is visible on a dual-screen device too`() {
        // AUTO shows single pane there, so the toggle must offer the wide frame first.
        val next = WideScreen.toggled(WideScreenMode.AUTO, 1240, hasSecondScreen = true)
        assertEquals(WideScreenMode.WIDE, next)
        assertNotEquals(
            WideScreen.resolve(WideScreenMode.AUTO, 1240, hasSecondScreen = true),
            WideScreen.resolve(next, 1240, hasSecondScreen = true)
        )
    }
}
