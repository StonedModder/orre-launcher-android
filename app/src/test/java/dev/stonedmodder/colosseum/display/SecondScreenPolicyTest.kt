package dev.stonedmodder.colosseum.display

import dev.stonedmodder.colosseum.core.SecondScreenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The whole second-screen decision is pure, so it is tested here on the JVM with no emulator and no
 * instrumented run: display geometry, hot-plug ordering and every settings mode are cheap to assert
 * and expensive to discover on a Thor.
 */
class SecondScreenPolicyTest {

    private fun spec(
        id: Int,
        widthPx: Int = 1240,
        heightPx: Int = 1080,
        densityDpi: Int = 280,
        name: String = "Secondary display $id",
        isDefault: Boolean = false,
        isPresentationCapable: Boolean = true,
        isPrivate: Boolean = false,
        stateOn: Boolean = true,
        kind: DisplayKind = DisplayKind.UNKNOWN,
        flags: Int = 0
    ) = DisplaySpec(
        id = id,
        name = name,
        widthPx = widthPx,
        heightPx = heightPx,
        densityDpi = densityDpi,
        isDefault = isDefault,
        isPresentationCapable = isPresentationCapable,
        isPrivate = isPrivate,
        stateOn = stateOn,
        kind = kind,
        flags = flags
    )

    /** Ground truth measured with `dumpsys display` on the real AYN Thor. */
    private fun thorPanel() = spec(
        id = 4,
        name = "Screen-2",
        widthPx = 1240,
        heightPx = 1080,
        densityDpi = 369,
        kind = DisplayKind.PHYSICAL,
        flags = DisplayFlags.PRESENTATION or DisplayFlags.TRUSTED or DisplayFlags.SECURE
    )

    private fun thorMain() = spec(
        id = 0,
        name = "Built-in Screen",
        widthPx = 1920,
        heightPx = 1080,
        densityDpi = 420,
        isDefault = true
    )

    // choose() -----------------------------------------------------------------

    @Test
    fun `no displays means no companion`() {
        assertNull(SecondScreenPolicy.choose(emptyList()))
    }

    @Test
    fun `the main display is never the companion`() {
        assertNull(SecondScreenPolicy.choose(listOf(spec(id = 0, isDefault = true))))
    }

    @Test
    fun `a small simulated overlay is rejected`() {
        // 480x480 at 480 dpi is 160dp a side: a settings-injected overlay, not a real panel.
        val overlay = spec(id = 5, widthPx = 480, heightPx = 480, densityDpi = 480)
        assertNull(SecondScreenPolicy.choose(listOf(overlay)))
    }

    @Test
    fun `a short display is rejected even when it is wide`() {
        // 1920x300 px at 160 dpi: wide, but nothing usable fits in 300dp of height.
        assertNull(SecondScreenPolicy.choose(listOf(spec(id = 3, widthPx = 1920, heightPx = 300, densityDpi = 160))))
    }

    @Test
    fun `a switched-off display is rejected`() {
        assertNull(SecondScreenPolicy.choose(listOf(spec(id = 4, stateOn = false))))
    }

    @Test
    fun `presentation-capable wins over a larger display that is not capable`() {
        val capable = spec(id = 2, widthPx = 1240, heightPx = 1080)
        val largerButNotCapable = spec(
            id = 7,
            widthPx = 1920,
            heightPx = 1080,
            isPresentationCapable = false
        )
        assertEquals(capable, SecondScreenPolicy.choose(listOf(largerButNotCapable, capable)))
    }

    @Test
    fun `largest area wins among equally capable displays`() {
        // 640x480 px at 160 dpi is 640x480 dp; the Thor panel is 709x617 dp. Area decides, not px.
        val small = spec(id = 8, widthPx = 640, heightPx = 480, densityDpi = 160)
        val large = spec(id = 9, widthPx = 1240, heightPx = 1080, densityDpi = 280)
        assertEquals(large, SecondScreenPolicy.choose(listOf(small, large)))
    }

    @Test
    fun `lowest id breaks an area tie`() {
        val first = spec(id = 3, name = "First")
        val second = spec(id = 11, name = "Second")
        assertEquals(first, SecondScreenPolicy.choose(listOf(second, first)))
    }

    @Test
    fun `public wins the tie against a private display of the same size`() {
        val private = spec(id = 2, isPrivate = true, isPresentationCapable = false)
        val public = spec(id = 5, isPrivate = false, isPresentationCapable = false)
        assertEquals(public, SecondScreenPolicy.choose(listOf(private, public)))
    }

