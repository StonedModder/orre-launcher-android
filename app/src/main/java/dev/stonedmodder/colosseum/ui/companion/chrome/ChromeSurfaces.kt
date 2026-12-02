/*
 * Colosseum-styled chrome for the companion panel.
 *
 * The panel's job is to look like the second screen of the game that is running, not like a settings
 * page bolted to a handheld. These are the pieces that do that: a header band with the disc's name
 * in an engraved serif over a gold rule, beveled plates with cut corners and corner ornaments, a tab
 * bar that reads as an in-game menu rather than a Material TabRow, and stats whose numbers are set
 * in a tabular face over a segmented bar.
 *
 * Every composable here is a pure function of its arguments and of the chrome CompositionLocals, so
 * the panel can adopt one piece at a time: header first, tabs later, frames where a card used to be.
 * Nothing in this file knows about [dev.stonedmodder.colosseum.core.LauncherState] or the panel's
 * tabs enum — the other lanes pass strings and indices in, which is what keeps the chrome reusable
 * from both the second screen and the wide-layout pane.
 */

package dev.stonedmodder.colosseum.ui.companion.chrome

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.companion.components.CompanionTone
import dev.stonedmodder.colosseum.ui.theme.CompanionAccent
import dev.stonedmodder.colosseum.ui.theme.CompanionChromeProvider
import dev.stonedmodder.colosseum.ui.theme.CompanionTypeScale
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionChrome
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionMotion
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionType
import dev.stonedmodder.colosseum.ui.theme.asChromeColor
import dev.stonedmodder.colosseum.ui.theme.bodyStyle
import dev.stonedmodder.colosseum.ui.theme.displayStyle
import dev.stonedmodder.colosseum.ui.theme.labelStyle
import dev.stonedmodder.colosseum.ui.theme.motionEnabled
import dev.stonedmodder.colosseum.ui.theme.statFraction
import dev.stonedmodder.colosseum.ui.theme.statSizeFor
import dev.stonedmodder.colosseum.ui.theme.statStyle
import dev.stonedmodder.colosseum.ui.theme.subtitleStyle
import dev.stonedmodder.colosseum.ui.theme.tabStyle

/**
 * The panel's state vocabulary, as chrome accents.
 *
 * [CompanionTone] is the panel's existing language for chips; this is the one bridge from that
 * vocabulary to the chrome palette, so a status chip and a header badge for the same state can never
 * disagree about what "playing" looks like.
 */
fun CompanionTone.chromeAccent(): CompanionAccent = when (this) {
    CompanionTone.READY -> CompanionAccent.VERDANT
    CompanionTone.IDLE -> CompanionAccent.SLATE
    CompanionTone.WORKING -> CompanionAccent.GOLD
    CompanionTone.PLAYING -> CompanionAccent.AMBER
    CompanionTone.PROBLEM -> CompanionAccent.CRIMSON
}

/** The shape every framed plate uses: two cut corners, two square, like the game's menu panels. */
private val PlateShape = CutCornerShape(topStart = 14.dp, topEnd = 3.dp, bottomEnd = 14.dp, bottomStart = 3.dp)

/**
 * A beveled plate with cut corners and optional gold corner ornaments.
 *
 * This replaces a Material card on the panel: the fill is a vertical gradient from [ChromeColors.plateRaised]
 * down to [ChromeColors.plateSunken] with a 1 dp gold bevel, so a stack of these reads as layered
 * metal rather than as flat boxes. [fillHeight] is for a frame that owns the space below the header:
 * its content column must fill, or a child's `weight(1f)` collapses to nothing.
 *
 * [contentPadding] is a parameter because the panel's log face wants its text tighter against the
 * border than the party face does.
 */
@Composable
fun CompanionFrame(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: CompanionAccent = CompanionAccent.GOLD,
    dense: Boolean = false,
    ornaments: Boolean = true,
    fillHeight: Boolean = false,
    contentPadding: Dp? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    val edge = chrome.accent(accent).asChromeColor()
    val pad = contentPadding ?: if (dense) 10.dp else 14.dp
    Box(
        modifier
            .fillMaxWidth()
            .clip(PlateShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        chrome.plateRaised.asChromeColor(),
                        chrome.plate.asChromeColor(),
                        chrome.plateSunken.asChromeColor()
                    )
                )
            )
            .border(
                1.dp,
                Brush.verticalGradient(
                    0f to edge.copy(alpha = 0.55f),
                    0.45f to chrome.bevel.asChromeColor(),
                    1f to edge.copy(alpha = 0.30f)
                ),
                PlateShape
            )
    ) {
        Column(
            modifier = Modifier
                .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(pad),
            verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 9.dp)
        ) {
            if (!title.isNullOrBlank()) {
                FrameTitle(title, type)
            }
            content()
        }
        if (ornaments) {
            FrameOrnaments(
                modifier = Modifier.matchParentSize(),
                color = edge,
                cut = 14.dp
            )
        }
    }
}

