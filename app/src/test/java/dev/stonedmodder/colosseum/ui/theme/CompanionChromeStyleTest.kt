package dev.stonedmodder.colosseum.ui.theme

import dev.stonedmodder.colosseum.art.ArtColours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The chrome's decisions, without a screen.
 *
 * These are the rules the panel's look depends on: a state that is indistinguishable from its
 * neighbour, a header that does not shrink on a narrow pane, a tab that resolves to nothing, or a
 * parallax that still runs with animations switched off are all failures this file exists to catch.
 * Anything that needs a composition — whether a plate actually paints — is left to the previews.
 */
class CompanionChromeStyleTest {

    private val dark = CompanionChrome.palette(dark = true)
    private val light = CompanionChrome.palette(dark = false)

    // --- Palette ---------------------------------------------------------------------------------

    @Test
    fun `the dark and light palettes are different surfaces, not one dimmed`() {
        assertNotEquals(dark.canvas, light.canvas)
        assertNotEquals(dark.plate, light.plate)
        assertNotEquals(dark.text, light.text)
        assertNotEquals(dark.gold, light.gold)
    }

    @Test
    fun `every state accent is distinguishable from the plate and from the others`() {
        CompanionChrome.accents.forEach { accent ->
            val colour = dark.accent(accent)
            assertTrue(
                "$accent is too close to the plate to be seen",
                ArtColours.distance(colour, dark.plate) > 60.0
            )
        }
        val colours = CompanionChrome.accents.map(dark::accent)
        assertEquals("each accent paints a different colour", colours.size, colours.toSet().size)
    }

    @Test
    fun `idle is the dim text colour rather than a sixth hue`() {
        assertEquals(dark.textDim, dark.accent(CompanionAccent.SLATE))
        assertEquals(light.textDim, light.accent(CompanionAccent.SLATE))
    }

    @Test
    fun `ink is chosen by the fill's luma so it stays legible on every accent`() {
        // The dark palette's golds and verdant are bright enough for the dark ink; crimson is the
        // one dark-palette accent that needs the light ink instead of a hard-coded choice.
        val bright = listOf(
            CompanionAccent.GOLD,
            CompanionAccent.AMBER,
            CompanionAccent.VERDANT,
            CompanionAccent.SLATE
        )
        bright.forEach { accent ->
            assertEquals("$accent in dark should take dark ink", dark.ink, dark.inkOn(accent))
        }
        assertEquals("crimson is dark enough for the light ink", dark.text, dark.inkOn(CompanionAccent.CRIMSON))

        // The light palette's accents are all deep, so all of them take its light ink.
        CompanionChrome.accents.forEach { accent ->
            assertEquals("$accent in light should take light ink", light.text, light.inkOn(accent))
        }

        // Whatever was chosen, it is clearly lighter or darker than the fill it sits on.
        CompanionChrome.accents.forEach { accent ->
            val fill = dark.accent(accent)
            val chosen = dark.inkOn(accent)
            assertTrue(
                "$accent's ink is too close to its fill",
                kotlin.math.abs(ArtColours.luma(chosen) - ArtColours.luma(fill)) > 0.25
            )
        }
    }

    @Test
    fun `accentText brightens gold but leaves the state colours alone`() {
        assertEquals(dark.goldBright, dark.accentText(CompanionAccent.GOLD))
        assertEquals(dark.amber, dark.accentText(CompanionAccent.AMBER))
        assertEquals(dark.crimson, dark.accentText(CompanionAccent.CRIMSON))
    }

    // --- Type ramp -------------------------------------------------------------------------------

    @Test
    fun `the Thor panel gets the full ramp`() {
        val scale = typeScaleFor(CompanionTypeBreakpoints.PANEL_WIDTH)

        assertEquals(27f, scale.display, 0.01f)
        assertEquals(22f, scale.stat, 0.01f)
        assertEquals(13f, scale.tab, 0.01f)
    }

    @Test
    fun `the ramp steps down with the width, on every field`() {
        val full = typeScaleFor(CompanionTypeBreakpoints.FULL_WIDTH)
        val mid = typeScaleFor(CompanionTypeBreakpoints.MID_WIDTH)
        val tight = typeScaleFor(CompanionTypeBreakpoints.MID_WIDTH - 1f)

        assertTrue(full.display > mid.display && mid.display > tight.display)
        assertTrue(full.title > mid.title && mid.title > tight.title)
        assertTrue(full.stat > mid.stat && mid.stat > tight.stat)
        assertTrue(full.body > mid.body && mid.body > tight.body)
        assertTrue(full.tab > mid.tab && mid.tab > tight.tab)
    }

    @Test
    fun `even the tight ramp stays readable at arm's length`() {
        val tight = typeScaleFor(320f)

        assertTrue("a header under 20 sp disappears on the second screen", tight.display >= 20f)
        assertTrue("body text under 12 sp is a squint", tight.body >= 12f)
        assertTrue(tight.label >= 9.5f)
        assertTrue(tight.stat > tight.body)
    }