    @Test
    fun `a lone private display is still offered`() {
        // The Thor's lower panel reports FLAG_PRIVATE on some firmware yet accepts a Presentation;
        // refusing it here would leave those units with no companion panel at all.
        val private = spec(id = 6, isPrivate = true, isPresentationCapable = false)
        assertEquals(private, SecondScreenPolicy.choose(listOf(private)))
    }

    @Test
    fun `a physical panel outranks a much larger overlay`() {
        // The emulator test rig uses a big overlay display; the device has a smaller real panel.
        val overlay = spec(
            id = 2,
            widthPx = 1920,
            heightPx = 1080,
            densityDpi = 160,
            kind = DisplayKind.OVERLAY
        )
        assertEquals(thorPanel(), SecondScreenPolicy.choose(listOf(overlay, thorPanel())))
    }

    @Test
    fun `a physical panel outranks a larger virtual display`() {
        val virtual = spec(
            id = 9,
            widthPx = 2560,
            heightPx = 1600,
            densityDpi = 160,
            kind = DisplayKind.VIRTUAL,
            isPrivate = true,
            isPresentationCapable = false
        )
        assertEquals(thorPanel(), SecondScreenPolicy.choose(listOf(virtual, thorPanel())))
    }

    @Test
    fun `an external sink loses to the device's own panel`() {
        val cast = spec(
            id = 12,
            widthPx = 1920,
            heightPx = 1080,
            densityDpi = 160,
            kind = DisplayKind.EXTERNAL
        )
        assertEquals(thorPanel(), SecondScreenPolicy.choose(listOf(cast, thorPanel())))
    }

    @Test
    fun `an overlay is still used when it is all the device has`() {
        // Emulator coverage: with no physical panel, the simulated one must still be chosen.
        val overlay = spec(id = 2, widthPx = 1240, heightPx = 1080, densityDpi = 280, kind = DisplayKind.OVERLAY)
        assertEquals(overlay, SecondScreenPolicy.choose(listOf(overlay)))
    }

    @Test
    fun `enumeration order does not change the answer`() {
        val candidates = listOf(
            spec(id = 2, widthPx = 800, heightPx = 480, densityDpi = 160),
            spec(id = 4, widthPx = 1240, heightPx = 1080, densityDpi = 280),
            spec(id = 6, widthPx = 1240, heightPx = 1080, densityDpi = 280),
            spec(id = 9, widthPx = 480, heightPx = 480, densityDpi = 480)
        )
        val expected = candidates[1]
        for (permutation in candidates.permutations()) {
            assertEquals(expected, SecondScreenPolicy.choose(permutation))
        }
    }

    // classify() ---------------------------------------------------------------

    @Test
    fun `the measured Thor panel is classified physical from its name`() {
        // Android 34 no longer exposes Display.getType(); the name is what a normal app can see.
        assertEquals(DisplayKind.PHYSICAL, SecondScreenPolicy.classify("Screen-2", 0x8A))
        assertEquals(DisplayKind.PHYSICAL, SecondScreenPolicy.classify("Built-in Screen", 0))
    }

    @Test
    fun `overlay_display_devices names are classified overlay`() {
        assertEquals(
            DisplayKind.OVERLAY,
            SecondScreenPolicy.classify("overlay:1240x1080/280", DisplayFlags.PRESENTATION)
        )
        assertEquals(DisplayKind.OVERLAY, SecondScreenPolicy.classify("Overlay 1080", 0))
    }

    @Test
    fun `virtual display names are classified virtual`() {
        assertEquals(
            DisplayKind.VIRTUAL,
            SecondScreenPolicy.classify("VirtualDisplay", DisplayFlags.PRIVATE)
        )
        assertEquals(DisplayKind.VIRTUAL, SecondScreenPolicy.classify("virtual:1", 0))
    }

    @Test
    fun `product info beats the name when the platform reports a built-in sink`() {
        assertEquals(
            DisplayKind.PHYSICAL,
            SecondScreenPolicy.classify("weird OEM label", 0, builtInSink = true)
        )
    }

    @Test
    fun `a direct or transitive sink is external`() {
        assertEquals(
            DisplayKind.EXTERNAL,
            SecondScreenPolicy.classify("Living Room TV", DisplayFlags.PRESENTATION, externalSink = true)
        )
    }

