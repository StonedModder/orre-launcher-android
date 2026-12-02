package dev.stonedmodder.colosseum.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The display re-acquire rule, asserted on the JVM.
 *
 * The failure this exists for is reported as "the second screen went black": a custom ROM drops the
 * secondary display mid-session, or the Thor's dual-screen toggle removes and re-adds it, and a window
 * that cached its `Display` is then attached to nothing. Every callback must answer the same question —
 * keep, move, or close — and the answer must not depend on which callback fired.
 */
class CompanionDisplayRebindTest {

    private fun panel(id: Int = 4, stateOn: Boolean = true, widthPx: Int = 1240) = DisplaySpec(
        id = id,
        name = "Screen-2",
        widthPx = widthPx,
        heightPx = 1080,
        densityDpi = 369,
        isDefault = false,
        isPresentationCapable = true,
        isPrivate = false,
        stateOn = stateOn,
        kind = DisplayKind.PHYSICAL
    )

    private fun host() = DisplaySpec(
        id = 0,
        name = "Built-in Screen",
        widthPx = 1920,
        heightPx = 1080,
        densityDpi = 369,
        isDefault = true,
        isPresentationCapable = true,
        isPrivate = false,
        stateOn = true,
        kind = DisplayKind.PHYSICAL
    )

    @Test
    fun `a display that is still there is kept`() {
        val displays = listOf(host(), panel())
        assertEquals(RebindDecision.KEEP, CompanionDisplayRebind.decide(4, displays))
    }

    @Test
    fun `a refresh or rotation change does not make the panel flash`() {
        // The same displays, re-enumerated: still KEEP. This is the callback that fires most often.
        val displays = listOf(host(), panel())
        assertEquals(RebindDecision.KEEP, CompanionDisplayRebind.decide(4, displays))
        assertEquals(RebindDecision.KEEP, CompanionDisplayRebind.decide(4, displays))
    }

    @Test
    fun `a removed display moves the panel to the replacement`() {
        val displays = listOf(host(), panel(id = 7))
        assertEquals(RebindDecision.MOVE, CompanionDisplayRebind.decide(4, displays))
        assertEquals(7, CompanionDisplayRebind.nextDisplay(4, displays)?.id)
    }

    @Test
    fun `a display that comes back on a new id is re-acquired, not trusted`() {
        // The ROM's re-add is not guaranteed to reuse the id the panel was launched with.
        val displays = listOf(host(), panel(id = 9))
        assertEquals(RebindDecision.MOVE, CompanionDisplayRebind.decide(4, displays))
        assertEquals(9, CompanionDisplayRebind.nextDisplay(4, displays)?.id)
    }

    @Test
    fun `a display that is switched off is treated as gone`() {
        // The Thor's dual-screen toggle keeps the display enumerated but dark; the window would sit
        // black behind the vendor cover without this.
        val displays = listOf(host(), panel(stateOn = false), panel(id = 8))
        assertEquals(RebindDecision.MOVE, CompanionDisplayRebind.decide(4, displays))
        assertEquals(8, CompanionDisplayRebind.nextDisplay(4, displays)?.id)
    }

    @Test
    fun `a display too small to hold the panel is treated as gone`() {
        val displays = listOf(host(), panel(widthPx = 200), panel(id = 8))
        assertEquals(RebindDecision.MOVE, CompanionDisplayRebind.decide(4, displays))
    }

    @Test
    fun `no replacement means the window closes`() {
        assertEquals(RebindDecision.RELEASE, CompanionDisplayRebind.decide(4, listOf(host())))
        assertEquals(RebindDecision.RELEASE, CompanionDisplayRebind.decide(4, emptyList()))
    }

    @Test
    fun `the host display is never a replacement`() {
        // Moving the panel onto the screen the game is drawing on would be a mirror, which is the one
        // thing a companion must never be.
        assertEquals(RebindDecision.RELEASE, CompanionDisplayRebind.decide(4, listOf(host())))
        assertNull(CompanionDisplayRebind.nextDisplay(4, listOf(host())))
    }

    @Test
    fun `a panel that is not on any display can acquire one`() {
        val displays = listOf(host(), panel())
        assertEquals(RebindDecision.MOVE, CompanionDisplayRebind.decide(SecondScreenPolicy.NO_DISPLAY, displays))
        assertEquals(4, CompanionDisplayRebind.nextDisplay(SecondScreenPolicy.NO_DISPLAY, displays)?.id)
    }

    @Test
    fun `the replacement is never the display being left`() {
        // Two candidates, one of them the display the panel is on: the ranking must not hand it back.
        val displays = listOf(host(), panel(id = 4), panel(id = 6, widthPx = 1080))
        assertEquals(6, CompanionDisplayRebind.nextDisplay(4, displays)?.id)
    }

    @Test
    fun `MOVE always comes with a display to move to`() {
        // A MOVE with no next display would relaunch the panel nowhere.
        val cases = listOf(
            emptyList(),
            listOf(host()),
            listOf(host(), panel()),
            listOf(host(), panel(stateOn = false)),
            listOf(host(), panel(id = 11))
        )
        cases.forEach { displays ->
            listOf(4, SecondScreenPolicy.NO_DISPLAY).forEach { from ->
                val decision = CompanionDisplayRebind.decide(from, displays)
                if (decision == RebindDecision.MOVE) {
                    assertTrue(
                        "MOVE without a target for from=$from in $displays",
                        CompanionDisplayRebind.nextDisplay(from, displays) != null
                    )
                }
            }
        }
    }

    @Test
    fun `every decision has a distinct log line`() {
        val from = 4
        val lines = listOf(
            CompanionDisplayRebind.describe(RebindDecision.KEEP, from, null),
            CompanionDisplayRebind.describe(RebindDecision.MOVE, from, panel(id = 7)),
            CompanionDisplayRebind.describe(RebindDecision.RELEASE, from, null)
        )
        assertEquals(3, lines.toSet().size)
        lines.forEach { assertTrue(it, it.contains("display $from")) }
    }
}
