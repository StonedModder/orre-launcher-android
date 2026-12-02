/*
 * The animated party row: breathing sprites, sliding HP, pulsing status, level-up flash.
 *
 * Every number this file draws comes from a plan object in `art.anim`, and everything that could be
 * wrong — a threshold, a duration, a phase, a status mapping — is asserted on the JVM there. What is
 * left here is the thin part: read the clock, sample the plan, hand the result to a draw modifier.
 *
 * Reads happen inside `graphicsLayer` and `drawBehind` lambdas rather than in composition. That
 * keeps a 60 Hz animation from recomposing six rows sixty times a second: only the draw phase
 * re-runs, and the text, layout and semantics of the row are built once per poll.
 */

package dev.stonedmodder.colosseum.ui.companion.live.anim

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.art.anim.HpBarPlan
import dev.stonedmodder.colosseum.art.anim.HpChange
import dev.stonedmodder.colosseum.art.anim.HpTone
import dev.stonedmodder.colosseum.art.anim.LevelChange
import dev.stonedmodder.colosseum.art.anim.LevelChangeKind
import dev.stonedmodder.colosseum.art.anim.LevelChangePlan
import dev.stonedmodder.colosseum.art.anim.MemberSnapshot
import dev.stonedmodder.colosseum.art.anim.MotionPolicy
import dev.stonedmodder.colosseum.art.anim.SpriteIdlePlan
import dev.stonedmodder.colosseum.art.anim.SpriteIdleSpec
import dev.stonedmodder.colosseum.art.anim.StatusChip
import dev.stonedmodder.colosseum.art.anim.StatusChipPlan
import dev.stonedmodder.colosseum.art.anim.StatusTone
import dev.stonedmodder.colosseum.art.anim.easeOutCubic
import dev.stonedmodder.colosseum.art.anim.lerp
import dev.stonedmodder.colosseum.ui.companion.CompanionPartyRow
import dev.stonedmodder.colosseum.ui.companion.components.CompanionChip
import dev.stonedmodder.colosseum.ui.companion.components.CompanionSprite
import dev.stonedmodder.colosseum.ui.companion.components.CompanionTone
import kotlinx.coroutines.launch

/**
 * One party slot, animated.
 *
 * Drop-in for the static `PartyRow`: same row data, same layout, same height contract, so the face
 * can swap one call for the other. [motionScale] is the system animator scale; at 0 every component
 * renders its settled frame.
 */