/** A section title with the hairline that runs from it to the plate's edge. */
@Composable
private fun FrameTitle(title: String, type: CompanionTypeScale) {
    val chrome = LocalCompanionChrome.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title.uppercase(),
            style = type.labelStyle(),
            color = chrome.gold.asChromeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(chrome.goldDim.asChromeColor().copy(alpha = 0.7f), Color.Transparent)
                    )
                )
        )
    }
}

/**
 * The game-menu header: an optional disc banner, the title, a subtitle, and a state badge.
 *
 * [title] is uppercased and tracked in the display face. The band is deliberately not a card — it
 * has no side borders, only a gold rule underneath — so the header reads as a title bar over the
 * page rather than as the first card in a list.
 */
@Composable
fun CompanionHeaderBand(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    stateText: String? = null,
    accent: CompanionAccent = CompanionAccent.GOLD,
    dense: Boolean = false,
    banner: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    val edge = chrome.accentText(accent).asChromeColor()
    Column(modifier.fillMaxWidth().padding(bottom = if (dense) 2.dp else 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Spine: the gold bar that every in-game header hangs its title from.
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(
                        Brush.verticalGradient(
                            listOf(edge.copy(alpha = 0.95f), edge.copy(alpha = 0.35f))
                        )
                    )
            )
            Spacer(Modifier.width(if (dense) 8.dp else 11.dp))
            banner?.let {
                it()
                Spacer(Modifier.width(if (dense) 8.dp else 11.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title.uppercase(),
                    style = type.displayStyle(),
                    color = chrome.text.asChromeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = type.subtitleStyle(),
                        color = chrome.textDim.asChromeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            } else if (!stateText.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                StateBadge(stateText, accent)
            }
        }
        Spacer(Modifier.height(if (dense) 6.dp else 8.dp))
        HeaderRule(edge)
    }
}

/** The header's rule: a bright hairline that fades out at both ends, over a darker shadow line. */
@Composable
private fun HeaderRule(edge: Color) {
    val chrome = LocalCompanionChrome.current
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.12f to edge.copy(alpha = 0.85f),
                        0.5f to chrome.goldBright.asChromeColor().copy(alpha = 0.95f),
                        0.88f to edge.copy(alpha = 0.85f),
                        1f to Color.Transparent
                    )
                )
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, chrome.ink.asChromeColor().copy(alpha = 0.55f), Color.Transparent)
                    )
                )
        )
    }
}

/** A cut-corner badge for the panel's one-word state, in the state's own accent. */
@Composable
private fun StateBadge(text: String, accent: CompanionAccent) {
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    val colour = chrome.accentText(accent).asChromeColor()
    val shape = CutCornerShape(topStart = 7.dp, topEnd = 2.dp, bottomEnd = 7.dp, bottomStart = 2.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(chrome.plateSunken.asChromeColor().copy(alpha = 0.9f))
            .border(1.dp, colour.copy(alpha = 0.55f), shape)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(colour)
        )
        Text(
            text = text.uppercase(),
            style = type.labelStyle(),
            color = colour,
            maxLines = 1
        )
    }
}

/**
 * A tab bar in the game's menu idiom: a dark trough, thin dividers, and a gold underline under the
 * open tab.
 *
 * Not a Material `TabRow` because that brings its own indicator animation, container colour and
 * ripple — three defaults that all read as "Android app". The underline here grows with a short
 * tween that is skipped when animations are off, and the label brightens from dim gold to bright
 * gold rather than changing hue.
 */
@Composable
fun CompanionTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
    accent: CompanionAccent = CompanionAccent.GOLD
) {
    if (tabs.isEmpty()) return
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    val motion = LocalCompanionMotion.current
    val edge = chrome.accent(accent).asChromeColor()
    val selected = selectedIndex.coerceIn(0, tabs.lastIndex)
    val troughShape = RoundedCornerShape(3.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(troughShape)
            .background(
                Brush.verticalGradient(
                    listOf(chrome.plateSunken.asChromeColor(), chrome.plate.asChromeColor())
                )
            )
            .border(1.dp, chrome.bevel.asChromeColor().copy(alpha = 0.8f), troughShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, label ->
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .height(if (dense) 18.dp else 22.dp)
                        .background(chrome.bevel.asChromeColor().copy(alpha = 0.7f))
                )
            }
            TabItem(
                label = label,
                selected = index == selected,
                edge = edge,
                dim = chrome.textDim.asChromeColor(),
                bright = chrome.goldBright.asChromeColor(),
                type = type,
                motionOn = motionEnabled(motion),
                dense = dense,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(index) }
            )
        }
    }
}

