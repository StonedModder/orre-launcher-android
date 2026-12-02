/*
 * The map tab's face: the area name, the floor, and a compass that is only drawn when there is a
 * real position and facing to draw it from.
 *
 * The compass is the honest schematic. A floor plan would need the area's geometry, which the port
 * does not publish; a dot on a blank square would imply a position on a map nobody has. What is
 * drawn is a ring, four cardinals, a needle rotated by the port's own facing and a centre marker
 * for the player, with the raw coordinates printed beside it so the number is never hidden.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.CompanionSectionLabel

/** Draws the map tab. */
@Composable
fun CompanionMapFace(
    live: CompanionLive,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val plan = planCompanionMap(live)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)
    ) {
        LiveTabHeader(
            headline = plan.heading,
            detail = plan.detail,
            chip = plan.subhead,
            dense = dense
        )
        when {
            plan.hasPosition -> PositionSchematic(plan, dense)
            plan.schematicTitle != null -> CompanionCard(dense = dense) {
                Text(
                    text = plan.schematicTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = plan.note.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> Unit
        }
    }
}

/** The compass plus the numbers it is drawn from. */
@Composable
private fun PositionSchematic(plan: CompanionMapPlan, dense: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (dense) 12.dp else 18.dp)
    ) {
        Compass(needleDegrees = plan.needleDegrees, dense = dense)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (dense) 4.dp else 6.dp)
        ) {
            CompanionSectionLabel("Position")
            Text(
                text = plan.coordinates.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            plan.facing?.let { facing ->
                Text(
                    text = facing,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            plan.note?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3
                )
            }
        }
    }
}

/**
 * A ring with four cardinals, a needle for the facing and a dot for the player.
 *
 * `rotate` turns clockwise, which is the same direction as the `angle` contract (degrees clockwise
 * from north), so the needle needs no sign flip. With no angle the needle is drawn in the outline
 * colour pointing north and the text beside it already says the facing was not reported.
 */
@Composable
private fun Compass(needleDegrees: Float?, dense: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val diameter = if (dense) 104.dp else 128.dp
    val needleColour = if (needleDegrees == null) scheme.outline else scheme.primary
    Box(modifier = Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f - 1.dp.toPx()
            drawCircle(
                color = scheme.outlineVariant,
                radius = radius,
                style = Stroke(width = 2.dp.toPx())
            )
            // Four ticks at the cardinals, so the ring has a "up" even before a needle exists.
            listOf(0f, 90f, 180f, 270f).forEach { degrees ->
                rotate(degrees) {
                    drawLine(
                        color = scheme.outline,
                        start = Offset(center.x, 3.dp.toPx()),
                        end = Offset(center.x, 11.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }
            // A slim triangle rather than a full arrow: the point is the facing, and a wide needle
            // covers the centre dot that marks the player.
            rotate(needleDegrees ?: 0f) {
                val needle = Path().apply {
                    moveTo(center.x, center.y - radius * 0.72f)
                    lineTo(center.x - radius * 0.12f, center.y - radius * 0.08f)
                    lineTo(center.x + radius * 0.12f, center.y - radius * 0.08f)
                    close()
                }
                drawPath(needle, color = needleColour)
            }
            drawCircle(
                color = scheme.primary,
                radius = 4.dp.toPx(),
                center = center
            )
        }
        Cardinal("N", Modifier.align(Alignment.TopCenter).padding(top = 2.dp), scheme.onSurfaceVariant)
        Cardinal("S", Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), scheme.onSurfaceVariant)
        Cardinal("E", Modifier.align(Alignment.CenterEnd).padding(end = 2.dp), scheme.onSurfaceVariant)
        Cardinal("W", Modifier.align(Alignment.CenterStart).padding(start = 2.dp), scheme.onSurfaceVariant)
    }
}

@Composable
private fun Cardinal(text: String, modifier: Modifier, colour: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
            .padding(horizontal = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = colour,
        textAlign = TextAlign.Center
    )
}
