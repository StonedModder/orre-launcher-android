/*
 * The HP bar's arithmetic: where the fill is, and what colour it is.
 *
 * The port rewrites its state once a second, so a bar that jumps is a bar the player sees change
 * without seeing *which way* it changed. Everything needed to make that readable lives here: an
 * eased 400 ms slide, a green/amber/red read with a short crossfade across each threshold, and a
 * flash that only fires when HP was lost.
 *
 * Pure floats and enums, no Compose types, because a wrong threshold is invisible on a screenshot
 * and obvious in a test.
 */

package dev.stonedmodder.colosseum.art.anim

import kotlin.math.abs
import kotlin.math.pow

/** The three colours of an HP bar, from healthiest to most urgent. */
enum class HpTone { GREEN, AMBER, RED }

/**
 * The bar's colour at a moment in time.
 *
 * [blend] and [blendFraction] exist for the crossfade: at a threshold the bar is part [base] and
 * part [blend], so a bar crossing 50% fades amber into green instead of flipping between frames.
 * [blend] is null when the ratio is nowhere near a threshold, which is the common case.
 */
data class HpBarColour(
    val base: HpTone,
    val blend: HpTone? = null,
    val blendFraction: Float = 0f
) {
    /** True when there is no crossfade to paint. */
    val settled: Boolean get() = blend == null || blendFraction <= 0f

    /**
     * The colour with the blend folded in, for a caller that only wants one tone.
     *
     * Used by tests and by the fallback path when animations are off: the halfway point of a
     * crossfade has to resolve to *something* when no second layer is drawn.
     */
    val dominant: HpTone
        get() = if (blend != null && blendFraction >= 0.5f) blend else base
}

/** Which way HP moved between two polls. */
enum class HpChange { NONE, DAMAGE, HEAL }

/**
 * A bar from [from] to [to] over [durationMillis].
 *
 * `from` may be null when there is no previous value (the first poll of a member): the bar then
 * starts settled at `to` rather than sliding in from zero, because a Pokémon did not just gain its
 * whole health.
 */
data class HpBarSlide(
    val from: Float?,
    val to: Float,
    val durationMillis: Int = HpBarPlan.DEFAULT_DURATION_MILLIS
) {
    val ratio: Float get() = HpBarPlan.clampRatio(to)

    /** Where the fill sits [elapsedMillis] after the change started. */
    fun fractionAt(elapsedMillis: Long): Float {
        val start = from ?: return ratio
        val progress = MotionPolicy.progress(elapsedMillis, durationMillis)
        return lerp(HpBarPlan.clampRatio(start), ratio, easeOutCubic(progress))
    }

    /** True when there is a slide to draw; false when the bar should just be at [ratio]. */
    val animates: Boolean
        get() = from != null && durationMillis > 0 && abs(HpBarPlan.clampRatio(from) - ratio) > HpBarPlan.EPSILON

    /** How HP moved into [ratio]; [previous] is the last drawn value, if any. */
    fun changeFrom(previous: Float?): HpChange = HpBarPlan.changeBetween(previous, ratio)
}

/** Turn 0..1 into units where 0.4 s is a readable slide rather than a jump. */
object HpBarPlan {

    /** The slide's length at the system's normal animation speed. */
    const val DEFAULT_DURATION_MILLIS: Int = 400

    /** How long the damage flash lasts at normal speed. */
    const val FLASH_DURATION_MILLIS: Int = 220

    /** Below this ratio the bar is red. Exactly half is still amber: the first unit of health lost. */
    const val RED_BELOW: Float = 0.2f

    /** At or below this ratio the bar is amber. */
    const val AMBER_AT_OR_BELOW: Float = 0.5f

    /**
     * Half-width of the band in which two tones are mixed.
     *
     * 0.04 means a bar crossing 50% spends the ratios 0.46..0.54 mixing amber into green — about
     * 30 ms of the slide, long enough to read as a fade and short enough not to look muddy.
     */
    const val CROSSFADE_BAND: Float = 0.04f

    /** Differences smaller than this are the same value; the port sends whole HP. */
    const val EPSILON: Float = 0.001f

    /** Peak opacity of the damage flash. */
    const val FLASH_PEAK: Float = 0.55f

