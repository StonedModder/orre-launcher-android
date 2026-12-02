/*
 * Status conditions as chips.
 *
 * The port sends the Generation III status bitfield (1 sleep, 2 poison, 4 burn, 8 freeze,
 * 16 paralysis), which is a number the panel must turn into a short label and a colour. An id this
 * build does not know is not a reason to draw nothing or to crash: it becomes a neutral "STATUS"
 * chip, because a Pokémon whose condition the panel cannot name is still not healthy.
 *
 * The pulse is here too, as a pure curve, so the chip's motion can be asserted without a screen.
 */

package dev.stonedmodder.colosseum.art.anim

import kotlin.math.PI
import kotlin.math.sin

/**
 * What a status chip means.
 *
 * The tone is semantic, not a colour: the Compose layer maps it onto the theme, the same way
 * [dev.stonedmodder.colosseum.ui.companion.components.CompanionTone] does for the rest of the panel.
 */
enum class StatusTone { POISON, BURN, FROZEN, PARALYSIS, SLEEP, NEUTRAL }

/**
 * A chip the panel can draw.
 *
 * @property statusId the port's number, kept so a test can round-trip what produced the chip.
 * @property label the three-to-six character label, matching the rest of the panel's chips.
 * @property tone the semantic colour family.
 * @property description the full word, for a screen reader.
 */
data class StatusChip(
    val statusId: Int,
    val label: String,
    val tone: StatusTone,
    val description: String
)

/** Maps the port's status id to a chip, and gives the chip its pulse. */
object StatusChipPlan {

    /** The chip's pulse period. Longer than the breathing, because a chip is small. */
    const val PULSE_PERIOD_MILLIS: Int = 1800

    /** How much the chip grows at the top of its pulse. */
    const val PULSE_SCALE: Float = 0.06f

    /** How faint the chip gets at the bottom of its pulse. */
    const val PULSE_MIN_ALPHA: Float = 0.82f

    /**
     * The chip for [statusId], or null when the member is healthy.
     *
     * Only exact single bits are named. A combined value (say 3, sleep and poison at once) is not
     * two chips and not a guess at the "main" one: it is the neutral chip, exactly as the old
     * static face did it.
     */
    fun forStatus(statusId: Int): StatusChip? {
        if (statusId <= 0) return null
        return when (statusId) {
            1 -> StatusChip(statusId, "SLP", StatusTone.SLEEP, "Asleep")
            2 -> StatusChip(statusId, "PSN", StatusTone.POISON, "Poisoned")
            4 -> StatusChip(statusId, "BRN", StatusTone.BURN, "Burned")
            8 -> StatusChip(statusId, "FRZ", StatusTone.FROZEN, "Frozen")
            16 -> StatusChip(statusId, "PAR", StatusTone.PARALYSIS, "Paralysed")
            else -> StatusChip(statusId, "STATUS", StatusTone.NEUTRAL, "Status condition")
        }
    }

    /**
     * The chip's scale [phase] through its pulse.
     *
     * One breath, 1.0 at the ends and `1 + PULSE_SCALE` in the middle. Alpha moves in the opposite
     * direction, so the chip brightens as it grows instead of washing out.
     */
    fun pulseScale(phase: Float): Float {
        val p = phase.coerceIn(0f, 1f)
        return 1f + PULSE_SCALE * pulseBreath(p)
    }

    /** The chip's opacity [phase] through its pulse, in `PULSE_MIN_ALPHA..1f`. */
    fun pulseAlpha(phase: Float): Float {
        val p = phase.coerceIn(0f, 1f)
        return PULSE_MIN_ALPHA + (1f - PULSE_MIN_ALPHA) * pulseBreath(p)
    }

    /** 0..1, 0 at the ends and 1 in the middle; a raised sine so the chip never fully vanishes. */
    private fun pulseBreath(phase: Float): Float =
        sin(PI * phase.toDouble()).toFloat().coerceIn(0f, 1f)
}
