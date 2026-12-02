package dev.stonedmodder.colosseum.input

import kotlin.math.abs
import kotlin.math.hypot

/**
 * One GameCube button, and the bit it owns in [PadState.buttons].
 *
 * The order is the wire order documented in `docs/TOUCH-PAD.md`; the native side reads the same
 * numbers, so these values are a contract, not an implementation detail. They are written out
 * explicitly rather than derived from `ordinal`, because an enum reorder must not silently remap a
 * button on the wire.
 */
enum class PadButton(val bit: Int) {
    A(0x0001),
    B(0x0002),
    X(0x0004),
    Y(0x0008),
    L(0x0010),
    R(0x0020),
    Z(0x0040),
    START(0x0080),
    DPAD_UP(0x0100),
    DPAD_DOWN(0x0200),
    DPAD_LEFT(0x0400),
    DPAD_RIGHT(0x0800);

    companion object {
        /** Every pressable button, in bit order. */
        val ALL: List<PadButton> = values().toList()
    }
}

/**
 * The whole pad, as the launcher sees it: one analogue stick and a button bitmask.
 *
 * Axes are -1..1 with +x right and **+y up** (the same convention as the console's stick, not
 * Android's screen coordinates), so a negative `stickY` is down. Values are produced only by
 * [PadMapping.stick], which owns the deadzone and the clamp; this type just carries them.
 */
data class PadState(
    val stickX: Float = 0f,
    val stickY: Float = 0f,
    val buttons: Int = 0
) {
    /** True when nothing is held and the stick is centred. */
    val isNeutral: Boolean
        get() = stickX == 0f && stickY == 0f && buttons == 0

    fun isDown(button: PadButton): Boolean = buttons and button.bit != 0

    /** Same state with [button] held or released. */
    fun with(button: PadButton, pressed: Boolean): PadState = copy(
        buttons = if (pressed) buttons or button.bit else buttons and button.bit.inv()
    )

    companion object {
        /** Nothing held, stick centred. What a released pad must always return to. */
        val Empty = PadState()
    }
}

/** A stick reading after the deadzone and the clamp, in -1..1 on both axes. */
data class Stick(val x: Float, val y: Float) {
    val magnitude: Float get() = hypot(x, y)

    companion object {
        val Centred = Stick(0f, 0f)
    }
}

/**
 * Raw pointer position → stick value.
 *
 * Three things happen here, in this order, and the order matters:
 *
 * 1. **Clamp** each axis to -1..1. A finger can be dragged past the rim of the on-screen stick;
 *    the value must saturate, not run away.
 * 2. **Deadzone** on the *magnitude*, not per axis. Per-axis deadzones turn a diagonal nudge into
 *    an axis-locked push, which is the classic "the stick snaps to the cardinal directions" bug.
 *    Inside the deadzone the result is exactly `0f`, so a released stick is `(0, 0)` and compares
 *    equal to [PadState.Empty].
 * 3. **Re-scale** what is left back up to the full -1..1 range, so leaving the deadzone is
 *    continuous instead of a jump to 0.18.
 *
 * Because the direction is taken as a unit vector and only then scaled, a full diagonal push gives
 * magnitude 1.0 (0.707 on each axis) rather than 1.414: a corner is not "twice as far" as an edge.
 */
object PadMapping {

    /**
     * Radius, as a fraction of full deflection, that counts as centred. 0.18 leaves the stick
     * usable with a thumb resting on the glass, which is what the Thor's screen invites.
     */
    const val DEFAULT_DEADZONE = 0.18f

    fun stick(rawX: Float, rawY: Float, deadzone: Float = DEFAULT_DEADZONE): Stick {
        val dz = deadzone.coerceIn(0f, 0.95f)
        // A driver that reports a NaN or an infinity must not poison the pad: treat it as centred.
        if (!rawX.isFinite() || !rawY.isFinite()) return Stick.Centred
        val x = rawX.coerceIn(-1f, 1f)
        val y = rawY.coerceIn(-1f, 1f)
        val magnitude = hypot(x, y)
        if (magnitude <= dz || magnitude == 0f) return Stick.Centred

        val scaled = ((magnitude - dz) / (1f - dz)).coerceAtMost(1f)
        val ux = x / magnitude
        val uy = y / magnitude
        return Stick(
            x = (ux * scaled).coerceIn(-1f, 1f),
            y = (uy * scaled).coerceIn(-1f, 1f)
        )
    }

    /**
     * Builds a whole state from a raw stick reading and the set of held buttons — the one call the
     * overlay makes per pointer event.
     */
    fun resolve(
        rawX: Float,
        rawY: Float,
        held: Set<PadButton>,
        deadzone: Float = DEFAULT_DEADZONE
    ): PadState {
        val stick = stick(rawX, rawY, deadzone)
        var bits = 0
        held.forEach { bits = bits or it.bit }
        return PadState(stickX = stick.x, stickY = stick.y, buttons = bits)
    }
}

/** True when [value] is a finite, in-range analogue reading. Used by the wire format's guard. */
internal fun safeAxis(value: Float): Float = if (value.isNaN() || value.isInfinite()) 0f else value.coerceIn(-1f, 1f)

/** Rounds to the wire's three decimal places without tripping over `-0.000`. */
internal fun wireAxis(value: Float): String {
    val v = safeAxis(value)
    val rounded = kotlin.math.round(v * 1000f) / 1000f
    val text = String.format(java.util.Locale.ROOT, "%.3f", rounded)
    return if (text == "-0.000" || abs(rounded) < 0.0005f) "0.000" else text
}
