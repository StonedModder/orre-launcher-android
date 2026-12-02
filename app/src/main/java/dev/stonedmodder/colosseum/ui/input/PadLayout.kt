package dev.stonedmodder.colosseum.ui.input

import dev.stonedmodder.colosseum.input.PadButton
import dev.stonedmodder.colosseum.input.Stick
import kotlin.math.min

/** The things a finger can land on. [button] is null for the stick, which is analogue. */
enum class PadControl(val button: PadButton?) {
    A(PadButton.A),
    B(PadButton.B),
    X(PadButton.X),
    Y(PadButton.Y),
    L(PadButton.L),
    R(PadButton.R),
    Z(PadButton.Z),
    START(PadButton.START),
    DPAD_UP(PadButton.DPAD_UP),
    DPAD_DOWN(PadButton.DPAD_DOWN),
    DPAD_LEFT(PadButton.DPAD_LEFT),
    DPAD_RIGHT(PadButton.DPAD_RIGHT),
    STICK(null)
}

data class CircleShape(val cx: Float, val cy: Float, val r: Float) {
    fun contains(x: Float, y: Float): Boolean {
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }
}

data class RectShape(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2f
    val cy get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float): Boolean =
        x >= left && x <= right && y >= top && y <= bottom
}

/**
 * Where every control sits, for one window size, in pixels.
 *
 * This is the whole overlay's geometry and it is deliberately not a composable: hit testing and the
 * stick's raw reading are pure functions of a size, so they can be unit-tested at 1920×1080 (or any
 * other geometry) without a device, an emulator or a render pass. The overlay itself only draws and
 * forwards pointers.
 *
 * Coordinates are Android's: +x right, +y **down**. The stick converts to the pad's +y-up
 * convention at the boundary ([stickRaw]) so nothing downstream has to remember which is which.
 *
 * Two anchor sets, because the two orientations put the controls in different places: landscape is
 * the Thor and the target, portrait is kept usable (thumb arcs on the bottom corners) but is not
 * the geometry anything is tuned against.
 */
class PadLayout(val width: Float, val height: Float) {

    val landscape: Boolean = width >= height

    /** Short edge: every radius and stroke is a fraction of this, so the pad scales, not stretches. */
    val unit: Float = min(width, height)

    val stick: CircleShape
    val stickTravel: Float
    val stickKnob: Float

    val A: CircleShape
    val B: CircleShape
    val X: CircleShape
    val Y: CircleShape

    val L: RectShape
    val R: RectShape
    val Z: RectShape
    val START: RectShape

    val dpadUp: RectShape
    val dpadDown: RectShape
    val dpadLeft: RectShape
    val dpadRight: RectShape

    /** The square between the four arms: drawn, but it is not a control. */
    val dpadCentre: RectShape

    init {
        if (landscape) {
            stick = CircleShape(0.16f * width, 0.66f * height, 0.20f * unit)
            stickTravel = 0.115f * unit
            stickKnob = 0.078f * unit

            val ax = 0.865f * width
            val ay = 0.675f * height
            A = CircleShape(ax, ay, 0.075f * unit)
            B = CircleShape(0.775f * width, 0.775f * height, 0.050f * unit)
            X = CircleShape(0.955f * width, 0.775f * height, 0.050f * unit)
            Y = CircleShape(ax, 0.545f * height, 0.050f * unit)

            // Kept clear of the top edge: the status bar sits over the first ~50 px, and a
            // shoulder button half under it is a button the player cannot press.
            L = RectShape(0.090f * width, 0.075f * height, 0.330f * width, 0.180f * height)
            R = RectShape(0.670f * width, 0.075f * height, 0.885f * width, 0.180f * height)
            Z = RectShape(0.905f * width, 0.075f * height, 0.975f * width, 0.180f * height)
            START = RectShape(0.440f * width, 0.070f * height, 0.560f * width, 0.155f * height)
        } else {
            stick = CircleShape(0.25f * width, 0.760f * height, 0.155f * unit)
            stickTravel = 0.090f * unit
            stickKnob = 0.060f * unit

            val ax = 0.750f * width
            val ay = 0.660f * height
            A = CircleShape(ax, ay, 0.070f * unit)
            B = CircleShape(0.655f * width, 0.710f * height, 0.045f * unit)
            X = CircleShape(0.845f * width, 0.710f * height, 0.045f * unit)
            Y = CircleShape(ax, 0.595f * height, 0.045f * unit)

            L = RectShape(0.050f * width, 0.055f * height, 0.300f * width, 0.120f * height)
            R = RectShape(0.700f * width, 0.055f * height, 0.950f * width, 0.120f * height)
            Z = RectShape(0.720f * width, 0.145f * height, 0.950f * width, 0.205f * height)
            START = RectShape(0.420f * width, 0.050f * height, 0.580f * width, 0.115f * height)
        }

        val arm = 0.055f * unit
        val dpadX = if (landscape) 0.375f * width else 0.750f * width
        val dpadY = if (landscape) 0.715f * height else 0.860f * height
        // A plus of three arms per side: the centre square, then one arm out in each direction.
        dpadCentre = RectShape(dpadX - arm, dpadY - arm, dpadX + arm, dpadY + arm)
        dpadUp = RectShape(dpadX - arm, dpadY - arm * 3, dpadX + arm, dpadY - arm)
        dpadDown = RectShape(dpadX - arm, dpadY + arm, dpadX + arm, dpadY + arm * 3)
        dpadLeft = RectShape(dpadX - arm * 3, dpadY - arm, dpadX - arm, dpadY + arm)
        dpadRight = RectShape(dpadX + arm, dpadY - arm, dpadX + arm * 3, dpadY + arm)
    }

