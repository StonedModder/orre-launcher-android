package dev.stonedmodder.colosseum.ui.input

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import dev.stonedmodder.colosseum.input.PadMapping
import dev.stonedmodder.colosseum.input.PadState
import dev.stonedmodder.colosseum.input.TouchPadBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/**
 * An on-screen GameCube pad over the game surface: left analogue stick, A/B/X/Y, L/R, Z, Start and a
 * D-pad.
 *
 * The overlay owns no game state. It tracks pointers, turns them into a [PadState] and hands that
 * to [bridge] (plus [onState] for callers that want it in-process). The geometry lives in
 * [PadLayout] and the stick maths in [PadMapping]; both are pure and unit-tested, so this file is
 * only drawing and pointer bookkeeping.
 *
 * Multi-touch is the point of the exercise: every pointer down is claimed by the control it landed
 * on and keeps it until it lifts, so a thumb on the stick and a thumb on A work at the same time,
 * in any order, and a finger sliding between buttons never "steals" the other one. A pointer that
 * lands on empty space is not claimed — but it is also not passed through, because a game surface
 * that receives a stray tap *and* a pad press is worse than one that receives neither.
 */
@Composable
fun TouchPadOverlay(
    modifier: Modifier = Modifier,
    bridge: TouchPadBridge? = null,
    onState: (PadState) -> Unit = {}
) {
    val padState = remember { mutableStateOf(PadState.Empty) }
    val tracker = remember { PadTracker() }
    val latestOnState = rememberUpdatedState(onState)
    val latestBridge = rememberUpdatedState(bridge)
    // Conflated: a fast drag produces many states per frame, and only the newest one matters to a
    // reader that polls the file. A queue would make the native side replay stale positions.
    val outbox = remember { Channel<PadState>(Channel.CONFLATED) }

    LaunchedEffect(Unit) {
        for (state in outbox) {
            latestOnState.value(state)
            val sink = latestBridge.value
            if (sink != null) withContext(Dispatchers.IO) { runCatching { sink.push(state) } }
        }
    }

    // Leaving the surface must not leave a button held down in the file the native side reads.
    DisposableEffect(Unit) {
        onDispose {
            tracker.clear()
            val sink = latestBridge.value
            if (!padState.value.isNeutral && sink != null) runCatching { sink.push(PadState.Empty) }
        }
    }

    val colors = PadColors.from(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)

    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val layout = PadLayout(size.width.toFloat(), size.height.toFloat())
                        tracker.track(layout, event.changes)
                        val next = tracker.resolve(layout)
                        if (next != padState.value) {
                            padState.value = next
                            outbox.trySend(next)
                        }
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawPad(PadLayout(size.width, size.height), padState.value, colors)
        }
    }
}

/** Pointer ownership: which finger is on what, for as long as it is down. */
private class PadTracker {
    private val owners = LinkedHashMap<PointerId, PadControl>()
    private val points = HashMap<PointerId, Offset>()

    /**
     * Applies one pointer event. A pointer is claimed on the frame it first goes down and released
     * only when it lifts, so sliding off a button does not release it (a real pad does not either)
     * and a second finger arriving does not disturb the first.
     */
    fun track(layout: PadLayout, changes: List<PointerInputChange>) {
        changes.forEach { change ->
            if (change.pressed) {
                if (owners[change.id] == null) {
                    layout.hitTest(change.position.x, change.position.y)?.let { control ->
                        owners[change.id] = control
                        points[change.id] = change.position
                    }
                }
                if (owners.containsKey(change.id)) {
                    points[change.id] = change.position
                    // A claimed touch is ours: the surface below must not also see it.
                    change.consume()
                }
            } else {
                points.remove(change.id)
                if (owners.remove(change.id) != null) change.consume()
            }
        }
    }

    /** The current state: every held control's bit, plus the stick if a finger is on it. */
    fun resolve(layout: PadLayout): PadState {
        var buttons = 0
        var x = 0f
        var y = 0f
        owners.forEach { (id, control) ->
            val button = control.button
            if (button != null) {
                buttons = buttons or button.bit
            } else {
                val point = points[id] ?: return@forEach
                val raw = layout.stickRaw(point.x, point.y)
                val stick = PadMapping.stick(raw.x, raw.y)
                x = stick.x
                y = stick.y
            }
        }
        return PadState(stickX = x, stickY = y, buttons = buttons)
    }

    fun clear() {
        owners.clear()
        points.clear()
    }
}

private data class PadColors(
    val scrim: Color,
    val rim: Color,
    val label: Color,
    val activeFill: Color,
    val activeLabel: Color
) {
    companion object {
        fun from(primary: Color, onPrimary: Color) = PadColors(
            scrim = Color.Black.copy(alpha = 0.28f),
            rim = Color.White.copy(alpha = 0.55f),
            label = Color.White.copy(alpha = 0.92f),
            activeFill = primary.copy(alpha = 0.92f),
            activeLabel = onPrimary
        )
    }
}