@Composable
fun AnimatedPartyRow(
    row: CompanionPartyRow,
    dense: Boolean,
    modifier: Modifier = Modifier,
    motionScale: Float = rememberAnimatorScale()
) {
    if (row.empty) {
        EmptyPartyRow(row = row, dense = dense, modifier = modifier)
        return
    }

    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (dense) 10.dp else 12.dp)
    val spriteSize = if (dense) 38.dp else 44.dp
    val member = row.member

    val level = member?.level ?: 0
    val maxHp = member?.maxHp ?: 0
    val snapshot = remember(row.slot) { mutableStateOf<MemberSnapshot?>(null) }
    val highlight = remember(row.slot) { Animatable(1f) }
    var change by remember(row.slot) {
        mutableStateOf(LevelChange(LevelChangeKind.NONE, null, MemberSnapshot()))
    }

    // The one-shot is keyed on the two fields it watches, so it plays exactly once per change and
    // never on the first poll for a row (there is nothing to compare against then).
    LaunchedEffect(level, maxHp, motionScale) {
        val current = MemberSnapshot(level = level, maxHp = maxHp)
        val previous = snapshot.value
        snapshot.value = current
        val found = LevelChangePlan.between(previous, current)
        if (!found.active || MotionPolicy.snap(motionScale)) return@LaunchedEffect

        change = found
        highlight.snapTo(0f)
        highlight.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = MotionPolicy.durationMillis(
                    LevelChangePlan.DURATION_MILLIS,
                    motionScale
                ),
                easing = LinearEasing
            )
        )
        change = LevelChange(LevelChangeKind.NONE, current, current)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .graphicsLayer {
                val scale = LevelChangePlan.highlightScale(highlight.value)
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val alpha = LevelChangePlan.highlightAlpha(highlight.value)
                if (alpha > 0f) {
                    drawRoundRect(
                        color = scheme.primary.copy(alpha = alpha),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedPartySprite(
                path = row.spritePath,
                contentDescription = row.contentDescription,
                slot = row.slot,
                dense = dense,
                motionScale = motionScale,
                modifier = Modifier.size(spriteSize)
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
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    change.label?.let { label ->
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                alpha = LevelChangePlan.highlightAlpha(highlight.value)
                            }
                        )
                    }
                    row.level?.let { levelText ->
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = levelText,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fraction = row.hpFraction
                    if (fraction != null) {
                        AnimatedHpBar(
                            fraction = fraction,
                            fainted = row.fainted,
                            dense = dense,
                            motionScale = motionScale,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Text(
                            text = "HP not reported",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    row.hp?.let { hp ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = hp,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (row.fainted) scheme.error else scheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            rawStatusChip(row)?.let { chip ->
                Spacer(Modifier.width(6.dp))
                PulsingStatusChip(
                    chip = chip,
                    fainted = row.fainted,
                    motionScale = motionScale
                )
            }
        }
    }
}

/** The chip for a row, from the port's status id; null when healthy or unknown-but-zero. */
private fun rawStatusChip(row: CompanionPartyRow): StatusChip? =
    StatusChipPlan.forStatus(row.member?.status ?: 0)

/**
 * The whole party, animated, sharing the face's remaining height the same way the static face does.
 *
 * This exists so the face can swap its row loop for one call. It is deliberately the only layout
 * decision in the file: rows are equal shares of whatever the caller leaves, exactly as before.
 */
@Composable
fun AnimatedPartyList(
    rows: List<CompanionPartyRow>,
    dense: Boolean,
    modifier: Modifier = Modifier,
    motionScale: Float = rememberAnimatorScale()
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (dense) 4.dp else 6.dp)
    ) {
        rows.forEach { row ->
            AnimatedPartyRow(
                row = row,
                dense = dense,
                motionScale = motionScale,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** An empty slot: static, because there is nothing alive in it to breathe. */
@Composable
private fun EmptyPartyRow(
    row: CompanionPartyRow,
    dense: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (dense) 10.dp else 12.dp)
    val spriteSize = if (dense) 38.dp else 44.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.35f))
            .padding(horizontal = if (dense) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(spriteSize), contentAlignment = Alignment.Center) {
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
}

/**
 * A disc sprite that breathes.
 *
 * The phase is sampled from absolute time plus the slot's offset, so six rows are never in
 * lockstep and a dropped frame cannot make one row drift ahead of another. With animations off the
 * sprite is drawn at phase 0 — the resting frame — and no transition is created at all.
 */
@Composable
fun AnimatedPartySprite(
    path: String?,
    contentDescription: String?,
    slot: Int,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
    motionScale: Float = rememberAnimatorScale(),
    spec: SpriteIdleSpec = SpriteIdlePlan.DEFAULT
) {
    val enabled = MotionPolicy.enabled(motionScale)
    val phaseState: androidx.compose.runtime.State<Float>? = if (enabled) {
        val transition = rememberInfiniteTransition(label = "party-idle-$slot")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = MotionPolicy.durationMillis(spec.periodMillis, motionScale),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "idle-phase-$slot"
        )
    } else {
        null
    }
    val slotPhase = SpriteIdlePlan.phaseForSlot(slot, spec)

    Box(
        modifier = modifier.graphicsLayer {
            val frame = SpriteIdlePlan.frameAtPhase(
                phase = (phaseState?.value ?: 0f) + slotPhase,
                spec = spec
            )
            translationY = frame.offsetYDp.dp.toPx()
            scaleX = frame.scale
            scaleY = frame.scale
        }
    ) {
        CompanionSprite(
            path = path,
            contentDescription = contentDescription,
            dense = dense,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * The HP bar: a 400 ms eased slide and a colour read from the animating ratio.
 *
 * Both the fill and the colour are computed inside draw lambdas from the same animated fraction,
 * so the bar cannot show a colour that belongs to a value it is no longer at. Damage starts a
 * white flash; healing does not, which is what makes the two directions tell apart at a glance.
 */
@Composable
fun AnimatedHpBar(
    fraction: Float,
    fainted: Boolean,
    dense: Boolean,
    modifier: Modifier = Modifier,
    motionScale: Float = rememberAnimatorScale()
) {
    val target = HpBarPlan.clampRatio(fraction)
    val scheme = MaterialTheme.colorScheme
    val enabled = MotionPolicy.enabled(motionScale)

    var from by remember { mutableFloatStateOf(target) }
    var lastTarget by remember { mutableFloatStateOf(target) }
    val slide = remember { Animatable(1f) }
    val flash = remember { Animatable(1f) }

    LaunchedEffect(target, motionScale) {
        val before = lastTarget
        lastTarget = target
        if (before == target) return@LaunchedEffect

        from = before
        if (!enabled) {
            slide.snapTo(1f)
            return@LaunchedEffect
        }
        if (HpBarPlan.changeBetween(before, target) == HpChange.DAMAGE) {
            // The flash runs alongside the slide, not after it: damage should read instantly.
            launch {
                flash.snapTo(0f)
                flash.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MotionPolicy.durationMillis(
                            HpBarPlan.FLASH_DURATION_MILLIS,
                            motionScale
                        ),
                        easing = LinearEasing
                    )
                )
            }
        }
        slide.snapTo(0f)
        slide.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = MotionPolicy.durationMillis(
                    HpBarPlan.DEFAULT_DURATION_MILLIS,
                    motionScale
                ),
                easing = LinearEasing
            )
        )
    }

    Box(
        modifier = modifier
            .height(if (dense) 6.dp else 8.dp)
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerHighest)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = lerp(from, target, easeOutCubic(slide.value))
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .drawBehind {
                    val ratio = lerp(from, target, easeOutCubic(slide.value))
                    drawRect(barColour(HpBarPlan.colourFor(ratio, fainted), scheme))
                }
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.White)
                .graphicsLayer { alpha = HpBarPlan.flashAlpha(flash.value) }
        )
    }
}