@Composable
private fun TabItem(
    label: String,
    selected: Boolean,
    edge: Color,
    dim: Color,
    bright: Color,
    type: CompanionTypeScale,
    motionOn: Boolean,
    dense: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = if (motionOn) 180 else 0),
        label = "companion-tab-indicator"
    )
    Box(
        modifier = modifier
            .height(if (dense) 40.dp else 46.dp)
            .clickable(
                interactionSource = source,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (pressed) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(edge.copy(alpha = 0.10f))
            )
        }
        Text(
            text = label.uppercase(),
            style = type.tabStyle(),
            color = lerpColour(dim, bright, progress),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        // The indicator is a fraction of the tab's width, so it reads as a drawn underline rather
        // than as a whole tab lighting up.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.62f * progress)
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(edge.copy(alpha = 0.0f), bright, edge.copy(alpha = 0.0f))
                    )
                )
        )
    }
}

/** Linear blend between two opaque chrome colours; only used for the tab's select animation. */
private fun lerpColour(from: Color, to: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = from.red + (to.red - from.red) * f,
        green = from.green + (to.green - from.green) * f,
        blue = from.blue + (to.blue - from.blue) * f,
        alpha = 1f
    )
}

/**
 * A labelled statistic: HP, level, a count, a slot number.
 *
 * With [current] and [max] the composable draws the segmented bar the game uses; without them it is
 * just a label and a number, which is the correct rendering for a level. The number uses the tabular
 * face and shrinks one step for values of six characters or more, so two stats side by side never
 * push each other's labels out of alignment.
 */
@Composable
fun CompanionStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    current: Int? = null,
    max: Int? = null,
    suffix: String? = null,
    accent: CompanionAccent = CompanionAccent.GOLD,
    dense: Boolean = false
) {
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    val motion = LocalCompanionMotion.current
    val edge = chrome.accentText(accent).asChromeColor()
    val fraction = statFraction(current, max)
    // Animated unconditionally: a conditional `animateFloatAsState` changes the composition's slot
    // structure whenever a stat gains or loses its maximum, and the bar would then jump rather than
    // animate on that frame.
    val animated by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = tween(durationMillis = if (motionEnabled(motion)) 240 else 0),
        label = "companion-stat-fill"
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (dense) 3.dp else 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label.uppercase(),
                style = type.labelStyle(),
                color = chrome.textDim.asChromeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = type.statStyle(small = statSizeFor(type, value) != type.stat),
                    color = edge,
                    maxLines = 1
                )
                if (!suffix.isNullOrBlank()) {
                    Text(
                        text = suffix,
                        style = type.labelStyle(),
                        color = chrome.textDim.asChromeColor(),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 3.dp, bottom = 2.dp)
                    )
                }
            }
        }
        if (fraction != null) {
            StatBar(animated, edge)
        }
    }
}

/** The HP bar: a sunken track, a gold-to-amber fill, and the game's five segment ticks. */
@Composable
private fun StatBar(fraction: Float, edge: Color) {
    val chrome = LocalCompanionChrome.current
    val shape = RoundedCornerShape(2.dp)
    val track = if (fraction > 0.001f) fraction else 0.001f
    Box(
        Modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(shape)
            .background(chrome.plateSunken.asChromeColor())
            .border(1.dp, chrome.bevel.asChromeColor().copy(alpha = 0.9f), shape)
    ) {
        Box(
            Modifier
                .fillMaxWidth(track)
                .fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        listOf(edge.copy(alpha = 0.65f), edge)
                    )
                )
        )
        BarTicks(
            Modifier.matchParentSize(),
            colour = chrome.ink.asChromeColor().copy(alpha = 0.45f)
        )
    }
}

/**
 * Four hairline ticks splitting the bar into six, drawn as overlay boxes rather than a Canvas so the
 * bar needs no density maths: each tick is 1 dp in a Row of weighted spacers.
 */
@Composable
private fun BarTicks(modifier: Modifier, colour: Color) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        repeat(5) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(colour))
        }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * The panel scaffold: backdrop, header band, tab bar, framed content.
 *
 * This is the drop-in for the panel's outer layout. It measures itself once to pick the type ramp
 * and provides the chrome palette, so a face adopted from another lane draws in the same gold
 * without knowing the palette exists.
 *
 * [bannerPath] is the disc banner the art pipeline already wrote; scroll direction is horizontal
 * only and slow (see [CompanionChromeBackdrop]). Pass [backdrop] to supply a different art layer —
 * the scaffold then uses it instead, which is how the panel can keep its existing
 * `GameArtBackdrop` while adopting the chrome around it.
 */