/**
 * Draws the pad. Pressed controls use the theme accent, so a screenshot says which finger went
 * where without anyone having to trust a log.
 */
private fun DrawScope.drawPad(layout: PadLayout, pad: PadState, colors: PadColors) {
    val stroke = (layout.unit * 0.004f).coerceAtLeast(1f)
    val paint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    // Stick: well, rim, the travel ring, then the knob at its deflected position.
    val stickCentre = Offset(layout.stick.cx, layout.stick.cy)
    drawCircle(colors.scrim, radius = layout.stick.r, center = stickCentre)
    drawCircle(colors.rim, radius = layout.stick.r, center = stickCentre, style = Stroke(stroke))
    drawCircle(
        Color.White.copy(alpha = 0.22f),
        radius = layout.stickTravel,
        center = stickCentre,
        style = Stroke(stroke * 0.6f)
    )
    val (kx, ky) = layout.knobCentre(pad.stickX, pad.stickY)
    val knobHeld = pad.stickX != 0f || pad.stickY != 0f
    drawCircle(
        if (knobHeld) colors.activeFill else Color.White.copy(alpha = 0.30f),
        radius = layout.stickKnob,
        center = Offset(kx, ky)
    )
    drawCircle(colors.rim, radius = layout.stickKnob, center = Offset(kx, ky), style = Stroke(stroke))

    // Face buttons.
    listOf(
        PadControl.A to layout.A,
        PadControl.B to layout.B,
        PadControl.X to layout.X,
        PadControl.Y to layout.Y
    ).forEach { (control, shape) ->
        val held = control.button?.let { pad.isDown(it) } == true
        val centre = Offset(shape.cx, shape.cy)
        drawCircle(if (held) colors.activeFill else colors.scrim, radius = shape.r, center = centre)
        drawCircle(colors.rim, radius = shape.r, center = centre, style = Stroke(stroke))
        label(paint, control.name, shape.cx, shape.cy, shape.r * 0.95f, if (held) colors.activeLabel else colors.label)
    }

    // D-pad: one plus, four hit rectangles, plus the dead centre between them.
    val centreRect = layout.dpadCentre
    drawRoundRect(
        colors.scrim,
        topLeft = Offset(centreRect.left, centreRect.top),
        size = Size(centreRect.width, centreRect.height),
        cornerRadius = CornerRadius(stroke * 2f)
    )
    drawRoundRect(
        colors.rim,
        topLeft = Offset(centreRect.left, centreRect.top),
        size = Size(centreRect.width, centreRect.height),
        cornerRadius = CornerRadius(stroke * 2f),
        style = Stroke(stroke)
    )
    listOf(
        PadControl.DPAD_UP to layout.dpadUp,
        PadControl.DPAD_DOWN to layout.dpadDown,
        PadControl.DPAD_LEFT to layout.dpadLeft,
        PadControl.DPAD_RIGHT to layout.dpadRight
    ).forEach { (control, rect) ->
        val held = control.button?.let { pad.isDown(it) } == true
        drawRoundRect(
            if (held) colors.activeFill else colors.scrim,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height),
            cornerRadius = CornerRadius(stroke * 2f)
        )
        drawRoundRect(
            colors.rim,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height),
            cornerRadius = CornerRadius(stroke * 2f),
            style = Stroke(stroke)
        )
    }

    // Shoulders, Z and Start.
    listOf(
        PadControl.L to layout.L,
        PadControl.R to layout.R,
        PadControl.Z to layout.Z,
        PadControl.START to layout.START
    ).forEach { (control, rect) ->
        val held = control.button?.let { pad.isDown(it) } == true
        val radius = CornerRadius(rect.height * 0.30f)
        drawRoundRect(
            if (held) colors.activeFill else colors.scrim,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height),
            cornerRadius = radius
        )
        drawRoundRect(
            colors.rim,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height),
            cornerRadius = radius,
            style = Stroke(stroke)
        )
        label(
            paint,
            control.name,
            rect.cx,
            rect.cy,
            rect.height * 0.42f,
            if (held) colors.activeLabel else colors.label
        )
    }
}

/**
 * Centred text through the platform canvas: the overlay's labels are six Latin characters at most,
 * and drawing them through a [Paint] keeps the text stack out of a draw pass that runs on every
 * pointer move.
 */
private fun DrawScope.label(paint: Paint, text: String, cx: Float, cy: Float, sizePx: Float, color: Color) {
    paint.textSize = sizePx
    paint.color = color.toArgb()
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawText(text, cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
    }
}
