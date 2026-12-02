package dev.stonedmodder.colosseum.display

import dev.stonedmodder.colosseum.core.SecondScreenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The re-open decision, asserted exhaustively on the JVM.
 *
 * These are the four facts that decide whether the companion panel is on the second screen, and
 * every one of them is a thing the player reported going wrong: the panel vanishing when the game
 * started, staying down after a display toggle, or being impossible to bring back after a stray
 * Back press. None of them needs a device to check.
 */
class CompanionVisibilityTest {

    // The decision ------------------------------------------------------------

    @Test
    fun `a running game with a display and no dismissal shows the panel`() {
        val presence = CompanionVisibility.shouldShow(
            gameRunning = true,
            displayPresent = true,
            userDismissed = false
        )
        assertEquals(CompanionPresence.SHOW, presence)
        assertTrue(presence.wantsPanel)
    }

    @Test
    fun `before the game starts the launcher window owns the panel`() {
        // The controller draws a Presentation for as long as the launcher is in front; a second
        // owner starting an activity there would put two windows on one display.
        assertEquals(
            CompanionPresence.LAUNCHER_OWNS,
            CompanionVisibility.shouldShow(
                gameRunning = false,
                displayPresent = true,
                userDismissed = false
            )
        )
    }

    @Test
    fun `a hot-plug in progress is a wait, not a failure`() {
        assertEquals(
            CompanionPresence.NO_DISPLAY,
            CompanionVisibility.shouldShow(
                gameRunning = true,
                displayPresent = false,
                userDismissed = false
            )
        )
    }

    @Test
    fun `switching the second screen off beats a running game and a present display`() {
        assertEquals(
            CompanionPresence.MODE_OFF,
            CompanionVisibility.shouldShow(
                gameRunning = true,
                displayPresent = true,
                userDismissed = false,
                mode = SecondScreenMode.OFF
            )
        )
    }

    @Test
    fun `switching the second screen off is reported even when the display is also gone`() {
        // Precedence matters for the log line: the player's setting decided, not the hardware.
        assertEquals(
            CompanionPresence.MODE_OFF,
            CompanionVisibility.shouldShow(
                gameRunning = true,
                displayPresent = false,
                userDismissed = false,
                mode = SecondScreenMode.OFF
            )
        )
    }

    @Test
    fun `an explicit hide survives a running game`() {
        assertEquals(
            CompanionPresence.DISMISSED,
            CompanionVisibility.shouldShow(
                gameRunning = true,
                displayPresent = true,
                userDismissed = true
            )
        )
    }

    @Test
    fun `an explicit hide outranks the launcher owning the panel`() {
        assertEquals(
            CompanionPresence.DISMISSED,
            CompanionVisibility.shouldShow(
                gameRunning = false,
                displayPresent = true,
                userDismissed = true
            )
        )
    }

    @Test
    fun `a missing display is reported before a dismissal`() {
        // Both are true; the keeper's log should name the hardware, because that is the one the
        // player can fix by flipping the Thor's second-screen toggle.
        assertEquals(
            CompanionPresence.NO_DISPLAY,
            CompanionVisibility.shouldShow(
                gameRunning = true,
                displayPresent = false,
                userDismissed = true
            )
        )
    }

    @Test
    fun `every showing mode behaves identically while a game runs`() {
        SecondScreenMode.entries.filter { it != SecondScreenMode.OFF }.forEach { mode ->
            assertEquals(
                mode.name,
                CompanionPresence.SHOW,
                CompanionVisibility.shouldShow(
                    gameRunning = true,
                    displayPresent = true,
                    userDismissed = false,
                    mode = mode
                )
            )
        }
    }

    @Test
    fun `each showing mode has exactly one combination that asks for the panel`() {
        var total = 0
        SecondScreenMode.entries.forEach { mode ->
            var showing = 0
            listOf(false, true).forEach { running ->
                listOf(false, true).forEach { present ->
                    listOf(false, true).forEach { dismissed ->
                        total++
                        val presence = CompanionVisibility.shouldShow(running, present, dismissed, mode)
                        if (presence.wantsPanel) {
                            showing++
                            assertTrue("running", running)
                            assertTrue("display", present)
                            assertFalse("dismissed", dismissed)
                        }
                    }
                }
            }
            assertEquals(
                "mode $mode",
                if (mode == SecondScreenMode.OFF) 0 else 1,
                showing
            )
        }
        assertTrue("the truth table should cover every combination", total == SecondScreenMode.entries.size * 8)
    }