@Composable
fun CompanionScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    stateText: String? = null,
    accent: CompanionAccent = CompanionAccent.GOLD,
    tabs: List<String> = emptyList(),
    selectedTab: Int = 0,
    onTabSelected: (Int) -> Unit = {},
    bannerPath: String? = null,
    banner: (@Composable () -> Unit)? = null,
    backdrop: (@Composable BoxScope.() -> Unit)? = null,
    headerTrailing: (@Composable RowScope.() -> Unit)? = null,
    dense: Boolean = false,
    frameContent: Boolean = true,
    shimmer: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        CompanionChromeProvider(widthDp = maxWidth.value) {
            val chrome = LocalCompanionChrome.current
            val gap = if (dense) 8.dp else 12.dp
            val pad = if (dense) 10.dp else 14.dp
            Box(Modifier.fillMaxSize().background(chrome.canvas.asChromeColor())) {
                if (backdrop != null) {
                    Box(Modifier.matchParentSize()) { backdrop() }
                } else {
                    CompanionChromeBackdrop(
                        bannerPath = bannerPath,
                        modifier = Modifier.matchParentSize()
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pad),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    CompanionHeaderBand(
                        title = title,
                        subtitle = subtitle,
                        stateText = stateText,
                        accent = accent,
                        dense = dense,
                        banner = banner,
                        trailing = headerTrailing
                    )
                    if (tabs.isNotEmpty()) {
                        CompanionTabBar(
                            tabs = tabs,
                            selectedIndex = selectedTab,
                            onSelect = onTabSelected,
                            dense = dense,
                            accent = accent
                        )
                    }
                    if (frameContent) {
                        CompanionFrame(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            accent = accent,
                            dense = dense,
                            fillHeight = true
                        ) {
                            content()
                        }
                    } else {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            content()
                        }
                    }
                }
                if (shimmer) {
                    CompanionShimmer(
                        modifier = Modifier.matchParentSize(),
                        accent = accent
                    )
                }
            }
        }
    }
}

/**
 * Corner ornaments: two L-brackets on the cut corners, two diamond studs on the square ones.
 *
 * Drawn rather than shipped as an image so they stay crisp at any density and tint with the state
 * accent. [cut] must match the plate's [CutCornerShape], or the bracket floats off the corner.
 */
@Composable
fun FrameOrnaments(
    modifier: Modifier = Modifier,
    color: Color,
    cut: Dp = 14.dp
) {
    androidx.compose.foundation.Canvas(modifier) {
        val stroke = 1.5.dp.toPx()
        val inset = 3.dp.toPx()
        val arm = (cut.toPx() * 0.9f).coerceIn(8.dp.toPx(), 18.dp.toPx())
        val w = size.width
        val h = size.height

        // Top-left, following the cut: a short horizontal arm and a short vertical one.
        drawLine(color.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(inset, inset + arm), androidx.compose.ui.geometry.Offset(inset, inset), stroke)
        drawLine(color.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(inset, inset), androidx.compose.ui.geometry.Offset(inset + arm, inset), stroke)

        // Bottom-right, the other cut corner.
        drawLine(color.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(w - inset, h - inset - arm), androidx.compose.ui.geometry.Offset(w - inset, h - inset), stroke)
        drawLine(color.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(w - inset, h - inset), androidx.compose.ui.geometry.Offset(w - inset - arm, h - inset), stroke)

        // Diamond studs on the two square corners.
        drawDiamond(androidx.compose.ui.geometry.Offset(w - inset, inset), 2.6.dp.toPx(), color.copy(alpha = 0.75f), stroke * 0.8f)
        drawDiamond(androidx.compose.ui.geometry.Offset(inset, h - inset), 2.6.dp.toPx(), color.copy(alpha = 0.75f), stroke * 0.8f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDiamond(
    centre: androidx.compose.ui.geometry.Offset,
    radius: Float,
    colour: Color,
    stroke: Float
) {
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(centre.x, centre.y - radius)
        lineTo(centre.x + radius, centre.y)
        lineTo(centre.x, centre.y + radius)
        lineTo(centre.x - radius, centre.y)
        close()
    }
    drawPath(path, colour, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
}

/** One-line hint under a frame's content, e.g. "A: Open · B: Back". */
@Composable
fun CompanionHint(text: String, modifier: Modifier = Modifier) {
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    Text(
        text = text,
        style = type.bodyStyle(),
        color = chrome.textDim.asChromeColor(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth()
    )
}
