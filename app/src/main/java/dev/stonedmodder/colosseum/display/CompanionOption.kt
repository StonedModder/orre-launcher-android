package dev.stonedmodder.colosseum.display

import dev.stonedmodder.colosseum.core.settings.FastForwardMode
import dev.stonedmodder.colosseum.core.settings.GameSettings

/** Wire IDs for colo_companion_option_v1. Values are the core's readback, not UI guesses. */
internal enum class CompanionOption(val wire: Int) {
    BOOST(0), RATE(1), BUTTON(2), MOVIES(3), BATTLES(4), MOVES(5), STATUS(6), FPS(7), SAVE(8);

    fun next(value: Int): Int = when (this) {
        RATE -> step(GameSettings.FAST_FORWARD_SPEEDS, value)
        BATTLES -> step(listOf(10, 15, 20, 30, 40, 50, 0), value)
        else -> if (value == 0) 1 else 0
    }

    fun updated(old: GameSettings, new: Int): GameSettings = when (this) {
        BOOST -> old // The manual boost ends with the session; do not persist it.
        RATE -> old.copy(fastForwardSpeed = new)
        BUTTON -> old.copy(fastForward = if (new == 1) FastForwardMode.TOGGLE else FastForwardMode.HOLD)
        MOVIES -> old.copy(skipMovies = new == 1)
        BATTLES -> if (new == 0) old.copy(skipBattleAnimations = true)
            else old.copy(battleSpeed = new / 10.0, skipBattleAnimations = false)
        MOVES -> old.copy(quickMoves = new == 1)
        STATUS -> old.copy(quickStatus = new == 1)
        FPS -> old.copy(companionFps = new == 1)
        SAVE -> old.copy(saveAnywhere = new == 1)
    }

    companion object {
        const val FIRST_ACTION = 20
        fun fromAction(action: Int): CompanionOption? = entries.firstOrNull { action == FIRST_ACTION + it.wire }
        private fun step(choices: List<Int>, value: Int): Int = choices[(choices.indexOf(value) + 1) % choices.size]
    }
}
