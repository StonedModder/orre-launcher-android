/*
 * The in-game face: the live party, drawn while the game runs.
 *
 * This is the one face that exists only during play. It is deliberately sparser than the rest of the
 * panel — six rows, one bar each, one chip when something is wrong — because it is read in glances
 * from the game's other screen. The drawing is driven entirely by [CompanionLivePlan]; this file
 * only paints it, so every decision that could be wrong is tested on the JVM.
 */

package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.ui.companion.live.anim.AnimatedPartyList
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.core.CompanionCommand
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.ui.companion.components.CompanionCard
import dev.stonedmodder.colosseum.ui.companion.components.CompanionChip
import dev.stonedmodder.colosseum.ui.companion.components.CompanionSprite
import dev.stonedmodder.colosseum.ui.companion.components.CompanionTone

/**
 * Draws the live party.
 *
 * @param running whether the launcher still believes the game is running; the "finished" action is
 *   only offered while that is true, because the panel must not invite the player to end a game it
 *   already thinks is over.
 */
@Composable
fun CompanionLiveFace(
    live: CompanionLive,
    art: GameArt?,
    onCommand: (CompanionCommand) -> Unit,
    running: Boolean,
    modifier: Modifier = Modifier,
    dense: Boolean = false
) {
    // There is a frame between "the launcher marked the game running" and "the first poll landed".
    // It must not say "not in a game" while the game is running, so the two states collapse to
    // "waiting" for that instant.
    val shown = if (running && live is CompanionLive.Idle) CompanionLive.Absent else live
    val plan = remember(shown, art, dense) {
        planCompanionLive(shown, art?.sprites.orEmpty(), PARTY_CAPACITY)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 9.dp)
    ) {
        Text(
            text = plan.headline,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = plan.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (plan.hasRows) {
            // The rows share whatever height is left instead of being fixed: a 468 dp panel fits
            // six rows, and a 480 dp landscape one fits six shorter ones without a scroll.
            // The animated list: the same rows, but the sprite breathes, the HP bar slides to its
            // new value and a status chip pulses. Static rows were the lane's starting point and
            // looked like a debug table next to the game.
            AnimatedPartyList(
                rows = plan.rows,
                dense = dense,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CompanionCard(dense = dense) {
                    Text(
                        text = "Nothing to show",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "This panel does not keep the last party. It draws only what the " +
                            "game writes while it runs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (running) {
            TextButton(
                onClick = { onCommand(CompanionCommand.GAME_STOPPED) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Game finished", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** One slot: sprite, name, level, HP bar and status. An empty slot says it is empty. */
@Composable
private fun PartyRow(
    row: CompanionPartyRow,
    dense: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (dense) 10.dp else 12.dp)
    val spriteSize = if (dense) 38.dp else 44.dp
    if (row.empty) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.35f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
                .padding(horizontal = if (dense) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(spriteSize),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${row.slot}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            Spacer(Modifier.width(if (dense) 8.dp else 10.dp))
            Text(
                text = "Empty",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Row(
        modifier = modifier.fillMaxWidth().fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompanionSprite(
            path = row.spritePath,
            contentDescription = row.contentDescription,
            modifier = Modifier.size(spriteSize),
            dense = dense
        )
        Spacer(Modifier.width(if (dense) 8.dp else 10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.name.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                row.level?.let { level ->
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = level,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val fraction = row.hpFraction
                if (fraction != null) {
                    HpBar(
                        fraction = fraction,
                        fainted = row.fainted,
                        dense = dense,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        text = "HP not reported",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
                row.hp?.let { hp ->
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = hp,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (row.fainted) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                }
            }
        }
        row.status?.let { status ->
            Spacer(Modifier.width(6.dp))
            CompanionChip(
                text = status,
                tone = if (row.fainted) CompanionTone.PROBLEM else CompanionTone.WORKING
            )
        }
    }
}

/**
 * A real ratio, not a decorative stripe: the fill is `hp / maxHp` and the colour follows the usual
 * green/amber/red read. The animation is short because the value changes at most once a second and
 * a bar that jumps is harder to read at a glance than one that slides.
 */
@Composable
private fun HpBar(
    fraction: Float,
    fainted: Boolean,
    dense: Boolean,
    modifier: Modifier = Modifier
) {
    val animated by animateFloatAsState(targetValue = fraction.coerceIn(0f, 1f), label = "hp")
    val scheme = MaterialTheme.colorScheme
    val colour = when {
        fainted || fraction <= 0.2f -> scheme.error
        fraction <= 0.5f -> scheme.tertiary
        else -> scheme.secondary
    }
    Box(
        modifier = modifier
            .height(if (dense) 6.dp else 8.dp)
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerHighest)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(animated)
                .clip(RoundedCornerShape(50))
                .background(colour)
        )
    }
}
