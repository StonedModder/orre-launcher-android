/*
 * The map tab, decided without Android.
 *
 * The port names the area and the floor/room it is on, and — once it starts reporting them — the
 * player's world coordinates and facing. That is not enough to draw a floor plan: a plan needs the
 * area's bounds, its walls and where the rooms sit, and the port publishes none of those. So the
 * schematic is a compass and a position readout, and it says so. When the coordinates are missing
 * the tab says "location not reported yet" rather than centring a dot and implying the player is
 * in the middle of somewhere.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.core.companion.CompanionPosition
import java.util.Locale
import kotlin.math.floor
import kotlin.math.round

/** The sentence the map tab uses whenever the port has not sent both coordinates. */
const val MAP_NO_POSITION: String = "Location not reported yet"

/**
 * The map tab, ready to paint.
 *
 * @property heading the area name, or the reason there is none. Always present.
 * @property subhead "Floor 12" when the port reported a floor, else null.
 * @property detail one sentence about where the place came from.
 * @property note one sentence about what the schematic is (or why there is not one), or null when
 *   there is no schematic area to explain.
 * @property position the player's place, or null when the port did not send both coordinates.
 * @property coordinates "x 120 · z -48", or null without a position.
 * @property facing "Facing 90°", or "Facing not reported" when a position came without an angle;
 *   null when there is no position at all.
 * @property schematicTitle the headline for the empty schematic card: [MAP_NO_POSITION] for a live
 *   update without coordinates, null when there is a compass to draw or when the header already
 *   explains the silence.
 */
data class CompanionMapPlan(
    val heading: String,
    val subhead: String? = null,
    val detail: String,
    val note: String? = null,
    val position: CompanionPosition? = null,
    val coordinates: String? = null,
    val facing: String? = null,
    val schematicTitle: String? = null
) {
    /** True when there is a real position to draw a dot and a needle for. */
    val hasPosition: Boolean get() = position != null

    /** The compass needle in degrees clockwise from north, or null when there is no facing. */
    val needleDegrees: Float? get() = position?.angle?.let(::normaliseDegrees)
}

/**
 * Builds the map tab for [live].
 *
 * Every branch that lacks data names the missing thing; no branch supplies a coordinate, a place
 * name or a floor number of its own.
 */
fun planCompanionMap(live: CompanionLive): CompanionMapPlan {
    val state = (live as? CompanionLive.Live)?.state
    if (state == null) {
        val notice = companionLiveNotice(live)
        return CompanionMapPlan(
            heading = notice?.headline ?: "Map",
            detail = notice?.detail ?: "The port has not reported a place."
        )
    }

    val position = state.position
    return CompanionMapPlan(
        heading = state.map ?: "Area not reported",
        subhead = state.floor?.let { "Floor $it" },
        detail = "Live from the running game; the place is read from the port's state file.",
        note = if (position == null) {
            "$MAP_NO_POSITION — the port is not sending x and z, so no dot is drawn. The area " +
                "name is everything it has reported."
        } else {
            "Compass only: the port reports coordinates but not the area's bounds, so this is " +
                "facing and position, not a floor plan."
        },
        position = position,
        coordinates = position?.let { "x ${formatCoordinate(it.x)} · z ${formatCoordinate(it.z)}" },
        facing = position?.let { p ->
            p.angle?.let { "Facing ${formatAngle(it)}" } ?: "Facing not reported"
        },
        schematicTitle = if (position == null) MAP_NO_POSITION else null
    )
}

/**
 * A coordinate as the port sent it: no unit, because the port has not named one.
 *
 * Whole numbers read without a decimal tail; anything else is rounded to a tenth, which is far
 * finer than a dot on a 108 dp compass can show.
 */
fun formatCoordinate(value: Float): String {
    if (!value.isFinite()) return "—"
    val rounded = round(value * 10f) / 10f
    if (rounded == 0f) return "0"
    return if (rounded == floor(rounded)) {
        String.format(Locale.ROOT, "%.0f", rounded)
    } else {
        String.format(Locale.ROOT, "%.1f", rounded)
    }
}

/**
 * Degrees clockwise from north, wrapped into 0..359.
 *
 * The convention is the one documented on `CompanionState.angle`: 0 is north, 90 is east. A port
 * that sent radians would be wrong on screen, which is why the convention is written down on both
 * sides of the file rather than inferred from the number's size.
 */
fun normaliseDegrees(degrees: Float): Float {
    if (!degrees.isFinite()) return 0f
    val wrapped = ((degrees % 360f) + 360f) % 360f
    return wrapped
}

/** "90°", or "0°" for a value that is exactly north. */
fun formatAngle(degrees: Float): String = "${round(normaliseDegrees(degrees)).toInt()}°"