    /**
     * The bar's tone for [ratio], with no crossfade.
     *
     * This is the settled answer and the one used when animations are off: 0.2 and below is red,
     * 0.5 and below amber, anything above green. A `maxHp` of zero never reaches here — the panel
     * draws words instead of a bar — but a caller that passes it anyway gets red, not green.
     */
    fun toneFor(ratio: Float, fainted: Boolean = false): HpTone {
        val clamped = clampRatio(ratio)
        return when {
            fainted || clamped <= RED_BELOW -> HpTone.RED
            clamped <= AMBER_AT_OR_BELOW -> HpTone.AMBER
            else -> HpTone.GREEN
        }
    }

    /**
     * The bar's colour for [ratio], with a crossfade inside [CROSSFADE_BAND] of each threshold.
     *
     * The blend always runs from the lower tone to the higher one as the ratio rises, so a caller
     * can paint `base`, then `blend` at `blendFraction` on top, and the result is the same either
     * way the bar is moving.
     */
    fun colourFor(ratio: Float, fainted: Boolean = false): HpBarColour {
        val clamped = clampRatio(ratio)
        if (fainted) return HpBarColour(HpTone.RED)
        // 0.2 boundary: red <-> amber
        if (abs(clamped - RED_BELOW) < CROSSFADE_BAND) {
            val t = ((clamped - (RED_BELOW - CROSSFADE_BAND)) / (2f * CROSSFADE_BAND)).coerceIn(0f, 1f)
            return HpBarColour(HpTone.RED, HpTone.AMBER, t)
        }
        // 0.5 boundary: amber <-> green
        if (abs(clamped - AMBER_AT_OR_BELOW) < CROSSFADE_BAND) {
            val t = ((clamped - (AMBER_AT_OR_BELOW - CROSSFADE_BAND)) / (2f * CROSSFADE_BAND)).coerceIn(0f, 1f)
            return HpBarColour(HpTone.AMBER, HpTone.GREEN, t)
        }
        return HpBarColour(toneFor(clamped))
    }

    /** The crossfade position between two settled tones, for a caller animating the change. */
    fun crossfade(previous: HpTone, next: HpTone, progress: Float): HpBarColour {
        val t = progress.coerceIn(0f, 1f)
        return if (previous == next || t >= 1f) {
            HpBarColour(next)
        } else if (t <= 0f) {
            HpBarColour(previous)
        } else {
            HpBarColour(previous, next, t)
        }
    }

    /** Which way HP moved. [previous] null means "no previous value", so nothing changed. */
    fun changeBetween(previous: Float?, next: Float): HpChange {
        if (previous == null) return HpChange.NONE
        val delta = clampRatio(next) - clampRatio(previous)
        return when {
            delta < -EPSILON -> HpChange.DAMAGE
            delta > EPSILON -> HpChange.HEAL
            else -> HpChange.NONE
        }
    }

    /**
     * Flash opacity [progress] through the damage flash.
     *
     * Starts at [FLASH_PEAK] and decays quadratically, so the first frame is the brightest and the
     * bar is clear again well before the next poll. Out-of-range progress is clamped: a negative
     * value must not produce a negative alpha (which Compose treats as 0 anyway, but which would
     * make the test's arithmetic lie).
     */
    fun flashAlpha(progress: Float, peak: Float = FLASH_PEAK): Float {
        val t = progress.coerceIn(0f, 1f)
        return (peak.coerceIn(0f, 1f) * (1f - t) * (1f - t)).coerceIn(0f, 1f)
    }

    /** 0..1, clamped; a NaN becomes 0 rather than poisoning every later comparison. */
    fun clampRatio(ratio: Float): Float = if (ratio.isNaN()) 0f else ratio.coerceIn(0f, 1f)
}

/** 1 at 0, `to` at 1, decelerating; the curve Material's "standard" easing approximates. */
fun easeOutCubic(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return 1f - (1f - t).pow(3)
}

/** Straight line between two ratios, clamped to the bar. */
fun lerp(from: Float, to: Float, progress: Float): Float =
    (from + (to - from) * progress.coerceIn(0f, 1f)).coerceIn(0f, 1f)
