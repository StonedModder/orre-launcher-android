/*
 * The idle breath of a party sprite.
 *
 * Six sprites that rise and fall together look like a loading screen; six that each have their own
 * phase look alive. The movement is deliberately tiny — 1.5 dp and 1.5% — because the row is 44 dp
 * tall and anything larger makes the name beside it look like it is jittering.
 *
 * The frame is a pure function of absolute time, not a per-frame delta. That is what makes it
 * frame-rate independent: a 120 Hz panel and a 60 Hz one sample the same curve, and a dropped frame
 * cannot accumulate drift. It also makes it testable: sample the same time twice, get the same
 * frame.
 */

package dev.stonedmodder.colosseum.art.anim

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/** One sampled frame of a sprite's idle cycle. */
data class SpriteIdleFrame(
    /** Vertical offset in dp; negative lifts the sprite. */
    val offsetYDp: Float,
    /** Uniform scale, around 1. */
    val scale: Float
) {
    /** True on the un-animated frame, where the sprite sits at its resting size. */
    val resting: Boolean get() = offsetYDp == 0f && scale == 1f
}

/**
 * The shape of the cycle.
 *
 * @property periodMillis one full breath. 2.8 s is slow enough to read as breathing rather than as
 *   a bounce, and not so slow that the panel looks frozen between polls.
 * @property bobDp how far the sprite lifts at the top of the breath.
 * @property scaleAmount how much it grows at the top; 0.015 is under a pixel at 44 dp.
 * @property phaseStepPerSlot the phase difference between neighbouring slots, as a fraction of the
 *   cycle. 0.17 puts six slots evenly around the circle (they are never in lockstep), and does not
 *   divide 1, so they do not re-align after a whole number of breaths.
 */
data class SpriteIdleSpec(
    val periodMillis: Int = 2800,
    val bobDp: Float = 1.5f,
    val scaleAmount: Float = 0.015f,
    val phaseStepPerSlot: Float = 0.17f
) {
    init {
        require(periodMillis > 0) { "period must be positive" }
        require(bobDp >= 0f) { "bob must not be negative" }
        require(scaleAmount >= 0f) { "scale must not be negative" }
        require(phaseStepPerSlot in 0f..1f) { "phase step must be a fraction of the cycle" }
    }
}

/** The idle cycle, without Android. */
object SpriteIdlePlan {

    /** The cycle the panel uses. */
    val DEFAULT: SpriteIdleSpec = SpriteIdleSpec()

    /**
     * The phase offset for a party [slot], in `0f..1f`.
     *
     * Slots are 1-based as the panel numbers them; slot 1 is the reference and starts at phase 0.
     * A slot below 1 (which the panel never draws) is treated as slot 1 rather than throwing.
     */
    fun phaseForSlot(slot: Int, spec: SpriteIdleSpec = DEFAULT): Float {
        val index = (slot.coerceAtLeast(1) - 1).toFloat()
        return floorMod(index * spec.phaseStepPerSlot, 1f)
    }

    /**
     * The phase at [timeMillis] for a [slot]: the absolute clock plus the slot's offset.
     *
     * Absolute time means every sprite is sampled from one clock, so their phases stay apart no
     * matter when each row was first composed.
     */
    fun phaseAt(timeMillis: Long, slot: Int, spec: SpriteIdleSpec = DEFAULT): Float {
        val cycles = timeMillis.toDouble() / spec.periodMillis.toDouble()
        return floorMod(cycles.toFloat() + phaseForSlot(slot, spec), 1f)
    }

    /** The frame at [timeMillis] for [slot]. */
    fun frameAt(timeMillis: Long, slot: Int, spec: SpriteIdleSpec = DEFAULT): SpriteIdleFrame =
        frameAtPhase(phaseAt(timeMillis, slot, spec), spec)

    /**
     * The frame at a given [phase].
     *
     * Uses `(1 - cos) / 2`, which is 0 at the start of the cycle, 1 at the half, and back to 0 at
     * the end with zero velocity at both ends. A plain sine would start mid-stroke and make the
     * first frame of every row a jump.
     */
    fun frameAtPhase(phase: Float, spec: SpriteIdleSpec = DEFAULT): SpriteIdleFrame {
        val breath = breath(phase)
        return SpriteIdleFrame(
            offsetYDp = -spec.bobDp * breath,
            scale = 1f + spec.scaleAmount * breath
        )
    }

    /** 0..1, 0 at phase 0 and 1 at phase 0.5. */
    fun breath(phase: Float): Float {
        val p = floorMod(phase, 1f)
        val raw = (1f - cos(2.0 * PI * p).toFloat()) / 2f
        return raw.coerceIn(0f, 1f)
    }

    /**
     * True when two slots breathe far enough apart to read as separate.
     *
     * The panel's test asserts this for every pair, which is the actual requirement: not "the
     * phases differ" but "no two sprites move in lockstep".
     */
    fun outOfStep(slotA: Int, slotB: Int, spec: SpriteIdleSpec = DEFAULT, minimum: Float = 0.05f): Boolean {
        val delta = kotlin.math.abs(phaseForSlot(slotA, spec) - phaseForSlot(slotB, spec))
        return minOf(delta, 1f - delta) >= minimum
    }
}

/** `value mod 1`, always in `0f..1f`, including for negative input. */
private fun floorMod(value: Float, modulus: Float): Float {
    val remainder = value - floor(value).toFloat()
    return if (remainder < 0f) remainder + modulus else remainder
}