/** The plan's tone blended into a real colour; two tones mix inside the crossfade band. */
private fun barColour(colour: dev.stonedmodder.colosseum.art.anim.HpBarColour, scheme: ColorScheme): Color {
    val base = toneColour(colour.base, scheme)
    val blend = colour.blend?.let { toneColour(it, scheme) } ?: return base
    return lerp(base, blend, colour.blendFraction)
}

private fun toneColour(tone: HpTone, scheme: ColorScheme): Color = when (tone) {
    HpTone.GREEN -> scheme.secondary
    HpTone.AMBER -> scheme.tertiary
    HpTone.RED -> scheme.error
}

/**
 * A status chip that pulses.
 *
 * The pulse is a scale and an opacity from [StatusChipPlan], not a recolour: changing the chip's
 * colour would make it compete with the HP bar for attention, and the chip is already the loudest
 * thing in the row.
 */
@Composable
fun PulsingStatusChip(
    chip: StatusChip,
    fainted: Boolean = false,
    motionScale: Float = rememberAnimatorScale()
) {
    val enabled = MotionPolicy.enabled(motionScale)
    val phaseState: androidx.compose.runtime.State<Float>? = if (enabled) {
        val transition = rememberInfiniteTransition(label = "status-pulse-${chip.label}")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = MotionPolicy.durationMillis(
                        StatusChipPlan.PULSE_PERIOD_MILLIS,
                        motionScale
                    ),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse-phase-${chip.label}"
        )
    } else {
        null
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val phase = phaseState?.value
            if (phase != null) {
                val scale = StatusChipPlan.pulseScale(phase)
                scaleX = scale
                scaleY = scale
                alpha = StatusChipPlan.pulseAlpha(phase)
            } else {
                // Animations off: the settled chip, not the bottom of the pulse.
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
            }
        }
    ) {
        CompanionChip(
            text = chip.label,
            tone = companionToneFor(chip.tone, fainted)
        )
    }
}

/**
 * The chip's tone in the panel's vocabulary.
 *
 * Poison and burn are the conditions that will end a run, so they take the error tone; freeze and
 * paralysis are debilitating but recoverable, so they take the working tone; sleep is the quietest.
 * A fainted member is a problem whatever its status says.
 */
internal fun companionToneFor(tone: StatusTone, fainted: Boolean): CompanionTone = when {
    fainted -> CompanionTone.PROBLEM
    tone == StatusTone.POISON || tone == StatusTone.BURN -> CompanionTone.PROBLEM
    tone == StatusTone.FROZEN || tone == StatusTone.PARALYSIS -> CompanionTone.WORKING
    else -> CompanionTone.IDLE
}
