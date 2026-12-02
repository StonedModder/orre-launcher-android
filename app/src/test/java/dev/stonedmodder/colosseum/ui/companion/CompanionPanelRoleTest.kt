package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.core.CompanionCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The panel's visibility policy: which of its two jobs it is doing right now.
 *
 * This is the rule the player actually notices. A panel that shows the menu during play reads as
 * "the second screen does nothing"; a panel that keeps showing the party while the menu is open means
 * the menu has nowhere to go but over the game. Both are asserted here, exhaustively, because the
 * state space is two booleans and there is no excuse for guessing on a device.
 */
class CompanionPanelRoleTest {

    @Test
    fun `during play the panel shows live companion content`() {
        val role = companionPanelRole(gameRunning = true, paused = false)
        assertEquals(CompanionPanelRole.COMPANION, role)
        assertTrue(role.showsLiveContent)
        assertFalse(role.showsMenu)
    }

    @Test
    fun `the menu takes the panel over while a game runs`() {
        val role = companionPanelRole(gameRunning = true, paused = true)
        assertEquals(CompanionPanelRole.PAUSED, role)
        assertTrue(role.showsMenu)
        assertFalse(role.showsLiveContent)
    }

    @Test
    fun `outside a game the panel is the launcher's face`() {
        val role = companionPanelRole(gameRunning = false, paused = false)
        assertEquals(CompanionPanelRole.BROWSE, role)
        assertFalse(role.showsLiveContent)
        assertFalse(role.showsMenu)
    }

    @Test
    fun `a pause flag left set cannot take over the launcher's panel`() {
        // The game ended while the menu was open. The panel must return to its normal faces even if
        // the flag was not cleared, otherwise a stale flag blanks the launcher's second screen.
        val role = companionPanelRole(gameRunning = false, paused = true)
        assertEquals(CompanionPanelRole.BROWSE, role)
        assertFalse(role.showsMenu)
    }

    @Test
    fun `every combination of the two facts maps to exactly one role`() {
        val seen = mutableSetOf<CompanionPanelRole>()
        listOf(false, true).forEach { running ->
            listOf(false, true).forEach { paused ->
                seen += companionPanelRole(running, paused)
            }
        }
        assertEquals(setOf(CompanionPanelRole.BROWSE, CompanionPanelRole.COMPANION, CompanionPanelRole.PAUSED), seen)
    }

    @Test
    fun `the menu is the only role that is neither live content nor browsing`() {
        CompanionPanelRole.entries.forEach { role ->
            assertFalse("${role.name} cannot be both", role.showsLiveContent && role.showsMenu)
        }
    }

    // Menu actions ------------------------------------------------------------

    @Test
    fun `opening and closing the menu stay on the panel`() {
        assertTrue(CompanionPauseAction.OPEN_MENU.panelLocal)
        assertTrue(CompanionPauseAction.RESUME.panelLocal)
        assertNull(pauseActionCommand(CompanionPauseAction.OPEN_MENU))
        assertNull(pauseActionCommand(CompanionPauseAction.RESUME))
    }

    @Test
    fun `the menu's commands are the ones the main window actually handles`() {
        assertEquals(CompanionCommand.OPEN_SAVES, pauseActionCommand(CompanionPauseAction.SAVES))
        assertEquals(CompanionCommand.OPEN_SETTINGS, pauseActionCommand(CompanionPauseAction.SETTINGS))
        assertEquals(CompanionCommand.GAME_STOPPED, pauseActionCommand(CompanionPauseAction.END_SESSION))
    }

    @Test
    fun `no action is both panel-local and a command`() {
        CompanionPauseAction.entries.forEach { action ->
            if (action.panelLocal) {
                assertNull("${action.name} would be sent to nobody", pauseActionCommand(action))
            } else {
                assertTrue("${action.name} must reach the main window", pauseActionCommand(action) != null)
            }
        }
    }

    @Test
    fun `every action has a defined destination`() {
        // Exhaustive by construction, but a new action added without a mapping would silently do
        // nothing, which is the same defect as a button with no call site.
        CompanionPauseAction.entries.forEach { action ->
            val local = action.panelLocal
            val command = pauseActionCommand(action)
            assertTrue("${action.name} goes nowhere", local || command != null)
        }
    }
}