    /**
     * The control under a point, or null when the finger landed on nothing.
     *
     * Buttons win over the stick: the stick's circle is large, and a thumb reaching for a D-pad arm
     * must not be swallowed by it. Order is fixed rather than derived from draw order, so the
     * answer cannot change because someone reordered a draw call.
     */
    fun hitTest(x: Float, y: Float): PadControl? = when {
        A.contains(x, y) -> PadControl.A
        B.contains(x, y) -> PadControl.B
        X.contains(x, y) -> PadControl.X
        Y.contains(x, y) -> PadControl.Y
        dpadUp.contains(x, y) -> PadControl.DPAD_UP
        dpadDown.contains(x, y) -> PadControl.DPAD_DOWN
        dpadLeft.contains(x, y) -> PadControl.DPAD_LEFT
        dpadRight.contains(x, y) -> PadControl.DPAD_RIGHT
        L.contains(x, y) -> PadControl.L
        R.contains(x, y) -> PadControl.R
        Z.contains(x, y) -> PadControl.Z
        START.contains(x, y) -> PadControl.START
        stick.contains(x, y) -> PadControl.STICK
        else -> null
    }

    /**
     * A pointer position as a stick reading: +1 is fully right / fully up, and the magnitude is
     * capped at 1 so dragging past the rim saturates instead of shearing the direction.
     *
     * The deadzone is *not* applied here — that belongs to [dev.stonedmodder.colosseum.input.PadMapping],
     * which is where it is tested, and keeping one owner stops the two from disagreeing.
     */
    fun stickRaw(x: Float, y: Float): Stick {
        var dx = (x - stick.cx) / stickTravel
        var dy = (stick.cy - y) / stickTravel
        val magnitude = kotlin.math.hypot(dx, dy)
        if (magnitude > 1f) {
            dx /= magnitude
            dy /= magnitude
        }
        return Stick(dx, dy)
    }

    /** Where the knob is drawn for a pad reading, in pixels. */
    fun knobCentre(stickX: Float, stickY: Float): Pair<Float, Float> =
        (stick.cx + stickX.coerceIn(-1f, 1f) * stickTravel) to
            (stick.cy - stickY.coerceIn(-1f, 1f) * stickTravel)

    /** Every control with its shape, for drawing. One entry per drawn thing. */
    fun shapes(): List<Pair<PadControl, Any>> = listOf(
        PadControl.L to L,
        PadControl.R to R,
        PadControl.Z to Z,
        PadControl.START to START,
        PadControl.DPAD_UP to dpadUp,
        PadControl.DPAD_DOWN to dpadDown,
        PadControl.DPAD_LEFT to dpadLeft,
        PadControl.DPAD_RIGHT to dpadRight,
        PadControl.A to A,
        PadControl.B to B,
        PadControl.X to X,
        PadControl.Y to Y
    )
}
