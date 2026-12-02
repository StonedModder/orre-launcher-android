/*
 * The controls tab's face: the pad's button cluster as a small diagram, then the meanings.
 *
 * Drawn as geometry rather than a picture so it inherits the theme's colours and stays legible at
 * 108 dp tall: shoulders across the top, Start in the middle, the four face buttons in the GameCube
 * diamond (X top, Y left, A right, B bottom) and the C-stick beside them. The list underneath is the
 * same mapping in words, because a glance should not have to decode a diagram to learn that B
 * cancels.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.CompanionKeyCap

/** Draws the controls tab. Static content: no live state is read. */
@Composable
fun CompanionControlsFace(
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    val plan = planCompanionControls()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)
    ) {
        LiveTabHeader(headline = plan.headline, detail = plan.detail, dense = dense)
        CompanionCard(dense = dense) {
            // Shoulders: L, Z and R across the top, the order they sit on the pad.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                plan.shoulders.forEach { shoulder ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompanionKeyCap(shoulder.cap)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = shoulder.meaning,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (dense) 2.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (dense) 10.dp else 16.dp)
            ) {
                // Start, centred on the pad and on the diagram.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CompanionKeyCap(plan.start.cap)
                    Caption(plan.start.meaning)
                }
                // C-stick: a ring, the same shape the player's thumb finds on the right.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CStick(plan.cStick.cap, if (dense) 40.dp else 46.dp)
                    Caption(plan.cStick.meaning)
                }
                Spacer(Modifier.weight(1f))
                FaceCluster(plan.face, dense)
            }
        }
        ControlLegend(plan.legend, dense)
        Text(
            text = plan.footnote,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}

/** The GameCube diamond: X top, Y left, A right, B bottom. */
@Composable
private fun FaceCluster(face: List<CompanionControlLegend>, dense: Boolean) {
    val box = if (dense) 92.dp else 104.dp
    Box(modifier = Modifier.size(box)) {
        face.firstOrNull { it.cap == "X" }?.let {
            CompanionKeyCap(it.cap, Modifier.align(Alignment.TopCenter))
        }
        face.firstOrNull { it.cap == "Y" }?.let {
            CompanionKeyCap(it.cap, Modifier.align(Alignment.CenterStart))
        }
        face.firstOrNull { it.cap == "A" }?.let {
            CompanionKeyCap(it.cap, Modifier.align(Alignment.CenterEnd))
        }
        face.firstOrNull { it.cap == "B" }?.let {
            CompanionKeyCap(it.cap, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** A hollow ring with the stick's own name inside: it is analogue, so it gets a stick's shape. */
@Composable
private fun CStick(cap: String, diameter: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .size(diameter)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
            .border(
                BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = cap,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/** The whole mapping as text, two columns: the diagram is a reminder, this is the reference. */
@Composable
private fun ControlLegend(legend: List<CompanionControlLegend>, dense: Boolean) {
    val half = (legend.size + 1) / 2
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (dense) 10.dp else 14.dp)
    ) {
        listOf(legend.take(half), legend.drop(half)).forEach { column ->
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (dense) 3.dp else 5.dp)
            ) {
                column.forEach { entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.width(if (dense) 64.dp else 74.dp)) {
                            CompanionKeyCap(entry.cap)
                        }
                        Text(
                            text = entry.meaning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.height(28.dp)
    )
}