    @Test
    fun `an unmeasured width is treated as the panel's own width`() {
        assertEquals(typeScaleFor(CompanionTypeBreakpoints.PANEL_WIDTH), typeScaleFor(Float.NaN))
    }

    @Test
    fun `a stat keeps the big cut until it runs out of room`() {
        val scale = typeScaleFor(CompanionTypeBreakpoints.PANEL_WIDTH)

        assertEquals(scale.stat, statSizeFor(scale, "42"), 0.01f)
        assertEquals(scale.stat, statSizeFor(scale, "118"), 0.01f)
        assertEquals(scale.statSmall, statSizeFor(scale, "12,400"), 0.01f)
        assertEquals(scale.statSmall, statSizeFor(scale, "118/142"), 0.01f)
        assertEquals(scale.statSmall, statSizeFor(scale, "1200/1200"), 0.01f)
    }

    // --- Tabs ------------------------------------------------------------------------------------

    @Test
    fun `a saved tab name resolves to its index`() {
        val tabs = listOf("Party", "Art", "Status", "Saves", "Log")

        assertEquals(0, selectedTabIndex("Party", tabs))
        assertEquals(3, selectedTabIndex("Saves", tabs))
    }

    @Test
    fun `an unknown or absent tab name falls back to the first tab, never to -1`() {
        val tabs = listOf("Party", "Art")

        assertEquals(0, selectedTabIndex("Party", tabs))
        assertEquals(0, selectedTabIndex("Gone", tabs))
        assertEquals(0, selectedTabIndex(null, tabs))
        assertEquals(0, selectedTabIndex("Party", emptyList()))
    }

    @Test
    fun `tab navigation wraps in both directions`() {
        assertEquals(4, tabIndexAfter(0, 5, -1))
        assertEquals(0, tabIndexAfter(4, 5, 1))
        assertEquals(2, tabIndexAfter(0, 5, 2))
        assertEquals(0, tabIndexAfter(9, 0, 1))
        assertEquals(0, tabIndexAfter(-3, 5, 0))
    }

    @Test
    fun `labels only fit while each tab keeps its 72 dp`() {
        assertTrue(tabLabelsFit(538f, 5))
        assertFalse("five tabs on a 320 dp pane will clip", tabLabelsFit(320f, 5))
        assertFalse(tabLabelsFit(538f, 0))
    }

    // --- Motion ----------------------------------------------------------------------------------

    @Test
    fun `the system animation scale is clamped to something sane`() {
        assertEquals(1f, motionScale(Float.NaN), 0.001f)
        assertEquals(1f, motionScale(-2f), 0.001f)
        assertEquals(0f, motionScale(0f), 0.001f)
        assertEquals(1.5f, motionScale(1.5f), 0.001f)
        assertEquals(2f, motionScale(9f), 0.001f)
    }

    @Test
    fun `animations are off at scale zero and on just above it`() {
        assertFalse(motionEnabled(0f))
        assertTrue(motionEnabled(0.05f))
        assertTrue(motionEnabled(1f))
    }

    @Test
    fun `the shimmer sweeps once and clamps at both ends`() {
        assertEquals(0f, shimmerProgress(0), 0.001f)
        assertEquals(0.5f, shimmerProgress(SHIMMER_MILLIS / 2), 0.001f)
        assertEquals(1f, shimmerProgress(SHIMMER_MILLIS * 4), 0.001f)
        assertEquals(1f, shimmerProgress(10, durationMillis = 0), 0.001f)
    }

    @Test
    fun `the parallax is a triangle wave so the loop has no jump`() {
        assertEquals(-1f, parallaxOffset(0f), 0.001f)
        assertEquals(0f, parallaxOffset(0.5f), 0.001f)
        assertEquals(1f, parallaxOffset(1f), 0.001f)
        assertEquals(-1f, parallaxOffset(-5f), 0.001f)
        assertEquals(1f, parallaxOffset(5f), 0.001f)
    }

    // --- Stats -----------------------------------------------------------------------------------

    @Test
    fun `a stat fills proportionally and clamps an over-full save`() {
        assertEquals(0.5f, statFraction(71, 142)!!, 0.001f)
        assertEquals(1f, statFraction(200, 100)!!, 0.001f)
        assertEquals(0f, statFraction(-5, 100)!!, 0.001f)
        assertEquals(0f, statFraction(0, 100)!!, 0.001f)
    }

    @Test
    fun `no known maximum means no bar rather than a guess`() {
        assertNull(statFraction(null, 100))
        assertNull(statFraction(10, null))
        assertNull(statFraction(10, 0))
        assertNull(statFraction(10, -3))
    }
}