    @Test
    fun `player choice is true only for the two deliberate silences`() {
        assertTrue(CompanionPresence.MODE_OFF.playerChoice)
        assertTrue(CompanionPresence.DISMISSED.playerChoice)
        assertFalse(CompanionPresence.SHOW.playerChoice)
        assertFalse(CompanionPresence.NO_DISPLAY.playerChoice)
        assertFalse(CompanionPresence.LAUNCHER_OWNS.playerChoice)
    }

    @Test
    fun `every presence has a distinct description`() {
        val described = CompanionPresence.entries.map { CompanionVisibility.describe(it) }
        assertEquals(CompanionPresence.entries.size, described.toSet().size)
        described.forEach { assertNotEquals("", it.trim()) }
    }

    // The launch claim --------------------------------------------------------

    @Test
    fun `a panel that has just been launched holds the keeper back`() {
        val claim = PanelClaim(ttlMillis = 2_000L)
        assertFalse("nothing has been launched yet", claim.isClaimed(nowMillis = 0L))
        claim.claim(nowMillis = 1_000L)
        assertTrue(claim.isClaimed(nowMillis = 1_000L))
        assertTrue("still in flight", claim.isClaimed(nowMillis = 2_999L))
    }

    @Test
    fun `a launch that never produced an activity expires`() {
        val claim = PanelClaim(ttlMillis = 2_000L)
        claim.claim(nowMillis = 1_000L)
        assertFalse("the panel never arrived", claim.isClaimed(nowMillis = 3_000L))
    }

    @Test
    fun `a live activity releases the claim`() {
        val claim = PanelClaim(ttlMillis = 2_000L)
        claim.claim(nowMillis = 1_000L)
        claim.clear()
        assertFalse(claim.isClaimed(nowMillis = 1_100L))
    }

    @Test
    fun `a second launch refreshes the claim`() {
        val claim = PanelClaim(ttlMillis = 2_000L)
        claim.claim(nowMillis = 1_000L)
        claim.claim(nowMillis = 2_500L)
        assertTrue(claim.isClaimed(nowMillis = 4_000L))
    }

    // The relaunch gate -------------------------------------------------------

    @Test
    fun `the first relaunch is always allowed`() {
        assertTrue(CompanionLaunchGate().allow(nowMillis = 0L))
    }

    @Test
    fun `a relaunch inside the minimum gap is refused`() {
        val gate = CompanionLaunchGate(windowMillis = 30_000L, minGapMillis = 1_500L, maxAttempts = 4)
        gate.record(nowMillis = 1_000L)
        assertFalse(gate.allow(nowMillis = 1_500L))
        assertTrue(gate.allow(nowMillis = 2_500L))
    }

    @Test
    fun `a panel that cannot stay up is eventually left alone`() {
        val gate = CompanionLaunchGate(windowMillis = 30_000L, minGapMillis = 0L, maxAttempts = 3)
        var now = 0L
        repeat(3) {
            assertTrue("attempt ${it + 1} should be allowed", gate.allow(now))
            gate.record(now)
            now += 1_000L
        }
        assertFalse("the fourth attempt in the window is refused", gate.allow(now))
    }

    @Test
    fun `the budget comes back once the window rolls over`() {
        val gate = CompanionLaunchGate(windowMillis = 10_000L, minGapMillis = 0L, maxAttempts = 2)
        gate.record(nowMillis = 0L)
        gate.record(nowMillis = 1_000L)
        assertFalse(gate.allow(nowMillis = 5_000L))
        assertTrue("a fresh window", gate.allow(nowMillis = 10_000L))
        // And the counter really restarted rather than only the "allow" answer.
        gate.record(nowMillis = 10_000L)
        gate.record(nowMillis = 11_000L)
        assertFalse(gate.allow(nowMillis = 12_000L))
    }

    @Test
    fun `a display event resets the budget`() {
        val gate = CompanionLaunchGate(windowMillis = 30_000L, minGapMillis = 1_000L, maxAttempts = 1)
        gate.record(nowMillis = 0L)
        assertFalse(gate.allow(nowMillis = 2_000L))
        gate.reset()
        assertTrue("the panel came back: try again", gate.allow(nowMillis = 2_000L))
    }
}
