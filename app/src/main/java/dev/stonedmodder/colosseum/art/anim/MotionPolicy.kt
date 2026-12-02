/*
 * How much motion the panel is allowed to use.
 *
 * Android's animator duration scale is a multiplier the player sets in Developer options (and
 * accessibility settings set it to zero to switch animation off entirely). Compose's own
 * transitions honour it on recent versions, but the panel's animations are driven by explicit
 * timings, so the scale has to be applied here rather than assumed.
 *
 * Nothing in this file touches Android: the caller reads the setting and passes the number in.
 * That keeps the policy testable on the JVM and keeps the Compose layer free of decisions.
 */

package dev.stonedmodder.colosseum.art.anim

import kotlin.math.roundToInt

/**
 * The system animation scale, applied to every duration the companion uses.
 *
 * A scale of `0` means "no animations": callers must snap to the final value rather than run a
 * zero-length animation, because a zero-length tween still costs a frame and can leave a bar one
 * frame behind its label. A negative or non-finite scale (which a broken settings provider can
 * produce) is treated as `0` rather than as an enormous multiplier.
 */
object MotionPolicy {

    /** The scale Android reports when animations are on at their normal speed. */
    const val NORMAL: Float = 1f

    /** Animations are off; every animated component must render its settled value. */
    const val OFF: Float = 0f

    /**
     * The largest scale this will honour.
     *
     * Developer options allows up to 10x; anything beyond that is a corrupt value, and letting it
     * through would turn a 400 ms bar into a minute-long one.
     */
    const val MAX_SCALE: Float = 10f

    /** [scale] clamped into `0..[MAX_SCALE]`; negative and non-finite values become 0. */
    fun normalise(scale: Float): Float =
        if (!scale.isFinite() || scale <= 0f) OFF else scale.coerceAtMost(MAX_SCALE)

    /** True when animations should run at all. */
    fun enabled(scale: Float): Boolean = normalise(scale) > OFF

    /** True when the caller must snap: the settled value is the only frame. */
    fun snap(scale: Float): Boolean = !enabled(scale)

    /**
     * [baseMillis] scaled by the system setting.
     *
     * Returns 0 when animations are off so a caller that forgets [enabled] still lands on the
     * final value immediately. A duration that rounds to zero while animations are on is raised
     * to 1 ms; 0 would mean "no animation" there, which is the opposite of what the player asked.
     */
    fun durationMillis(baseMillis: Int, scale: Float): Int {
        if (baseMillis <= 0) return 0
        val normalised = normalise(scale)
        if (normalised <= OFF) return 0
        return (baseMillis * normalised).roundToInt().coerceAtLeast(1)
    }

    /**
     * How far through a [durationMillis] animation [elapsedMillis] is, in `0f..1f`.
     *
     * Clamped at both ends so a delayed first frame does not overshoot and a clock that goes
     * backwards (a system time change) does not rewind the bar.
     */
    fun progress(elapsedMillis: Long, durationMillis: Int): Float = when {
        durationMillis <= 0 -> 1f
        elapsedMillis <= 0L -> 0f
        elapsedMillis >= durationMillis -> 1f
        else -> (elapsedMillis.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
    }
}