    @Test
    fun `a nameless private display is unknown rather than physical`() {
        assertEquals(DisplayKind.UNKNOWN, SecondScreenPolicy.classify("", DisplayFlags.PRIVATE))
        assertEquals(DisplayKind.UNKNOWN, SecondScreenPolicy.classify("   ", 0))
        assertEquals(DisplayKind.PHYSICAL, SecondScreenPolicy.classify("Screen-2", 0))
    }

    // panelAction() ------------------------------------------------------------

    @Test
    fun `off mode dismisses even a perfectly good display`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.OFF,
            target = thorPanel(),
            showingDisplayId = 4
        )
        assertEquals(PanelAction.DISMISS, action)
    }

    @Test
    fun `no usable display dismisses the panel that is showing`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = null,
            showingDisplayId = 4
        )
        assertEquals(PanelAction.DISMISS, action)
    }

    @Test
    fun `a panel already on the target is kept`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = thorPanel(),
            showingDisplayId = 4
        )
        assertEquals(PanelAction.KEEP, action)
    }

    @Test
    fun `a display that refused a dialog gets the activity fallback`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = thorPanel(),
            showingDisplayId = SecondScreenPolicy.NO_DISPLAY,
            refusedDisplayIds = setOf(4)
        )
        assertEquals(PanelAction.SHOW_ACTIVITY, action)
    }

    @Test
    fun `a live fallback activity keeps the panel even after a refusal`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = thorPanel(),
            showingDisplayId = SecondScreenPolicy.NO_DISPLAY,
            fallbackDisplayId = 4,
            refusedDisplayIds = setOf(4)
        )
        assertEquals(PanelAction.KEEP, action)
    }

    @Test
    fun `a better display replaces a fallback on another screen`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = spec(id = 5, kind = DisplayKind.PHYSICAL),
            showingDisplayId = SecondScreenPolicy.NO_DISPLAY,
            fallbackDisplayId = 4,
            refusedDisplayIds = setOf(4)
        )
        assertEquals(PanelAction.SHOW_PRESENTATION, action)
    }

    @Test
    fun `a fresh display gets a dialog first`() {
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = thorPanel()
        )
        assertEquals(PanelAction.SHOW_PRESENTATION, action)
    }

    @Test
    fun `an unusable target is dismissed even outside off mode`() {
        val offPanel = spec(id = 4, stateOn = false)
        val action = SecondScreenPolicy.panelAction(
            mode = SecondScreenMode.COMPANION,
            target = offPanel,
            showingDisplayId = 4
        )
        assertEquals(PanelAction.DISMISS, action)
    }

    // retainedRefusals() -------------------------------------------------------

    @Test
    fun `refusals survive an unchanged display set`() {
        val before = listOf(thorMain(), thorPanel())
        val after = listOf(thorPanel(), thorMain()) // same displays, new order
        assertEquals(
            setOf(4),
            SecondScreenPolicy.retainedRefusals(before, after, setOf(4, 9))
        )
    }

    @Test
    fun `adding a display invalidates old refusals`() {
        val before = listOf(thorMain(), thorPanel())
        val after = before + spec(id = 9)
        assertTrue(SecondScreenPolicy.retainedRefusals(before, after, setOf(4)).isEmpty())
    }

    @Test
    fun `removing a display invalidates old refusals`() {
        val before = listOf(thorMain(), thorPanel())
        val after = listOf(thorMain())
        assertTrue(SecondScreenPolicy.retainedRefusals(before, after, setOf(4)).isEmpty())
    }

    @Test
    fun `a display switching off invalidates old refusals`() {
        val before = listOf(thorMain(), thorPanel())
        val after = listOf(thorMain(), thorPanel().copy(stateOn = false))
        assertTrue(SecondScreenPolicy.retainedRefusals(before, after, setOf(4)).isEmpty())
        // ... and coming back on invalidates them again, so the dialog is retried.
        assertTrue(
            SecondScreenPolicy.retainedRefusals(after, before, setOf(4)).isEmpty()
        )
    }

    // shouldShow() -------------------------------------------------------------

    @Test
    fun `all four modes with a usable display`() {
        val display = spec(id = 2)
        assertFalse(SecondScreenPolicy.shouldShow(SecondScreenMode.OFF, display))
        assertTrue(SecondScreenPolicy.shouldShow(SecondScreenMode.COMPANION, display))
        assertTrue(SecondScreenPolicy.shouldShow(SecondScreenMode.STATUS, display))
        assertTrue(SecondScreenPolicy.shouldShow(SecondScreenMode.SAVES, display))
    }

    @Test
    fun `no mode shows anything without a display`() {
        for (mode in SecondScreenMode.entries) {
            assertFalse(mode.name, SecondScreenPolicy.shouldShow(mode, null))
        }
    }

    @Test
    fun `a display that does not qualify is not shown even in companion mode`() {
        val unusable = listOf(
            spec(id = 1, isDefault = true),
            spec(id = 2, stateOn = false),
            spec(id = 3, widthPx = 320, heightPx = 240, densityDpi = 160),
            spec(id = 4, widthPx = 0, heightPx = 0, densityDpi = 0)
        )
        for (display in unusable) {
            assertFalse(display.toString(), SecondScreenPolicy.shouldShow(SecondScreenMode.COMPANION, display))
        }
    }

    // DisplaySpec maths --------------------------------------------------------

    @Test
    fun `the Thor panel converts px to dp`() {
        val thor = spec(id = 2, widthPx = 1240, heightPx = 1080, densityDpi = 280)
        assertEquals(709, thor.widthDp)
        assertEquals(617, thor.heightDp)
        assertTrue(thor.isUsable)
    }

    @Test
    fun `the measured Thor panel is 538x468 dp and phone-sized`() {
        // 1240x1080 at 369 dpi: a 3.9" panel, so the panel layout must stay compact.
        val thor = thorPanel()
        assertEquals(538, thor.widthDp)
        assertEquals(468, thor.heightDp)
        assertTrue(thor.isUsable)
        assertTrue(thor.isCompact)
        assertEquals(4, SecondScreenPolicy.choose(listOf(thorMain(), thor))?.id)
    }

    @Test
    fun `a tablet-sized panel is not compact`() {
        val wide = spec(id = 4, widthPx = 1920, heightPx = 1200, densityDpi = 160)
        assertFalse(wide.isCompact)
        assertTrue(wide.isUsable)
    }

    @Test
    fun `a zero density display never divides by zero`() {
        val broken = spec(id = 2, widthPx = 1920, heightPx = 1080, densityDpi = 0)
        assertEquals(0, broken.widthDp)
        assertEquals(0, broken.heightDp)
        assertEquals(0L, broken.areaDp)
        assertFalse(broken.isUsable)
        assertFalse(broken.isCompact)
    }

    @Test
    fun `a negative density is treated as unknown`() {
        val broken = spec(id = 2, densityDpi = -1)
        assertEquals(0, broken.widthDp)
        assertFalse(broken.isUsable)
    }

    @Test
    fun `a 4K panel does not overflow the area product`() {
        val uhd = spec(id = 2, widthPx = 3840, heightPx = 2160, densityDpi = 160)
        assertEquals(3840L * 2160L, uhd.areaDp)
        assertTrue("area must stay positive", uhd.areaDp > 0)
    }

    // toInfo() -----------------------------------------------------------------

    @Test
    fun `toInfo maps geometry, activity and capability`() {
        val display = spec(id = 2, name = "AYN Thor bottom", isPresentationCapable = true)
        val info = SecondScreenPolicy.toInfo(display, active = true, refreshHz = 60f)
        assertEquals(2, info.id)
        assertEquals("AYN Thor bottom", info.label)
        assertEquals(709, info.widthDp)
        assertEquals(617, info.heightDp)
        assertEquals(60f, info.refreshHz, 0.001f)
        assertTrue(info.active)
        assertTrue(info.presentationCapable)
    }

    @Test
    fun `toInfo supplies a label and a refresh rate when the display offers neither`() {
        val display = spec(id = 12, name = "", isPresentationCapable = false)
        val info = SecondScreenPolicy.toInfo(display, active = false, refreshHz = 0f)
        assertEquals("Display 12", info.label)
        assertEquals(SecondScreenPolicy.DEFAULT_REFRESH_HZ, info.refreshHz, 0.001f)
        assertFalse(info.active)
        assertFalse(info.presentationCapable)
    }

    @Test
    fun `toInfo keeps a real refresh rate`() {
        val info = SecondScreenPolicy.toInfo(spec(id = 2), active = false, refreshHz = 120f)
        assertEquals(120f, info.refreshHz, 0.001f)
    }
}

/** All orderings of a small list, for the determinism test. */
private fun <T> List<T>.permutations(): List<List<T>> =
    if (size <= 1) listOf(this)
    else flatMapIndexed { index, element ->
        (take(index) + drop(index + 1)).permutations().map { listOf(element) + it }
    }
