package dev.stonedmodder.colosseum.display

import dev.stonedmodder.colosseum.core.settings.FastForwardMode
import dev.stonedmodder.colosseum.core.settings.GameSettings
import dev.stonedmodder.colosseum.core.settings.SettingsChannel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompanionOptionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun `every menu setting reaches the launch environment and round trips`() {
        val ch = SettingsChannel(temp.newFolder())
        val before = GameSettings()
        val settings = CompanionOption.entries.zip(listOf(1, 2, 1, 1, 20, 0, 0, 1, 0))
            .fold(before) { current, (option, value) -> option.updated(current, value) }
        assertTrue(ch.write(settings))
        val read = ch.read()
        assertEquals(2, read.fastForwardSpeed)
        assertEquals(FastForwardMode.TOGGLE, read.fastForward)
        assertEquals(2.0, read.battleSpeed, 0.0)
        assertFalse(read.quickMoves)
        assertFalse(read.quickStatus)
        assertFalse(read.saveAnywhere)
        assertTrue(read.companionFps)
        val e = ch.environment(read)
        assertEquals("2", e["COLO_FAST_FORWARD_SPEED"])
        assertEquals("toggle", e["COLO_FAST_FORWARD"])
        assertEquals("1", e["COLO_SKIP_MOVIES"])
        assertEquals("2", e["COLO_BATTLE_SPEED"])
        assertFalse(e.containsKey("COLO_QUICK_MOVES"))
        assertFalse(e.containsKey("COLO_FAST_STATUS"))
        assertEquals("1", e["COLO_COMPANION_FPS"])
        assertEquals("0", e["COLO_SAVE_ANYWHERE"])
        assertEquals(before, CompanionOption.BOOST.updated(before, 1))
    }

    @Test fun `option transitions stay inside the core domain`() {
        assertEquals(2, CompanionOption.RATE.next(8))
        assertEquals(3, CompanionOption.RATE.next(2))
        assertEquals(10, CompanionOption.BATTLES.next(0))
        assertEquals(0, CompanionOption.BATTLES.next(50))
        assertNull(CompanionOption.fromAction(19))
        assertNull(CompanionOption.fromAction(29))
        assertEquals(CompanionOption.SAVE, CompanionOption.fromAction(28))
    }
}
